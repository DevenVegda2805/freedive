package dev.freedive

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

// Only raised before an operation crosses the Android boundary.
internal class PipRetry(val hint: String, val reason: Int = R.string.agent_target_missing) : RuntimeException()

internal fun PipRows.target(ref: Int): ControlTarget = targets[ref]?.takeIf { it.available }
    ?: throw PipRetry("That id is unavailable. Choose a current id or look again.")

internal fun PipRows.bounds(left: Int, top: Int, right: Int, bottom: Int): Rect {
    val w = viewport ?: throw PipRetry("No image. Use a row id.")
    fun x(n: Int) = w.left + (w.right - w.left) * n / 1000
    fun y(n: Int) = w.top + (w.bottom - w.top) * n / 1000
    return Rect(x(left), y(top), x(right), y(bottom))
}

internal fun PipRows.contact(at: PipTool.At): Rect {
    val w = viewport ?: throw PipRetry("No image coordinates. Use a native control.")
    val x = w.left + (w.right - w.left) * at.x / 1000
    val y = w.top + (w.bottom - w.top) * at.y / 1000
    val radius = (minOf(w.right - w.left, w.bottom - w.top) / 72).coerceAtLeast(4)
    return Rect(x - radius, y - radius, x + radius, y + radius)
}

// A scroll pane or a containing row is not a competing sibling. Only click the native child.
private fun ControlScreen.independentIcon(icon: ControlTarget, other: ControlTarget): Boolean {
    val branch = other.node.path + "."
    if (!icon.node.path.startsWith(branch)) return above(icon, other)
    if (other.scrollContainerOf(icon)) return true
    if (!other.clickable || other.label.isNotBlank() || other.selected || other.scrollable ||
        other.clickAction != null || other.holdAction != null ||
        icon.left < other.left || icon.right > other.right || icon.top < other.top || icon.bottom > other.bottom ||
        icon.right - icon.left > (other.right - other.left) / 2) return false
    // A title outside the hit area must distinguish the row in the complete observation.
    return targets.any { title ->
        title.node.path.startsWith(branch) && title.visibleName && !title.editor && !title.actionable &&
            !title.checkable && !title.unsafeAction() && (title.right <= icon.left || title.left >= icon.right) &&
            (title.top + title.bottom) / 2 in icon.top until icon.bottom &&
            title.left >= other.left && title.right <= other.right && title.top >= other.top &&
            title.bottom <= other.bottom && targets.count { it.label.equals(title.label, true) } == 1
    }
}

// The picture can hide an edge of a raised button. Its center and most of its area must remain visible.
private fun ControlTarget.clearCenter(masks: List<ScreenMask>): Boolean {
    val width = right - left
    val height = bottom - top
    var hidden = 0L
    for (mask in masks) {
        if (!mask.overlaps(left, top, right, bottom)) continue
        if (mask.overlaps(left + width / 3, top + height / 3, right - width / 3, bottom - height / 3))
            return false
        hidden += (minOf(mask.right, right) - maxOf(mask.left, left)).toLong() *
            (minOf(mask.bottom, bottom) - maxOf(mask.top, top))
    }
    return hidden * 3 <= width.toLong() * height
}

internal fun ControlScreen.pipIcons(): List<ControlTarget> {
    val bounds = windowBounds?.takeIf { it.valid } ?: return emptyList()
    if (requiresPerson() || !(visionSafe || canMaskPicture) || editorSizes.isNotEmpty()) return emptyList()
    return targets.filter { icon ->
        icon.visualOnly && icon.available && !icon.unsafeAction() &&
            icon.left >= bounds.left && icon.top >= bounds.top && icon.right <= bounds.right &&
            icon.bottom <= bounds.bottom && icon.left < icon.right && icon.top < icon.bottom &&
            icon.clearCenter(masks) &&
            targets.none { other ->
                if (icon === other) return@none false
                if (other.node.source == icon.node.source || other.node.path == icon.node.path ||
                    other.node.uniqueId != null && other.node.uniqueId == icon.node.uniqueId) return@none true
                other.left < icon.right && other.right > icon.left && other.top < icon.bottom &&
                    other.bottom > icon.top && (!other.available || other.unsafeAction() || other.editor ||
                        other.checkable || other.draggable || !independentIcon(icon, other))
            }
    }
}

// A collection can handle touches itself without exposing ACTION_CLICK on its items.
internal fun ControlScreen.listGestures(): Set<ControlTarget> = buildSet {
    if (requiresPerson() || !(visionSafe || canMaskPicture) || windowBounds?.valid != true) return@buildSet
    for (item in cells) {
        if (item.selected || item.unsafeAction() || item.clickAction != null ||
            item.holdAction != null || masks.any { it.overlaps(item.left, item.top, item.right, item.bottom) }) continue
        val pane = targets.singleOrNull { it.node.path == item.node.path.substringBeforeLast('.', "") } ?: continue
        if (!pane.canScroll() || pane.clickable || pane.longClickable || pane.checkable || pane.unsafeAction()) continue
        val members = targets.filter { it.node.path.startsWith(item.node.path + ".") }
        if (members.isEmpty() || members.any { row ->
                !row.visibleName || row.actionable || row.checkable || row.editor || row.selected || row.unsafeAction() ||
                    row.clickAction != null || row.holdAction != null || row.node.className != "android.widget.TextView" ||
                    row.left < item.left || row.right > item.right || row.top < item.top || row.bottom > item.bottom
            }) continue
        fun overlaps(t: ControlTarget) = t.left < item.right && t.right > item.left &&
            t.top < item.bottom && t.bottom > item.top
        if (cells.any { it != item && overlaps(it) } ||
            targets.any { it != pane && it !in members && overlaps(it) }) continue
        for (row in members) {
            if (row.label.safeActionLabel() && controlLabel(row.label) == row.label &&
                targets.count { it.label.equals(row.label, true) } == 1 &&
                targets.count { it.node.source == row.node.source } == 1) add(row)
        }
    }
}

// Resolve overlapping native hits only with a single, independently grounded top button.
internal fun PipRows.locate(at: PipTool.At): ControlTarget? {
    val box = contact(at)
    if (screen.masks.any { it.overlaps(box.left, box.top, box.right, box.bottom) })
        throw PipStop(R.string.agent_private)
    val overlaps = screen.targets.filter {
        it.left < box.right && it.top < box.bottom && it.right > box.left && it.bottom > box.top
    }
    if (overlaps.any { it.editor || it.checkable || it.unsafeAction() || !it.available && it.actionable })
        throw PipStop(R.string.agent_restricted)
    val hit = overlaps.filter { it.clickable || it.longClickable || it.draggable }
    val button = if (hit.size <= 1) hit.singleOrNull() else {
        val icons = screen.pipIcons()
        hit.singleOrNull { it in icons && id(it) != null && hit.all { other ->
            it == other || screen.independentIcon(it, other)
        } }
            ?: throw PipRetry("Overlapping controls. Use a distinct native id.", R.string.agent_ambiguous)
    }
    if (button != null) {
        if (!button.clickable || !button.contains(box.centerX(), box.centerY()))
            throw PipRetry("Use a precise point inside the control.")
        if (id(button) != null) return button
        if (!button.visualOnly || button.longClickable || button.draggable) {
            throw PipRetry("That control has no verified identity. Choose a labeled control.")
        }
    }
    if (screen.cells.any { it.left < box.right && it.right > box.left && it.top < box.bottom && it.bottom > box.top })
        throw PipRetry("Use a unique current label id for a list item. Do not tap between rows.")
    if (!(screen.visionSafe || screen.canMaskPicture) || screen.requiresPerson() || screen.editorSizes.isNotEmpty() ||
        screen.targets.any { it.unsafeAction() } || overlaps.any { it.longClickable || it.draggable })
        throw PipStop(R.string.agent_restricted)
    return null
}

internal data class PipBinding(
    val target: ControlTarget, val step: ControlStep, val drop: ControlTarget? = null, val caption: ControlTarget? = null,
    val contact: ControlTarget = target
)

// A hint can disappear and the editor can scroll or grow. Rebind a receipt only, never a pending action.
internal fun ControlScreen.entryAfterType(
    before: ControlScreen, field: ControlTarget, text: String
): VerifiedEntry? {
    if (!sameApp(before) || windowId != before.windowId || !field.editable) return null
    val previous = before.targets.filter { it.editor }
    val current = targets.filter { it.editor }
    val index = previous.indexOf(field)
    if (index < 0 || before.editorSizes.size != previous.size || current.size != previous.size ||
        before.editorSizes.toMutableList().apply { set(index, text.length) } != editorSizes) {
        PipTiming.mark("entry_shape_changed")
        return null
    }
    for (i in previous.indices) {
        val a = previous[i].node
        val b = current[i].node
        if (a.copy(path = b.path) != b || a.path.substringBeforeLast('.') != b.path.substringBeforeLast('.')) {
            PipTiming.mark("entry_identity_changed")
            return null
        }
        if (i != index && (previous[i].label != current[i].label || previous[i].editable != current[i].editable ||
            previous[i].editorValue != current[i].editorValue))
            return null
    }
    val after = current[index]
    if (after.editorValue != EditorValue(text)) return null
    if (field.matchesAfterEntry(after, searchField?.node == field.node)) return VerifiedEntry(field, text)
    val id = field.node.uniqueId?.takeIf { it.isNotBlank() }
    val resource = field.node.viewId?.takeIf { it.isNotBlank() }
    if (field.label.isBlank() || field.label != after.label ||
        !after.available || after.editable || !after.editorFocused || after.unsafeAction() ||
        after.listRow != field.listRow || after.left != field.left || after.right != field.right ||
        before.windowBounds?.rotation != windowBounds?.rotation) return null
    fun ControlScreen.unique() = targets.count {
        when {
            id != null -> it.node.uniqueId == id
            resource != null -> it.node.viewId == resource
            else -> after.node == field.node && it.editor && it.label.equals(field.label, true)
        }
    } == 1 && targets.count { it.node.source == field.node.source } == 1
    if (!before.unique() || !unique()) return null
    PipTiming.mark("editor_reflow")
    return VerifiedEntry(after, text)
}

internal fun ControlTarget.unsafeAction(): Boolean {
    fun String.unsafe() = riskyControl() || sensitiveAction() || verificationCue(this)
    return indeterminate || hiddenEffect() || label.unsafe() || node.roleWords.unsafe() ||
        clickAction?.unsafe() == true || holdAction?.unsafe() == true
}

// A pane's name describes its contents. Scrolling must never fall back to activating the pane.
internal fun ControlTarget.canScroll() = scrollable && available && !editor &&
    (!unsafeAction() || !clickable && !longClickable && !checkable && !draggable && clickAction == null &&
        holdAction == null && !label.riskyControl() && !node.roleWords.riskyControl() &&
        !node.roleWords.sensitiveAction() && !verificationCue(node.roleWords))

// Generic Android actions reveal item order but do not tell us the axis.
internal fun ControlTarget.paneMove(direction: ScrollDirection) = when (scrollActions[direction]) {
    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> PaneMove.FORWARD
    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> PaneMove.BACKWARD
    else -> PaneMove.valueOf(direction.name)
}

private fun ControlTarget.scrollDirection(move: PaneMove) =
    scrollActions.keys.singleOrNull { paneMove(it) == move }

// Describe the same affordances that can be dispatched in this turn.
internal fun ControlTarget.canPress(mode: PipMode?, hold: Boolean): Boolean {
    if (!available || editor || unsafeAction() || mode == PipMode.OPEN) return false
    if (hold) return mode != PipMode.READ && longClickable && label.isNotBlank()
    if (!clickable || checkable && label.isBlank()) return false
    return mode != PipMode.READ || !visualOnly && (!mayChangeState() || node.navigationRole())
}

internal fun ControlTarget.canType(mode: PipMode?) = available && editable &&
    mode != PipMode.OPEN && (mode != PipMode.READ || isSearchControl()) && !unsafeAction()

internal fun ControlTarget.canDrag(mode: PipMode?) = available && draggable &&
    mode != PipMode.OPEN && mode != PipMode.READ && !unsafeAction()

// A sibling can identify a row only if it is unique in the complete scan.
internal fun PipRows.anchored(target: ControlTarget, anchor: Int?): Boolean {
    val neighbor = targets[anchor] ?: return false
    val parent = target.node.path.substringBeforeLast('.', "")
    if (parent.isEmpty() || neighbor == target || !neighbor.visibleName || neighbor.editor ||
        neighbor.node.path.substringBeforeLast('.', "") != parent ||
        screen.targets.count { it.label.equals(neighbor.label, true) } != 1) return false
    val peers = screen.targets.filter {
        it.label.equals(target.label, true) && it.node.path.startsWith("$parent.")
    }
    if (peers.size == 1) return peers.single() == target
    return peers.singleOrNull { it.alignedWith(neighbor) } == target &&
        peers.none { it != target && it.top < target.bottom && it.bottom > target.top }
}

internal fun PipRows.bind(
    move: PipTool, goal: String, mode: PipMode?, pictured: Boolean, contactSize: Int = 8
): PipBinding {
    val requested = when (move) {
        is PipTool.Touch -> target(move.ref)
        is PipTool.At -> {
            if (!pictured) throw PipRetry("No picture. Use current ids.")
            locate(move) ?: throw PipRetry("No verified target at that point.")
        }
        is PipTool.Type -> target(move.ref)
        is PipTool.Drag -> target(move.from)
        is PipTool.Scroll -> move.ref?.let(::target) ?: targets.values.singleOrNull {
            it.scrollDirection(move.move) != null
        } ?: throw PipRetry("Choose a pane id and use one of its listed scroll actions.")
        else -> error("Not a control operation")
    }
    val parent = if (move is PipTool.Touch && !move.hold && move.anchor == null) parents[requested] else null
    val target = parent ?: requested
    if (screen.requiresPerson() || target.unsafeAction() && !(move is PipTool.Scroll && target.canScroll()))
        throw PipStop(R.string.agent_restricted)
    if (screen.targets.singleOrNull { it.node == target.node } != target) throw PipStop(R.string.agent_ambiguous)
    val anchor = when (move) {
        is PipTool.Touch -> move.anchor
        is PipTool.Type -> move.anchor
        else -> null
    }
    val repeated = target.label.isNotBlank() && move !is PipTool.Scroll && screen.targets.any {
            it != target && it.label.equals(target.label, true) &&
                (it.clickable || it.editor || it.longClickable || it.draggable) &&
                (target.listRow == null || it.listRow == null || it.listRow == target.listRow)
        }
    if ((repeated || anchor != null) && !anchored(target, anchor)) {
        throw PipRetry("Repeated label. Cite a unique sibling anchor in the same row, or ask. Do not guess.",
            R.string.agent_ambiguous)
    }
    val step = when (move) {
        is PipTool.Touch, is PipTool.At -> {
            val hold = move is PipTool.Touch && move.hold
            if (target.editor || !(if (hold) target.longClickable else target.clickable)) {
                throw PipRetry("That row cannot be pressed. Use type on empty fields or choose a clickable row.")
            }
            if (parent == null && target.label.isBlank() && (!pictured || hold || target !in screen.pipIcons())) {
                throw PipRetry("That control has no verified identity. Use a labeled control.")
            }
            if (!target.canPress(mode, hold)) {
                throw PipRetry("Read only. Use key back to leave an unedited view, or choose navigation.",
                    R.string.agent_read_only)
            }
            ControlStep.Tap(requested.label, hold)
        }
        is PipTool.Type -> {
            if (!target.editable) throw PipRetry("Type only into an empty editable field. Do not replace existing text.")
            if (move.leave && (mode != PipMode.ACT || target.isSearchControl()))
                throw PipRetry("Leave is only for an unsent draft. Use ordinary type for a search.")
            if (!goal.contains(move.text) || privateControl(move.text) || privateAnswer.containsMatchIn(move.text) ||
                !safeReplyText(move.text)) throw PipStop(R.string.agent_search_private)
            if (mode == PipMode.READ && !target.isSearchControl()) throw PipStop(R.string.agent_read_only)
            ControlStep.Type(target.label, move.text)
        }
        is PipTool.Scroll -> {
            val direction = target.scrollDirection(move.move)
                ?: throw PipRetry("That pane cannot scroll that way. Use its listed actions.")
            ControlStep.Scroll(direction)
        }
        is PipTool.Drag -> {
            val drop = target(move.to)
            if (mode != PipMode.ACT || !screen.canAgentDrag(target, drop) || drop.unsafeAction())
                throw PipStop(R.string.agent_restricted)
            return PipBinding(target, ControlStep.Drag(target.label, drop.label), drop)
        }
        else -> error("Not a control operation")
    }
    val contact = if (step is ControlStep.Tap) screen.tapContact(target, contactSize)
        ?: throw PipRetry("No clear tap area. Inspect the foreground control or reposition the view.")
    else target
    return PipBinding(target, step, caption = requested.takeIf { parent != null }, contact = contact)
}

// A short fragment cannot turn a sensitive search into a public one.
internal fun String.permitsSearchText(text: String) = contains(text) && supplies(text) &&
    searchDecision() == Decision.DIRECT && text.searchDecision() == Decision.DIRECT && safeReplyText(text)

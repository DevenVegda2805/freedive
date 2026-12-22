package dev.freedive

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

// Declare the result before dispatch. Only that row or region can verify the change.
internal sealed interface PipReadout {
    data class Row(val target: ControlTarget) : PipReadout {
        fun changedOn(screen: ControlScreen) = screen.targets.singleOrNull {
            it.node == target.node && it.visibleName && !it.editor && it.label != target.label &&
                it.listRow == target.listRow && it.caption == target.caption
        }
    }
    data class Area(val bounds: List<Int>) : PipReadout
}

internal fun PipView.readout(watch: List<Int>): PipReadout? {
    if (watch.isEmpty()) return null
    if (watch.size == 1) {
        val target = rows.target(watch.single())
        if (target.visibleName && !target.editor) return PipReadout.Row(target)
    } else if (watch.size == 4) {
        if (frame?.clearPicture != true)
            throw PipRetry("No clear image. Use watch with one visible value row id, or explain what is missing.")
        if ((watch[2] - watch[0]) * (watch[3] - watch[1]) <= 400_000) return PipReadout.Area(watch)
    }
    throw PipRetry("Watch a visible row or a small readout in a clear image.")
}

// Keep references while the same control is visible. A retired id never changes owners.
internal class PipReferences {
    private var next = 1
    private var window: SelectionSource? = null
    private var ids = emptyMap<ControlTarget, Int>()

    fun bind(
        view: AgentScreen, picture: Boolean, full: Boolean, viewport: WindowBounds?,
        reference: ControlTarget? = null, filled: Set<ControlNode> = emptySet()
    ): PipRows {
        val source = SelectionSource(view.source.windowId, view.source.packageName)
        if (source != window) ids = emptyMap()
        window = source
        val eligible = view.allRows.mapTo(hashSetOf()) { it.target }
        if (picture) eligible.addAll(view.source.pipIcons())
        val parents = view.source.captionParents()
        val blockers = mutableSetOf<ControlTarget>()
        // Keep indicators and visual controls beside their labels in Android reading order.
        val visible = view.source.targets.filter {
            val include = it in eligible || it.available && it.checkable && !it.editor && it.label.isBlank() ||
                it.editor && it.available && !it.editable && it.editorValue != null && !it.unsafeAction() &&
                (it.label.isEmpty() || controlLabel(it.label) == it.label && it.editorValue != EditorValue(it.label))
            if (!include) return@filter false
            // Retire a covered tap before assigning ids, including aliases for its parent row.
            val control = parents[it] ?: it
            if (view.source.drawingOrder.isEmpty() || control.editor || control.scrollable ||
                !control.clickable && !control.longClickable) return@filter true
            val blocker = view.source.coveringTarget(control) ?: return@filter true
            blockers.add(blocker)
            false
        }
        ids = visible.associateWith { ids[it] ?: next++ }
        val gestures = if (picture) view.source.listGestures() else emptySet()
        val chosen = if (full) visible else {
            val promoted = visible.sortedBy { target ->
                when {
                    target == reference -> -1
                    target.editorFocused || target.checkable || target.selected || target in blockers -> 0
                    target.editor || target.scrollable -> 1
                    target.actionable || target in parents || target in gestures -> 2
                    else -> 3
                }
            }.take(80).toSet()
            visible.filter { it in promoted }
        }
        return PipRows(view, chosen.associateBy { ids.getValue(it) }, viewport, visible.size - chosen.size,
            filled, parents, gestures, blockers)
    }
}

// Text and state only. Historical references cannot be parsed as live control ids.
internal data class PipNote(
    val app: String, val rows: List<List<String>>, val siblings: List<List<String>>
) {
    fun json() = JSONObject().put("app", app).put("rows", JSONArray(rows)).apply {
        if (siblings.isNotEmpty()) put("siblings", JSONArray(siblings))
    }
}

internal class PipRows(
    val page: AgentScreen,
    val targets: Map<Int, ControlTarget>,
    val viewport: WindowBounds?,
    val omitted: Int,
    private val filled: Set<ControlNode>,
    val parents: Map<ControlTarget, ControlTarget>,
    val gestures: Set<ControlTarget>,
    private val blockers: Set<ControlTarget>
) {
    val screen get() = page.source
    val source = SelectionSource(screen.windowId, screen.packageName)
    fun id(target: ControlTarget) = targets.entries.firstOrNull { it.value == target }?.key

    private fun ControlTarget.role() = when {
        editor -> "field"
        scrollable -> "pane"
        checkable -> "choice"
        visualOnly -> "icon"
        node.navigationRole() -> "tab"
        else -> node.className?.substringAfterLast('.')?.takeIf {
            it.length in 1..32 && it.all(Char::isLetterOrDigit) && !privateControl(it)
        } ?: if (clickable) "button" else "text"
    }

    private fun ControlTarget.state(mode: PipMode?, live: Boolean = true) = buildList {
        if (live) {
            if ((parents[this@state] ?: this@state).canPress(mode, false)) add("tap")
            if (this@state in gestures && (mode == null || mode == PipMode.ACT)) add("gesture")
            if (canPress(mode, true)) add("hold")
            if (canDrag(mode)) add("drag")
            if (canType(mode)) add("type")
            if (this@state in blockers) add("coversControls")
        }
        if (editorFocused) add("focused")
        if (live && editor && !editable) add(if (node in filled) "entryVerified" else "occupied")
        if (selected) add("selected")
        if (checked != null) add(if (checked) "checked" else "unchecked")
        if (live && canScroll()) add(scrollActions.keys.joinToString("/") { paneMove(it).name.lowercase() })
        listRow?.let { add("${it.index + 1}/${it.count}") }
    }.joinToString(" ")

    fun rows(mode: PipMode?) = JSONArray().apply {
        for ((id, target) in targets) {
            val row = JSONArray().put(id).put(target.label).put(target.role()).put(target.state(mode))
            viewport?.takeIf { it.valid }?.let { w ->
                fun scale(n: Int, start: Int, end: Int) =
                    ((n.toLong() - start) * 1000 / (end - start)).toInt().coerceIn(0, 1000)
                row.put(JSONArray(listOf(scale(target.left, w.left, w.right), scale(target.top, w.top, w.bottom),
                    scale(target.right, w.left, w.right), scale(target.bottom, w.top, w.bottom))))
            }
            put(row)
        }
    }

    fun panes() = JSONArray().apply {
        for ((id, pane) in targets) if (pane.scrollable) {
            val children = targets.filterValues { it.node.path.startsWith(pane.node.path + ".") }
            if (children.isNotEmpty()) put(JSONArray(listOf(id) + children.keys))
        }
    }

    // Project only visible references. Android resource names and hidden ancestors stay on the phone.
    fun hierarchy(): JSONArray {
        val paths = targets.mapValues { it.value.node.path.split('.') }
        fun branch(ids: Collection<Int>, depth: Int): JSONArray {
            val children = ids.groupBy { paths.getValue(it).getOrNull(depth) }
            if (children.size == 1 && null !in children) return branch(ids, depth + 1)
            val tree = JSONArray()
            for ((child, members) in children) {
                if (child == null || members.size == 1) members.forEach { tree.put(it) }
                else tree.put(branch(members, depth + 1))
            }
            return tree
        }
        return branch(targets.keys, 0)
    }

    // Nearest common ancestors group related labels and states without inventing section names.
    fun groups() = buildList<List<Int>> {
        for (row in parents.values.distinct()) {
            val labels = targets.filterValues { it.node.path.startsWith(row.node.path + ".") }.keys
            if (labels.size > 1) add(labels.toList())
        }
        val siblings = targets.entries.groupBy { it.value.node.path.substringBeforeLast('.', "") }
        for ((parent, group) in siblings) {
            if (parent.isEmpty() || group.size < 2 || group.none {
                    it.value.checkable || it.value.clickable || it.value.editor
                }) continue
            val aligned = group.map { (_, row) ->
                group.filter { it.value == row || row.alignedWith(it.value) }.map { it.key }
            }.distinct().filter { it.size in 2..10 }
            if (aligned.isEmpty() && group.size <= 10) add(group.map { it.key })
            else addAll(aligned)
        }
    }

    // Only an unambiguous visible sibling gives an unnamed checkbox context.
    private fun ControlTarget.pairedWith(kept: Collection<ControlTarget>): Boolean {
        if (!available || label.isNotBlank() || checked == null || unsafeAction()) return false
        val parent = node.path.substringBeforeLast('.', "")
        if (parent.isEmpty()) return false
        val title = screen.targets.singleOrNull {
            it.visibleName && !it.editor && !it.checkable && it.alignedWith(this) &&
                it.node.path.substringBeforeLast('.', "") == parent
        }
        return title != null && title in kept
    }

    fun note(ids: List<Int>): PipNote {
        if (ids.size !in 1..32) throw PipRetry("Keep up to 32 rows per observation.")
        val selected = ids.toSet()
        val kept = targets.filterKeys { it in selected }
        if (kept.size != selected.size) throw PipRetry("Choose current visible rows to remember.")
        if (kept.values.any { it.editor || !safeReplyText(it.label) || !it.visibleName && !it.pairedWith(kept.values) })
            throw PipRetry("Keep visible rows only. Pair an unnamed checkbox with its title. Never keep editors.")
        if (!safeReplyText(kept.values.joinToString(" ") { it.label })) throw PipStop(R.string.agent_private)
        val values = kept.map { (id, item) ->
            listOf("m$id", item.label, item.role(), item.state(null, live = false))
        }
        val related = groups().map { group ->
            group.filter { it in kept }.map { "m$it" }
        }.filter { it.size > 1 }.distinct()
        return PipNote(page.app, values, related)
    }
}

// Android can flatten several rows of a table into children of one container.
internal fun ControlTarget.alignedWith(other: ControlTarget): Boolean {
    if (left < other.right && right > other.left) return false
    val overlap = minOf(bottom, other.bottom) - maxOf(top, other.top)
    return overlap > 0 && overlap * 2 >= maxOf(bottom - top, other.bottom - other.top)
}

internal class PipInput(
    val rows: PipRows?,
    val mode: PipMode?,
    private val plan: List<String>,
    private val verifiedSteps: List<Int>,
    private val evidence: List<Int>,
    private val visualChange: List<Int>?,
    private val reference: Int?,
    private val observations: List<PipNote>,
    private val imageUnavailable: String?,
    private val effect: PipEffect?,
    private val destinations: Map<String, String> = emptyMap(),
    private val triedHere: List<Int> = emptyList(),
    private val memory: JSONObject? = null,
    val separateDisplay: Boolean = false,
    private val strategy: String? = null
) {
    fun describe(turn: AgentTurn): JSONObject {
        val data = JSONObject().put("goal", turn.goal)
        memory?.let { data.put("experience", it) }
        if (separateDisplay) data.put("display", if (rows == null) "empty workspace" else "separate workspace")
        if (mode != null) data.put("mode", mode.name.lowercase())
        if (strategy != null) data.put("currentStrategy", strategy)
        if (plan.isNotEmpty()) {
            data.put("plan", JSONArray(plan))
            val missing = (1 until plan.size).filterNot(verifiedSteps::contains)
            if (missing.isNotEmpty()) data.put("needsCheck", JSONArray(missing))
        }
        if (verifiedSteps.isNotEmpty()) data.put("verifiedSteps", JSONArray(verifiedSteps))
        if (observations.isNotEmpty()) data.put("earlierViews", JSONArray(observations.map(PipNote::json)))
        if (turn.history.isNotEmpty()) data.put("history", JSONArray(turn.history))
        if (turn.feedback != null) data.put("lastResult", turn.feedback)
        if (turn.applications.isNotEmpty()) {
            data.put("matchingAppNames", JSONArray(turn.applications))
            val available = turn.applications.filterNot { it.equals(rows?.page?.app, true) }
            if (available.isNotEmpty()) data.put("launchTools", JSONArray(available.map { app ->
                JSONObject().put("tool", "do").put("open", app)
            }))
        }
        if (turn.previous != null) {
            fun summary(e: PreviousExchange) = JSONObject().put("goal", e.goal).put("answer", e.answer).apply {
                if (e.status != ExchangeStatus.COMPLETE) put("status", e.status.name.lowercase())
            }
            data.put("previous", summary(turn.previous))
            if (turn.previous.earlier.isNotEmpty()) {
                data.put("earlier", JSONArray(turn.previous.earlier.takeLast(2).map(::summary)))
            }
            turn.previous.drawing?.let { drawing ->
                data.put("paper", JSONArray(drawing.strokes.map {
                    listOf(it.colorIndex, it.width) + it.points.flatMap { p -> listOf(p.x, p.y) }
                }))
            }
        }
        if (rows != null) {
            data.put("app", rows.page.app).put("screen", rows.rows(mode))
            if (rows.screen.layer?.panel == true) data.put("foregroundPanel", true)
            if (destinations.isNotEmpty()) data.put("defaultApps", JSONObject(destinations))
            if (triedHere.isNotEmpty()) data.put("triedHere", JSONArray(triedHere))
            if (rows.targets.size > 1) data.put("tree", rows.hierarchy())
            effect?.let { data.put("effect", it.describe(rows)) }
            val now = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)
            data.put("deviceTime", "$now ${now.dayOfWeek}")
            data.put("picture", turn.frame != null)
            if (turn.frame?.masked == true) data.put("masked", "Black boxes hide omitted text. Never target them.")
            if (imageUnavailable != null) data.put("imageUnavailable", imageUnavailable)
            if (turn.keyboard) data.put("keyboardVisible", true)
            if (rows.screen.searchField != null) data.put("searchKey", true)
            if (rows.omitted > 0) data.put("moreRows", rows.omitted)
            val panes = rows.panes()
            if (panes.length() > 0) data.put("panesWithChildren", panes)
            val groups = rows.groups().distinct()
            if (groups.isNotEmpty()) data.put("siblings", JSONArray(groups))
            if (evidence.isNotEmpty()) data.put("changed", JSONArray(evidence))
            if (visualChange != null) data.put("visualChange", JSONArray(visualChange))
            if (reference != null) data.put("previouslyPointedAt", reference)
            val lines = turn.recognized?.linesFor(turn.frame, rows.page, android.os.SystemClock.elapsedRealtime())
            if (!lines.isNullOrEmpty()) data.put("ocr", JSONArray(lines))
        }
        return data
    }
}

// A dispatch, a UI transition and proof of the requested outcome are separate facts.
private fun PipEffect.describe(rows: PipRows): JSONObject = JSONObject().apply {
    val now = rows.screen
    val prior = before
    put("status", when {
        !now.sameApp(after) -> "view_replaced"
        entered -> "entry_verified"
        openedPanel -> "panel_opened"
        movedKeyboard -> "keyboard_closed"
        action is PipTool.Open -> "foreground_verified"
        viewportOnly -> if (observed) "view_scrolled" else "no_scroll_observed"
        waitingForResult -> "form_closed_unverified"
        replacedReadout -> "watched_panel_replaced"
        uncertain -> "unresolved"
        refreshed != null -> "related_row_refreshed"
        expanded -> "choices_revealed"
        selection != null -> "selection_changed"
        pixels != null -> "image_changed"
        else -> "interface_changed"
    })
    switchedControl?.let { control ->
        val id = rows.id(control) ?: return@let
        put("controlChange", JSONObject().put("activated", subject?.label)
            .put("nowOffers", control.label).put("currentId", id))
    }
    refreshed?.let { rows.id(it) }?.let {
        put("previousReadout", previousReadout)
        put("newReadout", it)
    }
    if (now.targets.any { it.loadingIndicator() }) put("loading", true)
    if (prior == null || !prior.sameApp(now)) {
        put("newWindow", true)
        if (prior != null && prior.packageName != now.packageName) put("newApp", true)
        return@apply
    }
    put("changes", now.deltaFrom(prior))
    val from = prior.targets.associateBy { it.node }
    val present = now.targets.mapTo(hashSetOf()) { it.node }
    val added = mutableListOf<Int>()
    val changed = mutableListOf<Int>()
    val state = mutableListOf<Int>()
    var moved = 0
    for ((id, item) in rows.targets) {
        val old = from[item.node]
        if (old == null) {
            added.add(id)
            continue
        }
        if (item.label != old.label || item.available != old.available) changed.add(id)
        if (item.checked != old.checked || item.selected != old.selected || item.editorFocused != old.editorFocused ||
            item.editorValue != old.editorValue) state.add(id)
        if (old.left != item.left || old.top != item.top || old.right != item.right || old.bottom != item.bottom) moved++
    }
    if (added.isNotEmpty()) put("appeared", JSONArray(added))
    if (changed.isNotEmpty()) put("updated", JSONArray(changed))
    if (state.isNotEmpty()) put("stateChanged", JSONArray(state))
    val gone = from.keys.count { it !in present }
    if (gone > 0) put("removedCount", gone)
    if (moved > 0) put("movedCount", moved)
}

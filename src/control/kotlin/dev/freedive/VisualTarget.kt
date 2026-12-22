package dev.freedive

private val nativeButtons = setOf(
    "android.widget.ImageButton", "android.widget.ImageView", "android.widget.Button", "android.view.View"
)
private val sensor = Regex("""\b(?:camera|microphone)\b""", RegexOption.IGNORE_CASE)

internal fun String.safeIconName(allowEditor: Boolean = false) =
    safeActionLabel(allowEditor) && operation() == null && !requestsChange(allowEditor) &&
    !sensitiveAction() && !sensor.containsMatchIn(this)

private fun String.safeIconId(allowEditor: Boolean = false): Boolean {
    val name = idWords()
    return controlLabel(name) != null && name.safeIconName(allowEditor)
}

// A position, condition or comparison can depend on pixels away from the button.
private val relativeIcon = Regex(
    """\b(?:in|on|under|over|above|below|between|beside|near|by|behind|next|before|after|with|""" +
        """without|left|right|top|bottom|first|last|other|that|which|de|en|arriba|abajo|bajo|""" +
        """sous|sur|daneben|über|unter)\b|上|下|左|右|旁|第|前|后|边|如果|当""", RegexOption.IGNORE_CASE
)

internal fun AgentScreen.iconNeedsOnlyLocalPixels(goal: String): Boolean {
    if (icons.size != 1 || source.visualTargets().size != 1) return false
    val tap = controlSteps(goal)?.singleOrNull() as? ControlStep.Tap ?: return false
    val label = tap.label
    return !tap.hold && label.safeIconName() && !relativeIcon.containsMatchIn(label) &&
        label.all { it.isLetter() || it == ' ' } && label.count { it == ' ' } <= 2
}

// A rejected or conflicting name also produces an empty label. Check the original fields.
internal fun ControlTarget.visualLeaf(
    text: CharSequence?, description: CharSequence?, hint: CharSequence?, associated: CharSequence?, children: Int,
    allowEditor: Boolean = false
) = children == 0 && text.isNullOrEmpty() && description.isNullOrEmpty() && hint.isNullOrEmpty() &&
    associated.isNullOrEmpty() && label.isEmpty() && available && clickable && !longClickable &&
    !editor && !editable && !editorFocused && !checkable && !selected && !draggable && !scrollable &&
    caption == null && clickAction == null && holdAction == null && listRow == null && !hasDetails &&
    mediaDescription == null && node.className in nativeButtons && node.viewId?.safeIconId(allowEditor) != false &&
    node.uniqueId?.safeIconId() != false

// An empty, unfocused search box may be present even on a read-only page.
internal fun ControlScreen.idleFields() = searchField == null && editorSizes.all { it == 0 } &&
    editorSizes.size == targets.count { it.editor } && targets.none { it.editorFocused || it.editable && !it.editor }

private fun ControlScreen.visualBounds(tracking: Boolean = false) = windowBounds?.takeIf {
    it.valid && visionSafe && !requiresPerson() && idleFields() && (tracking || editorSizes.isEmpty())
}

// Only the button itself may occupy these bounds or identify this node.
private fun ControlScreen.isolated(target: ControlTarget, bounds: WindowBounds, native: Boolean = false): Boolean {
    if (!target.available || target.left < bounds.left || target.right > bounds.right ||
        target.top < bounds.top || target.bottom > bounds.bottom || target.left >= target.right ||
        target.top >= target.bottom) return false
    return targets.singleOrNull { other ->
        target.node.source == other.node.source || target.node.path == other.node.path ||
            target.node.uniqueId != null && target.node.uniqueId == other.node.uniqueId ||
            target.left < other.right && other.left < target.right &&
            target.top < other.bottom && other.top < target.bottom && !(native && other.scrollContainerOf(target))
    } == target
}

// A native click addresses a node, not a coordinate. A scroll-only viewport is not a second button.
internal fun ControlTarget.scrollContainerOf(target: ControlTarget) =
    scrollable && available && label.isBlank() && !clickable && !longClickable && !draggable && !checkable &&
        !editor && !editable && !selected && clickAction == null && holdAction == null && caption == null &&
        left <= target.left && right >= target.right && top <= target.top && bottom >= target.bottom &&
        (right - left > target.right - target.left || bottom - top > target.bottom - target.top)

internal fun ControlScreen.visualTargets(): List<ControlTarget> {
    val bounds = visualBounds() ?: return emptyList()
    return targets.filter { it.visualOnly && it.node.viewId?.safeIconId() != false && isolated(it, bounds) }
}

internal fun ControlScreen.canCheckTargetPixels(target: ControlTarget, tracking: Boolean = false): Boolean {
    val bounds = visualBounds(tracking && !target.visualOnly) ?: return false
    val native = tracking && !target.visualOnly && !target.node.viewId.isNullOrBlank() &&
        targets.count { it.node.viewId == target.node.viewId } == 1
    if (!isolated(target, bounds, native)) return false
    if (target.visualOnly) return target.label.isEmpty() && target.clickable
    return target.clickable && !target.checkable && !target.selected && !target.draggable && !target.scrollable &&
        target.caption == null && !target.hasDetails && target.listRow == null && target.mediaDescription == null &&
        target.clickAction == null && target.holdAction == null && !target.isKeypadKey() &&
        (target.node.className in nativeButtons || target.node.className == "android.widget.TextView" ||
            native && target.node.className == "android.widget.FrameLayout") &&
        controlLabel(target.label) == target.label && target.label.safeIconName() &&
        target.node.viewId?.safeIconId() != false && target.node.uniqueId?.safeIconId() != false &&
        targets.singleOrNull { it.label.equals(target.label, true) } == target
}

// Only a named native action may use evidence of motion seen during this decision.
internal fun AgentScreen.tracksButton(goal: String, target: ControlTarget): Boolean {
    if (group != null || target.visualOnly || target.mayChangeState() || target.editor || target.longClickable ||
        goal.hasTimingCondition() || goal.referenceAction() != null || goal.itemPosition() != null ||
        relativeIcon.containsMatchIn(goal)) return false
    if (items.singleOrNull { it.target == target && it.label == target.label } == null) return false
    return source.canCheckTargetPixels(target, tracking = true)
}

internal fun AgentAction.usesWindowOnly(goal: String): Boolean {
    if (goal.hasTimingCondition() || goal.screenAdviceOnly() || goal.referenceAction() != null) return false
    return when (this) {
        is AgentAction.Open -> goal.supplies(app)
        is AgentAction.Navigate -> key == SystemNavigation.HOME || key == SystemNavigation.BACK
        else -> false
    }
}

// The complete request must identify this button without interpreting any surrounding pixels.
internal fun AgentScreen.independentTap(goal: String, target: ControlTarget): Boolean {
    if (group != null || target.visualOnly || goal.hasTimingCondition()) return false
    val tap = controlSteps(goal)?.singleOrNull() as? ControlStep.Tap ?: return false
    if (tap.hold || !tap.label.equals(target.label, true)) return false
    val row = items.singleOrNull { it.target == target && it.label == target.label } ?: return false
    return row.tapDecision(tap.label, screen = source) == Decision.DIRECT && source.canCheckTargetPixels(target)
}

internal fun ControlScreen.canTapIcon(
    target: ControlTarget, step: ControlStep, frame: ScreenFrame?, now: Long, picturedTarget: Boolean = false
) = step is ControlStep.Tap && !step.hold && frame?.forScreen(this, now) != null &&
    target in (if (picturedTarget) pipIcons() else visualTargets())

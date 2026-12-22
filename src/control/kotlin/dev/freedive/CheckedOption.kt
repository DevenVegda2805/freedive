package dev.freedive

// Compare an explicit on/off request with the native boolean, never a nearby caption.
internal data class CheckedOption(val label: String, val enabled: Boolean) {
    // A reviewed proposal still cannot contradict a literal state outside the label.
    fun compatibleWith(goal: String): Boolean {
        if (!goal.supplies(label) || goal.equals(label, true) || label.riskyControl()) return false
        val instruction = goal.replace(label, " ", ignoreCase = true)
        return if (enabled) !disabledState.containsMatchIn(instruction) else !enabledState.containsMatchIn(instruction)
    }

    fun target(page: AgentScreen): ControlTarget? {
        val screen = page.source
        if (screen.requiresPerson()) return null
        val option = screen.targets.singleOrNull { it.label.equals(label, true) && (it.actionable || it.checkable) }
            ?: return null
        if (!option.available || option.checked == null || !option.clickable || option.editor || option.dropdown ||
            option.hasDetails || option.mediaDescription != null || option.node.className !in switches) return null
        val row = page.items.singleOrNull { it.target == option } ?: return null
        return option.takeIf { row.tapDecision(label, screen = screen) == Decision.REVIEW }
    }

    fun confirmed(before: AgentScreen, after: AgentScreen, control: ControlTarget): Boolean =
        before.source.canRefresh(after.source) && target(before) == control &&
            target(after) == control.copy(checked = enabled)
}

private val switches = setOf("android.widget.Switch", "android.widget.CheckBox", "android.widget.ToggleButton")
private val enabledState = Regex("""\b(?:on|enable[d]?|true)\b|启用|开启""", RegexOption.IGNORE_CASE)
private val disabledState = Regex("""\b(?:off|disable[d]?|false)\b|停用|禁用|关闭""", RegexOption.IGNORE_CASE)
private val setOption = Regex(
    """(?:(?:can|could|would) you )?(?:please )?(?:(enable|disable|(?:turn|switch) (?:on|off)) (?:the )?(.+?)|""" +
        """(?:turn|switch) (?:the )?(.+?) (on|off))[.?!]?|请?(启用|停用|禁用)(.+?)[。！]?""", RegexOption.IGNORE_CASE
)

internal fun String.requestedOption(): CheckedOption? {
    val match = setOption.matchEntire(this) ?: return null
    val verb = match.groups[1]?.value ?: match.groups[4]?.value ?: match.groupValues[5]
    val name = match.groups[2]?.value ?: match.groups[3]?.value ?: match.groupValues[6]
    val label = name.trim('"', '“', '”')
    if (controlLabel(label) != label || label.riskyControl()) return null
    return CheckedOption(label, verb.equals("enable", true) || verb.endsWith("on", true) || verb == "启用")
}

package dev.freedive

// Resolve only the last step of an explicit, single-app request.
internal fun AgentScreen.namedTarget(goal: String, expected: String): AgentAction? {
    if (source.requiresPerson() || !validAgentGoal(goal) || requestedLabel(expected) == null || app == "Current app") return null
    val clauses = goal.requestClauses()
    val point = locationApp(goal).equals(app, true)
    if (!point) {
        if (canAnswer(goal, progressed = true) || wantsDrawing(goal)) return null
        when (clauses.size) {
            1 -> if (!clauses.first().endsWith(" tab in $app", true) || firstLaunch(goal, "", listOf(app)) != app) return null
            2 -> if (!Regex("""(?:open|launch|go to|take me to|bring up) (?:the )?${Regex.escape(app)}""",
                    RegexOption.IGNORE_CASE).matches(clauses.first())) return null
            else -> return null
        }
    }
    if (point && !clauses.single().pointsAt(expected, app) || !point && !goal.endsAtTab(expected, app)) return null
    // Count controls beyond the model's row limit too. A caption is not another button.
    val target = source.targets.singleOrNull {
        it.label.equals(expected, true) && (it.actionable || it.editor || it.selected && it.node.navigationRole())
    } ?: return null
    if (!target.available || target.editor || target.right <= target.left || target.bottom <= target.top ||
        !target.clickable && !target.selected) return null
    val row = items.singleOrNull { it.target == target && it.label == target.label } ?: return null
    if (point) return AgentAction.Point(row.id)
    if (!source.tabGroupContains(target)) return null
    if (target.clickable && row.tapDecision(goal, this) != Decision.DIRECT) return null
    return AgentAction.Tap(row.id, finishOnSelection = true)
}

internal fun AgentScreen.hasLoadingTabs(expected: String? = null): Boolean {
    val tabs = source.targets.filter { it.node.navigationRole() }
    return (expected == null || tabs.any { it.label.equals(expected, true) }) && tabs.any { !it.available }
}

internal fun AgentScreen.sameNamedSelection(before: AgentScreen, goal: String, name: String): Boolean {
    if (!before.source.canRefresh(source)) return false
    fun AgentScreen.selectedTab(): ControlTarget? {
        val action = namedTarget(goal, name) as? AgentAction.Tap ?: return null
        return item(action.id)?.target?.takeIf { it.selected }
    }
    val selected = before.selectedTab() ?: return false
    return selectedTab()?.node == selected.node
}

private fun String.pointsAt(label: String, app: String) = Regex(
    """(?:where(?: is|['’]s)|point (?:to|out)|locate) (?:the )?${Regex.escape(label)}(?: tab| button)? in ${Regex.escape(app)}""",
    RegexOption.IGNORE_CASE
).matches(this)

// A resource name alone cannot turn an ordinary button into a tab.
private fun ControlScreen.tabGroupContains(target: ControlTarget): Boolean {
    val type = target.node.className ?: return false
    if (!type.endsWith("TabView") && type !in setOf("android.widget.FrameLayout", "android.widget.LinearLayout",
            "android.view.View")) return false
    val parent = target.node.path.substringBeforeLast('.', "")
    if (parent.isEmpty()) return false
    val tabs = targets.filter {
        it.node.className == type && it.node.path.substringBeforeLast('.', "") == parent && it.node.navigationRole()
    }
    return target in tabs && tabs.size >= 2 && tabs.count { it.selected } == 1 && tabs.all {
        it.available && (it.clickable || it.selected) && !it.editor && it.checked == null &&
            !it.scrollable && !it.longClickable && !it.draggable && it.label.isNotBlank()
    }
}

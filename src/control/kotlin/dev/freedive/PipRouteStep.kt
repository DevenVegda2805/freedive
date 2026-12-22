package dev.freedive

import org.json.JSONObject

// Adapted from Mika's conditional batches. A step holds no Android nodes or permissions.
internal data class PipRouteStep(val label: String, val value: String?, val expect: String?) {
    companion object {
        fun parse(step: JSONObject): PipRouteStep {
            val names = step.keys().asSequence().toSet() - "expect"
            require(names == setOf("tap") || names == setOf("field", "type"))
            fun string(name: String, limit: Int) = (step.get(name) as String).also {
                require(it.isVisibleValue(limit) && it.trim() == it && safeReplyText(it))
            }
            val value = if ("type" in names) string("type", MAX_ENTRY) else null
            return PipRouteStep(string(if (value == null) "tap" else "field", MAX_LABEL), value,
                if (step.has("expect")) string("expect", MAX_LABEL) else null)
        }
    }

    private fun matches(page: ControlScreen, name: String) =
        page.targets.filter { it.visibleName && it.label.equals(name, true) }

    fun missing(page: ControlScreen) = matches(page, label).isEmpty() ||
        expect != null && matches(page, expect).isEmpty()

    fun bind(view: PipView, last: PipEffect, mode: PipMode, goal: String): PipTool? {
        val rows = view.rows
        val screen = rows.screen
        if (!last.observed && !last.expanded || last.uncertain || last.after.windowId != screen.windowId ||
            screen.layer?.panel == true && last.before?.windowId != screen.windowId ||
            last.after.packageName != screen.packageName || screen.requiresPerson() ||
            screen.targets.any { it.loadingIndicator() }) return null
        if (last.action !is PipTool.Open && (last.before?.windowId != screen.windowId ||
                last.before.packageName != screen.packageName)) return null
        if (expect != null && matches(screen, expect).singleOrNull()?.available != true) return null
        val subject = matches(screen, label).singleOrNull() ?: return null
        val id = rows.id(subject) ?: return null
        if (subject.visualOnly || subject.unsafeAction() || !subject.available) return null
        val tool = if (value != null) {
            if (!subject.canType(mode) || !goal.contains(value)) return null
            PipTool.Type(id, value)
        } else {
            if (!subject.canPress(mode, false) || subject.mayChangeState() ||
                subject.editor || subject.checkable || subject.selected || subject.draggable ||
                subject.scrollable || subject.hasDetails || subject.listRow != null) return null
            PipTool.Touch(id, false)
        }
        return tool.takeIf { last.allowsNext(it, subject) }
    }
}

// Adapted from Mika InterfaceDiff in ActionEffect.kt, copyright 2026 wangzan101.
// Apache-2.0. Changed to match Android nodes and return counts without sending field values.
package dev.freedive

import org.json.JSONObject

// Layout hints for replanning only. Native evidence still determines whether the step succeeded.
internal fun ControlScreen.deltaFrom(before: ControlScreen): JSONObject {
    val old = before.targets.toMutableList()
    val fresh = targets.toMutableList()
    fun pairOff(match: (ControlTarget, ControlTarget) -> Boolean): Int {
        var count = 0
        val remaining = old.iterator()
        while (remaining.hasNext()) {
            val prior = remaining.next()
            val index = fresh.indexOfFirst { next -> match(prior, next) }
            if (index >= 0) {
                fresh.removeAt(index)
                remaining.remove()
                count++
            }
        }
        return count
    }
    fun sameName(a: ControlTarget, b: ControlTarget) = a.node.className == b.node.className &&
        a.node.viewId == b.node.viewId && a.label == b.label && a.editor == b.editor
    fun aligned(a: ControlTarget, b: ControlTarget) = a.left == b.left && a.top == b.top &&
        a.right == b.right && a.bottom == b.bottom
    fun sameState(a: ControlTarget, b: ControlTarget) = a.checked == b.checked && a.selected == b.selected &&
        a.available == b.available && a.editable == b.editable && a.editorValue == b.editorValue
    pairOff { a, b -> sameName(a, b) && aligned(a, b) && sameState(a, b) }
    val edited = pairOff { a, b ->
        a.editor && b.editor && a.editorValue != b.editorValue && (a.node == b.node || sameName(a, b) && aligned(a, b))
    }
    val toggled = pairOff { a, b -> sameName(a, b) && aligned(a, b) }
    val moved = pairOff { a, b -> sameName(a, b) && sameState(a, b) }
    val focusMoved = before.targets.singleOrNull { it.editorFocused }?.node !=
        targets.singleOrNull { it.editorFocused }?.node
    return JSONObject().put("added", fresh.size).put("removed", old.size)
        .put("relocated", moved).put("edited", edited).put("stateChanges", toggled).put("focusMoved", focusMoved)
}

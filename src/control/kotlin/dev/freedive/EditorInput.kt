package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod.AccessibilityInputConnection
import android.annotation.TargetApi
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.inputmethod.EditorInfo
import java.security.MessageDigest

// Compare a reviewed query locally, including edits that keep the same length.
internal class SearchField(val node: ControlNode, value: String) {
    private val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())

    override fun equals(other: Any?) =
        other is SearchField && node == other.node && digest.contentEquals(other.digest)

    override fun hashCode() = node.hashCode()
}

internal fun Node.setEntry(value: String) = performAction(Node.ACTION_SET_TEXT, Bundle().apply {
    putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
})

@TargetApi(33)
private fun AccessibilityService.inputFor(node: Node, search: Boolean): AccessibilityInputConnection? {
    if (!node.isFocused || !node.isEditable || node.isPassword || !node.isVisibleToUser ||
        !node.isEnabled || privateInput(node.inputType)) return null
    val ime = inputMethod ?: return null
    val editor = ime.currentInputEditorInfo ?: return null
    if (!ime.currentInputStarted || editor.packageName != node.packageName?.toString() ||
        privateInput(editor.inputType) || privateControl(editor.hintText?.toString())) return null
    if (search && (editor.imeOptions and EditorInfo.IME_MASK_ACTION != EditorInfo.IME_ACTION_SEARCH ||
            editor.actionId != 0 || !editor.actionLabel.isNullOrEmpty())) return null
    if (findFocus(Node.FOCUS_INPUT) != node || ime.currentInputEditorInfo !== editor) return null
    return ime.currentInputConnection
}

@TargetApi(33)
internal fun AccessibilityService.searchField(node: Node, id: ControlNode): SearchField? {
    if (node.isShowingHintText || inputFor(node, true) == null) return null
    val value = node.text?.toString() ?: return null
    if (!value.isVisibleValue(MAX_ENTRY) || privateControl(value)) return null
    return SearchField(id, value)
}

@TargetApi(33)
internal fun AccessibilityService.submitSearch(node: Node, field: SearchField, running: () -> Boolean): Boolean {
    if (searchField(node, field.node) != field || !running()) return false
    val connection = inputFor(node, true) ?: return false
    if (!running()) return false
    connection.performEditorAction(EditorInfo.IME_ACTION_SEARCH)
    return true
}

// Called on the accessibility read worker. Wait only for a focus transition or a missing IME.
internal fun AccessibilityService.enterText(
    node: Node, value: String, running: () -> Boolean, refresh: () -> Boolean
): Boolean {
    if (!running()) return false
    val canFocus = node.actionList.any { it.id == Node.ACTION_FOCUS }
    if (!node.isFocused && canFocus && !node.performAction(Node.ACTION_FOCUS)) return false
    val deadline = SystemClock.elapsedRealtime() + 650L
    var triedSetText = false
    do {
        if (!running() || !refresh()) return false
        if (!emptyEditor(node.text, node.hintText, node.isShowingHintText)) {
            return triedSetText && !node.isShowingHintText && node.text?.toString() == value
        }
        if (node.isFocused || !canFocus) {
            if (!triedSetText && node.actionList.any { it.id == Node.ACTION_SET_TEXT }) {
                if (!running()) return false
                if (node.setEntry(value)) return true
                triedSetText = true
            } else if (Build.VERSION.SDK_INT >= 33) {
                val connection = inputFor(node, false)
                if (connection != null) {
                    val around = connection.getSurroundingText(1, 1, 0) ?: return false
                    if (around.text.isNotEmpty() || around.selectionStart != 0 || around.selectionEnd != 0 ||
                        !running() || !refresh() || !emptyEditor(node.text, node.hintText, node.isShowingHintText) ||
                        inputFor(node, false) == null || !running()) return false
                    connection.commitText(value, 1, null)
                    return true
                }
            } else return false
        }
        SystemClock.sleep(30)
    } while (SystemClock.elapsedRealtime() < deadline)
    return false
}

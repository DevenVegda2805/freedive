package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod.AccessibilityInputConnection
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi
import java.security.MessageDigest

// Keep the comparison on the phone, including edits that preserve the length.
internal class EditorValue(value: String) {
    private val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())

    override fun equals(other: Any?) = other is EditorValue && digest.contentEquals(other.digest)
    override fun hashCode() = digest.contentHashCode()
    override fun toString() = "[private]"
}

internal class SearchField(val node: ControlNode, value: String) {
    private val content = EditorValue(value)

    override fun equals(other: Any?) =
        other is SearchField && node == other.node && content == other.content

    override fun hashCode() = node.hashCode()
}

private fun Node.setEntry(value: String) = performAction(Node.ACTION_SET_TEXT, Bundle().apply {
    putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
})

private fun AccessibilityService.hasFocus(node: Node): Boolean {
    val active = findFocus(Node.FOCUS_INPUT) ?: return false
    val same = active == node
    @Suppress("DEPRECATION")
    if (Build.VERSION.SDK_INT < 33 && active !== node) active.recycle()
    return same
}

@RequiresApi(33)
private class Editor(val info: EditorInfo, val connection: AccessibilityInputConnection)

@RequiresApi(33)
private fun AccessibilityService.inputFor(node: Node, search: Boolean): Editor? {
    if (!node.isFocused || !node.isEditable || node.isPassword || !node.isVisibleToUser ||
        !node.isEnabled || privateInput(node.inputType)) return null
    val ime = inputMethod ?: return null
    val editor = ime.currentInputEditorInfo ?: return null
    if (!ime.currentInputStarted || editor.packageName != node.packageName?.toString() ||
        privateInput(editor.inputType) || privateControl(editor.hintText?.toString())) return null
    if (search && (editor.imeOptions and EditorInfo.IME_MASK_ACTION != EditorInfo.IME_ACTION_SEARCH ||
            editor.actionId != 0 || !editor.actionLabel.isNullOrEmpty())) return null
    if (!hasFocus(node) || ime.currentInputEditorInfo !== editor) return null
    return Editor(editor, ime.currentInputConnection ?: return null)
}

@RequiresApi(33)
internal fun AccessibilityService.searchField(node: Node, id: ControlNode): SearchField? {
    if (node.isShowingHintText || inputFor(node, true) == null) return null
    val value = node.text?.toString() ?: return null
    if (!value.isVisibleValue(MAX_ENTRY) || privateControl(value)) return null
    return SearchField(id, value)
}

internal enum class SearchDispatch { SENT, CONNECTING, NO_KEY, CHANGED }

@RequiresApi(33)
internal fun AccessibilityService.submitSearch(
    node: Node, field: SearchField, running: () -> Boolean, refresh: () -> Unit
): SearchDispatch {
    val editor = inputFor(node, true) ?: return SearchDispatch.CHANGED
    if (!running()) return SearchDispatch.CHANGED
    // ACTION_SET_TEXT can replace the IME session before Android publishes the new connection.
    val around = editor.connection.getSurroundingText(MAX_ENTRY + 1, MAX_ENTRY + 1, 0)
    if (!running()) return SearchDispatch.CHANGED
    refresh()
    if (searchField(node, field.node) != field || !running()) return SearchDispatch.CHANGED
    if (around == null || inputMethod?.currentInputEditorInfo !== editor.info) return SearchDispatch.CONNECTING
    if (around.offset > 0 || around.text.length > MAX_ENTRY || SearchField(field.node, around.text.toString()) != field)
        return SearchDispatch.CHANGED
    PipTiming.mark("submit_dispatch")
    if (!running() || inputMethod?.currentInputEditorInfo !== editor.info) return SearchDispatch.CHANGED
    editor.connection.performEditorAction(EditorInfo.IME_ACTION_SEARCH)
    return SearchDispatch.SENT
}

// Called on the accessibility read worker. Wait only for a focus transition or a missing IME.
internal fun AccessibilityService.enterText(
    node: Node, value: String, allowIme: Boolean, running: () -> Boolean, refresh: () -> Boolean
): Boolean {
    if (!running()) return false
    if (!node.isFocused && (node.actionList.none { it.id == Node.ACTION_FOCUS } ||
            !node.performAction(Node.ACTION_FOCUS))) return false
    var hadFocus = node.isFocused
    val deadline = SystemClock.elapsedRealtime() + 650L
    var triedSetText = false
    do {
        if (!running() || !refresh() || hadFocus && !node.isFocused) return false
        hadFocus = node.isFocused
        if (!emptyEditor(node.text, node.hintText, node.isShowingHintText)) {
            return triedSetText && !node.isShowingHintText && node.text?.toString() == value
        }
        if (node.isFocused) {
            if (!triedSetText && node.actionList.any { it.id == Node.ACTION_SET_TEXT }) {
                if (!hasFocus(node) || !running()) return false
                if (allowIme) PipTiming.mark("type_dispatch")
                if (!running()) return false
                if (node.setEntry(value)) return true
                triedSetText = true
            } else if (allowIme && Build.VERSION.SDK_INT >= 33) {
                val editor = inputFor(node, false)
                if (editor != null) {
                    val around = editor.connection.getSurroundingText(1, 1, 0) ?: return false
                    if (around.text.isNotEmpty() || around.selectionStart != 0 || around.selectionEnd != 0 ||
                        !running() || !refresh() || !emptyEditor(node.text, node.hintText, node.isShowingHintText) ||
                        inputFor(node, false)?.info !== editor.info || !running() ||
                        inputMethod?.currentInputEditorInfo !== editor.info) return false
                    PipTiming.mark("ime_dispatch")
                    if (!running()) return false
                    editor.connection.commitText(value, 1, null)
                    return true
                }
            } else return false
        }
        SystemClock.sleep(30)
    } while (SystemClock.elapsedRealtime() < deadline)
    return false
}

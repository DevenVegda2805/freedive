package dev.freedive

import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ControlNodeTest {
    @Test fun refreshedButtonMustStillHaveOneName() {
        val node = AccessibilityNodeInfo().apply {
            text = "Search"
            contentDescription = "Search"
        }
        assertEquals("Search", node.controlName(editor = false, empty = false, associated = null))
        node.contentDescription = "Send"
        assertThrows(IllegalArgumentException::class.java) {
            node.controlName(editor = false, empty = false, associated = null)
        }
    }

    @Test fun anEditorCannotHideAPrivateLabelBehindItsHint() {
        val node = AccessibilityNodeInfo().apply {
            isEditable = true
            hintText = "Search"
            text = "Search"
            isShowingHintText = true
        }
        val empty = emptyEditor(node.text, node.hintText, node.isShowingHintText)
        assertEquals("Search", node.controlName(editor = true, empty = empty, associated = "Search"))
        assertThrows(IllegalArgumentException::class.java) {
            node.controlName(editor = true, empty = empty, associated = "Password")
        }
        node.contentDescription = "Verification code"
        assertThrows(IllegalArgumentException::class.java) {
            node.controlName(editor = true, empty = empty, associated = "Search")
        }
    }

    @Test fun editedContentNeverBecomesALabel() {
        val node = AccessibilityNodeInfo().apply {
            isEditable = true
            text = "Sea Glass"
            contentDescription = "Sea Glass"
        }
        val empty = emptyEditor(node.text, node.hintText, node.isShowingHintText)
        assertNull(node.controlName(editor = true, empty = empty, associated = null))
        node.hintText = "Search"
        assertEquals("Search", node.controlName(editor = true, empty = empty, associated = null))
    }
}

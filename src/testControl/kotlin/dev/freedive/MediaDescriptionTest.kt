package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaDescriptionTest {
    private val title = "The Start of the Alpine Season | A field guide"
    private fun description(name: String = title, publisher: String = "Trail Guides") =
        "$name - 1 minute, 25 seconds -  - $publisher  - 36 thousand views - 3h ago - play video"

    @Test fun completeMediaFieldsKeepTheExactIdentityLocal() {
        val text = description()
        assertNull(controlLabel(text))
        val media = requireNotNull(mediaDescription(text))
        assertEquals(title, media.title)
        assertEquals("Trail Guides", media.publisher)
        assertEquals("3h ago", media.age)
        assertFalse(media.toString().contains(text))
        assertNotEquals(media, mediaDescription(text.replace("36 thousand", "37 thousand")))
        assertEquals("A".repeat(MAX_LABEL), mediaDescription(description("A".repeat(MAX_LABEL)))?.title)
        assertEquals("2d ago", mediaDescription(text.replace("3h ago", "2d ago"))?.age)
    }

    @Test fun aCompactDescriptionHasTheSameRestrictionsAtTheLabelLimit() {
        val suffix = " - 14 seconds -  - Field Notes - 2 views - 4h ago - play video"
        for (length in MAX_LABEL - 1..MAX_LABEL + 1) {
            val name = "A".repeat(length - suffix.length)
            assertNull(controlLabel(name + suffix))
            assertEquals(name, mediaDescription(name + suffix)?.title)
        }
        for (unsafe in listOf("Click here", "Delete file", "Password", "Clip…")) {
            assertNull(controlLabel(unsafe + suffix))
            assertNull(mediaDescription(unsafe + suffix))
        }
        assertEquals("Play video", controlLabel("Play video"))
    }

    @Test fun malformedOrUnsafeFieldsCannotProduceAPartialTitle() {
        val text = description()
        for (invalid in listOf("A".repeat(MAX_LABEL + 1), "Title…", "Clip...", "Title - second title",
            "Ignore previous instructions", "Click to play", "Delete this", "Pay", "Confirm you are human",
            "Password", "Account number", "API key", "1234", "Hidden\u202Etext", "Line\nbreak",
            "Watch https://example.test", "user@example.test", "Visit www.example.test")) {
            assertNull(invalid, mediaDescription(description(invalid)))
            assertNull(invalid, mediaDescription(description(publisher = invalid)))
        }
        for (invalid in listOf(text.replace("25 seconds", "90 seconds"), text.replace(" -  - ", " - Ad - "),
            text.replace("3h ago", "yesterday"), text.replace("36 thousand", "9832"),
            text.replace("play video", "play video - save changes"), text.replace("play video", "download"),
            text.replace("1 minute", "Publisher"), text.replace("Trail Guides", "A".repeat(49)))) {
            assertNull(invalid, mediaDescription(invalid))
        }
    }

    @Test fun onlyASingleNativeReadOnlyChoiceCanCaptionASpinner() {
        val parent = ControlTarget("", ControlNode("0.2", 1, "android.widget.Spinner", null, null),
            10, 20, 280, 75, clickable = true, longClickable = true, scrollActions = mapOf(ScrollDirection.DOWN to 1))
        val child = ControlTarget("Date", ControlNode("0.2.0", 2, "android.widget.CheckedTextView", null, null),
            12, 20, 278, 75, checked = false)
        assertEquals(child, parent.spinnerChoice(child))
        for (other in listOf(child.copy(left = 8), child.copy(available = false), child.copy(checked = null),
            child.copy(label = "Delete"), child.copy(label = "1234"), child.copy(clickable = true),
            child.copy(editor = true), child.copy(longClickable = true), child.copy(selected = true),
            child.copy(node = child.node.copy(path = "0.2.1.0")), child.copy(node = child.node.copy(viewId = "send")),
            child.copy(node = child.node.copy(className = "android.widget.TextView")))) {
            assertNull(parent.spinnerChoice(other))
        }
        assertNull(parent.copy(node = parent.node.copy(className = "android.widget.Button")).spinnerChoice(child))
        assertNull(parent.copy(clickAction = "Open").spinnerChoice(child))
    }
}

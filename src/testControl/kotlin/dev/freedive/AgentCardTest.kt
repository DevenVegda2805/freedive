package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCardTest {
    private val card = ControlTarget("", ControlNode("0.1", 1, "View", "example:id/row", null),
        0, 0, 400, 220, clickable = true)
    private val title = ControlTarget("Quarterly notes.txt", ControlNode("0.1.0", 2,
        "android.widget.TextView", "android:id/title", null), 20, 20, 380, 80)
    private val detail = title.copy(node = title.node.copy(path = "0.1.1", source = 3, viewId = "demo:id/summary"),
        label = "12 pages", top = 90, bottom = 130)

    @Test fun documentLineChecksBothJoinedWordsAndSeparatedValues() {
        assertEquals("Week two Activity list", documentLine("Week two\r\n\tActivity    list"))
        assertNull(controlLabel("Week two\nActivity list"))
        for (invalid in listOf("not wrapped", "pass\nword", "reco\nvery", "12\t34", "7\n6 5 4", "one\n@two",
            "Visit https:\n//example.test", "masked\u202E\nletters", "I agree to the\nterms of service",
            "cap\ntcha", "A".repeat(MAX_LABEL) + "\nmore", "a\n" + " ".repeat(520))) {
            assertNull(invalid, documentLine(invalid))
        }
    }

    @Test fun conventionalTitleAndStaticDetailsRequireFreshReview() {
        assertNull(controlCaption(listOf(title, detail)))
        assertEquals(title, card.cardTitle(listOf(title, detail)))
        val row = card.copy(label = title.label, caption = title.node, hasDetails = true, longClickable = true)
        val item = ControlScreen("test.app", 10, listOf(row, detail)).forAgent("Notes").items.first()
        assertEquals(Decision.REVIEW, item.tapDecision("Open Quarterly notes.txt"))
        assertEquals(Decision.MANUAL, item.tapDecision("Hold Quarterly notes.txt", hold = true))
    }

    @Test fun neverPromoteASecondButtonHiddenTextOrCompetingTitle() {
        for (other in listOf(detail.copy(label = ""), detail.copy(clickable = true),
            detail.copy(label = "Delete"), detail.copy(editor = true), detail.copy(available = false),
            detail.copy(checked = false), detail.copy(right = 700), detail.copy(node = title.node),
            detail.copy(node = detail.node.copy(path = "0.2.1")), detail.copy(node = detail.node.copy(viewId = null)))) {
            assertNull(card.cardTitle(listOf(title, other)))
        }
        assertNull(card.cardTitle(listOf(title.copy(label = "Transfer money"), detail)))
        assertNull(card.copy(selected = true).cardTitle(listOf(title, detail)))
    }

    @Test fun aReturnRequiresAnExplicitNewRequest() {
        assertTrue("Go back to where I was".requestsReturn())
        assertTrue("Switch back to the previous app".requestsReturn())
        assertFalse("Go back to the previous app and make an edit".requestsReturn())
        assertFalse("What was the previous app?".requestsReturn())
    }
}

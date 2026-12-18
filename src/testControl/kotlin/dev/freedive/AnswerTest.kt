package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerTest {
    private fun row(id: Int, bounds: InkBox) = ControlTarget(
        "Row $id", ControlNode("0.$id", id, "View", null, null),
        bounds.left, bounds.top, bounds.right, bounds.bottom
    )

    private fun screen(vararg targets: ControlTarget) =
        ControlScreen("test.notes", 3, targets.toList()).forAgent("Notes")

    @Test fun questionsAndExplanationsHaveAnAnswerModeSeparateFromActions() {
        for (goal in listOf(
            "Why do bees dance?", "What is this button for", "Explain the three options",
            "Could you summarize this page", "Translate this into French", "这是什么", "请解释这句话",
            "Could you explain how to select Library?", "How do I switch to the Timer tab?",
            "Can you tell me how to set a timer?", "Can you view my screen?"
        )) assertTrue(goal, canAnswer(goal))
        for (goal in listOf(
            "Can you open Clock?", "Find me a file", "Please search for bees",
            "What is 11 plus 11 in Calculator", "Draw an otter", "搜索美食",
            "Can you switch to the Timer tab in Clock?", "Could you please select Library?",
            "Would you view the Favorites tab in Trails?", "Can you set a timer for ten minutes?"
        )) assertFalse(goal, canAnswer(goal))
    }

    @Test fun answersRejectHiddenTextLinksAndPrivateValues() {
        for (text in listOf(
            "", " ", "\ttext", "word ", "extra\n\n\n\nspace", "read\u202eme", "card\u0000",
            "https://example.test", "test@example.test", "Read the passcode", "123 456", "x".repeat(ANSWER_LIMIT + 1)
        )) assertFalse(text.take(32), validAnswerText(text))
        for (text in listOf("First line\nSecond line", "蜂群会用舞蹈传递信息。", "🐝", "a".repeat(ANSWER_LIMIT))) {
            assertTrue(text.take(32), validAnswerText(text))
        }
    }

    @Test fun requestedNavigationMustStartBeforeAnExplanation() {
        val question = "Open Notes then summarize this page"
        assertFalse(canAnswer(question))
        assertTrue(canAnswer(question, progressed = true))
        assertTrue(canAnswer("先打开时钟，然后解释秒表", progressed = true))
        assertFalse(canAnswer("Open Notes then search for tides", progressed = true))
    }

    @Test fun onlyARealRowCanAnchorAnAnswer() {
        val title = row(1, InkBox(20, 50, 270, 118))
        val input = row(2, InkBox(20, 240, 290, 296)).copy(editor = true, editable = true)
        val page = screen(title, input)
        val answer = AgentAction.Answer("A short note")
        assertTrue(isValidAnswer(answer, null))
        assertFalse(isValidAnswer(answer.copy(anchor = 1), null))
        assertTrue(isValidAnswer(answer.copy(anchor = 1), page))
        assertFalse(isValidAnswer(answer.copy(anchor = 2), page))
        assertFalse(isValidAnswer(answer.copy(anchor = 3), page))
        assertFalse(isValidAnswer(answer, screen(title.copy(label = "Verify you are human"))))
    }

    @Test fun answerUsesWhiteSpaceNextToItsAnchor() {
        val area = InkBox(20, 40, 392, 760)
        val anchor = InkBox(78, 265, 305, 309)
        val text = InkBox(24, 344, 390, 686)
        val page = screen(row(1, anchor), row(2, text))
        val card = AnswerPlacement(page, 1).place(area, 290, 144, 6)
        assertEquals(0, card.overlap(anchor))
        assertEquals(0, card.overlap(text))
        assertTrue(card.bottom <= anchor.top)
        assertEquals(290 * 144, area.overlap(card))
    }

    @Test fun denseControlsNeverTakePrecedenceOverTheExplainedRow() {
        val area = InkBox(0, 12, 320, 640)
        val anchor = InkBox(0, 240, 320, 505)
        val busy = InkBox(0, 12, 320, 240)
        val page = screen(row(1, anchor), row(2, busy).copy(selected = true))
        val card = AnswerPlacement(page, 1).place(area, 280, 190, 4)
        assertEquals(0, card.overlap(anchor))
        assertTrue(card.bottom <= anchor.top)
    }

    @Test fun landscapeUsesASideGapAndAPhoneCanScrollInstead() {
        val area = InkBox(24, 22, 850, 418)
        val anchor = InkBox(24, 30, 521, 390)
        val placement = AnswerPlacement(screen(row(1, anchor)), 1)
        assertEquals(324, placement.maxWidth(area, 160, 110, 5))
        val side = placement.place(area, 300, 265, 5)
        assertTrue(side.left >= anchor.right)
        assertEquals(area.height, placement.maxHeight(area, 300, 110, 5))
        val narrow = InkBox(24, 22, 365, 610)
        val height = placement.maxHeight(narrow, 300, 110, 5)
        assertEquals(215, height)
        val below = placement.place(narrow, 300, height, 5)
        assertTrue(below.top >= anchor.bottom)
        assertTrue(below.bottom <= narrow.bottom)
    }

    @Test fun avoidFloatingAndDockedKeyboardsAndRefuseWhenNoRoomRemains() {
        val area = InkBox(24, 32, 848, 432)
        assertEquals(area.copy(bottom = 214), area.clearOfKeyboard(InkBox(0, 214, 870, 460), 160, 110))
        assertEquals(area.copy(right = 532), area.clearOfKeyboard(InkBox(532, 54, 817, 410), 160, 110))
        assertNull(area.clearOfKeyboard(InkBox(0, 88, 866, 455), 160, 110))
        assertEquals(area, area.clearOfKeyboard(InkBox(24, 432, 848, 457), 160, 110))
    }

    @Test fun goalOnlyCardAndDraggedPositionsRespectKeyboardAndGestureMargins() {
        val area = InkBox(28, 48, 384, 373)
        val bounds = AnswerPlacement(null, null).place(area, 252, 120, 4)
        assertEquals(252 * 120, area.overlap(bounds))
        assertEquals(area.centerX, bounds.centerX)
        assertEquals(InkBox(132, 48, 384, 168), area.fit(800, -80, 252, 120))
        assertEquals(InkBox(28, 253, 280, 373), area.fit(-200, 700, 252, 120))
    }
}

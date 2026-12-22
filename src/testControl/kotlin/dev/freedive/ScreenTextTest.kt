package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTextTest {
    private val title = ControlTarget("Index", ControlNode("0.0", 1, "View", null, null), 80, 90, 200, 150)
    private val source = ControlScreen("sample", 4, listOf(title), visionSafe = true,
        windowBounds = WindowBounds(80, 90, 880, 1290, 0, 12))
    private val page = source.forAgent("Reader")
    private val frame = ScreenFrame(source, "data:image/jpeg\u003bbase64,AAAA", 1000L)

    private fun line(text: String, top: Int = 60, confidence: Float = 0.98f) =
        TextLine(text, confidence, 40, top, 180, top + 24)

    private fun read(vararg lines: TextLine) =
        checkNotNull(ScreenText.from(frame, page, 400, 600, lines.toList(), 1010L))

    @Test fun aLineFromTheImageIsNeverAnActionOrEvidence() {
        val text = read(line("Index", 0), line("Misread", 0), line("Map legend"), line("Map legend"))
        assertEquals(listOf(listOf("Map legend", 100, 100, 450, 140)), text.linesFor(frame, page, 1011L))
        assertFalse(page.evidence("Map legend"))
        assertNull(page.button(2))
        assertNull(source.resolve(ControlStep.Tap("Map legend")))
        assertTrue(text.linesFor(null, page, 1011L).isEmpty())
        assertTrue(text.linesFor(frame.copy(image = "other"), page, 1011L).isEmpty())
        assertTrue(text.linesFor(frame, page, 1001L + MAX_FRAME_AGE_MS).isEmpty())
    }

    @Test fun aLatePrivateLineSuppressesTheWholeResultEvenIfUncertain() {
        val lines = List(12) { i -> line("Marker $i", 60 + 30 * i) }
        for (secret in listOf("Passcode", "Code 1234", "person@example.test", "Prove you are human")) {
            val text = read(*(lines + line(secret, 520, 0.1f)).toTypedArray())
            assertTrue(secret, text.restricted)
            assertTrue(text.linesFor(frame, page, 1011L).isEmpty())
        }
        assertTrue(read(line("Pass"), line("word", 90)).restricted)
        assertTrue(read(line("Not a"), line("robot", 90)).restricted)
    }

    @Test fun aPrivateValueSplitAcrossLinesRestrictsTheWholeImage() {
        val text = read(line("Code 12"), line("34", 90))
        assertTrue(text.restricted)
        assertTrue(text.linesFor(frame, page, 1011L).isEmpty())
    }

    @Test fun aPrivateValueBeyondTheLabelLimitStillRestrictsTheImage() {
        val text = read(line("North"), line("Item ".repeat(20) + "1234", 90, 0.1f))
        assertTrue(text.restricted)
        assertTrue(text.linesFor(frame, page, 1011L).isEmpty())
    }

    @Test fun sparseTextNeedsTheExactSafeWindowAndNoEditors() {
        assertTrue(frame.canReadText(page, 1010L))
        assertFalse(frame.canReadText(page, 999L))
        assertFalse(frame.canReadText(page, 1001L + MAX_FRAME_AGE_MS))
        for (screen in listOf(source.copy(windowId = 7), source.copy(windowBounds = null),
            source.copy(visionSafe = false), source.copy(needsUser = true), source.copy(editorSizes = listOf(0)),
            source.copy(targets = listOf(title.copy(editor = true))), source.copy(targets = List(4) { title }))) {
            val other = screen.forAgent(page.app)
            assertFalse(frame.canReadText(other, 1010L))
            if (screen.windowId == source.windowId) assertFalse(frame.copy(source = screen).canReadText(other, 1010L))
        }
        assertNull(ScreenText.from(frame, page, 600, 400, listOf(line("Old layout")), 1010L))
    }

    @Test fun textBoxesAreBoundedAndConflictsAreOmitted() {
        val text = read(line("Low", 60, 0.05f), line("Outside", 580), line("North", 100),
            line("South", 101), line("West", 150))
        assertEquals(listOf(listOf("West", 100, 250, 450, 290)), text.linesFor(frame, page, 1011L))
        val many = List(15) { i -> line("Table $i", 60 + 30 * i) }
        assertEquals(8, read(*many.toTypedArray()).linesFor(frame, page, 1011L).size)
    }
}

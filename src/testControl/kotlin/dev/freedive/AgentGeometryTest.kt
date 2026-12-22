package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentGeometryTest {
    private val window = WindowBounds(200, 100, 1000, 1700, rotation = 0, transitionAt = 940)
    private val button = ControlTarget("Details", ControlNode("0", 1, null, null, null),
        300, 1200, 500, 1400, clickable = true)
    private val screen = ControlScreen("demo", 11, listOf(button), visionSafe = true, windowBounds = window)

    @Test fun offsetAndDensityCancelOutOnBothAxes() {
        val expected = listOf(listOf(1, 250, 750))
        assertEquals(expected, screen.forAgent("Home").imageCenters())
        val scaled = window.copy(left = -100, top = 50, right = 1500, bottom = 3250)
        val doubled = button.copy(left = 100, top = 2250, right = 500, bottom = 2650)
        assertEquals(expected, screen.copy(targets = listOf(doubled), windowBounds = scaled)
            .forAgent("Home").imageCenters())
        val wide = window.copy(right = 1800, bottom = 900, rotation = 1)
        val moved = button.copy(left = 500, top = 600, right = 700, bottom = 800)
        assertEquals(expected, screen.copy(targets = listOf(moved), windowBounds = wide)
            .forAgent("Home").imageCenters())
        assertTrue(wide.matches(1600, 800))
        assertFalse(wide.matches(800, 1600))
        assertFalse(wide.matches(1599, 800))
    }

    @Test fun centersUseOnlyPublishedIdsAndNeverReindexAfterSkippingAnEditor() {
        val source = screen.copy(targets = listOf(
            button.copy(available = false), button.copy(label = "Password"),
            button.copy(editor = true, editable = true), button,
            button.copy(left = 199), button.copy(right = 1001),
            button.copy(bottom = 1701), button.copy(top = 99),
            button.copy(left = 500), button.copy(bottom = 1100),
            button.copy(left = 999, right = 1000, top = 100, bottom = 101)
        ))
        assertEquals(listOf(listOf(2, 250, 750), listOf(9, 999, 0)), source.forAgent("Home").imageCenters())
    }

    @Test fun invalidOrUnsafeScreensSupplyNoHints() {
        for (unsafe in listOf(
            screen.copy(visionSafe = false), screen.copy(needsUser = true), screen.copy(windowBounds = null),
            screen.copy(windowBounds = window.copy(bottom = 100)), screen.copy(windowBounds = window.copy(rotation = 4)),
            screen.copy(windowBounds = window.copy(left = Int.MIN_VALUE, right = Int.MAX_VALUE))
        )) assertTrue(unsafe.forAgent("Home").imageCenters().isEmpty())
    }

    @Test fun anOldFrameCannotSurviveLayoutOrRotationEvenIfTheLabelsMatch() {
        val frame = ScreenFrame(screen, "image", 90)
        assertEquals("image", frame.forScreen(screen, 100))
        for (changed in listOf(
            window.copy(rotation = 2), window.copy(transitionAt = 960),
            window.copy(left = 201, right = 1001), window.copy(right = 1800, bottom = 900, rotation = 1)
        )) assertNull(frame.forScreen(screen.copy(windowBounds = changed), 100))
    }
}

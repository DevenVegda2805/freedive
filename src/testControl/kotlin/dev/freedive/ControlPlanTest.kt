package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlPlanTest {
    private fun button(text: String, id: Int = 1) = ControlTarget(text,
        ControlNode("0.$id", id, "Button", null, null), 0, 0, 100, 100, clickable = true)
    private fun screen(vararg targets: ControlTarget) = ControlScreen("dev.example", 9, targets.toList())

    @Test fun directNavigationIsBoundToTheActualLabel() {
        val ui = screen(button("Search"))
        val search = ControlStep.Tap("Search")
        assertEquals(Decision.DIRECT, ui.decision(search, model = false, quick = true))
        assertEquals(Decision.REVIEW, ui.decision(search, model = true, quick = true))
        assertEquals(Decision.REVIEW, ui.decision(search, model = false, quick = false))
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.TapAt(60, 30), false, true))
        assertEquals(Decision.MISSING, ui.decision(ControlStep.Tap("Search again"), false, true))
        assertEquals(Decision.REVIEW, screen(button("Weekend")).decision(ControlStep.Tap("Weekend"), false, true))
        assertEquals(Decision.MANUAL, screen(button("Send")).decision(ControlStep.Tap("Send"), false, true))
        assertEquals(Decision.MANUAL, screen(button("付款")).decision(ControlStep.TapAt(20, 10), false, true))
        assertEquals(Decision.MANUAL, screen(button("Buy now")).decision(ControlStep.Tap("Buy now"), true, true))
    }

    @Test fun editedFieldsAndDuplicatesAreNotShared() {
        val ui = screen(button("Search"), button("Tide", 2), button("tide", 3), button("Delete", 4),
            button("Hidden", 5).copy(available = false), button("Song", 6).copy(editor = true))
        assertEquals(listOf("Search"), ui.shareableLabels())
        assertEquals(Decision.MISSING, ui.decision(ControlStep.Tap("Tide"), false, true))
        assertFalse(ui.sameApp(ui.copy(windowId = 10)))
        assertFalse(ui.sameApp(ui.copy(packageName = "other")))
    }

    @Test fun reviewIsRequiredForATextChangeOutsideSearch() {
        val ui = screen(button("Song").copy(editor = true, editable = true))
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.Type("Song", "Sea Glass"), false, true))
        assertEquals(Decision.MANUAL, ui.decision(ControlStep.Type("Song", "password"), false, true))
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.Back, false, true))
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.Open(Destination.SETTINGS), true, true))
    }

    @Test fun planOnlyAdvancesWhenAskedAndExpires() {
        val plan = ControlPlan(listOf(ControlStep.Tap("Search"), ControlStep.Type("Song", "Sea Glass")),
            model = false, quick = true, started = 100)
        assertFalse(plan.valid(99))
        assertTrue(plan.valid(100))
        assertFalse(plan.valid(100 + Session.LIFETIME_MS))
        assertFalse(plan.last)
        plan.advance()
        assertTrue(plan.last)
        assertThrows(IllegalStateException::class.java) { plan.advance() }
        assertThrows(IllegalArgumentException::class.java) {
            ControlPlan(listOf(ControlStep.Home, ControlStep.Tap("Find")), false, true, 100)
        }
    }
}

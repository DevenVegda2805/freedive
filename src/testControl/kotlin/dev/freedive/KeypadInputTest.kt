package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeypadInputTest {
    private val symbols = "0123456789.+-×÷="
    private val buttons = symbols.mapIndexed { i, key ->
        ControlTarget(key.toString(), ControlNode("0.$i", i, "Button", null, null),
            i * 30, 40, i * 30 + 20, 80, clickable = true)
    }

    private fun page(value: String, window: Int = 42) = ControlScreen("test.tools", window,
        buttons + ControlTarget(value, ControlNode("1", 80, "View", null, null), 0, 0, 120, 30)
    ).forAgent("Numbers")

    private fun press(symbol: Char) = AgentAction.Tap(symbols.indexOf(symbol) + 1)

    @Test fun unrelatedSymbolsAreNotNavigationButtons() {
        val goal = "Find red coats"
        for (symbol in listOf("+", "7")) {
            val target = buttons.single { it.label == symbol }
            val shop = ControlScreen("test.shop", 42, listOf(target)).forAgent("Store")
            val bound = shop.bindTarget(AgentAction.Tap(1), goal, "test.shop", emptyList(), AgentProgress(goal), false)
            assertEquals(symbol, Decision.REVIEW, bound?.decision)
        }
    }

    @Test fun quickEntryOnlyAcceptsTheNextVerifiedKey() {
        val goal = "What is 37 plus 4 in Numbers?"
        val task = AgentProgress(goal)
        task.bindReading(LaunchableApp("Numbers", "test.tools", "Main", 3L, 23L, 10110))
        val input = checkNotNull(task.keypad)
        var screen = page("0")
        for ((index, symbol) in "37+4=".withIndex()) {
            val tap = press(symbol)
            assertTrue(task.adviceOnly(press(if (symbol == '+') '7' else '+'), screen))
            assertFalse(task.adviceOnly(tap, screen))
            val bound = screen.bindTarget(tap, goal, "test.tools", emptyList(), task, false)
            assertEquals(symbol.toString(), Decision.DIRECT, bound?.decision)
            val next = page(if (symbol == '=') "41" else "37+4".take(index + 1))
            assertTrue(input.record(screen, tap, next))
            screen = next
        }
        assertEquals("41", input.result(screen))
    }

    @Test fun onlyObservedInputCanSupportAResult() {
        val input = checkNotNull("What is 14 divided by 2?".keypadInput())
        val empty = page("0")
        val initial = checkNotNull(input.state(empty))
        assertEquals("14÷2", initial.expression)
        assertEquals("", initial.entered)
        assertEquals(press('÷').id, initial.keyIds["÷"])
        assertFalse(input.accepts(empty, press('÷')))
        assertFalse(input.accepts(empty, press('1').copy(finishOnSelection = true)))
        assertFalse(input.record(empty, press('1'), empty))
        assertFalse(input.record(empty, press('1'), page("1", 99)))
        assertFalse(input.record(empty, press('1'), page("12")))
        assertFalse(input.checks(page("7"), "7"))
        var state = empty
        for ((idx, key) in "14÷2".withIndex()) {
            val next = page("14÷2".take(idx + 1))
            assertTrue(input.accepts(state, press(key)))
            assertTrue(input.record(state, press(key), next))
            assertFalse(input.accepts(next, press(key)))
            state = next
        }
        assertFalse(input.accepts(page("14÷2", 99), press('=')))
        assertFalse(input.record(state, press('='), page("21")))
        assertTrue(input.record(state, press('='), page("7")))
        assertFalse(input.accepts(page("7"), press('=')))
        assertTrue(input.checks(page("7"), "7"))
        assertFalse(input.checks(page("7"), "07"))
        assertFalse(input.checks(page("7"), "14"))
        assertFalse(input.checks(page("7"), "7.1"))
        assertEquals("7", input.result(page("7")))
        assertNull(input.result(page("14")))
        assertNull(input.result(page("7", 99)))
        assertNull(input.result(page("7").copy(items = emptyList())))
    }

    @Test fun aChangingBadgeCannotVerifyEntryOrSupplyTheResult() {
        val input = checkNotNull("7 minus 5".keypadInput())
        val badge = ControlTarget("2", ControlNode("3", 87, "View", null, null), 0, 90, 60, 123)
        fun state(label: String) = page(label).source.copy(targets = page(label).source.targets + badge).forAgent("Numbers")
        assertFalse(input.accepts(state("0"), press('7')))
        assertFalse(input.accepts(page("67"), press('7')))
        assertFalse(input.accepts(page("5+5"), press('7')))
        assertTrue(input.record(page("0"), press('7'), state("7")))
        assertFalse(input.accepts(page("74"), press('-')))
        assertTrue(input.record(state("7"), press('-'), state("7−")))
        assertTrue(input.record(state("7−"), press('5'), state("7−5")))
        assertNull(input.result(state("7−5")))
        assertFalse(input.record(state("7−5"), press('='), state("7.0")))
        assertFalse(input.record(state("7−5"), press('='), state("2")))
        assertNull(input.result(state("2")))
    }

    @Test fun noInputOnANonCalculatorOrAnAmbiguousGrid() {
        val input = checkNotNull("multiply 17 by 6".keypadInput())
        val first = page("0")
        fun accepts(rows: List<ControlTarget>) =
            input.accepts(first.source.copy(targets = rows).forAgent(first.app), press('1'))
        assertTrue(accepts(buttons))
        assertFalse(accepts(buttons.take(10)))
        assertFalse(accepts(buttons + buttons[1].copy(top = 150)))
        assertFalse(accepts(buttons + buttons.last().copy(label = "Verification code")))
        assertFalse(accepts(buttons + buttons[1].copy(label = "", editor = true, editorFocused = true)))
        assertFalse(input.accepts(first, press('6')))
        assertFalse(input.accepts(first, press('=')))
    }

    @Test fun numericAuthorizationComesOnlyFromANamedObjective() {
        val app = LaunchableApp("Numbers", "test.tools", "Main", 3L, 23L, 10110)
        for (goal in listOf("In Numbers, work out 38 + 4", "What is 38 plus 4 in Numbers?",
            "Add 38 and 4 in the Numbers app", "Using Numbers, what is 38+4?",
            "Using Numbers, what is thirty eight plus four?")) {
            val task = AgentProgress(goal)
            assertNull(task.keypad)
            task.bindReading(app)
            assertEquals(goal, "38+4", task.keypad?.state(page("0"))?.expression)
            assertFalse(task.canFinish(page("42"), "42"))
            assertFalse(task.canAnswer("42", true))
            assertTrue(task.adviceOnly(press('3')))
            assertTrue(task.adviceOnly(press('4'), page("0")))
            assertFalse(task.adviceOnly(press('3'), page("0")))
        }
        for (goal in listOf("How can I calculate 38+4 in Numbers?", "Send 38+4 in Numbers",
            "Is 38+4 correct in Numbers?", "What is 38+4?", "What is 38+4 in Another?",
            "In Numbers, type 38+4", "What is 1/0 in Numbers?", "5+8 in Numbers then buy a book")) {
            val task = AgentProgress(goal)
            task.bindReading(app)
            assertNull(goal, task.keypad)
        }
    }
}

package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingOutcomeTest {
    private fun target(name: String, index: Int) = ControlTarget(name,
        ControlNode("0.$index", index, "View", "demo:id/item_$index", null),
        0, 80 * index, 240, 80 * index + 64)

    private val start = target("Start", 0).copy(clickable = true)
    private val pause = start.copy(label = "Pause")
    private fun page(vararg rows: ControlTarget) = ControlScreen("dev.example", 1, rows.toList()).forAgent("Example")
    private val before = page(start, target("0:00", 1))
    private fun pending() = PendingOutcome(before, AgentAction.Tap(1), AgentProgress("Start it"), tapped = true)

    @Test fun quietTreesBackOffButEventsAndTheVerificationDeadlineStillWin() {
        val check = pending()
        var at = 0L
        var polls = 0
        while (at < SETTLE_MS) {
            val next = check.assess(before, at) as PendingOutcome.Wait
            assertTrue(next.onChange)
            assertTrue(next.delay in 1L..600L)
            if (at < 200) assertTrue(next.delay <= 120)
            at += next.delay
            polls++
        }
        assertEquals(SETTLE_MS, at)
        assertTrue(polls <= 15)
        assertEquals(PendingOutcome.Unchanged, check.assess(before, at))

        val event = pending()
        assertTrue(event.assess(before, 2_100) is PendingOutcome.Wait)
        assertEquals(PendingOutcome.Transition(start, pause), event.assess(page(pause), 2_101))
    }

    @Test fun twoObservationsOfTheSameReplacementCanIgnoreAnUpdatingCounter() {
        val check = pending()
        assertFalse(check.pinned)
        assertEquals(PendingOutcome.Wait(75, false), check.assess(page(pause, target("0:01", 1)), 85))
        assertTrue(check.pinned)
        val next = page(pause, target("0:02", 1))
        assertEquals(PendingOutcome.Transition(start, pause), check.assess(next, 163))
    }

    @Test fun oneChangedFrameOrAnUnrelatedControlCannotProveStart() {
        val check = pending()
        assertTrue(check.assess(page(pause), 75) is PendingOutcome.Wait)
        assertTrue(check.assess(before, 160) is PendingOutcome.Wait)
        assertEquals(PendingOutcome.Unchanged, check.assess(before, SETTLE_MS))
        val unrelated = page(target("Pause", 5).copy(clickable = true))
        assertEquals(PendingOutcome.Unverified, pending().assess(unrelated, SETTLE_MS))
        assertEquals(PendingOutcome.Unverified, pending().assess(page(pause, target("Start", 2).copy(clickable = true)), SETTLE_MS))
        assertEquals(PendingOutcome.Challenge, pending().assess(page(pause, target("Verify you are human", 1)), 100))
    }

    @Test fun viewportChangesNeedTwoMatchingSamplesWithinTheBudget() {
        val check = PendingOutcome(before, AgentAction.Swipe(ScrollDirection.UP), AgentProgress("Swipe up"))
        val first = page(target("Dune", 1))
        val second = page(target("Agate", 1))
        assertEquals(PendingOutcome.Wait(90, false), check.assess(first, 10))
        assertEquals(PendingOutcome.Wait(90, false), check.assess(second, 100))
        assertEquals(PendingOutcome.Updated(second, "Agate"), check.assess(second, 191))
        assertEquals(PendingOutcome.Unverified, check.assess(first, SETTLE_MS))
    }
}

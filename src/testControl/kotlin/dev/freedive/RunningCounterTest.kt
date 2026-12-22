package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunningCounterTest {
    private val timer = ControlTarget("59", ControlNode("0.0", 1, "View", "time", null), 0, 0, 150, 90, clickable = true)
    private val pause = ControlTarget("Pause", ControlNode("0.1", 2, "Button", "play", null), 0, 110, 150, 175,
        clickable = true)
    private val screen = ControlScreen("test.player", 10, listOf(timer, pause))
    private fun changed(label: String) = screen.copy(targets = listOf(timer.copy(label = label), pause))

    @Test fun aStartPreviewCanWaitForOneExactReadoutToReturn() {
        val start = pause.copy(label = "Start")
        val display = timer.copy(caption = ControlNode("0.0.0", 8, "android.widget.TextView", null, null))
        val showing = screen.copy(targets = listOf(display, start))
        val blank = showing.copy(targets = listOf(timer.copy(label = ""), start))
        val moved = showing.copy(targets = listOf(display, start.copy(top = 116)))
        val changed = showing.copy(targets = listOf(display.copy(label = "03"), start))
        val visibleFirst = StartReview(showing, start)
        val hiddenFirst = StartReview(blank, start)
        assertTrue(visibleFirst.blink(showing, blank))
        assertTrue(hiddenFirst.blink(blank, showing))
        assertFalse(showing.stillMatches(blank))
        assertFalse(blank.stillMatches(showing))
        assertTrue(showing.stillMatches(showing))
        for (other in listOf(moved, changed, showing.copy(windowId = 88), showing.copy(needsUser = true),
            showing.copy(editorSizes = listOf(1)), showing.copy(targets = listOf(display, pause)),
            showing.copy(targets = listOf(start)), showing.copy(targets = listOf(display.copy(editor = true), start)))) {
            assertFalse(visibleFirst.blink(showing, other))
            assertFalse(hiddenFirst.blink(blank, other))
        }
        val cover = start.copy(top = 84)
        val covering = showing.copy(targets = listOf(display, cover))
        assertFalse(StartReview(covering, cover).blink(covering, blank.copy(targets = listOf(timer.copy(label = ""), cover))))
        assertFalse(StartReview(showing, pause).blink(showing, blank))
    }

    @Test fun aPauseReferenceRequiresTheSamePlayerEvenAfterACounterTick() {
        val name = timer.copy(label = "Forest", node = timer.node.copy(path = "0.2", source = 3), clickable = false)
        val page = screen.copy(targets = screen.targets + name)
        val interval = requireNotNull(VerifiedInterval.start(page.forAgent("Player"), pause, 1000))
        val tick = changed("1:00").copy(targets = changed("1:00").targets + name)
        assertEquals(pause, interval.resolvePause(tick.forAgent("Player"), 2000)?.target)
        assertNull(interval.resolvePause(tick.copy(windowId = 88).forAgent("Player"), 2000))
        assertNull(interval.resolvePause(tick.copy(packageName = "other").forAgent("Player"), 2000))
        assertNull(interval.resolvePause(tick.copy(targets = tick.targets + pause).forAgent("Player"), 2000))
        val next = tick.copy(targets = tick.targets.dropLast(1) + name.copy(label = "Autumn"))
        assertNull(interval.resolvePause(next.forAgent("Player"), 2000))
        assertNull(interval.resolvePause(tick.forAgent("Player"), 700000))
        assertNull(interval.until(10, pause, 2000)?.resolvePause(tick.forAgent("Player"), 3000))
    }

    @Test fun aReviewedPauseMayFollowOneSeparateRunningDisplay() {
        assertEquals(pause, screen.pauseButton("Pause it."))
        val fresh = changed("1:00")
        assertFalse(screen.stillMatches(fresh))
        assertTrue(screen.counterTick(fresh, pause, 800))
        val text = timer.copy(caption = ControlNode("0.0.0", 3, "android.widget.TextView", null, null))
        val timed = screen.copy(targets = listOf(text, pause))
        assertTrue(timed.counterTick(timed.copy(targets = listOf(text.copy(label = "1:00"), pause)), pause, 500))
        assertFalse(timed.counterTick(fresh, pause, 500))
        assertTrue(screen.counterTick(changed("1:02"), pause, 2500))
        assertFalse(screen.counterTick(changed("1:02"), pause, 800))
        assertFalse(screen.counterTick(changed("1:23"), pause, 800))
        assertFalse(screen.counterTick(changed("00:99"), pause, 100_000))
        assertFalse(screen.counterTick(changed("60 dollars"), pause, 500))
    }

    @Test fun onlyThePlaybackClockAndItsMatchingCountdownMayChange() {
        val menu = pause.copy(label = "More options")
        val time = timer.copy(label = "0 minutes 4 seconds of 45 minutes 36 seconds")
        val countdown = timer.copy(label = "45:33", node = timer.node.copy(path = "0.2"), clickable = false)
        val results = screen.copy(targets = listOf(time, countdown, menu))
        val ticking = time.copy(label = "0 minutes 6 seconds of 45 minutes 36 seconds")
        fun update(clock: ControlTarget = ticking, remaining: String = "45:31", button: ControlTarget = menu) =
            results.copy(targets = listOf(clock, countdown.copy(label = remaining), button))
        assertTrue(results.playbackTick(update(), 1580, menu))
        assertTrue(results.playbackTick(update(remaining = "45:33"), 1580))
        assertFalse(results.playbackTick(update(), 400, menu))
        assertFalse(results.playbackTick(update(), 1580, time))
        assertFalse(results.playbackTick(update(remaining = "45:32"), 1580))
        assertFalse(results.playbackTick(update(remaining = "35:31"), 1580))
        assertFalse(results.playbackTick(update(ticking.copy(label = "0 minutes 6 seconds of 45 minutes 37 seconds")), 1580))
        assertFalse(results.playbackTick(update(ticking.copy(label = "0 minutes 6 seconds of 45 minutes 36 seconds fee")), 1580))
        assertFalse(results.playbackTick(update(ticking.copy(top = 1)), 1580))
        assertFalse(results.playbackTick(update(button = menu.copy(left = 1)), 1580))
        assertFalse(results.playbackTick(update(button = menu.copy(label = "Next")), 1580))
        assertFalse(results.playbackTick(update().copy(needsUser = true), 1580))
        assertFalse(results.playbackTick(update().copy(windowId = 23), 1580))
        assertFalse(results.playbackTick(update().copy(editorSizes = listOf(1)), 1580))
    }

    @Test fun captionsCanRenumberAStableMenuButNeverSubstituteAControlOrQuery() {
        val clock = timer.copy(label = "0 minutes 4 seconds of 45 minutes 36 seconds",
            node = timer.node.copy(path = "0.1.0.0"), top = 400, bottom = 450)
        val menu = pause.copy(label = "More options", node = pause.node.copy(path = "0.1.2.1"))
        val query = pause.copy(label = "Hiking", node = pause.node.copy(path = "0.1.2.0", source = 5))
        val results = screen.copy(targets = listOf(clock, query, menu))
        val caption = timer.copy(label = "along the coast", clickable = false,
            node = timer.node.copy(path = "0.1.1", source = 3), top = 305, bottom = 340)
        val moved = menu.copy(node = menu.node.copy(path = "0.1.3.1"))
        fun update(row: ControlTarget = caption, button: ControlTarget = moved, topic: String = "Hiking") =
            results.copy(targets = listOf(clock, row, query.copy(label = topic), button))
        assertTrue(results.playbackTick(update(), 500, menu))
        val sibling = caption.copy(node = caption.node.copy(path = "0.1.0.1"))
        assertTrue(results.playbackTick(update(sibling, menu), 500, menu))
        assertFalse(results.playbackTick(update(sibling.copy(label = "03:27 left"), menu), 500, menu))
        assertEquals(moved, update().forAgent("Clips").sameMenuButton(menu)?.target)
        val replaced = moved.copy(node = moved.node.copy(source = 701))
        assertFalse(results.playbackTick(update(button = replaced), 500, menu))
        assertNull(update(button = replaced).forAgent("Clips").sameMenuButton(menu))
        assertFalse(results.playbackTick(update(topic = "Travel"), 500, menu))
        assertFalse(results.playbackTick(update(caption.copy(clickable = true)), 500, menu))
        assertFalse(results.playbackTick(update(caption.copy(checked = false)), 500, menu))
        assertFalse(results.playbackTick(update(caption.copy(top = 101, bottom = 145)), 500, menu))
        assertFalse(results.playbackTick(update(caption.copy(label = "Send money")), 500, menu))
        assertFalse(results.playbackTick(update(caption.copy(label = "12:58")), 500, menu))
        assertFalse(results.playbackTick(update(caption.copy(label = "12:58 remaining")), 500, menu))
        for (path in listOf("0.8.3.1", "0.1.3.2", "0.1.19.1", "0.1.3.0.1")) {
            val movedElsewhere = moved.copy(node = moved.node.copy(path = path))
            assertFalse(results.playbackTick(update(button = movedElsewhere), 500, menu))
        }
        assertFalse(results.playbackTick(update(caption.copy(label = "Enter verification code")), 500, menu))
    }

    @Test fun aTitleIsNotThePlayerPauseButton() {
        val clip = pause.copy(mediaDescription = MediaDescription("Pause", "Alpine News", "1d ago", "clip"))
        val library = screen.copy(targets = listOf(timer, clip))
        val updated = library.copy(targets = listOf(timer.copy(label = "1:00"), clip))
        assertNull(library.pauseButton("Pause it."))
        assertFalse(library.counterTick(updated, clip, 500))
    }

    @Test fun onlyRelativeDurationsCanUseAnEarlierMeasurement() {
        for (goal in listOf("How long did it run for?", "How long was that?", "How much time passed?", "刚才运行了多久？"))
            assertTrue(goal, goal.asksElapsed())
        for (goal in listOf("How long did it run for in 2018?", "How long do bees live?", "What is the duration?",
            "Pause it and tell me how long it ran", "显示时长")) assertFalse(goal, goal.asksElapsed())
    }

    @Test fun aBlinkCanDeferOnlyTheSameReadout() {
        val display = timer.copy(caption = ControlNode("0.0.0", 3, "android.widget.TextView", null, null))
        val shown = screen.copy(targets = listOf(display, pause))
        assertTrue("How long was that?".asksDuration())
        assertTrue("显示时长".asksDuration())
        assertTrue(shown.forAgent("Test").hasReadout())
        assertTrue(shown.hiddenReadout(shown.copy(targets = listOf(pause))))
        assertTrue(shown.hiddenReadout(shown.copy(targets = listOf(display.copy(label = "", caption = null), pause))))
        assertFalse(shown.hiddenReadout(changed("58")))
        assertFalse(shown.hiddenReadout(shown.copy(targets = listOf(pause.copy(label = "Start")))))
        assertFalse(shown.hiddenReadout(shown.copy(windowId = 12, targets = listOf(pause))))
        assertFalse(screen.hiddenReadout(screen.copy(targets = listOf(pause))))
    }

    @Test fun timeDoesNotAuthorizeAnyOtherChange() {
        for (goal in listOf("Play it", "When should I pause it?", "Pause at 59", "Pause and reset", "Do not pause")) {
            assertNull(screen.pauseButton(goal))
        }
        val next = changed("1:00")
        assertFalse(screen.counterTick(next, timer, 1000))
        assertFalse(screen.counterTick(next, null, 1000))
        for (row in listOf(pause.copy(left = 1), pause.copy(label = "Resume"),
            pause.copy(node = pause.node.copy(source = 4)), pause.copy(available = false))) {
            assertFalse(screen.counterTick(next.copy(targets = listOf(next.targets[0], row)), pause, 1000))
        }
        for (other in listOf(next.copy(windowId = 15), next.copy(editorSizes = listOf(2)),
            next.copy(needsUser = true), next.copy(packageName = "different.app"),
            next.copy(targets = next.targets + pause), next.copy(targets = listOf(pause)))) {
            assertFalse(screen.counterTick(other, pause, 1000))
        }
        val over = timer.copy(bottom = 140)
        val overlaps = screen.copy(targets = listOf(over, pause))
        assertFalse(overlaps.counterTick(screen.copy(targets = listOf(over.copy(label = "58"), pause)), pause, 1000))
    }
}

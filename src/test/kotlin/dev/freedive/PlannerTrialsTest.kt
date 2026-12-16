package dev.freedive

import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerTrialsTest {
    private val trials = PlannerTrials()
    private val unexpected = DestinationPlanner { request, _ -> error("Unexpected inference for $request") }
    private val camera = "Take me to the camera"

    @Test fun theBenchmarkExcludesOtherPhoneTasks() {
        assertEquals(11, benchmarkDestinations.toSet().size)
        for (request in listOf("Open Files", "Set a 5 minute timer", "Search maps for Reef", "Open calendar on 2026-05-02")) {
            assertNull(request, OfflinePlanner.suggest(request) { false })
            val trial = trials.start(request) ?: continue
            trial.run(unexpected)
            assertNull(request, trials.take(trial))
        }
    }

    @Test fun exactLaunchBypassesTheModelAndNeverCreatesApproval() {
        val trial = requireNotNull(trials.start("打开相机"))
        trial.run(unexpected)
        val destination = requireNotNull(trials.take(trial))
        assertEquals(Destination.CAMERA, destination)
        assertNull(trials.take(trial))

        val session = Session()
        val screen = Screen(1, emptyList())
        val command = "Open ${destination.title}"
        assertNull(session.confirm(command, screen))
        val handoff = Action.Handoff(destination)
        assertEquals(handoff, session.preview(command, screen))
        assertEquals(handoff, session.confirm(command, screen))
        assertNull(session.confirm(command, screen))
    }

    @Test fun exactCommandsAndRefusalsNeverReachAnExperimentalPlanner() {
        for (split in listOf("dev", "heldout")) {
            val stream = requireNotNull(javaClass.getResourceAsStream("/suggestions-$split.tsv"))
            stream.bufferedReader().useLines { rows ->
                for (row in rows.drop(1)) {
                    val (id, _, expected, request) = row.split('\t')
                    val baseline = OfflinePlanner.suggest(request) { false }
                    val trial = trials.start(request)
                    if (expected == "-" || parseCommand(request) != null) {
                        trial?.run(unexpected)
                    } else {
                        trial?.run()
                    }
                    val actual = trial?.let(trials::take)
                    assertEquals("$split $id", baseline, actual)
                    if (expected == "-") assertNull("$split $id", actual)
                    else if (actual != null) assertEquals("$split $id", expected, actual.name)
                }
            }
        }
    }

    @Test fun disagreementOrAbstentionDropsTheSuggestionWithoutRetry() {
        for (answer in listOf(Destination.MAPS, null, Destination.CAMERA)) {
            val trial = requireNotNull(trials.start("带我去相机"))
            trial.run { request, _ ->
                assertEquals("带我去相机", request)
                answer
            }
            trial.run(unexpected)
            assertEquals(answer?.takeIf { it == Destination.CAMERA }, trials.take(trial))
        }
        val failed = requireNotNull(trials.start(camera))
        assertThrows(IllegalStateException::class.java) {
            failed.run { _, _ -> error("Model unavailable") }
        }
        assertNull(trials.take(failed))
    }

    @Test fun stopEditsAndMalformedInputsInvalidateEarlierResults() {
        for (input in listOf(
            "Stop", "请取消", "Open it", "Where is camera?", "Open Tide", "", "   ",
            "Open Camera\n", "打开相机\u200B", "Open Camera" + " ".repeat(70)
        )) {
            val old = requireNotNull(trials.start(camera))
            old.run()
            assertNull(input, trials.start(input))
            assertNull(input, trials.take(old))
            assertNull(input, OfflinePlanner.suggest(input) { false })
        }
        assertNull(OfflinePlanner.suggest(camera) { true })
        val pending = requireNotNull(trials.start(camera))
        trials.cancel()
        pending.run(unexpected)
        assertNull(trials.take(pending))
    }

    @Test fun staleReadsDoNotConsumeFreshResultsAndEarlyReadsDiscardPendingWork() {
        val old = requireNotNull(trials.start(camera))
        old.run()
        val current = requireNotNull(trials.start("Go to Maps"))
        current.run()
        assertNull(trials.take(old))
        assertEquals(Destination.MAPS, trials.take(current))

        val pending = requireNotNull(trials.start(camera))
        assertNull(trials.take(pending))
        pending.run(unexpected)
        assertNull(trials.take(pending))
    }

    @Test fun lateResultsCannotOverwriteANewerTrialEvenWithIdenticalText() {
        val old = requireNotNull(trials.start(camera))
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = FutureTask {
            old.run { _, isCancelled ->
                entered.countDown()
                assertTrue(release.await(5, TimeUnit.SECONDS))
                assertTrue(isCancelled())
                Destination.CAMERA
            }
        }
        Thread(worker).start()
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val current = requireNotNull(trials.start(camera))
            current.run { _, _ -> null }
            release.countDown()
            worker.get(5, TimeUnit.SECONDS)
            assertNull(trials.take(old))
            assertNull(trials.take(current))
        } finally {
            release.countDown()
        }
    }
}

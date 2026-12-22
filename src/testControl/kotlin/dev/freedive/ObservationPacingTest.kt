package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservationPacingTest {
    @Test fun rapidCaptureRequestsWaitOnlyForTheSameWindow() {
        val interval = CaptureInterval()
        assertEquals(0L, interval.remaining(1, 100))
        interval.begin(1, 100)
        assertEquals(0L, interval.remaining(2, 101))
        interval.begin(2, 101)
        assertEquals(1L, interval.remaining(1, 100 + CAPTURE_INTERVAL_MS - 1))
        assertEquals(0L, interval.remaining(1, 100 + CAPTURE_INTERVAL_MS))
        assertEquals(1L, interval.remaining(2, 100 + CAPTURE_INTERVAL_MS))
        interval.begin(3, 200 + CAPTURE_INTERVAL_MS)
        assertEquals(0L, interval.remaining(1, 200 + CAPTURE_INTERVAL_MS))
    }

    @Test fun aStationaryScreenBacksOffAndActivityRestoresTheFastCadence() {
        val pacing = ObservationPacing()
        assertEquals(CAPTURE_INTERVAL_MS, pacing.interval(changed = true))
        assertEquals(700L, pacing.interval(changed = false))
        assertEquals(1400L, pacing.interval(changed = false))
        repeat(40) { assertEquals(2400L, pacing.interval(changed = false)) }
        assertEquals(CAPTURE_INTERVAL_MS, pacing.interval(changed = true))
        assertEquals(CAPTURE_INTERVAL_MS, pacing.interval(changed = true))
    }

    @Test fun smallEncodedUpdatesReduceVideoWorkUntilMotionOrMissingEvidence() {
        val flow = ProjectionPacing()
        val active = flow.fps
        fun sample(second: Long, frames: Long, bytes: Long): Int {
            val time = second * 1_000_000_000
            assertTrue(flow.accept(time, 720, 1280))
            assertTrue(flow.sampleDue(time))
            assertFalse(flow.sampleDue(time + 20_000_000))
            flow.encoded(time, frames, bytes)
            assertTrue(flow.accept(time + 20_000_000, 720, 1280))
            return flow.fps
        }
        assertEquals(active, sample(1, 15, 4000))
        assertTrue(sample(2, 35, 4240) < active)
        assertEquals(active, sample(3, 43, 7800))
        assertTrue(sample(4, 63, 8040) < active)
        assertEquals(active, sample(5, 63, 8040))
        assertEquals(active, sample(6, 5, 500))
        assertTrue(sample(7, 25, 740) < active)
        repeat(120) { flow.accept(7_040_000_000 + it * 16_000_000L, 720, 1280) }
        assertEquals(active, flow.fps)
        // Some encoders spend more bytes on an unchanged full display.
        assertEquals(active, sample(10, 45, 3940))
        assertEquals(active, sample(11, 65, 6940))
        assertTrue(sample(12, 85, 10140) < active)
        assertEquals(active, sample(13, 93, 20140))
        assertEquals(active, sample(14, 113, 23340))
        assertEquals(active, sample(15, 133, 25040))
    }

    @Test fun delayedVideoStatsCannotSlowTheNextDisplay() {
        val flow = ProjectionPacing()
        val active = flow.fps
        val start = 5_000_000_000
        flow.accept(start, 720, 1280)
        assertTrue(flow.sampleDue(start))
        flow.encoded(start, 100, 10000)
        assertTrue(flow.sampleDue(start + 1_000_000_000))
        flow.accept(start + 1_005_000_000, 1280, 720)
        flow.encoded(start + 1_000_000_000, 120, 10240)
        flow.accept(start + 1_020_000_000, 1280, 720)
        assertEquals(active, flow.fps)
    }

    @Test fun aRestartedProjectionClockCannotFreezeTheStream() {
        val flow = ProjectionPacing()
        fun frame(ms: Long) = flow.accept(ms * 1_000_000, 720, 1280)
        assertTrue(frame(60_000))
        val last = flow.outputNs
        assertFalse(frame(1))
        assertFalse(frame(1))
        assertTrue((17L..200 step 16).any(::frame))
        assertTrue(flow.outputNs > last)
        assertTrue(frame(250))
        assertEquals(last + 249_000_000, flow.outputNs)
        assertFalse(frame(249))
    }

    @Test fun aRepeatedTimestampIsSkippedAndTheFirstUpdateAfterIdleIsKept() {
        val flow = ProjectionPacing()
        fun frame(ms: Long) = flow.accept(ms * 1_000_000, 720, 1280)
        assertTrue(frame(1000))
        val active = flow.fps
        assertFalse(frame(1000))
        assertFalse(frame(990))
        assertTrue(frame(2000))
        assertTrue(flow.fps < active)
        assertTrue(frame(2017))
        assertEquals(active, flow.fps)
        assertTrue(frame(9000))
        assertTrue(flow.accept(1, 1280, 720))
        assertEquals(active, flow.fps)
    }
}

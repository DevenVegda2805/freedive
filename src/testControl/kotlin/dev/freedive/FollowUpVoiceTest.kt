package dev.freedive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowUpVoiceTest {
    @Test fun aFragmentOfStopMustNotTurnAnOrdinaryTitleIntoAStop() {
        assertTrue("Pip, please stop sh".partialSharingStop())
        assertFalse("stopwatch".partialSharingStop())
        assertFalse("What can I stop sharing?".partialSharingStop())
        assertFalse("s".partialSharingStop())
    }

    @Test fun oneUtteranceAndOneFollowUpPerCompletedTask() {
        val flow = FollowUpVoice { 100L }
        assertTrue(flow.listening)
        assertFalse(flow.complete())
        assertFalse(flow.resume())
        repeat(2) {
            assertTrue(flow.submit())
            assertFalse(flow.listening)
            assertFalse(flow.submit())
            assertTrue(flow.complete())
            assertTrue(flow.waiting)
            assertFalse(flow.complete())
            assertFalse(flow.listening)
            assertTrue(flow.resume())
            assertFalse(flow.waiting)
            assertFalse(flow.resume())
            assertTrue(flow.listening)
        }
    }

    @Test fun stopDoesNotAllowPendingCallbacksToRestart() {
        for (stage in 0..2) {
            val flow = FollowUpVoice { 100L }
            if (stage > 0) assertTrue(flow.submit())
            if (stage > 1) assertTrue(flow.complete())
            flow.stop()
            assertFalse(flow.live)
            assertFalse(flow.waiting)
            assertFalse(flow.listening)
            assertFalse(flow.submit())
            assertFalse(flow.complete())
            assertFalse(flow.resume())
            assertFalse(flow.interrupt())
        }
    }

    @Test fun onlyTheRunningTaskCanBeReplacedAndItsCompletionIsRetired() {
        val flow = FollowUpVoice { 123L }
        assertFalse(flow.interrupt())
        assertTrue(flow.submit())
        assertTrue(flow.interrupt())
        assertFalse(flow.complete())
        assertFalse(flow.interrupt())
        assertTrue(flow.listening)
        assertTrue(flow.submit())
        assertTrue(flow.complete())
        assertFalse(flow.interrupt())
    }

    @Test fun successfulTurnsCannotExtendTheOriginalDeadline() {
        var now = 100L
        val flow = FollowUpVoice { now }
        now += FollowUpVoice.LIMIT_MS - 1
        assertTrue(flow.submit())
        assertTrue(flow.complete())
        now++
        assertFalse(flow.live)
        assertFalse(flow.resume())
        assertFalse(flow.listening)
    }

    @Test fun spokenStopIsLocalButAQuestionAboutListeningIsNotStop() {
        assertTrue(isVoiceFollowUpStop("Stop listening."))
        assertTrue(isVoiceFollowUpStop("Stop"))
        assertTrue(isVoiceFollowUpStop("停止聆听！"))
        assertTrue(isVoiceFollowUpStop("Stop sharing!"))
        assertTrue(isVoiceFollowUpStop("停止共享"))
        assertTrue(isVoiceFollowUpStop("Pip, please stop sharing."))
        assertTrue(isVoiceFollowUpStop("Hey Pip, can you stop sharing my screen?"))
        assertTrue(isVoiceFollowUpStop("Stop hands free, please."))
        assertTrue(isVoiceFollowUpStop("请停止共享屏幕！"))
        assertTrue(isVoiceFollowUpStop("Pip，请停止聆听"))
        assertTrue(isVoiceFollowUpStop("Could you please cancel?"))
        assertFalse(isVoiceFollowUpStop("Where can I stop listening?"))
        assertFalse(isVoiceFollowUpStop("Pip, where is Stop?"))
        assertFalse(isVoiceFollowUpStop("Please stop the stopwatch."))
        assertFalse(isVoiceFollowUpStop("Pip, please stop sharing the file."))
    }
}

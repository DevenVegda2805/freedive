package dev.freedive

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiCaptionsTest {
    private val captions = GeminiCaptions()

    private fun event(id: String, type: String) = JSONObject()
        .put("transcript_id", id).put("event_type", "output.transcript.$type")

    private fun start(id: String, source: String = "user") = captions.read(event(id, "start").put("source", source))
    private fun send(id: String, text: String, kind: String = "final") =
        captions.read(event(id, "delta").put("text", text).put("transcription_type", kind))
    private fun finish(id: String) = captions.read(event(id, "stop"))

    @Test fun partialSpeechIsReplacedBeforeAStopIsApplied() {
        start("first")
        assertEquals("Stop", send("first", "Stop", "interim")?.text)
        assertEquals("Stopwatch", send("first", "Stopwatch", "interim")?.text)
        assertEquals("Stopwatch", send("first", "Stopwatch")?.text)
        assertFalse(checkNotNull(finish("first")).stop)
        start("next")
        assertFalse(checkNotNull(send("next", "Stop")).stop)
        send("next", " sharing")
        assertTrue(checkNotNull(finish("next")).stop)
        assertNull(finish("next"))
    }

    @Test fun aSpokenStopSurvivesMissingWordSeparatorsAndSyllableBoundaries() {
        val turns = listOf(listOf("Stop", "sharing."), listOf("St", "op"),
            listOf("St", "op", "sharing."), listOf("停止", "共享屏幕"))
        turns.forEachIndexed { index, parts ->
            val id = "voice-$index"
            start(id)
            parts.forEach { send(id, it) }
            assertTrue(checkNotNull(finish(id)).stop)
        }
        start("negative")
        send("negative", "Stop")
        send("negative", "watch")
        assertFalse(checkNotNull(finish("negative")).stop)
    }

    @Test fun aModelCaptionCannotEndSharingOrClaimTheSpeakersStream() {
        start("reply", "model")
        val caption = checkNotNull(send("reply", "Stop sharing"))
        assertTrue(caption.speaking)
        assertFalse(caption.stop)
        assertNull(start("reply", "user"))
        assertFalse(checkNotNull(finish("reply")).stop)
        assertNull(send("missing", "Stop"))
        assertNull(captions.read(JSONObject().put("event_type", "function_call").put("name", "Stop")))
    }

    @Test fun delayedOutputAndOldUserFragmentsCannotOvertakeAnInterruption() {
        start("reply", "model")
        send("reply", "About that")
        captions.read(JSONObject().put("event_type", "output.interrupted"))
        assertNull(send("reply", "answer"))
        start("before")
        send("before", "Stop")
        start("now")
        assertNull(send("before", " sharing"))
        assertNull(start("before"))
        assertNull(finish("before"))
        assertEquals("Which one?", send("now", "Which one?")?.text)
        start("later", "model")
        assertNull(send("later", "The blue one"))
        assertEquals("The blue one", finish("now")?.text)
        captions.clear()
        assertNull(start("now"))
        assertNull(finish("now"))
        assertNull(send("later", " and then"))
    }

    @Test fun aDisplayChangeRetiresOutputAndPreservesTheCurrentStop() {
        start("user")
        send("user", "Stop")
        start("model", "model")
        captions.displayChanged()
        assertNull(send("model", "Stale reply"))
        send("user", "sharing")
        assertTrue(checkNotNull(finish("user")).stop)
    }

    @Test fun malformedAndConflictingTranscriptEventsFailClosed() {
        assertTrue(runCatching { start("", "user") }.isFailure)
        assertTrue(runCatching { start("t", "other") }.isFailure)
        start("m", "model")
        assertTrue(runCatching { captions.read(event("m", "delta")
            .put("source", "user").put("text", "Stop").put("transcription_type", "final")) }.isFailure)
        assertTrue(runCatching { send("m", "X".repeat(4097)) }.isFailure)
        assertNull(send("m", "Invalid", "unknown"))
        assertEquals(95, send("m", "X".repeat(120))?.text?.length)
    }
}

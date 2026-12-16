package dev.freedive

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalVoiceTest {
    private class FakeInput : VoiceInput {
        lateinit var events: VoiceInput.Listener
        var cancelled = 0
        var destroyed = 0
        var failStart = false
        var onCancel: () -> Unit = {}

        override fun listen(listener: VoiceInput.Listener) {
            events = listener
            if (failStart) throw SecurityException()
        }

        override fun cancel() {
            cancelled++
            onCancel()
        }

        override fun destroy() {
            destroyed++
        }

        fun assertReleased() {
            assertEquals(1, cancelled)
            assertEquals(1, destroyed)
        }
    }

    private val first = FakeInput()
    private var input: FakeInput? = first
    private val voice = LocalVoice { input }
    private val partials = mutableListOf<String>()
    private val finals = mutableListOf<String>()
    private val errors = mutableListOf<String>()

    private fun start() = voice.start(partials::add, finals::add, errors::add)

    @Test fun partialsAreFeedbackAndOnlyOneFinalIsDelivered() {
        start()
        first.events.partial("  ")
        first.events.partial(" Open ")
        assertEquals(listOf("Open"), partials)
        assertTrue(finals.isEmpty())
        first.events.result(" Open Tide ")
        first.events.result("Open camera")
        first.events.partial("Reef")
        first.events.timeout()
        assertEquals(listOf("Open Tide"), finals)
        assertEquals(listOf("Open"), partials)
        assertTrue(errors.isEmpty())
        first.assertReleased()
    }

    @Test fun stopInvalidatesBeforeCleanupAndIgnoresQueuedCallbacks() {
        first.onCancel = { first.events.result("Open Reef") }
        start()
        assertTrue(voice.isListening)
        voice.cancel()
        assertFalse(voice.isListening)
        voice.cancel()
        first.events.partial("Open")
        first.events.result("Open camera")
        first.events.error(SpeechRecognizer.ERROR_CLIENT)
        first.events.timeout()
        assertTrue(partials.isEmpty() && finals.isEmpty() && errors.isEmpty())
        first.assertReleased()
    }

    @Test fun newerUtteranceSurvivesOldResultsErrorsAndTimeout() {
        start()
        val second = FakeInput()
        input = second
        start()
        first.assertReleased()
        first.events.partial("Open")
        first.events.timeout()
        first.events.error(SpeechRecognizer.ERROR_NO_MATCH)
        first.events.result("Open camera")
        second.events.result("打开珊瑚礁")
        assertEquals(listOf("打开珊瑚礁"), finals)
        assertTrue(partials.isEmpty() && errors.isEmpty())
        second.assertReleased()
    }

    @Test fun finalCallbackCanStartTheNextUtterance() {
        val second = FakeInput()
        voice.start(partials::add, {
            first.assertReleased()
            finals.add(it)
            input = second
            start()
        }, errors::add)
        first.events.result("Where is Tide?")
        first.events.timeout()
        second.events.result("Open it")
        assertEquals(listOf("Where is Tide?", "Open it"), finals)
        assertTrue(errors.isEmpty())
        second.assertReleased()
    }

    @Test fun timeoutAndBlankResultAreTerminal() {
        start()
        first.events.timeout()
        first.events.result("Open camera")
        first.assertReleased()
        val second = FakeInput()
        input = second
        start()
        second.events.result("  ")
        second.events.result("Open Tide")
        second.assertReleased()
        assertTrue(finals.isEmpty())
        assertEquals(listOf("Voice input timed out. Try again.", "No speech detected. Try again."), errors)
    }

    @Test fun unavailableInputRevokesPreviousUtterance() {
        start()
        input = null
        start()
        first.events.result("Open Reef")
        first.assertReleased()
        assertTrue(finals.isEmpty())
        assertEquals(listOf("On-device voice is unavailable. Type a command instead."), errors)
    }

    @Test fun unavailableServiceReportsOneErrorWithoutRetry() {
        var attempts = 0
        val unavailable = LocalVoice {
            attempts++
            throw IllegalStateException()
        }
        unavailable.start(partials::add, finals::add, errors::add)
        assertEquals(1, attempts)
        assertTrue(partials.isEmpty() && finals.isEmpty())
        assertEquals(listOf("Could not open on-device voice. Type a command instead."), errors)
    }

    @Test fun permissionAndLanguageErrorsDiscardLateResults() {
        for ((code, message) in mapOf(
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS to "Microphone permission is required.",
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE to "No offline speech model for this language.",
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED to "No offline speech model for this language."
        )) {
            val current = FakeInput()
            input = current
            start()
            current.events.error(code)
            current.events.result("Open Tide")
            current.assertReleased()
            assertEquals(message, errors.last())
        }
        assertEquals(3, errors.size)
        assertTrue(finals.isEmpty())
    }

    @Test fun revokedPermissionDuringStartupStillReleasesTheInput() {
        first.failStart = true
        first.onCancel = { throw SecurityException() }
        start()
        first.events.result("Open Tide")
        assertTrue(finals.isEmpty())
        assertEquals(listOf("Could not start voice input. Check microphone access."), errors)
        first.assertReleased()
    }
}

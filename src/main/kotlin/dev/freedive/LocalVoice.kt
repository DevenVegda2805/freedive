package dev.freedive

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

internal interface VoiceInput {
    interface Listener {
        fun partial(text: String?)
        fun result(text: String?)
        fun error(code: Int)
        fun timeout()
    }

    fun listen(listener: Listener)
    fun cancel()
    fun destroy()
}

/** One utterance at a time. Call on the main thread and cancel when leaving the foreground. */
class LocalVoice internal constructor(private val openInput: () -> VoiceInput?) {
    constructor(context: Context) : this({
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            AndroidVoiceInput(SpeechRecognizer.createOnDeviceSpeechRecognizer(context))
        } else null
    })

    private var active: Utterance? = null
    val isListening: Boolean get() = active != null

    fun start(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (String) -> Unit) {
        cancel()
        val input = try {
            openInput()
        } catch (_: RuntimeException) {
            return onError("Could not open on-device voice. Type a command instead.")
        } ?: return onError("On-device voice is unavailable. Type a command instead.")

        val request = Utterance(input, onPartial, onFinal, onError)
        active = request
        try {
            input.listen(request)
        } catch (_: RuntimeException) {
            request.fail("Could not start voice input. Check microphone access.")
        }
    }

    fun cancel() {
        val input = active?.input ?: return
        // Invalidate first in case cancel delivers a queued result.
        active = null
        try {
            input.cancel()
        } catch (_: SecurityException) {
            // Microphone access may have been revoked.
        } finally {
            input.destroy()
        }
    }

    private inner class Utterance(
        val input: VoiceInput,
        val onPartial: (String) -> Unit,
        val onFinal: (String) -> Unit,
        val onError: (String) -> Unit
    ) : VoiceInput.Listener {
        override fun partial(text: String?) {
            if (active === this && !text.isNullOrBlank()) onPartial(text.trim())
        }

        override fun result(text: String?) {
            if (active !== this) return
            if (text.isNullOrBlank()) return fail("No speech detected. Try again.")
            cancel()
            onFinal(text.trim())
        }

        fun fail(message: String) {
            if (active !== this) return
            cancel()
            onError(message)
        }

        override fun timeout() = fail("Voice input timed out. Try again.")

        override fun error(code: Int) {
            fail(when (code) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "No offline speech model for this language."
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Try again."
                else -> "On-device recognition failed. Try typing instead."
            })
        }
    }
}

private class AndroidVoiceInput(private val recognizer: SpeechRecognizer) : VoiceInput {
    private val timer = Handler(Looper.getMainLooper())

    override fun listen(listener: VoiceInput.Listener) {
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(partialResults: Bundle?) = listener.partial(transcript(partialResults))
            override fun onResults(results: Bundle?) = listener.result(transcript(results))
            override fun onError(error: Int) = listener.error(error)
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        timer.postDelayed(listener::timeout, 12_000L)
        recognizer.startListening(intent)
    }

    override fun cancel() {
        timer.removeCallbacksAndMessages(null)
        recognizer.cancel()
    }

    override fun destroy() = recognizer.destroy()

    private fun transcript(results: Bundle?): String? =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
}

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

/** One utterance at a time. Call on the main thread and cancel when leaving the foreground. */
class LocalVoice(private val context: Context) {
    private val timer = Handler(Looper.getMainLooper())
    private var active: SpeechRecognizer? = null

    fun start(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (String) -> Unit) {
        cancel()
        val recognizer = try {
            if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                return onError("On-device voice is unavailable. Type a command instead.")
            }
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (_: RuntimeException) {
            return onError("Could not open on-device voice. Type a command instead.")
        }
        active = recognizer

        fun fail(message: String) {
            if (active !== recognizer) return
            cancel()
            onError(message)
        }

        val listener = object : RecognitionListener {
            override fun onPartialResults(partialResults: Bundle?) {
                if (active === recognizer) transcript(partialResults)?.let(onPartial)
            }

            override fun onResults(results: Bundle?) {
                if (active !== recognizer) return
                val text = transcript(results) ?: return fail("No speech detected. Try again.")
                cancel()
                onFinal(text)
            }

            override fun onError(error: Int) {
                fail(when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "No offline speech model for this language."
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Try again."
                    else -> "On-device recognition failed. Try typing instead."
                })
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        try {
            recognizer.setRecognitionListener(listener)
            timer.postDelayed({ fail("Voice input timed out. Try again.") }, 12_000L)
            recognizer.startListening(intent)
        } catch (_: RuntimeException) {
            fail("Could not start voice input. Check microphone access.")
        }
    }

    fun cancel() {
        val recognizer = active ?: return
        // Invalidate first so even callbacks already queued by the old listener are ignored.
        active = null
        timer.removeCallbacksAndMessages(null)
        try {
            recognizer.cancel()
        } finally {
            recognizer.destroy()
        }
    }

    private fun transcript(results: Bundle?): String? =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
}

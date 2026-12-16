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

enum class SpeechLanguage(val tag: String?) {
    DEVICE(null),
    ENGLISH("en-US"),
    MANDARIN("zh-CN")
}

internal interface VoiceInput {
    interface Listener {
        fun partial(text: String?)
        fun result(text: String?)
        fun error(code: Int)
        fun timeout()
    }

    fun listen(listener: Listener, languageTag: String?)
    fun cancel()
    fun destroy()
}

/** One utterance at a time. Call on the main thread and cancel when leaving the foreground. */
class LocalVoice internal constructor(
    private val message: (Int) -> String,
    private val hasEngine: () -> Boolean = { true },
    private val openInput: () -> VoiceInput?
) {
    constructor(context: Context) : this(
        context::getString,
        { Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) },
        {
            if (Build.VERSION.SDK_INT >= 31) {
                AndroidVoiceInput(SpeechRecognizer.createOnDeviceSpeechRecognizer(context))
            } else null
        }
    )

    private var active: Utterance? = null
    val isListening: Boolean get() = active != null
    var language: SpeechLanguage = SpeechLanguage.DEVICE
        set(value) {
            if (field == value) return
            cancel()
            field = value
        }

    // An available engine may still lack the selected language.
    fun isAvailable(): Boolean = try {
        hasEngine()
    } catch (_: RuntimeException) {
        false
    }

    fun start(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (String) -> Unit) {
        cancel()
        val input = try {
            if (isAvailable()) openInput() else null
        } catch (_: SecurityException) {
            return onError(message(R.string.voice_error_microphone))
        } catch (_: RuntimeException) {
            return onError(message(R.string.voice_error_open))
        } ?: return onError(message(R.string.voice_error_engine))

        val request = Utterance(input, onPartial, onFinal, onError)
        active = request
        try {
            input.listen(request, language.tag)
        } catch (_: SecurityException) {
            request.fail(R.string.voice_error_microphone)
        } catch (_: RuntimeException) {
            request.fail(R.string.voice_error_start)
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
            if (text.isNullOrBlank()) return fail(R.string.voice_error_empty)
            cancel()
            onFinal(text.trim())
        }

        fun fail(resource: Int) {
            if (active !== this) return
            cancel()
            onError(message(resource))
        }

        override fun timeout() = fail(R.string.voice_error_timeout)

        override fun error(code: Int) {
            fail(when (code) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_error_microphone
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.voice_error_language_unavailable
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> R.string.voice_error_language_unsupported
                SpeechRecognizer.ERROR_NO_MATCH -> R.string.voice_error_empty
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_error_timeout
                else -> R.string.voice_error_recognition
            })
        }
    }
}

private class AndroidVoiceInput(private val recognizer: SpeechRecognizer) : VoiceInput {
    private val timer = Handler(Looper.getMainLooper())

    override fun listen(listener: VoiceInput.Listener, languageTag: String?) {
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
            languageTag?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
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

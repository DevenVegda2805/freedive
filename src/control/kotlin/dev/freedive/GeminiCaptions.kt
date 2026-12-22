package dev.freedive

import org.json.JSONObject

// Gemini tool calls have no verified link to a user transcript. Only display captions and honor Stop.
internal class GeminiCaptions {
    data class Update(val text: String = "", val speaking: Boolean = false, val stop: Boolean = false)

    private class Stream(val id: String, val user: Boolean) {
        var committed = ""
        var pending = ""
        private var fragmented = false

        fun append(delta: String) {
            // Providers may split words or send adjacent words without a separator.
            val left = committed.lastOrNull()
            val right = delta.firstOrNull()
            if (left?.isLetterOrDigit() == true && right?.isLetterOrDigit() == true) fragmented = true
            committed += delta
            pending = ""
        }

        fun stopped() = pending.isBlank() && isVoiceFollowUpStop(committed, fragmented)

        fun display() = Update((committed + pending).takeLast(95), !user)
    }

    private val seen = mutableSetOf<String>()
    private var speaker: Stream? = null
    private var reply: Stream? = null

    fun clear() {
        speaker = null
        reply = null
    }

    // A rotation retires screen context, but a spoken Stop may still be arriving.
    fun displayChanged() {
        reply = null
    }

    fun read(event: JSONObject): Update? {
        val type = event.get("event_type") as String
        if (type == "output.interrupted") {
            reply = null
            return speaker?.display() ?: Update()
        }
        if (type !in setOf("output.transcript.start", "output.transcript.delta", "output.transcript.stop")) return null
        val id = event.get("transcript_id") as String
        require(id.isVisibleValue(512))
        if (type == "output.transcript.start") {
            val source = event.get("source")
            require(source == "user" || source == "model")
            if (!seen.add(id)) return null
            require(seen.size <= 2048)
            val stream = Stream(id, source == "user")
            if (stream.user) {
                clear()
                speaker = stream
                PipTiming.mark("live_input")
                return Update()
            }
            reply = stream
            return null
        }
        val stream = speaker?.takeIf { it.id == id } ?: reply?.takeIf { it.id == id } ?: return null
        if (event.has("source")) require(event.get("source") == if (stream.user) "user" else "model")
        if (type == "output.transcript.stop") {
            if (stream.user) {
                speaker = null
                if (stream.stopped()) return Update(stop = true)
                return reply?.display() ?: stream.display()
            }
            reply = null
            return if (speaker == null) stream.display() else null
        }
        val delta = if (event.has("text")) event.get("text") as String else event.getJSONObject("delta").get("text") as String
        require(delta.length <= 4096 && stream.committed.length + delta.length <= 8192)
        when (event.get("transcription_type")) {
            "interim" -> stream.pending = delta
            "final" -> stream.append(delta)
            else -> return null
        }
        return if (stream.user || speaker == null) stream.display() else null
    }
}

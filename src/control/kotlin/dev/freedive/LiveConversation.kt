package dev.freedive

import android.os.Handler
import android.os.Looper
import org.json.JSONObject

// One persistent audio/video session, with at most one cancellable Android task.
internal class LiveConversation(
    private val controls: ControlService,
    private val model: ModelSession,
    private val send: (String) -> Boolean,
    private val end: (Int, Boolean) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val transcript = LiveTranscript()
    private var strip: AgentStrip? = null
    private var closed = false
    private class Task(val id: String, val goal: String)
    private var task: Task? = null
    private var previous: PreviousExchange? = null
    private var previousWindow: Int? = null
    private var pending = false
    private var origin: Int? = null
    private var speaker: String? = null
    private var caption = ""
    private val reset = Runnable { show(controls.getString(R.string.call_prompt)) }

    fun connecting() = show(controls.getString(R.string.call_connecting), PipMood.THINKING)

    fun connected() = reset.run()

    private fun show(text: String, mood: PipMood = PipMood.LISTENING) {
        if (closed || task != null) return
        main.removeCallbacks(reset)
        val bar = strip ?: controls.liveStrip().also { strip = it }
        bar.update(mood, controls.getString(R.string.call_title), text, R.string.stop) {
            end(R.string.call_ended, false)
        }
    }

    fun event(event: JSONObject) {
        if (closed) return
        when (val type = event.get("type") as String) {
            "session.input_transcript.delta" -> {
                val delta = event.get("delta") as String
                if (delta.isEmpty()) return
                if (task != null && delta.isNotBlank()) interrupt()
                if (origin == null) origin = controls.tree.activeWindowId()
                transcript.append(delta, event.millis("start_ms"), event.millis("end_ms"))
                if (parseCommand(transcript.text.trimEnd('.', '!', '?')) == Command.Stop) {
                    return end(R.string.call_ended, false)
                }
                speaker = type
                show(transcript.text.takeLast(95).ifBlank { controls.getString(R.string.call_prompt) })
            }
            "session.output_transcript.delta" -> {
                if (!pending && speaker != type && transcript.answered(event.millis("start_ms"))) {
                    origin = null
                }
                if (speaker != type) caption = ""
                speaker = type
                caption = (caption + (event.get("delta") as String)).takeLast(95)
                show(caption, PipMood.WORKING)
                main.postDelayed(reset, 3500)
            }
            "session.delegation.created" -> {
                val request = event.getJSONObject("delegation")
                require(request.get("target") == "client" && request.get("type") == "delegation")
                val id = request.get("id") as String
                val offset = event.millis("offset_ms")
                require(!pending)
                pending = true
                // The last transcript fragment can arrive just after the delegation.
                val run = Runnable {
                    pending = false
                    if (closed) return@Runnable
                    val goal = try {
                        transcript.delegate(id, offset)
                    } catch (_: IllegalArgumentException) {
                        return@Runnable end(R.string.call_lost, false)
                    }
                    val window = origin
                    origin = null
                    if (task != null || goal == null || window == null || controls.tree.activeWindowId() != window) {
                        result(id, controls.getString(R.string.call_repeat))
                        return@Runnable
                    }
                    strip?.close()
                    strip = null
                    task = Task(id, goal)
                    val context = previous?.takeIf { previousWindow == window }
                    previous = null
                    if (!controls.beginAgent(goal, model, window, previous = context, call = this)) {
                        finished(controls.getString(R.string.agent_focus), PipMood.ERROR)
                    }
                }
                if (transcript.text.isEmpty()) main.postDelayed(run, 350) else run.run()
            }
        }
    }

    private fun interrupt() {
        val interrupted = task ?: return
        task = null
        controls.collapse()
        result(interrupted.id, controls.getString(R.string.call_interrupted))
    }

    private fun result(id: String, message: String) {
        if (!send(liveResult(id, message))) end(R.string.call_lost, false)
    }

    fun finished(message: String, mood: PipMood) {
        val finished = task ?: return
        task = null
        if (closed) return
        if (mood == PipMood.DONE && validAnswerText(message)) {
            previous = PreviousExchange(finished.goal, message)
            previousWindow = controls.tree.activeWindowId()
        }
        result(finished.id, message)
        if (closed) return
        show(message, mood)
        main.postDelayed(reset, 3500)
    }

    fun handoff() {
        if (!closed) end(R.string.call_handoff, true)
    }

    fun close(keepResult: Boolean) {
        if (closed) return
        closed = true
        main.removeCallbacksAndMessages(null)
        strip?.close()
        strip = null
        task = null
        previous = null
        if (!keepResult) controls.collapse()
    }
}

private fun JSONObject.millis(field: String): Long {
    val value = get(field)
    require(value is Int || value is Long)
    return (value as Number).toLong().also { require(it in 0..610_000) }
}

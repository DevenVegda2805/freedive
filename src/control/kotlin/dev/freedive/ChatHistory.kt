package dev.freedive

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import java.lang.ref.WeakReference
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class ChatMessage(
    val question: String,
    val reply: String,
    val time: Long,
    val status: ExchangeStatus?,
    val phone: Boolean,
    val steps: List<String> = emptyList(),
    val duration: Long = 0L
)

internal data class ChatThread(val id: String, val messages: List<ChatMessage>) {
    val title get() = messages.first().question
    val updated get() = messages.last().time
}

// One live phone owner. Stored messages are display data, never a queue of actions.
internal object ChatTasks {
    private const val MAX_THREADS = 60
    private const val MAX_MESSAGES = 40
    private const val MAX_STEPS = 32
    private val chats = mutableMapOf<String, ChatThread>()
    private var prefs: SharedPreferences? = null
    private var selected = UUID.randomUUID().toString()
    private var temporary = emptyList<ChatMessage>()
    private var current: ChatMessage? = null
    private var startedAt = 0L
    private var session = WeakReference<ModelSession>(null)
    private var access: ScreenAccess? = null
    private val recent = mutableMapOf<String, PreviousExchange>()
    private var currentSession = WeakReference<ModelSession>(null)
    private val listeners = mutableSetOf<() -> Unit>()
    private var stopped = ""

    var privateMode = false
        private set

    val active get() = current != null
    val messages get() = if (privateMode) temporary else chats[selected]?.messages.orEmpty()
    val pending get() = current
    val history get() = chats.values.sortedByDescending { it.updated }
    val elapsed get() = SystemClock.elapsedRealtime() - startedAt

    fun connect(context: Context) {
        stopped = context.getString(R.string.stopped)
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences("freedive.conversations", Context.MODE_PRIVATE)
        prefs = store
        for ((id, source) in store.all) {
            if (source !is String) continue
            runCatching {
                val rows = JSONArray(source)
                List(rows.length()) { index ->
                    val item = rows.getJSONObject(index)
                    val steps = item.getJSONArray("steps")
                    ChatMessage(item.getString("question"), item.getString("reply"), item.getLong("time"),
                        ExchangeStatus.valueOf(item.getString("status")), item.getBoolean("phone"),
                        List(steps.length()) { steps.getString(it) }, item.optLong("duration"))
                }
            }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { chats[id] = ChatThread(id, it) }
        }
    }

    fun observe(listener: () -> Unit) { listeners.add(listener) }
    fun remove(listener: () -> Unit) { listeners.remove(listener) }
    fun onConnectionChanged() = changed()
    private fun changed() = listeners.toList().forEach { it() }

    fun select(id: String? = null, privateChat: Boolean = false) {
        if (active || id != null && id !in chats) return
        if (privateMode) recent.remove(selected)
        temporary = emptyList()
        selected = id ?: UUID.randomUUID().toString()
        privateMode = privateChat
        changed()
    }

    fun delete(id: String) {
        if (active && selected == id) return
        chats.remove(id)
        recent.remove(id)
        prefs?.edit { remove(id) }
        if (selected == id) select() else changed()
    }

    // A provider switch retires all reusable context, including earlier in-memory conversations.
    private fun checkSession() {
        val model = ModelSession.current
        if (model !== session.get() || model == null || access != model.access) {
            recent.clear()
            session = WeakReference(model)
            access = model?.access
        }
    }

    private fun previous(phone: Boolean): PreviousExchange? {
        checkSession()
        if (messages.lastOrNull()?.phone != phone) return null
        return recent[selected]
    }

    fun phoneContext(): PreviousExchange? = previous(true)

    // Keep the interrupted request as context only. Never carry a target or an approval forward.
    fun interruptContext(status: ExchangeStatus): PreviousExchange? {
        val task = current ?: return null
        checkSession()
        val owner = currentSession.get() ?: return null
        if (owner !== ModelSession.current || owner.access != access || !safeText(task.question)) return null
        return phoneContext().followedBy(task.question, "", status)
    }
    fun chatContext(): PreviousExchange? = previous(false)

    fun start(context: Context, goal: String) {
        connect(context)
        cancel()
        checkSession()
        currentSession = WeakReference(ModelSession.current)
        startedAt = SystemClock.elapsedRealtime()
        current = ChatMessage(goal, "", System.currentTimeMillis(), null, true)
        changed()
    }

    fun step(text: String) {
        val task = current ?: return
        val detail = text.trim().replace('\n', ' ')
        if (!safeText(detail) || detail == task.steps.lastOrNull()) return
        current = task.copy(steps = (task.steps + detail).takeLast(MAX_STEPS))
        changed()
    }

    fun cancel() = finish(stopped, ExchangeStatus.INTERRUPTED)

    fun finish(message: String, status: ExchangeStatus) {
        val task = current ?: return
        current = null
        val owner = currentSession.get()
        save(task.copy(reply = message, status = status, duration = elapsed),
            owner === ModelSession.current && owner?.access == access)
    }

    fun chat(question: String, reply: String) =
        save(ChatMessage(question, reply, System.currentTimeMillis(), ExchangeStatus.REPLIED, false), true)

    private fun safeText(text: String) = text.isNotBlank() && text.length <= MAX_GOAL &&
        safeReplyText(text) && !wantsEmailDraft(text) && validPipGoal(text.replace('\n', ' '))

    private fun save(message: ChatMessage, sameSession: Boolean): Boolean {
        checkSession()
        val valid = safeText(message.question) && safeText(message.reply)
        if (valid && sameSession && ModelSession.current != null && message.status != ExchangeStatus.INTERRUPTED) {
            recent[selected] = previous(message.phone).followedBy(message.question, message.reply, checkNotNull(message.status))
        } else {
            recent.remove(selected)
        }
        if (privateMode) {
            temporary = (temporary + message).takeLast(MAX_MESSAGES)
        } else if (valid) {
            val thread = ChatThread(selected, (messages + message).takeLast(MAX_MESSAGES))
            chats[selected] = thread
            val rows = JSONArray()
            for (turn in thread.messages) {
                rows.put(JSONObject().put("question", turn.question).put("reply", turn.reply)
                    .put("time", turn.time).put("status", turn.status?.name).put("phone", turn.phone)
                    .put("steps", JSONArray(turn.steps)).put("duration", turn.duration))
            }
            prefs?.edit { putString(selected, rows.toString()) }
            if (chats.size > MAX_THREADS) delete(history.last { it.id != selected }.id)
        }
        changed()
        return privateMode || valid
    }
}

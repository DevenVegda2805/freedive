package dev.freedive

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.UUID

// Only skills written in this editor can contain free text.
internal data class PipSkill(
    val title: String,
    val steps: String,
    val enabled: Boolean = true,
    val id: String = UUID.randomUUID().toString()
) {
    fun valid() = title.length in 1..72 && steps.length in 1..800 && title.isNotBlank() && steps.isNotBlank() &&
        !title.contains('\n') && (title + "\n" + steps).lines().filterNot(String::isBlank).all {
            validPipGoal(it.trim()) && safeReplyText(it) && !privateControl(it)
        } && safeReplyText("$title $steps".replace('\n', ' '))

    private fun words(value: String) = value.lowercase().split(nonWord).filter { it.isNotBlank() }

    fun relevance(goal: String): Int {
        val tokens = words(title)
        if (tokens.isEmpty()) return 0
        val requested = words(goal).toSet()
        if (tokens.all { it in requested }) return tokens.size + 1
        val overlap = tokens.count { it in requested }
        return if (overlap >= 2 && overlap * 3 >= tokens.size * 2) overlap else 0
    }

    fun hint() = JSONObject().put("name", title).put("notes", steps)

    companion object {
        private val nonWord = Regex("""[^\p{L}\p{N}\p{M}]+""")
    }
}

// A step is scoped to an installed app version. No labels, goals, typed values or pixels.
internal data class PipRoute(
    val app: String,
    val version: Long,
    val from: String,
    val control: String,
    val to: String,
    val destination: String,
    val successes: Int = 0,
    val misses: Int = 0,
    val streak: Int = 0
) {
    val confirmed get() = streak >= 2

    fun sameStart(other: PipRoute) = app == other.app && version == other.version &&
        from == other.from && control == other.control

    fun json() = JSONObject().put("app", app).put("version", version).put("from", from)
        .put("control", control).put("to", to).put("destination", destination)
        .put("successes", successes).put("misses", misses).put("streak", streak)
}

internal object PipRoutes {
    // A single task can count at most once for an edge. A contrary observation retires the old hint.
    fun merge(routes: List<PipRoute>, observed: List<PipRoute>, verified: Boolean): List<PipRoute> {
        val updated = routes.toMutableList()
        for (step in observed.distinctBy { Triple(it.app, it.from, it.control) }) {
            val unique = observed.filter(step::sameStart).distinctBy { it.to }.size == 1
            val prior = updated.filter(step::sameStart)
            val additions = mutableListOf<PipRoute>()
            for (old in prior) {
                if (!unique || old.to != step.to) {
                    updated.remove(old)
                    additions.add(old.copy(streak = 0, misses = old.misses + 1))
                }
            }
            if (verified && unique && step.to != step.from) {
                val old = prior.singleOrNull { it.to == step.to } ?: step
                updated.remove(old)
                additions.add(old.copy(successes = old.successes + 1, streak = old.streak + 1))
            }
            updated.addAll(additions)
        }
        return updated.takeLast(96)
    }

    // Reuse the shortest verified route to each reachable view. Never replay these steps locally.
    fun paths(routes: List<PipRoute>, from: String, visible: Set<String>): List<List<PipRoute>> {
        val edges = routes.filter { it.confirmed }.groupBy { it.from }
        val seen = mutableSetOf(from)
        val queue = ArrayDeque<List<PipRoute>>()
        val result = mutableListOf<List<PipRoute>>()
        queue.addLast(emptyList())
        while (queue.isNotEmpty()) {
            val path = queue.removeFirst()
            val node = path.lastOrNull()?.to ?: from
            for (step in edges[node].orEmpty()) {
                if (path.isEmpty() && step.control !in visible || !seen.add(step.to)) continue
                val next = path + step
                result.add(next)
                if (next.size < 4) queue.addLast(next)
            }
        }
        return result
    }
}

internal class PipLibrary(context: Context) {
    private val store = context.getSharedPreferences("pip_skills", Context.MODE_PRIVATE)
    val revision get() = store.getLong("revision", 0L)
    var learning: Boolean
        get() = store.getBoolean("learning", false)
        set(value) = change { putBoolean("learning", value) }

    val skills get() = read("notes") { row ->
        PipSkill(row.getString("name"), row.getString("notes"), row.getBoolean("enabled"), row.getString("id"))
    }

    val routes get() = steps("routes")
    val draft get() = steps("draft")
    val pausedApps get() = store.getStringSet("paused", null).orEmpty()

    private fun steps(key: String) = read(key) { row ->
        PipRoute(row.getString("app"), row.getLong("version"), row.getString("from"), row.getString("control"),
            row.getString("to"), row.getString("destination"), row.getInt("successes"), row.getInt("misses"),
            row.getInt("streak"))
    }

    private fun <T> read(key: String, decode: (JSONObject) -> T): List<T> {
        val saved = store.getString(key, null) ?: return emptyList()
        return try {
            val data = JSONArray(saved)
            List(data.length()) { decode(data.getJSONObject(it)) }
        } catch (_: org.json.JSONException) {
            emptyList()
        }
    }

    private fun change(update: android.content.SharedPreferences.Editor.() -> Unit) {
        val next = revision + 1
        store.edit {
            update()
            putLong("revision", next)
        }
        ModelSession.current?.let { ControlService.connected?.revokeSession(it) }
    }

    fun replace(skills: List<PipSkill>, reviewed: Boolean = false) = change {
        putString("notes", JSONArray(skills.map { it.hint().put("id", it.id).put("enabled", it.enabled) }).toString())
        if (reviewed) remove("draft")
    }

    fun allowRoutes(app: String, enabled: Boolean) = change {
        putStringSet("paused", if (enabled) pausedApps - app else pausedApps + app)
    }

    fun forgetRoutes(app: String) = change {
        putString("routes", JSONArray(routes.filterNot { it.app == app }.map(PipRoute::json)).toString())
        if (draft.any { it.app == app }) remove("draft")
    }

    fun suggest(observed: List<PipRoute>) {
        val steps = observed.filter { it.from != it.to }.take(8)
        if (steps.isEmpty() || draft.isNotEmpty()) return
        store.edit { putString("draft", JSONArray(steps.map(PipRoute::json)).toString()) }
    }

    fun discard() = change { remove("draft") }

    fun record(observed: List<PipRoute>, verified: Boolean) {
        val next = PipRoutes.merge(routes, observed, verified)
        store.edit { putString("routes", JSONArray(next.map(PipRoute::json)).toString()) }
    }

    fun clear() {
        revoke()
        change { clear() }
    }

    fun share(model: ModelSession, allow: Boolean) {
        if (model !== ModelSession.current) return
        permitted = if (allow && model.access != ScreenAccess.GOAL) WeakReference(model) else null
        change { }
    }

    companion object {
        // The same endpoint can serve another account. Sharing lasts only for this model session.
        @Volatile private var permitted: WeakReference<ModelSession>? = null
        @Volatile private var lesson: WeakReference<ModelSession>? = null
        private var expires = 0L

        fun teach(model: ModelSession, enable: Boolean) {
            if (model !== ModelSession.current) return
            expires = SystemClock.elapsedRealtime() + 5 * 60_000L
            lesson = if (enable && model.access != ScreenAccess.GOAL) WeakReference(model) else null
        }

        fun teaching(model: ModelSession) = lesson?.get() === model && SystemClock.elapsedRealtime() < expires

        fun takeLesson(model: ModelSession, eligible: Boolean): Boolean {
            val active = eligible && teaching(model)
            lesson = null
            return active
        }

        fun revoke() {
            permitted = null
            lesson = null
        }

        fun sharedWith(model: ModelSession?) = model != null && ModelSession.current === model &&
            permitted?.get() === model && model.access != ScreenAccess.GOAL
    }
}

package dev.freedive

import android.os.Handler
import android.os.Looper
import android.os.SystemClock.elapsedRealtime
import org.json.JSONObject

// Only the same finalized request can use the work done while speech was still arriving.
internal class PreparedStep(private val turn: AgentTurn) {
    @Volatile var result: PlannerResult? = null

    fun matches(goal: String) = goal == turn.goal

    fun take(final: AgentTurn): PlannerResult? {
        if (!matches(final.goal) || final.progressed || final.feedback != null) return null
        val app = turn.requestedLaunch()
        if (app != null && app == final.requestedLaunch() ||
            turn.requestedSearch() != null && final.requestedSearch() == turn.requestedSearch()) return result
        return null
    }
}

// The mic and the run share one connection. Follow only the accepted foreground window.
internal class LiveFeed(
    private val service: ControlService,
    private val model: ModelSession,
    val channel: RealtimeChannel,
    private val lost: () -> Unit
) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private val images = service.agentVision
    @Volatile private var generation = 0
    private var window: Int? = null
    private var reading = false
    private var dirty = false
    private var lastFrame = 0L
    private var lastRead = 0L
    private var lastText: String? = null
    private var lastImage: String? = null
    private var transcript: String? = null
    private var latest: AgentScreen? = null
    var directory: List<LaunchableApp>? = null
        private set
    var prepared: PreparedStep? = null
        private set
    private var editors: List<Int>? = null
    private val capture = Runnable { capture() }
    private var prepare: Runnable? = null

    private fun valid(token: Int) = generation == token && ModelSession.current === model &&
        service.agentLive && service.agentVision == images

    fun follow(id: Int?) {
        if (id == window) return
        generation++
        main.removeCallbacks(capture)
        window = id
        lastText = null
        latest = null
        lastImage = null
        editors = null
        dirty = false
        reading = false
        if (id != null) main.post(capture)
    }

    fun listen(id: Int) {
        follow(id)
        val token = generation
        service.requests.execute {
            val apps = runCatching { AppDirectory(service).entries() }.getOrNull()
            main.post { if (valid(token)) directory = apps }
        }
    }

    fun speech(text: String) {
        prepare?.let(main::removeCallbacks)
        transcript = null
        if (window == null || !valid(generation) || !validAgentGoal(text) ||
            privateAnswer.containsMatchIn(text) || wantsEmailDraft(text)) return
        if (lastText == null) transcript = text else channel.speech(text)
        if (prepared != null || !service.quickNavigation) return
        val token = generation
        val job = Runnable {
            val screen = latest ?: return@Runnable
            if (!valid(token) || service.tree.activeWindowId() != window) return@Runnable
            val names = directory.orEmpty().namedApps(service, text)
            val turn = AgentTurn(text, screen, emptyList(), names)
            if (turn.requestedLaunch() == null && turn.requestedSearch() == null) return@Runnable
            val step = PreparedStep(turn)
            prepared = step
            service.requests.execute {
                if (valid(token)) step.result = channel.next(turn)
            }
        }
        prepare = job
        // Trailing words often change a bare launch into a navigation request.
        main.postDelayed(job, if (text.requestClauses().size == 1) 720 else 450)
    }

    fun changed(id: Int) {
        if (window != id) return
        if (reading) dirty = true else schedule(90)
    }

    private fun schedule(interval: Long) {
        main.removeCallbacks(capture)
        main.postDelayed(capture, (lastRead + interval - elapsedRealtime()).coerceAtLeast(0L))
    }

    private fun capture() {
        val id = window ?: return
        val token = generation
        if (!valid(token) || service.tree.activeWindowId() != id) return lost()
        lastRead = elapsedRealtime()
        reading = true
        dirty = false
        service.reads.execute {
            if (!valid(token)) return@execute
            val source = service.tree.selectionSource()?.takeIf { it.windowId == id }
            val screen = source?.let { service.tree.agentSnapshot(it) { valid(token) } }
            val view = screen?.takeUnless { it.requiresPerson() }?.forAgent(service.appLabel(screen.packageName))
            val text = view?.let { JSONObject().put("app", it.app).put("screen", it.rows()).toString() }
            main.post {
                if (generation != token) return@post
                if (source == null || view == null || text == null || !valid(token) ||
                    service.tree.activeWindowId() != id || editors?.let { it != view.source.editorSizes } == true) {
                    return@post lost()
                }
                editors = view.source.editorSizes
                latest = view
                if (lastText != text) {
                    channel.screen(text, null)
                    lastText = text
                    lastImage = null
                }
                transcript?.let(channel::speech)
                transcript = null
                if (images && view.source.visionSafe && elapsedRealtime() - lastFrame >= 600) {
                    lastFrame = elapsedRealtime()
                    picture(token, source, view, text)
                } else ready()
            }
        }
    }

    private fun picture(token: Int, source: SelectionSource, view: AgentScreen, text: String) {
        service.agentImage(source) { image ->
            if (token != generation) return@agentImage
            if (image == null || lastImage == image) return@agentImage ready()
            service.reads.execute {
                val after = service.tree.agentSnapshot(source) { valid(token) }
                main.post {
                    if (token != generation) return@post
                    if (after == null || after.requiresPerson() || !valid(token) ||
                        service.tree.activeWindowId() != source.windowId) return@post lost()
                    if (view.canShareImage(after)) {
                        channel.screen(text, image)
                        lastImage = image
                    }
                    ready()
                }
            }
        }
    }

    private fun ready() {
        reading = false
        schedule(if (dirty) 90 else 650)
    }

    override fun close() {
        follow(null)
        transcript = null
        main.removeCallbacksAndMessages(null)
    }
}

internal fun ControlService.appLabel(pkg: String) = runCatching {
    @Suppress("DEPRECATION")
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault("Current app")

internal fun List<LaunchableApp>.namedApps(service: ControlService, goal: String) =
    asSequence().filter { goal.mentions(it.label) && controlApp(it.packageName, service.packageName) }
        .map { it.label }.distinct().take(12).toList()

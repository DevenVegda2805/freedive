package dev.freedive

import android.os.Handler
import android.os.Looper
import android.os.SystemClock.elapsedRealtime
import android.os.SystemClock.uptimeMillis
import java.util.concurrent.atomic.AtomicBoolean

private const val STABLE_SPEECH_MS = 240L
private const val EVENT_INTERVAL_MS = 90L

// Keep a fallback for apps that update pixels without accessibility events.
internal class ObservationPacing {
    private var unchanged = 0

    fun interval(changed: Boolean): Long {
        unchanged = if (changed) 0 else (unchanged + 1).coerceAtMost(3)
        return (CAPTURE_INTERVAL_MS shl unchanged).coerceAtMost(2400L)
    }
}

// Prediction and submission run on the same serial executor.
internal class PreparedStep(goal: String, private val client: PlannerClient? = null) {
    val turn = AgentTurn(goal, null, emptyList(), emptyList())
    @Volatile var result: PlannerResult? = null
    private val retired = AtomicBoolean()

    fun matches(goal: String) = !retired.get() && goal == turn.goal
    fun accepts(final: AgentTurn) = !retired.get() && final == turn
    fun take(final: AgentTurn): PlannerResult? =
        if (accepts(final) && retired.compareAndSet(false, true)) result else null

    fun cancel() {
        retired.set(true)
        client?.cancel()
    }
}

internal class ListeningState(
    val channel: RealtimeChannel?,
    val prepared: PreparedStep? = null
) {
    fun cancel() {
        prepared?.cancel()
        channel?.close()
    }
}

// The mic and the run share one connection. Follow only the accepted foreground window.
internal class LiveFeed(
    private val service: ControlService,
    private val model: ModelSession,
    val channel: RealtimeChannel?,
    private val lost: () -> Unit,
    private val task: Boolean = false,
    private val observationChanged: ((AgentScreen, ScreenFrame?, String?) -> Unit)? = null
) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private val images = service.agentVision
    @Volatile private var generation = 0
    private var window: Int? = null
    private var reading = false
    private var dirty = false
    private var eventInterval = EVENT_INTERVAL_MS
    private val pacing = ObservationPacing()
    private var lastRead = 0L
    private var lastText: String? = null
    private var lastView: AgentScreen? = null
    val thumbnails = ThumbnailCache()
    private var frame: ScreenFrame? = null
    private var awaitingMatch: ScreenFrame? = null
    private var invalidated = false
    private var partial: String? = null
    private var prepared: PreparedStep? = null
    private var editors: List<Int>? = null
    private val capture = Runnable { capture() }
    private val prepare = Runnable { prepareStep() }

    private fun valid(token: Int) = generation == token && ModelSession.current === model &&
        service.agentVision == images && service.agentScreenAccess && when {
            channel != null -> channel.available && service.agentLive
            task -> images
            else -> service.earlyPlanning
        }

    fun frameFor(view: AgentScreen): ScreenFrame? {
        if (invalidated || !valid(generation) || window != view.source.windowId) return null
        return frame?.takeIf { it.forScreen(view.source, elapsedRealtime()) != null }
    }

    fun follow(id: Int?) {
        if (id == window) return
        // The connection can outlive this observation, including during a slow upgrade.
        if (window != null) {
            channel?.discardPendingScreen()
            thumbnails.latest = null
        }
        generation++
        main.removeCallbacks(capture)
        main.removeCallbacks(prepare)
        window = id
        lastText = null
        partial = null
        frame = null
        awaitingMatch = null
        invalidated = false
        lastView = null
        editors = null
        dirty = false
        eventInterval = EVENT_INTERVAL_MS
        reading = false
        if (id != null) main.post(capture)
    }

    // Publish a checked image once. Live retries can reference it after verifying the same screen.
    fun observed(view: AgentScreen, checked: ScreenFrame, text: String?) {
        if (!valid(generation) || checked.forScreen(view.source, elapsedRealtime()) == null) return
        follow(view.source.windowId)
        lastRead = elapsedRealtime()
        frame = checked
        awaitingMatch = null
        invalidated = false
        editors = view.source.editorSizes
        lastView = view
        lastText = text
        if (text != null) channel?.screen(text, checked)
        ready(changed = true)
    }

    fun listen(id: Int) {
        follow(id)
        val token = generation
        // Stop listening even when the next idle capture is seconds away.
        channel?.onListeningLoss {
            main.post {
                if (token == generation) {
                    follow(null)
                    lost()
                }
            }
        }
    }

    fun speech(text: String) {
        if (text == partial) return
        main.removeCallbacks(prepare)
        partial = text.takeIf {
            window != null && valid(generation) && validAgentGoal(it) &&
                !privateAnswer.containsMatchIn(it) && !wantsEmailDraft(it)
        }
        prepared?.let { step ->
            step.cancel()
            channel?.withdraw(step.turn)
        }
        if (editors != null) channel?.speech(partial)
        if (partial != null && prepared == null && service.quickNavigation) main.postDelayed(prepare, STABLE_SPEECH_MS)
    }

    private fun prepareStep() {
        val text = partial ?: return
        val token = generation
        if (!valid(token) || !service.quickNavigation || service.tree.activeWindowId() != window) return
        val client = if (channel == null) model.predictionClient() ?: return else null
        val step = PreparedStep(text, client)
        prepared = step
        service.requests.execute {
            if (!valid(token) || !step.accepts(step.turn)) return@execute
            step.result = channel?.next(step.turn, prediction = step) ?: client?.next(step.turn)
        }
    }

    private fun invalidate() {
        invalidated = true
        channel?.discardPendingScreen()
    }

    fun changed(id: Int, repeated: Boolean = false) {
        if (window != id) return
        invalidate()
        // Keep a pixel check even when repeated notifications have identical controls.
        eventInterval = if (repeated && task && channel == null) 2 * CAPTURE_INTERVAL_MS else EVENT_INTERVAL_MS
        if (reading) dirty = true else {
            schedule(eventInterval, captureWait(id))
        }
    }

    private fun captureWait(id: Int) = if (images && (task || channel != null))
        service.captureInterval.remaining(id, uptimeMillis()) else 0L

    private fun schedule(interval: Long, wait: Long = 0) {
        main.removeCallbacks(capture)
        main.postDelayed(capture, (lastRead + interval - elapsedRealtime()).coerceAtLeast(wait))
    }

    private fun capture() {
        val id = window ?: return
        val token = generation
        if (!valid(token) || service.tree.activeWindowId() != id) return lost()
        lastRead = elapsedRealtime()
        reading = true
        dirty = false
        val previous = lastView
        val previousText = lastText
        service.reads.execute {
            if (!valid(token)) {
                main.post { if (generation == token) lost() }
                return@execute
            }
            val source = service.tree.sessionSource()?.takeIf { it.windowId == id }
            val screen = source?.let { service.tree.agentObservation(it) { valid(token) }?.screen }
            val view = when {
                screen == null || screen.requiresPerson() -> null
                screen == previous?.source -> previous
                previous != null -> previous.refreshed(screen)
                else -> screen.forAgent(service.appLabel(screen.packageName))
            }
            val changed = view !== previous
            val text = if (channel == null) null else if (changed) view?.liveContext() else previousText
            main.post {
                if (generation != token) return@post
                if (source == null || !valid(token) || service.tree.activeWindowId() != id) return@post lost()
                // The first snapshot can be late. No screen data leaves until it passes the checks.
                if (screen == null && editors == null) return@post ready()
                if (view == null || previous?.source?.sameApp(view.source) == false ||
                    editors?.let { it != view.source.editorSizes } == true) {
                    return@post lost()
                }
                val capture = images && (task || channel != null) && view.source.visionSafe
                if (dirty && (task || !capture)) {
                    // Identical rows can keep sending events while the pixels underneath change.
                    if (capture && !changed && frame != null && observationChanged != null) {
                        return@post picture(token, source, view, null, changed = false)
                    }
                    return@post ready()
                }
                if (editors == null) partial?.let { channel?.speech(it) }
                editors = view.source.editorSizes
                lastView = view
                if (changed) invalidate()
                // Let a changed label retire the task before a redundant capture uses Android's quota.
                if (capture && channel == null && changed && previous != null && !previous.sameRows(view)) {
                    observationChanged?.invoke(view, null, null)
                    if (token != generation) return@post
                }
                // A protected window must not fall back to a text upload on the side channel.
                if (!capture && text != null) channel?.screen(text, null)
                lastText = text
                if (!view.source.visionSafe) {
                    frame = null
                    awaitingMatch = null
                    thumbnails.latest = null
                }
                if (capture) picture(token, source, view, text, changed) else ready(changed)
            }
        }
    }

    private fun picture(token: Int, source: SelectionSource, view: AgentScreen, text: String?, changed: Boolean) {
        val remaining = service.captureInterval.remaining(source.windowId, uptimeMillis())
        if (remaining > 0) {
            reading = false
            return schedule(0, remaining)
        }
        service.agentImage(view.source, { valid(token) }, cache = thumbnails, denied = {
            if (generation == token) lost()
        }) { image ->
            if (token != generation) return@agentImage
            if (!valid(token)) return@agentImage lost()
            val candidate = awaitingMatch
            awaitingMatch = null
            if (image == null || dirty && task && (observationChanged == null || frame == null || frame?.image == image.image)) {
                // Do not reuse stale pixels. Keep the last published frame for change detection.
                invalidate()
                return@agentImage ready(changed)
            }
            service.reads.execute {
                val result = service.tree.agentObservation(source) { valid(token) }
                main.post {
                    if (token != generation) return@post
                    val after = result?.screen ?: return@post lost()
                    if (!view.source.canRefresh(after) || !valid(token) ||
                        service.tree.activeWindowId() != source.windowId) return@post lost()
                    if (result.retried || image.forScreen(after, elapsedRealtime()) == null) {
                        invalidate()
                        if (!after.visionSafe) frame = null
                        return@post ready(changed || view.source != after)
                    }
                    val previous = frame
                    val updated = previous?.image != image.image
                    if (dirty && task) {
                        // An interrupted capture can retire a stale decision, never supply the next image.
                        invalidate()
                        if (updated && previous != null) observationChanged?.invoke(view, null, null)
                        if (token == generation) ready(changed || updated)
                        return@post
                    }
                    if (dirty) {
                        // Listening can publish two matching reads under event noise. Never reuse them for actions.
                        awaitingMatch = image
                        if (candidate == null || image.capturedAt - candidate.capturedAt !in 1..3 * CAPTURE_INTERVAL_MS ||
                            candidate.source != image.source || candidate.image != image.image) return@post ready(changed)
                    }
                    frame = image
                    invalidated = dirty
                    if (updated && previous != null) observationChanged?.invoke(view, image, text)
                    if (token != generation) return@post
                    if (text != null) channel?.screen(text, image)
                    ready(changed || updated || view.source != after)
                }
            }
        }
    }

    private fun ready(changed: Boolean = false) {
        reading = false
        if (dirty) window?.let { schedule(eventInterval, captureWait(it)) }
        else schedule(pacing.interval(changed))
    }

    override fun close() {
        if (!task) channel?.onListeningLoss(null)
        thumbnails.latest = null
        follow(null)
        main.removeCallbacksAndMessages(null)
    }

    fun finish(goal: String?): ListeningState? {
        val step = prepared
        val next = when {
            goal == null || !valid(generation) -> null
            step == null || step.matches(goal) -> ListeningState(channel, step)
            // A completed turn has no pending events. Only reuse the connection.
            step.result != null && channel?.available == true -> ListeningState(channel)
            else -> null
        }
        if (partial != goal) next?.channel?.speech(null)
        close()
        if (step !== next?.prepared) step?.cancel()
        if (next == null) channel?.close()
        return next
    }
}

internal fun ControlService.appLabel(pkg: String) = runCatching {
    @Suppress("DEPRECATION")
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault("Current app")

internal fun List<LaunchableApp>.namedApps(service: ControlService, goal: String): List<String> {
    val names = goal.withoutSearchVerb()
    return asSequence().filter { names.supplies(it.label) && controlApp(it.packageName, service.packageName) }
        .map { it.label }.distinct().take(12).toList()
}

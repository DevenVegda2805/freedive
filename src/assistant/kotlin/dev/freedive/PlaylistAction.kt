package dev.freedive

import android.app.DirectAction
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSession.ActivityId

internal const val PLAYLIST_PACKAGE = "dev.freedive.playlist"
private const val OPEN = "$PLAYLIST_PACKAGE.OPEN_WEEKEND"
private const val BACK = "$PLAYLIST_PACKAGE.BACK"

internal data class PlaylistTarget(val activity: ActivityId, val revision: String) {
    fun matches(data: Bundle?) = data?.getString("item") == "weekend" && data.getString("revision") == revision

    fun matchingAction(actions: List<DirectAction>, id: String = OPEN): DirectAction? =
        actions.singleOrNull { it.id == id }?.takeIf { matches(it.extras) }

    fun arguments() = Bundle().apply {
        putString("item", "weekend")
        putString("revision", revision)
    }
}

// Only the playlist fixture can supply an executable target.
internal class PlaylistAction(
    private val session: VoiceInteractionSession,
    private val isCurrent: (PlaylistTarget) -> Boolean,
    private val display: (Int, Stage) -> Unit
) {
    enum class Stage { WORKING, PREVIEW, FINISHED }

    private val handler = Handler(Looper.getMainLooper())
    private var pending: Pair<String, PlaylistTarget>? = null
    private var work: CancellationSignal? = null
    var dispatched = false
        private set

    fun cancel() {
        pending = null
        val old = work
        work = null
        dispatched = false
        handler.removeCallbacksAndMessages(null)
        old?.cancel()
    }

    private fun end(message: Int) {
        cancel()
        display(message, Stage.FINISHED)
    }

    private fun failed() {
        end(if (dispatched) R.string.playlist_unverified
            else R.string.playlist_unavailable)
    }

    fun preview(command: String, target: PlaylistTarget) {
        cancel()
        display(R.string.playlist_checking, Stage.WORKING)
        query(target, OPEN) {
            cancel()
            pending = command to target
            display(R.string.playlist_approval, Stage.PREVIEW)
        }
    }

    fun confirm(command: String) {
        val approval = pending
        cancel()
        if (approval == null || approval.first != command) return end(R.string.playlist_expired)
        val target = approval.second
        display(R.string.weekend_checking, Stage.WORKING)
        query(target, OPEN) { action ->
            dispatched = true
            display(R.string.weekend_opening, Stage.WORKING)
            request(target) { signal ->
                session.performDirectAction(action, target.arguments(), signal, session.context.mainExecutor) { result ->
                    receive(target, signal) {
                        if (!target.matches(result) || !result.getBoolean("accepted")) return@receive failed()
                        // Only the rendered detail offers Back for this exact revision.
                        query(target, BACK) { end(R.string.weekend_verified) }
                    }
                }
            }
        }
    }

    private fun query(target: PlaylistTarget, id: String, found: (DirectAction) -> Unit) {
        request(target) { signal ->
            session.requestDirectActions(target.activity, signal, session.context.mainExecutor) { actions ->
                receive(target, signal) {
                    val action = target.matchingAction(actions, id)
                    if (action == null) failed() else found(action)
                }
            }
        }
    }

    private fun request(target: PlaylistTarget, start: (CancellationSignal) -> Unit) {
        if (!isCurrent(target)) return failed()
        val signal = CancellationSignal()
        work = signal
        handler.postDelayed({ if (work === signal) failed() }, 3000)
        try {
            start(signal)
        } catch (_: RuntimeException) {
            failed()
        }
    }

    private fun receive(target: PlaylistTarget, signal: CancellationSignal, consume: () -> Unit) {
        if (work !== signal) return
        work = null
        handler.removeCallbacksAndMessages(null)
        if (!isCurrent(target)) return failed()
        try {
            consume()
        } catch (_: RuntimeException) {
            failed()
        }
    }
}

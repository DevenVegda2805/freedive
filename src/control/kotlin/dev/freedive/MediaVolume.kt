package dev.freedive

import android.content.Context
import android.media.AudioManager
import android.media.MediaRouter
import android.media.MediaRouter.RouteInfo

internal enum class VolumeStep(val amount: Int) { DOWN(-1), UP(1) }

private const val MEDIA = "(?:the |my )?(?:media |playback )?volume"
private val volumeRequest = Regex(
    """(?:(?:could|can|would) you )?(?:please )?(?:(?:turn|move) $MEDIA (up|down)|(?:turn (up|down)|(raise|increase|lower|decrease|reduce)) $MEDIA)(?: (?:a little(?: bit)?|a bit|slightly|one (?:step|notch)|by one (?:step|notch)))?(?: please)?[.!?]?""" +
        """|请?(?:把)?(?:媒体)?音量(调高|调低|调大|调小)(?:一点|一格)?[。！]?""", RegexOption.IGNORE_CASE
)

// Match the entire request. Never reinterpret a call, alarm or requested level.
internal fun String.requestedVolume(): VolumeStep? {
    val match = volumeRequest.matchEntire(this) ?: return null
    return when (match.groupValues.drop(1).singleOrNull { it.isNotEmpty() }?.lowercase()) {
        "up", "increase", "raise", "调高", "调大" -> VolumeStep.UP
        "down", "decrease", "lower", "reduce", "调低", "调小" -> VolumeStep.DOWN
        else -> null
    }
}

internal data class MediaLevel(
    private val route: RouteInfo, val index: Int, val max: Int, private val output: Int
) {
    fun next(step: VolumeStep) = (index + step.amount).takeIf { it in 0..max }

    fun adjust(context: Context, step: VolumeStep): Boolean {
        if (next(step) == null || current(context) != this) return false
        PipTiming.mark("volume_dispatch")
        route.requestUpdateVolume(step.amount)
        return true
    }

    companion object {
        fun current(context: Context): MediaLevel? {
            val router = context.getSystemService(MediaRouter::class.java)
            val audio = context.getSystemService(AudioManager::class.java)
            val route = router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO) ?: return null
            if (!route.isEnabled || route.group != null || route.playbackType != RouteInfo.PLAYBACK_TYPE_LOCAL ||
                route.playbackStream != AudioManager.STREAM_MUSIC ||
                route.volumeHandling != RouteInfo.PLAYBACK_VOLUME_VARIABLE ||
                audio.mode != AudioManager.MODE_NORMAL || audio.isVolumeFixed || !audio.isMusicActive) return null
            val level = route.volume
            if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != level) return null
            return MediaLevel(route, level, route.volumeMax, route.deviceType)
        }
    }
}

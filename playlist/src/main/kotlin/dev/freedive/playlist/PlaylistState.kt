package dev.freedive.playlist

import java.util.UUID

internal const val OPEN = "dev.freedive.playlist.OPEN_WEEKEND"
internal const val BACK = "dev.freedive.playlist.BACK"
internal const val WEEKEND = "weekend"

internal data class PlaylistState(
    val duplicate: Boolean = false,
    val remixed: Boolean = false,
    val detail: Boolean = false,
    val revision: String = UUID.randomUUID().toString()
) {
    fun action(available: Boolean): String? = when {
        !available || duplicate -> null
        detail -> BACK
        else -> OPEN
    }

    fun perform(id: String, item: String?, token: String?, available: Boolean): PlaylistState? {
        if (id != action(available) || item != WEEKEND || token != revision) return null
        // The detail keeps the opening revision so a separate query can identify it.
        return if (detail) PlaylistState(remixed = remixed) else copy(detail = true)
    }

    fun toggleDuplicate() = PlaylistState(duplicate = !duplicate, remixed = remixed)

    fun replace() = PlaylistState(remixed = !remixed)

    fun invalidate() = copy(revision = UUID.randomUUID().toString())
}

package dev.freedive.playlist

import java.util.UUID

internal const val OPEN = "dev.freedive.playlist.OPEN_WEEKEND"
internal const val BACK = "dev.freedive.playlist.BACK"
internal const val WEEKEND = "weekend"

internal enum class Page { LIBRARY, DETAIL, SEARCH }

internal data class PlaylistState(
    val duplicate: Boolean = false,
    val remixed: Boolean = false,
    private val page: Page = Page.LIBRARY,
    val revision: String = UUID.randomUUID().toString()
) {
    val library get() = page == Page.LIBRARY
    val detail get() = page == Page.DETAIL
    val searching get() = page == Page.SEARCH

    fun action(available: Boolean): String? = when {
        !available || duplicate || searching -> null
        detail -> BACK
        else -> OPEN
    }

    fun perform(id: String, item: String?, token: String?, available: Boolean): PlaylistState? {
        if (id != action(available) || item != WEEKEND || token != revision) return null
        // The detail keeps the opening revision so a separate query can identify it.
        return if (detail) backToList() else copy(page = Page.DETAIL)
    }

    fun search() = if (library && !duplicate) PlaylistState(remixed = remixed, page = Page.SEARCH) else this

    fun backToList() = PlaylistState(remixed = remixed)

    fun toggleDuplicate() = PlaylistState(duplicate = !duplicate, remixed = remixed)

    fun replace() = PlaylistState(remixed = !remixed)

    fun invalidate() = copy(revision = UUID.randomUUID().toString())
}

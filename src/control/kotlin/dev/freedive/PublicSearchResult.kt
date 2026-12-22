package dev.freedive

private val sameIn = Regex(
    """(?:please )?(?:do (?:the )?same(?: thing| search)?|repeat (?:that|it|the search)) (?:in|on|using) (.+?)[.!]?""",
    RegexOption.IGNORE_CASE
)

private fun String.site() = SearchSite.entries.singleOrNull { it.label.equals(trimEnd('.', '!'), true) }

internal fun String.repeatDestination(previous: PublicSearchResult?): String? =
    sameIn.matchEntire(this)?.groupValues?.get(1) ?: takeIf { previous?.asking == true && site() != null }

// Only an explicit public search can supply a topic. Never take it from a screen or an answer.
internal fun String.publicRequest(): WebSearch? {
    val words = trimEnd('.', '!', '。', '！')
    val search = webSearch(words, requireSite = true) ?: return null
    return search.takeIf { validAgentGoal(words) && it.agentDecision(words) == Decision.DIRECT }
}

internal class PublicSearchResult private constructor(
    private val origin: SelectionSource, private val result: PendingSearch, val asking: Boolean
) {
    fun changedApp(packageName: String) = origin.packageName != packageName

    fun stillVisible(current: SelectionSource, page: AgentScreen) =
        current == origin && page.source.windowId == current.windowId &&
            result.verifiedOn(page) && !page.emptyResults()

    fun ask() = PublicSearchResult(origin, result, true)

    fun repeatIn(name: String): WebSearch? {
        val site = name.site() ?: return null
        val request = result.web ?: return null
        return request.copy(site = site).takeIf { site != request.site && it.agentDecision(it.command) == Decision.DIRECT }
    }

    companion object {
        fun verified(goal: String, pending: PendingSearch, page: AgentScreen): PublicSearchResult? {
            val web = pending.web ?: return null
            if (web.query != pending.query || goal.publicRequest() != web ||
                !pending.verifiedOn(page) || page.emptyResults()) return null
            return PublicSearchResult(SelectionSource(page.source.windowId, pending.packageName), pending, false)
        }
    }
}

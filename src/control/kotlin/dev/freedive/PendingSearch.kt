package dev.freedive

internal fun AgentScreen.emptySearchField(): AgentItem? {
    if (source.editorSizes.singleOrNull() != 0 || source.requiresPerson()) return null
    val editor = source.targets.singleOrNull { it.editor } ?: return null
    if (!editor.editable || !editor.isSearchControl() || editor.hasDetails ||
        editor.caption != null || editor.listRow != null) return null
    return items.singleOrNull { it.target == editor }
}

internal data class PendingSearch(
    val packageName: String,
    val query: String,
    val web: WebSearch? = null,
    val input: Input = Input.INTENT,
    val resultsOnly: Boolean = false,
    val receiptOnly: Boolean = false,
    private val loadingWindow: Int? = null,
    private val emptyScope: String? = null,
    private val alternative: Location? = null,
    // Copies track the same search through editing, submission and loading.
    val receipt: Any = Any()
) {
    enum class Input { INTENT, MISSING, TYPED, SUBMITTED }
    internal data class Location(val label: String, val window: Int)

    fun assessScope(page: AgentScreen): PendingSearch {
        if (input != Input.SUBMITTED || web != null || page.source.packageName != packageName ||
            page.source.requiresPerson() || emptyScope != null) return this
        val scope = page.emptyCollection() ?: return this
        // Leaving an empty collection also leaves its submitted query behind.
        return copy(input = Input.MISSING, emptyScope = scope)
    }

    fun scopedMiss(page: AgentScreen?) = emptyScope != null && page?.source?.packageName == packageName

    fun constrainedBy(goal: String) = alternative != null || emptyScope?.let(goal::supplies) == true

    // Require the reviewed location in both the chooser and the new page's own headings.
    fun afterTap(before: AgentScreen, target: ControlTarget, after: AgentScreen): PendingSearch {
        val previous = emptyScope ?: return this
        if (alternative != null || !scopedMiss(before) || before.source.requiresPerson() ||
            before.source.windowId != after.source.windowId ||
            after.source.packageName != packageName || after.source.requiresPerson() ||
            target.label.equals(previous, true) || !target.label.safeActionLabel() || target.isSearchControl() ||
            !target.clickable || target.editor || target.checked != null || !target.available ||
            before.allRows.singleOrNull { it.label.equals(target.label, true) }?.target != target ||
            before.items.none { it.label.equals(previous, true) }) return this
        val titles = after.items.filter { !it.target.actionable && !it.target.editor && it.target.caption == null }
        if (titles.none { it.label.equals(target.label, true) } ||
            titles.none { it.label.endsWith(" " + target.label, true) } ||
            titles.any { it.label.equals(previous, true) }) return this
        return copy(emptyScope = null, alternative = Location(target.label, after.source.windowId))
    }

    fun secondSearch(page: AgentScreen?, action: AgentAction): Boolean {
        val location = alternative ?: return false
        if (emptyScope != null || page?.source?.windowId != location.window || page.source.packageName != packageName) return false
        return when (action) {
            is AgentAction.Type -> input == Input.MISSING && query == action.text &&
                page.item(action.id)?.target?.isSearchControl() == true
            AgentAction.Submit -> input == Input.TYPED
            else -> false
        }
    }

    fun recovery(page: AgentScreen?): String? {
        if (!scopedMiss(page)) return null
        return if (page?.emptyResults() == true) {
            """No matches in this collection. Tap the visible back control to leave this search and check for a broader collection in the same app. Do not open another app or repeat this search here."""
        } else {
            """The last collection had no matches. Look for a broader collection within this app using visible navigation. Avoid the previous location and keep the original query. Do not launch the app again."""
        }
    }

    fun observe(screen: AgentScreen): PendingSearch {
        if (input != Input.INTENT || screen.source.packageName != packageName ||
            screen.source.requiresPerson() || !screen.showsQuery(query)) return this
        if (screen.source.targets.any { it.scrollable }) return this
        return copy(loadingWindow = screen.source.windowId)
    }

    fun verifiedOn(screen: AgentScreen?) = input != Input.MISSING && screen != null &&
        screen.source.packageName == packageName && screen.hasSearchResult(query, entered = input == Input.TYPED || input == Input.SUBMITTED,
            listAppeared = loadingWindow == screen.source.windowId)

    // Android opened the named app without a search handler. Nothing has been submitted.
    fun nextControl(page: AgentScreen, progress: AgentProgress, namedApps: List<String>, justOpened: Boolean): AgentAction? {
        val source = page.source
        if (emptyScope != null || input != Input.MISSING || web != null || source.packageName != packageName || source.requiresPerson() ||
            alternative != null && source.windowId != alternative.window ||
            !query.equals(progress.focusedQuery(null), true) ||
            progress.searchDestination(page.app, query, namedApps) != Decision.DIRECT) return null
        if (source.editorSizes.isNotEmpty()) {
            val field = page.emptySearchField() ?: return null
            return AgentAction.Type(field.id, query, submit = true)
        }
        if (!justOpened && (alternative == null || page.items.none {
            !it.target.actionable && it.label.equals(alternative.label, true)
        })) return null
        val native = source.targets.singleOrNull { it.clickable && !it.editor && it.isSearchControl() } ?: return null
        val button = page.items.singleOrNull { it.target == native } ?: return null
        if (button.target.caption != null || page.resultControl(button.target, null, false) != ResultControl.SEARCH) return null
        return AgentAction.Tap(button.id)
    }
}

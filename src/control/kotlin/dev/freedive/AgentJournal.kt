package dev.freedive

// History distinguishes an accepted gesture from a verified result.
internal class AgentJournal(private val goal: String = "", previous: PreviousExchange? = null) {
    val progress = AgentProgress(goal, previous)
    private val events = mutableListOf<String>()
    private data class Attempt(
        val action: AgentAction, val fingerprint: Int? = null, val app: String? = null,
        val node: ControlNode? = null, val label: String? = null, val field: SearchField? = null,
        val destination: ControlNode? = null, val movement: Movement? = null, val secondSearch: Boolean = false
    )
    private data class Movement(val window: Int, val surface: ControlNode?, val direction: ScrollDirection)
    private val attempts = linkedSetOf<Attempt>()
    private data class StalledPane(val window: Int, val target: ControlTarget)
    private var stalledPane: StalledPane? = null
    private data class Layout(val app: String, val window: Int, val button: ControlTarget, val rows: List<Pair<String, String>>)
    private var unchangedLayout: Layout? = null
    private var lastSelection: String? = null
    private var waits = 0
    private var failures = 0
    var feedback: String? = null
        private set
    var progressed = false
        private set
    var arrival: ReturnPlace? = null
        private set
    var turns = 0
        private set

    val history get() = if (events.isEmpty() && !goal.resumesTask()) emptyList() else {
        val summary = progress.summary()
        if (summary == null) events.takeLast(AGENT_HISTORY_LIMIT)
        else events.takeLast(AGENT_HISTORY_LIMIT - 1) + summary
    }

    // An app can open on a requested tab without needing a tap.
    fun rememberSelection(screen: AgentScreen, goal: String, applications: List<String> = emptyList()) {
        if (!progressed && applications.isNotEmpty() && applications.none { it.equals(screen.app, true) }) return
        progress.observe(screen)
        val selected = screen.items.filter {
            it.target.selected && !it.target.editor && it.target.label == it.label && goal.mentions(it.label)
        }.map { it.label }.distinct().singleOrNull()?.takeIf { screen.selectedControl(it) != null }
        val state = selected?.let { "Observed ${screen.app} with $it selected" }
        if (state != null && state != lastSelection) events.add(state)
        lastSelection = state
    }

    fun nextTurn(): Boolean {
        if (turns == AGENT_TURN_LIMIT) return false
        turns++
        return true
    }

    fun begin(screen: AgentScreen?, action: AgentAction, search: PendingSearch? = null): Boolean {
        if (action == AgentAction.Wait) return ++waits <= 3
        val fresh = attempts.add(attempt(screen, action, search))
        if (!fresh) PipTiming.mark("duplicate_blocked")
        return fresh
    }

    fun notDispatched(screen: AgentScreen, action: AgentAction, search: PendingSearch? = null) {
        attempts.remove(attempt(screen, action, search))
    }

    private fun layout(screen: AgentScreen, button: ControlTarget): Layout {
        val rows = screen.items.filter {
            it.target != button && (it.target.actionable || it.target.selected || goal.requestedTitle(it.label) != null)
        }.map { it.label to it.flags() }.sortedBy { it.first }
        return Layout(screen.source.packageName, screen.source.windowId, button, rows)
    }

    // A display toggle can change timestamps or geometry without exposing a new action.
    fun checkLayout(before: AgentScreen, after: AgentScreen, target: ControlTarget) {
        unchangedLayout = null
        if (!progress.seekingResult || !before.source.canRefresh(after.source) || target.mayChangeState() ||
            target.node.navigationRole() || target.selected) return
        val replacement = after.items.singleOrNull {
            val other = it.target
            other.clickable && !other.editor && !other.selected && !other.mayChangeState() &&
                other.node.className == target.node.className && other.node.path == target.node.path &&
                other.left == target.left && other.top == target.top && other.right == target.right && other.bottom == target.bottom
        }?.target ?: return
        if (target.label.equals(replacement.label, true) || goal.supplies(replacement.label)) return
        val changed = layout(after, replacement)
        if (layout(before, target).rows == changed.rows) unchangedLayout = changed
    }

    fun reversesLayout(screen: AgentScreen, target: ControlTarget) =
        unchangedLayout != null && progress.seekingResult && unchangedLayout == layout(screen, target)

    fun stalled(before: AgentScreen, after: AgentScreen?, action: AgentAction.Scroll): Boolean {
        if (stalledPane != null || feedback != null || !progress.seekingResult || progress.requestedMovement ||
            after == null || before.source.requiresPerson()) return false
        val pane = before.scrollItem(action)?.target ?: return false
        if (action.direction !in pane.scrollActions) return false
        if (before.source != after.source && before.scrollContext(action)?.stable(before.source, after.source) != true)
            return false
        stalledPane = StalledPane(before.source.windowId, pane)
        return true
    }

    fun repeatsStalledPane(screen: AgentScreen?, action: AgentAction): Boolean {
        val stalled = stalledPane ?: return false
        if (screen == null || screen.source.windowId != stalled.window) return false
        return when (action) {
            is AgentAction.Swipe -> true
            is AgentAction.Scroll -> screen.scrollItem(action)?.target?.separateFrom(stalled.target) != true
            else -> false
        }
    }

    // A changing ad or ticker can give the same list a new fingerprint on every pass.
    fun repeatsScroll(screen: AgentScreen?, action: AgentAction): Boolean {
        val next = movement(screen, action) ?: return false
        if (progress.requestedMovement) return false
        var direction = next.direction
        var reversed = false
        for (attempt in attempts.toList().asReversed()) {
            val last = attempt.movement ?: break
            if (last.window != next.window || last.surface != next.surface) break
            if (last.direction == direction) continue
            if (last.direction != direction.opposite()) break
            if (reversed) return true
            reversed = true
            direction = last.direction
        }
        return false
    }

    private fun movement(screen: AgentScreen?, action: AgentAction): Movement? {
        if (screen == null) return null
        val (target, direction) = when (action) {
            is AgentAction.Scroll -> screen.scrollItem(action) to action.direction
            is AgentAction.Swipe -> action.id?.let(screen::item) to action.direction.opposite()
            else -> return null
        }
        return Movement(screen.source.windowId, target?.target?.node, direction)
    }

    private fun attempt(screen: AgentScreen?, action: AgentAction, search: PendingSearch?): Attempt {
        // A clock tick or a row reordering must not unlock the same mutation.
        fun onScreen(step: AgentAction) = Attempt(step, screen?.fingerprint())
        fun identity(target: ControlTarget?): ControlNode? {
            val node = target?.node ?: return null
            val id = node.viewId
            val unique = !id.isNullOrBlank() && screen?.source?.targets?.count { it.node.viewId == id } == 1
            return node.copy(path = "", source = if (unique) 0 else node.source)
        }
        fun at(target: ControlTarget?, step: AgentAction) =
            Attempt(step, app = screen?.source?.packageName, node = identity(target), label = target?.label)
        return when (action) {
            is AgentAction.Tap -> {
                val target = screen?.button(action.id)?.target
                if (target?.visualOnly == true || target?.mayChangeState() == true) at(target, AgentAction.Tap(0))
                else onScreen(AgentAction.Tap(screen?.originalId(action.id) ?: action.id))
            }
            is AgentAction.Hold -> at(screen?.item(action.id)?.target, AgentAction.Hold(0))
            is AgentAction.Drag -> at(screen?.item(action.from)?.target, AgentAction.Drag(0, 0))
                .copy(destination = identity(screen?.item(action.to)?.target))
            is AgentAction.Type -> at(screen?.item(action.id)?.target, AgentAction.Type(0, action.text))
                .copy(secondSearch = search?.secondSearch(screen, action) == true)
            AgentAction.Submit -> Attempt(action, app = screen?.source?.packageName, field = screen?.source?.searchField,
                secondSearch = search?.secondSearch(screen, action) == true)
            is AgentAction.Search -> Attempt(AgentAction.Search(
                action.request.copy(query = action.request.query.lowercase()), action.browser
            ))
            is AgentAction.AppSearch -> Attempt(AgentAction.AppSearch(action.app.lowercase(), action.query.lowercase()))
            is AgentAction.Scroll -> Attempt(action.copy(id = null),
                screen?.scrollContext(action)?.fingerprint() ?: screen?.fingerprint(), movement = movement(screen, action))
            is AgentAction.Swipe -> onScreen(action.copy(id = null)).copy(movement = movement(screen, action))
            is AgentAction.Open -> onScreen(AgentAction.Open(action.app.lowercase()))
            is AgentAction.DefaultApp -> onScreen(AgentAction.DefaultApp(action.handler))
            else -> onScreen(action)
        }
    }

    fun observed(summary: String, result: String, opened: ReturnPlace? = null) {
        // A later operation must not inherit a launch-only checkpoint.
        arrival = opened.takeUnless { progressed }
        progress.requireEvidence()
        unchangedLayout = null
        progressed = true
        events.add("$summary → $result")
        feedback = null
        failures = 0
        waits = 0
    }

    fun accepted(summary: String) {
        events.add("$summary → accepted, no visible label changed")
    }

    fun retry(issue: String): Boolean {
        feedback = issue
        return ++failures <= 2
    }
}

internal fun ScrollDirection.opposite() = when (this) {
    ScrollDirection.UP -> ScrollDirection.DOWN
    ScrollDirection.DOWN -> ScrollDirection.UP
    ScrollDirection.LEFT -> ScrollDirection.RIGHT
    ScrollDirection.RIGHT -> ScrollDirection.LEFT
}

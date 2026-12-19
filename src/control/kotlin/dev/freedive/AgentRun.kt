package dev.freedive

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock.elapsedRealtime
import android.view.MotionEvent
import android.view.WindowManager

private const val MAX_RUN_MS = 240_000L
private const val SETTLE_MS = 4_500L
private const val LAUNCH_MS = 12_000L
private const val SEARCH_LOAD_MS = 8_000L
private const val APPROVAL_MS = 25_000L

// One user goal per instance. No callback survives Stop or a new run.
internal class AgentRun(
    private val service: ControlService,
    manager: WindowManager,
    private val model: ModelSession,
    private val goal: String,
    private val originWindow: Int?,
    listening: ListeningState? = null,
    readyStrip: AgentStrip? = null,
    private val previous: PreviousExchange? = null,
    private val call: LiveConversation? = null
) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private val tree get() = service.tree
    private val journal = AgentJournal()
    private var lastIssue = R.string.agent_stuck
    private val ink = PipInkOverlay(service) { fail(R.string.agent_paper_lost) }
    private val answer = AnswerOverlay(service, manager)
    private val strip = (readyStrip ?: AgentStrip(service, manager)).apply {
        outside = this@AgentRun::outside
        onBoundsChange = ink::onBoundsChange
    }
    private val began = elapsedRealtime()
    private val draft = wantsEmailDraft(goal)
    private val consent = service.agentScreenAccess
    private val sharing = consent && !draft
    private var observing = false
    private val vision = sharing && service.agentVision
    private val live = sharing && service.agentLive
    private var channel = listening?.channel
    private var prepared = listening?.prepared
    private var feed: LiveFeed? = null
    private val quick = service.quickNavigation
    @Volatile private var apps: List<LaunchableApp> = emptyList()
    private var namedApps: List<String> = emptyList()
    private var launched: LaunchableApp? = null
    private var client: PlannerClient? = null
    private var source: SelectionSource? = null
    private var startingApp: String? = null
    private var currentSearch: WebSearch? = null
    private val pendingSearches = requiredSearches(goal).toMutableList()
    private var triedBrowser = false
    private var navigatedInApp = false
    private var screen: AgentScreen? = null
    private var output: ControlTarget? = null
    private var phase = Phase.STARTING
    private var reviewingLaunch = false
    private var pendingClick = false
    private var changeWait: Runnable? = null
    private var refreshing = false
    private var changedAgain = false
    @Volatile private var generation = 0L
    @Volatile private var active = true

    private enum class Phase { STARTING, OBSERVING, PLANNING, PREVIEW, REVIEW, PAUSED, ACTING, CHECKING, FINISHED }

    private fun text(id: Int, vararg args: Any) = service.getString(id, *args)
    private val heading get() = if (call != null) text(R.string.call_title)
        else if (live) text(R.string.agent_live_active, model.config.model.removePrefix("realtime/"))
        else model.config.model
    private val pauseButton get() = if (call == null) R.string.pause else R.string.stop
    private fun valid() = active && ModelSession.current === model && service.agentScreenAccess == consent &&
        (!vision || service.agentVision) && (!live || service.agentLive) && elapsedRealtime() - began < MAX_RUN_MS

    private fun connect() {
        if (!model.config.isValid) return
        if (model.config.isRealtime && channel == null) channel = model.connectRealtime()
        if (vision || live) {
            feed = LiveFeed(service, model, channel.takeIf { live }, {
                if (observing || live) fail(R.string.agent_focus) else feed?.follow(null)
            }, task = true)
        }
    }

    private fun disconnect() {
        prepared?.cancel()
        prepared = null
        feed?.close()
        feed = null
        channel?.close()
        channel = null
    }

    private fun outside(event: MotionEvent) {
        val own = pendingClick && event.deviceId == 0 && event.getToolType(0) == MotionEvent.TOOL_TYPE_UNKNOWN
        if (!own && !ink.touching) service.showHandle()
    }

    fun start() {
        strip.show()
        if (!validAgentGoal(goal)) return fail(R.string.model_refused)
        service.watchContent(false)
        connect()
        main.postDelayed({ fail(R.string.agent_limit) }, MAX_RUN_MS)
        strip.update(PipMood.THINKING, heading, text(R.string.agent_starting))
        startWhenReady()
    }

    // Look up apps locally only after the model asks to inspect or launch.
    private fun withDirectory(ready: () -> Unit) {
        if (apps.isNotEmpty()) return ready()
        read({ AppDirectory(service).entries() }) { entries ->
            if (!guard()) return@read
            apps = entries
            if (sharing) namedApps = entries.namedApps(service, goal)
            ready()
        }
    }

    private fun startWhenReady() {
        read(tree::selectionSource, ::startFrom)
    }

    private fun startFrom(current: SelectionSource?) {
        if (current == null || !strip.visible) {
            if (elapsedRealtime() - began > 3200) return fail(R.string.screen_unavailable)
            return later(48, ::startWhenReady)
        }
        if (originWindow != null && current.windowId != originWindow) return fail(R.string.agent_focus)
        source = current
        startingApp = current.packageName
        phase = Phase.OBSERVING
        if (live || call != null && sharing) {
            service.watchContent(true)
            if (prepared == null) {
                read({ tree.agentSnapshot(current, ::valid) }) { snapshot ->
                    if (!guard()) return@read
                    if (snapshot == null || snapshot.requiresPerson()) return@read plan(null)
                    observing = true
                    ready(current, snapshot.forAgent(appName(current.packageName)))
                }
                return
            }
        }
        plan(null)
    }

    private fun later(delay: Long, work: () -> Unit) {
        val token = generation
        main.postDelayed({ if (active && generation == token) work() }, delay)
    }

    private fun <T> read(work: () -> T, reply: (T) -> Unit) {
        val token = generation
        service.reads.execute {
            if (!active || token != generation) return@execute
            val result = runCatching(work)
            main.post {
                if (active && token == generation) {
                    result.fold(reply) { fail(R.string.agent_focus) }
                }
            }
        }
    }

    private val verify = Runnable {
        if (!active) {
            source?.let { if (!service.sameWindow(it.windowId)) service.showHandle() }
        } else if (phase !in setOf(Phase.STARTING, Phase.CHECKING) && !pendingClick && !focused()) {
            fail(R.string.agent_focus)
        }
    }

    fun checkWindow() {
        if (source != null && !main.hasCallbacks(verify)) main.postDelayed(verify, 90)
    }

    // An event wakes one pending check. Slow or silent apps still get a bounded fallback.
    private fun afterChange(timeout: Long, work: () -> Unit) {
        val token = generation
        changeWait?.let(main::removeCallbacks)
        val next = Runnable {
            changeWait = null
            if (active && token == generation) work()
        }
        changeWait = next
        main.postDelayed(next, timeout)
    }

    fun screenChanged(windowId: Int, window: Boolean, edited: Boolean = false) {
        if (!active || phase == Phase.PAUSED) return
        if (!observing) {
            feed?.changed(windowId)
            return
        }
        if (source == null) {
            if (edited && phase == Phase.STARTING && windowId == originWindow) fail(R.string.agent_focus)
            return
        }
        if (windowId != source?.windowId && !(window && phase == Phase.CHECKING)) return
        // A browser fills its address bar before the first results screen is accepted.
        val loadingSearch = phase == Phase.OBSERVING && screen == null && currentSearch != null
        if (edited && phase != Phase.CHECKING && !loadingSearch) return fail(R.string.agent_focus)
        feed?.changed(windowId)
        changeWait?.let {
            main.removeCallbacks(it)
            changeWait = null
            main.post(it)
            return
        }
        if (phase != Phase.PLANNING && phase != Phase.PREVIEW && phase != Phase.REVIEW) return
        if (refreshing) changedAgain = true
        else if (!main.hasCallbacks(refresh)) main.postDelayed(refresh, 48)
    }

    private val refresh: Runnable = Runnable {
        val origin = source ?: return@Runnable
        val previous = screen ?: return@Runnable
        if (!active || phase != Phase.PLANNING && phase != Phase.PREVIEW && phase != Phase.REVIEW) return@Runnable
        refreshing = true
        read({ tree.agentSnapshot(origin, ::valid) }) { fresh ->
            refreshing = false
            if (source != origin || screen !== previous) return@read
            if (phase != Phase.PLANNING && phase != Phase.PREVIEW && phase != Phase.REVIEW) return@read
            if (fresh?.requiresPerson() == true) return@read fail(R.string.agent_challenge)
            if (fresh != null && (previous.source.editorSizes != fresh.editorSizes ||
                    phase == Phase.REVIEW && !previous.source.matchesReview(fresh, reviewingLaunch))) return@read fail(R.string.agent_focus)
            if (changedAgain) {
                changedAgain = false
                screenChanged(origin.windowId, false)
            }
        }
    }

    // Reading another app's root can block. Check its package on the read executor.
    private fun focused() = valid() && strip.visible && source != null && tree.activeWindowId() == source?.windowId

    private fun guard(): Boolean {
        if (focused()) return true
        fail(R.string.agent_focus)
        return false
    }

    private fun appName(pkg: String) = launched?.takeIf { it.packageName == pkg }?.label
        ?: apps.singleOrNull { it.packageName == pkg }?.label
        ?: service.appLabel(pkg)

    private fun observe(
        since: Long = elapsedRealtime(), search: WebSearch? = null, previous: ControlScreen? = null,
        named: String? = null
    ) {
        if (!guard()) return
        phase = Phase.OBSERVING
        val current = source ?: return fail(R.string.agent_focus)
        if (!observing) return plan(null)
        read({ tree.agentSnapshot(current, ::valid)?.forAgent(appName(current.packageName)) }) { fresh ->
            if (!guard()) return@read
            if (fresh == null) {
                val limit = if (search == null) 1200L else SEARCH_LOAD_MS
                if (elapsedRealtime() - since < limit) afterChange(160) { observe(since, search, named = named) }
                else fail(R.string.agent_private)
                return@read
            }
            if (fresh.source.requiresPerson()) return@read fail(R.string.agent_challenge)
            if (search != null && !triedBrowser && fresh.failedVideoSearch(search)) {
                if (fresh.source != previous) {
                    if (elapsedRealtime() - since >= SEARCH_LOAD_MS) return@read fail(R.string.agent_unverified)
                    return@read later(140) { observe(since, search, fresh.source) }
                }
                triedBrowser = true
                if (!journal.nextTurn()) return@read fail(R.string.agent_limit)
                screen = fresh
                return@read launch(AgentAction.Search(search), browser = true)
            }
            // A search-only goal can finish once two reads agree on the exact results heading.
            if (search != null && previous != null && previous.canRefresh(fresh.source)) {
                val heading = fresh.searchHeading(goal, search)
                if (heading != null && previous.forAgent(fresh.app).searchHeading(goal, search) == heading) {
                    return@read finish(text(R.string.agent_evidence, heading), PipMood.DONE)
                }
            }
            // Loading indicators can shift the controls during navigation.
            val settling = previous != null || search != null || launched != null && screen == null
            val budget = if (search == null) SETTLE_MS else SEARCH_LOAD_MS
            if (settling && elapsedRealtime() - since < budget) {
                if (search != null && !fresh.hasSearchResult(search)) return@read afterChange(240) { observe(since, search) }
                if (fresh.source != previous) return@read later(if (search == null) 85 else 140) {
                    observe(since, search, fresh.source, named)
                }
            }
            // A launch can clip the outer tabs before Android finishes positioning the app.
            if (launched != null && screen == null && search == null &&
                elapsedRealtime() - since < 750 && fresh.hasLoadingTabs(named)) {
                return@read afterChange(120) { observe(since, search, fresh.source, named) }
            }
            if (named != null && quick && pendingSearches.isEmpty()) {
                val action = fresh.namedTarget(goal, named)
                if (action != null) {
                    if (!journal.nextTurn()) return@read fail(R.string.agent_limit)
                    screen = fresh
                    feed?.follow(current.windowId)
                    if (action is AgentAction.Tap && fresh.item(action.id)?.target?.selected == true) {
                        return@read finishWithEvidence(named, selectedIn = fresh)
                    }
                    return@read target(action, fresh, fromLaunch = true)
                }
            }
            ready(current, fresh)
        }
    }

    private fun ready(current: SelectionSource, fresh: AgentScreen, retryBusy: Boolean = true) {
        if (!guard()) return
        screen = fresh
        if (vision && fresh.source.visionSafe) {
            feed?.imageFor(fresh)?.let { return plan(it) }
            feed?.follow(null)
            val token = generation
            val onBusy: (() -> Unit)? = if (!retryBusy) null else ({
                if (active && token == generation) later(550) {
                    if (!guard()) return@later
                    read({ tree.agentSnapshot(current, ::valid) }) { after ->
                        if (!guard()) return@read
                        if (!fresh.canShareImage(after)) return@read fail(R.string.agent_focus)
                        ready(current, fresh, retryBusy = false)
                    }
                }
            })
            service.agentImage(current, onBusy) { image ->
                if (!active || token != generation || !guard()) return@agentImage
                if (image == null) return@agentImage plan(null)
                read({ tree.agentSnapshot(current, ::valid) }) check@{ after ->
                    if (!guard()) return@check
                    if (after == null) return@check fail(R.string.agent_private)
                    if (after.requiresPerson()) return@check fail(R.string.agent_challenge)
                    if (fresh.canShareImage(after)) plan(image)
                    else {
                        screen = after.forAgent(fresh.app)
                        plan(null)
                    }
                }
            }
        } else plan(null)
    }

    private fun plan(image: String?) {
        if (!guard()) return
        if (!journal.nextTurn()) return fail(R.string.agent_limit)
        phase = Phase.PLANNING
        feed?.follow(source?.windowId)
        val search = currentSearch
        if (search != null && pendingSearches.isNotEmpty() && screen?.hasSearchResult(search) == true) {
            pendingSearches.removeAll { search.satisfies(it) }
        }
        screen?.let { journal.rememberSelection(it, goal, namedApps) }
        val checkNumber = output?.let { screen?.source?.targets?.contains(it) } == true
        val turn = AgentTurn(goal, screen, journal.history, namedApps, journal.feedback, image,
            checkNumber, journal.progressed, previous = previous)
        val early = prepared
        val status = if (image != null) R.string.agent_seeing else R.string.agent_thinking
        strip.update(PipMood.THINKING, heading, text(status), pauseButton, clicked = ::pause)
        val request = model.newRequest()
        val connection = channel
        client = request
        val token = generation
        val expected = source
        // Only paper strokes can stream before the full result has been validated.
        val sketch = quick && screen == null && !draft
        var painting = false
        val stream = if (!sketch) null else InkStream { strokes ->
            main.post {
                if (token != generation || client !== request || !active || !guard()) return@post
                if (!painting) {
                    strip.reveal()
                    strip.update(PipMood.WORKING, heading, text(R.string.agent_painting), pauseButton, clicked = ::pause)
                    painting = true
                }
                val bounds = strip.bounds
                if (!strokes.all { ink.append(it, bounds) }) fail(R.string.agent_canvas_missing)
            }
        }
        service.requests.execute {
            val result = if (token != generation || !valid() || tree.selectionSource() != expected || token != generation) {
                PlannerResult(error = PlannerError.CANCELLED)
            } else {
                val prediction = if (connection != null || service.earlyPlanning) early?.take(turn) else null
                prediction ?: connection?.next(turn, stream?.let { it::feed }) ?: request.next(turn, stream?.let { it::feed })
            }
            main.post {
                if (!active || client !== request || token != generation) return@post
                prepared = null
                client = null
                if (!guard()) return@post
                if (painting && result.action != null && (result.action !is AgentAction.Draw || result.action.canvas != null)) {
                    return@post retry("The streamed drawing changed. Return only the drawing.", R.string.agent_format)
                }
                when {
                    result.error == PlannerError.INVALID_REPLY ->
                        retry("Return just one supported JSON object. For an answer, use one short plain sentence without private values.", R.string.agent_format)
                    result.action == null -> fail(result.problem() ?: R.string.agent_format)
                    else -> consider(result.action)
                }
            }
        }
    }

    private fun pause() {
        if (!active || phase !in setOf(Phase.PLANNING, Phase.PREVIEW)) return
        if (call != null) return LiveCallService.stop()
        advance()
        disconnect()
        client?.cancel()
        client = null
        ink.clear()
        service.clearCursor()
        service.watchContent(false)
        phase = Phase.PAUSED
        strip.update(PipMood.PAUSED, heading, text(R.string.agent_paused), R.string.resume) {
            if (phase == Phase.PAUSED && guard()) {
                connect()
                if (observing) service.watchContent(true)
                observe()
            }
        }
    }

    private fun advance() {
        generation++
        main.removeCallbacks(refresh)
        changeWait?.let(main::removeCallbacks)
        changeWait = null
        refreshing = false
        changedAgain = false
    }

    private fun retry(issue: String, failure: Int = R.string.agent_stuck) {
        lastIssue = failure
        if (!journal.retry(issue)) return fail(failure)
        ink.clear()
        phase = Phase.OBSERVING
        strip.update(PipMood.THINKING, heading, text(R.string.agent_retry))
        afterChange(100) { observe() }
    }

    private fun consider(action: AgentAction) {
        // A private draft never authorizes screen access or another app.
        if (draft && action !is AgentAction.Draft && action !is AgentAction.Answer && action != AgentAction.Blocked) {
            return fail(R.string.agent_manual)
        }
        if (action == AgentAction.Blocked) {
            return fail(when {
                journal.feedback != null -> lastIssue
                observing -> R.string.agent_manual
                else -> R.string.agent_declined
            })
        }
        if (action is AgentAction.Answer && !journal.progressed && firstSiteSearch(goal, only = true) != null) {
            return retry("The user supplied the site and topic. Return the search action directly.", R.string.agent_unverified)
        }
        if (action is AgentAction.Done || action is AgentAction.Point ||
            action is AgentAction.Answer && journal.progressed) {
            if (pendingSearches.isNotEmpty()) {
                return retry("The requested search is not verified yet. Check the remaining steps.", R.string.agent_unverified)
            }
        }
        val current = screen
        if (current != null && current.app.equals(locationApp(goal), true) &&
            action !is AgentAction.Point && action !is AgentAction.Answer) return fail(R.string.agent_manual)
        when (action) {
            is AgentAction.Answer -> reply(action)
            is AgentAction.Draft -> {
                if (observing || journal.progressed) return fail(R.string.agent_manual)
                present { answer.show(action) }
            }
            AgentAction.Inspect -> {
                if (!sharing) return fail(R.string.agent_needs_screen)
                if (observing) return retry("The current screen is already provided. Use the visible rows.")
                observing = true
                service.watchContent(true)
                withDirectory { observe() }
            }
            is AgentAction.Open, is AgentAction.Search -> withDirectory { launch(action) }
            is AgentAction.Draw -> draw(action)
            is AgentAction.Navigate -> navigate(action)
            else -> {
                if (current == null) return fail(if (sharing) R.string.agent_manual else R.string.agent_needs_screen)
                when (action) {
                    is AgentAction.Done -> finishWithEvidence(action.evidence)
                    AgentAction.Wait -> {
                        if (!journal.begin(current, action)) return fail(R.string.agent_stuck)
                        strip.update(PipMood.THINKING, heading, text(R.string.agent_wait))
                        waitForUpdate(current, elapsedRealtime() + 850)
                    }
                    else -> target(action, current)
                }
            }
        }
    }

    private fun waitForUpdate(current: AgentScreen, until: Long) {
        // Spinner events are frequent. Don't spend a model turn on every frame.
        afterChange((until - elapsedRealtime()).coerceAtLeast(0)) {
            if (elapsedRealtime() >= until) return@afterChange observe()
            val origin = source ?: return@afterChange fail(R.string.agent_focus)
            read({ tree.agentSnapshot(origin, ::valid)?.forAgent(current.app) }) { fresh ->
                if (!guard()) return@read
                if (fresh?.source?.requiresPerson() == true) return@read fail(R.string.agent_challenge)
                if (fresh != null && fresh.source.editorSizes != current.source.editorSizes) {
                    return@read fail(R.string.agent_focus)
                }
                if (fresh != null && fresh.fingerprint() != current.fingerprint()) observe()
                else waitForUpdate(current, until)
            }
        }
    }

    private fun present(show: () -> Boolean) {
        stop()
        call?.handoff()
        service.clearCursor()
        ink.clear()
        strip.close()
        if (!show()) service.showHandle()
    }

    private fun reply(action: AgentAction.Answer) {
        val missingResult = currentSearch?.let { screen?.hasSearchResult(it) != true } == true
        if (missingResult || output != null) {
            return retry("An answer cannot confirm that action. Verify the requested result.", R.string.agent_unverified)
        }
        val observed = screen
        if (!isValidAnswer(action, observed)) return fail(R.string.agent_manual)
        val origin = source ?: return fail(R.string.agent_focus)
        fun show(placement: AgentScreen?) {
            if (call != null) return finish(action.text, PipMood.DONE)
            present {
                answer.show(action, placement) { next ->
                    ModelSession.current === model && service.agentScreenAccess == consent &&
                        (!vision || service.agentVision) && (!live || service.agentLive) &&
                        service.beginAgent(next, model, origin.windowId, previous = PreviousExchange(goal, action.text))
                }
            }
        }
        if (observed == null) {
            // A follow-up can be answered from context while leaving the photo visible.
            if (guard()) show(feed?.placementFor(origin))
        } else read({ tree.agentSnapshot(origin, ::valid) }) { fresh ->
            if (!guard()) return@read
            if (fresh == null || !observed.source.canRefresh(fresh)) return@read fail(R.string.agent_focus)
            val current = fresh.forAgent(observed.app)
            if (vision && observed.source != fresh || !observed.sameRows(current)) {
                return@read retry("The screen changed. Use the current rows to answer.", R.string.agent_focus)
            }
            if (!isValidAnswer(action, current)) return@read fail(R.string.agent_focus)
            show(current)
        }
    }

    private fun finishWithEvidence(quote: String, keepCursor: Boolean = false, selectedIn: AgentScreen? = null) {
        val current = source ?: return fail(R.string.agent_focus)
        if (!journal.progressed && screen?.canFinishHere(goal, namedApps) != true) {
            return retry("The task has not started. Choose a step that advances the goal.", R.string.agent_unverified)
        }
        val check = output?.outputCheck(quote)
        if (check != null) {
            // A failed private comparison ends the run without feedback to the model.
            read({ tree.agentMatches(current, check, ::valid) }) { matches ->
                if (!guard()) return@read
                if (matches) finish(text(R.string.agent_evidence, quote), PipMood.DONE)
                else fail(R.string.agent_unverified)
            }
            return
        }
        read({ tree.agentSnapshot(current, ::valid)?.forAgent(appName(current.packageName)) }) { fresh ->
            if (!guard()) return@read
            if (fresh?.source?.requiresPerson() == true) return@read fail(R.string.agent_challenge)
            if (selectedIn != null && fresh?.sameNamedSelection(selectedIn, goal, quote) != true) {
                return@read fail(R.string.agent_unverified)
            }
            val result = fresh?.result(goal, quote)?.takeIf {
                screen?.evidence(quote) == true && currentSearch?.let(fresh::hasSearchResult) != false
            }
            if (result.isNullOrBlank()) {
                val issue = if (screen?.evidence(quote) != true) {
                    "The quote cannot confirm completion. Use a different label marked read or selected. Skip tap-only rows."
                } else "The result could not be verified. Check the new screen."
                retry(issue, R.string.agent_unverified)
            } else finish(text(R.string.agent_evidence, result), PipMood.DONE, keepCursor)
        }
    }

    private fun preview(
        action: AgentAction, label: String, decision: Decision, requireSameScreen: Boolean = false, run: () -> Unit
    ) {
        if (!guard()) return
        if (decision == Decision.MANUAL) return fail(R.string.agent_manual)
        if (decision == Decision.MISSING) return retry("The requested control is unavailable. Choose a different action.")
        if (action is AgentAction.Open || action is AgentAction.Search || action is AgentAction.Draw) strip.reveal()
        val review = decision == Decision.REVIEW || !quick
        reviewingLaunch = review && action is AgentAction.Open && goal.mentions(action.app)
        phase = if (review) Phase.REVIEW else Phase.PREVIEW
        val token = generation
        fun proceed() {
            if (!active || token != generation || phase !in setOf(Phase.PREVIEW, Phase.REVIEW)) return
            if (!guard()) return
            advance()
            if (!journal.begin(screen, action)) return retry("Already tried on this screen. Do something different.")
            if (action !is AgentAction.Tap) output = null
            phase = Phase.ACTING
            strip.update(PipMood.WORKING, heading, label)
            val observed = screen
            val origin = source
            val launching = action is AgentAction.Open || action is AgentAction.Search
            if ((review || launching) && observed != null && origin != null) {
                read({ tree.agentSnapshot(origin, ::valid) }) { current ->
                    if (!guard()) return@read
                    when {
                        current == null -> fail(R.string.agent_private)
                        current.requiresPerson() -> fail(R.string.agent_challenge)
                        current.editorSizes != observed.source.editorSizes -> fail(R.string.agent_focus)
                        (review || requireSameScreen) && !observed.source.matchesReview(current, reviewingLaunch) ->
                            fail(R.string.agent_focus)
                        else -> run()
                    }
                }
            } else if (launching) {
                read(tree::selectionSource) { current ->
                    if (guard() && current == origin) run() else fail(R.string.agent_focus)
                }
            } else run()
        }
        if (review) {
            feed?.follow(null)
            strip.update(PipMood.PAUSED, text(R.string.agent_review), label, R.string.agent_allow, approve = true,
                truncated = { fail(R.string.agent_too_long) }) {
                proceed()
            }
            later(APPROVAL_MS) { if (phase == Phase.REVIEW) fail(R.string.preview_expired) }
        } else {
            strip.update(PipMood.WORKING, heading, label, pauseButton, clicked = ::pause)
            strip.afterPreview(::proceed)
        }
    }

    private fun launch(action: AgentAction, browser: Boolean = false) {
        val continuing = launched != null || currentSearch != null || navigatedInApp
        if (action is AgentAction.Search && action.request.agentDecision(goal, continuing) == Decision.MANUAL) {
            if (firstSiteSearch(goal) != null) return fail(R.string.agent_manual)
            return retry("No authorization for that public search. Respond directly or clarify.", R.string.agent_manual)
        }
        val origin = source ?: return fail(R.string.agent_focus)
        if (sharing && !observing) {
            observing = true
            service.watchContent(true)
        }
        // A standalone public search uses only the supplied site and topic.
        val directSearch = !continuing && action is AgentAction.Search &&
            firstSiteSearch(goal, only = true)?.let(action.request::satisfies) == true
        val needsCheck = observing && screen == null && !directSearch
        read({
            val launch = service.agentLaunch(goal, action, apps, browser, continuing)
            val before = if (needsCheck) tree.agentSnapshot(origin, ::valid)
                ?: tree.agentSnapshot(origin, ::valid) else null
            launch to before
        }) { (launch, before) ->
            if (!guard()) return@read
            if (needsCheck) {
                if (before == null) return@read fail(R.string.agent_private)
                if (before.requiresPerson()) return@read fail(R.string.agent_challenge)
                screen = before.forAgent(appName(origin.packageName))
            }
            if (browser && launch == null) return@read fail(R.string.agent_browser_missing)
            if (launch == null) return@read retry("No unique installed app. Use another route or clarify.", R.string.agent_missing)
            previewLaunch(action, launch, browser)
        }
    }

    private fun previewLaunch(action: AgentAction, launch: AgentLaunch, browser: Boolean) {
        val label = when (action) {
            is AgentAction.Search -> text(if (browser) R.string.agent_browser_retry else R.string.agent_search,
                launch.label, action.request.query)
            else -> text(R.string.agent_open, launch.label)
        }
        preview(action, label, launch.decision, requireSameScreen = browser) {
            read({ launch.checkedIntent(service) }) dispatch@{ intent ->
                if (!guard()) return@dispatch
                if (intent == null) return@dispatch fail(R.string.agent_missing)
                phase = Phase.CHECKING
                feed?.follow(null)
                try {
                    service.startActivity(intent)
                } catch (_: RuntimeException) {
                    return@dispatch fail(R.string.agent_missing)
                }
                if (launch.systemPage) {
                    source = null
                    return@dispatch finish(text(R.string.agent_system_handoff, launch.label), PipMood.PAUSED)
                }
                val since = elapsedRealtime()
                afterChange(100) { awaitLaunch(launch, action, since) }
            }
        }
    }

    private fun awaitLaunch(launch: AgentLaunch, action: AgentAction, since: Long, candidate: SelectionSource? = null) {
        read(tree::selectionSource) { current -> checkLaunch(launch, action, since, candidate, current) }
    }

    private fun checkLaunch(
        launch: AgentLaunch, action: AgentAction, since: Long, candidate: SelectionSource?, current: SelectionSource?
    ) {
        if (current?.packageName != launch.packageName) {
            if ((current == source || current == null) && elapsedRealtime() - since < LAUNCH_MS) {
                return afterChange(100) { awaitLaunch(launch, action, since) }
            }
            return fail(R.string.agent_handoff)
        }
        if (!valid() || !strip.visible) return fail(R.string.agent_focus)
        if (current != candidate) {
            if (elapsedRealtime() - since >= LAUNCH_MS) return fail(R.string.agent_unverified)
            return later(65) { awaitLaunch(launch, action, since, current) }
        }
        if (sharing && action is AgentAction.Search && action.request.site == SearchSite.YOUTUBE &&
            current.packageName == YOUTUBE_PACKAGE && !triedBrowser) {
            // YouTube may replace its startup window before a query or an error appears.
            read({ tree.agentSnapshot(current, ::valid)?.forAgent(launch.label) }) { page ->
                if (!valid() || !strip.visible) return@read fail(R.string.agent_focus)
                val elapsed = elapsedRealtime() - since
                if (tree.activeWindowId() != current.windowId) {
                    if (elapsed >= LAUNCH_MS) return@read fail(R.string.agent_focus)
                    return@read awaitLaunch(launch, action, since)
                }
                if (page?.source?.requiresPerson() == true) return@read fail(R.string.agent_challenge)
                if (elapsed < SEARCH_LOAD_MS && page?.hasSearchResult(action.request) != true &&
                    page?.failedVideoSearch(action.request) != true) {
                    return@read afterChange(200) { awaitLaunch(launch, action, since, current) }
                }
                acceptLaunch(launch, action, current, since)
            }
        } else acceptLaunch(launch, action, current, elapsedRealtime())
    }

    private fun acceptLaunch(launch: AgentLaunch, action: AgentAction, current: SelectionSource, since: Long) {
        source = current
        launched = launch.app
        navigatedInApp = false
        currentSearch = (action as? AgentAction.Search)?.request
        if (!sharing) {
            finish(text(R.string.agent_opened, launch.label), PipMood.PAUSED)
            return
        }
        // The foreground package and window matched twice. No screen needs to go back to the model.
        if (action is AgentAction.Open && launch.app != null && action.target == null &&
            !journal.progressed && goal.onlyOpens(launch.label)) {
            return finish(text(R.string.agent_evidence, launch.label), PipMood.DONE)
        }
        val summary = if (action is AgentAction.Search) "search ${action.request.site} for ${action.request.query}"
            else "open ${launch.label}"
        journal.observed(summary, "opened ${launch.label}")
        screen = null
        phase = Phase.OBSERVING
        if (action is AgentAction.Search) {
            strip.update(PipMood.THINKING, heading, text(R.string.agent_wait))
            observe(since, search = action.request)
        } else {
            observe(named = (action as? AgentAction.Open)?.target)
        }
    }

    private fun navigate(action: AgentAction.Navigate) {
        if (!sharing) return fail(R.string.agent_needs_screen)
        val origin = source ?: return fail(R.string.agent_focus)
        val key = action.key
        val before = screen
        val label = text(key.label)
        preview(action, label, Decision.DIRECT) {
            read({
                val launcher = if (key == SystemNavigation.HOME) service.homePackage() else null
                val same = tree.selectionSource() == origin &&
                    (before == null || before.source.stillMatches(tree.agentSnapshot(origin, ::valid)))
                launcher to same
            }) { (launcher, same) ->
                if (!guard() || !same) return@read fail(R.string.agent_focus)
                val keyboard = service.keyboardVisible()
                phase = Phase.CHECKING
                feed?.follow(null)
                if (!service.performGlobalAction(key.action)) return@read fail(R.string.agent_unverified)
                if (key != SystemNavigation.HOME && key != SystemNavigation.BACK) {
                    return@read finish(text(R.string.agent_panel_handoff), PipMood.PAUSED)
                }
                val until = elapsedRealtime() + SETTLE_MS
                fun check(candidate: SelectionSource? = null): Unit = read(tree::selectionSource) settled@{ now ->
                    if (!valid() || !strip.visible) return@settled fail(R.string.agent_focus)
                    val home = key == SystemNavigation.HOME
                    val changed = now != origin || keyboard && !service.keyboardVisible()
                    if (now == null || candidate != now || home && now.packageName != launcher) {
                        if (elapsedRealtime() >= until) return@settled fail(R.string.agent_unverified)
                        return@settled later(80) { check(now) }
                    }
                    if (!home && !changed) {
                        if (before != null) return@settled outcome(before, label)
                        return@settled fail(R.string.agent_unverified)
                    }
                    source = now
                    if (!action.follow || !home && now.packageName != origin.packageName) {
                        return@settled finish(text(if (home) R.string.agent_at_home else R.string.agent_went_back), PipMood.DONE)
                    }
                    currentSearch = null
                    launched = null
                    navigatedInApp = false
                    screen = null
                    observing = true
                    journal.observed(label, "navigation verified")
                    service.watchContent(true)
                    observe()
                }
                afterChange(90) { check() }
            }
        }
    }

    private fun target(action: AgentAction, current: AgentScreen, fromLaunch: Boolean = false) {
        val item = when (action) {
            is AgentAction.Tap -> current.item(action.id)
            is AgentAction.Type -> current.item(action.id)
            is AgentAction.Point -> current.item(action.id)
            is AgentAction.Scroll -> action.id?.let(current::item) ?: if (action.id != null) null
                else current.items.singleOrNull { action.direction in it.target.scrollActions }
            else -> null
        } ?: return retry("That ID is not available on the current screen. Read the current row IDs.")
        val step: ControlStep
        val label: String
        val decision: Decision
        when (action) {
            is AgentAction.Tap -> {
                step = ControlStep.Tap(item.label)
                label = text(R.string.agent_tap, item.label)
                decision = item.tapDecision(goal, current)
            }
            is AgentAction.Type -> {
                step = ControlStep.Type(item.label, action.text)
                label = text(R.string.agent_type, action.text, item.label)
                decision = item.entryDecision(goal, action.text, current.app, current.source.packageName == startingApp)
            }
            is AgentAction.Scroll -> {
                step = ControlStep.Scroll(action.direction)
                label = text(R.string.agent_scroll, action.direction.name.lowercase())
                decision = if (action.direction in item.target.scrollActions) Decision.DIRECT else Decision.MISSING
            }
            is AgentAction.Point -> {
                step = ControlStep.Point(item.label)
                label = text(R.string.agent_point, item.label)
                decision = Decision.DIRECT
            }
            else -> return fail(R.string.agent_format)
        }
        if (action !is AgentAction.Scroll && decision != Decision.MANUAL) strip.reveal(item.target)
        preview(action, label, decision) {
            val origin = source ?: return@preview fail(R.string.agent_focus)
            read({ tree.agentSnapshot(origin, ::valid) }) { fresh ->
                if (!guard()) return@read
                val directTap = quick && decision == Decision.DIRECT && action is AgentAction.Tap
                // A named launch targets a label before any image of this app is used.
                val byLabel = !vision || fromLaunch
                val directPoint = quick && byLabel && action is AgentAction.Point
                val verified = when {
                    current.source.stillMatches(fresh) -> current
                    directPoint -> current.beforePoint(fresh, item)
                    directTap && byLabel -> current.afterLayout(fresh, item)
                    else -> null
                }
                fun changed(before: AgentScreen, after: ControlScreen?, target: ControlTarget) {
                    if ((directTap || directPoint) && before.loadedMore(after, target)) {
                        service.clearCursor()
                        retry("More rows loaded. No action was taken. Use the updated IDs for the next action.")
                    } else fail(R.string.agent_focus)
                }
                val followTab = directTap && byLabel && item.target.node.navigationRole()
                fun flyTo(view: AgentScreen, row: AgentItem, follow: Boolean) {
                    val target = row.target
                    // Android reports Changed before dispatch. Only follow a bounds-only move once.
                    fun shifted(after: ControlScreen?) {
                        val moved = if (follow) view.afterLayout(after, row) else null
                        val next = moved?.item(row.id)
                        if (moved == null || next == null || next.target == target) return changed(view, after, target)
                        phase = Phase.ACTING
                        strip.reveal(next.target)
                        flyTo(moved, next, false)
                    }
                    service.fly(target, step) {
                        if (!guard()) return@fly
                        if (step is ControlStep.Point) {
                            read({ tree.agentSnapshot(origin, ::valid) }) check@{ pointed ->
                                if (!guard()) return@check
                                if (!view.source.stillMatches(pointed) && !(directPoint && view.stableTarget(pointed, target))) {
                                    return@check shifted(pointed)
                                }
                                finish(label, PipMood.DONE, keepCursor = true)
                            }
                            return@fly
                        }
                        pendingClick = true
                        phase = Phase.CHECKING
                        feed?.follow(null)
                        read({ tree.agentPerform(origin, target, step, view.source, ::valid) }) performed@{ result ->
                            if (result != AgentDispatch.Sent) {
                                pendingClick = false
                                if (result is AgentDispatch.Changed && guard()) return@performed shifted(result.screen)
                                return@performed fail(R.string.agent_focus)
                            }
                            val entry = if (step is ControlStep.Type) VerifiedEntry(target, step.text) else null
                            val finalTab = action is AgentAction.Tap && action.finishOnSelection &&
                                decision == Decision.DIRECT && pendingSearches.isEmpty()
                            outcome(view, label, entry, tapped = step is ControlStep.Tap, selection = target.takeIf { finalTab })
                        }
                    }
                }
                if (verified == null) {
                    if (followTab && fresh != null && current.awaitingTabLayout(fresh, item)) {
                        return@read later(85) {
                            if (!guard()) return@later
                            read({ tree.agentSnapshot(origin, ::valid) }) check@{ settled ->
                                if (!guard()) return@check
                                val ready = current.afterLayout(settled, item) ?: return@check fail(R.string.agent_focus)
                                val row = ready.item(item.id) ?: return@check fail(R.string.agent_focus)
                                strip.reveal(row.target)
                                flyTo(ready, row, false)
                            }
                        }
                    }
                    return@read changed(current, fresh, item.target)
                }
                val verifiedItem = verified.item(item.id) ?: return@read fail(R.string.agent_focus)
                if (verified !== current) strip.reveal(verifiedItem.target)
                flyTo(verified, verifiedItem, directPoint || followTab)
            }
        }
    }

    private fun outcome(
        before: AgentScreen, summary: String, entry: VerifiedEntry? = null,
        tapped: Boolean = false, selection: ControlTarget? = null
    ) {
        val since = elapsedRealtime()
        fun check(): Unit = read(tree::selectionSource) settled@{ now ->
            pendingClick = false
            val remaining = elapsedRealtime() - since < SETTLE_MS
            if (now == null && remaining) return@settled afterChange(95, ::check)
            if (now == null || now.packageName != before.source.packageName) return@settled fail(R.string.agent_handoff)
            if (entry != null && now != source) return@settled fail(R.string.agent_focus)
            source = now
            read({
                if (entry != null && !tree.agentMatches(now, entry, ::valid)) null
                else tree.agentSnapshot(now, ::valid)?.forAgent(before.app)
            }) { after ->
                if (after?.source?.requiresPerson() == true) return@read fail(R.string.agent_challenge)
                if (after == null || after.fingerprint() == before.fingerprint() && entry == null) {
                    if (remaining) return@read afterChange(120, ::check)
                    if (entry != null || after == null) return@read fail(R.string.agent_unverified)
                    journal.accepted(summary)
                    return@read retry("Android accepted $summary. No labels changed. Filled fields are hidden. Do not repeat it.")
                }
                if (!guard()) return@read
                if (tapped) {
                    navigatedInApp = true
                    currentSearch = null
                    output = after.newOutput(before, output)
                }
                val old = before.items.map { it.label to it.flags() }.toSet()
                val changed = after.items.filter { it.label to it.flags() !in old }
                    .take(3).joinToString(", ") { it.label }
                journal.observed(summary, when {
                    entry != null -> "text verified"
                    output != null -> "a new private result is ready to check"
                    else -> changed.ifBlank { "screen changed" }
                })
                phase = Phase.OBSERVING
                feed?.follow(now.windowId)
                if (selection != null && output == null && after.confirmsSelection(before, selection, goal)) {
                    screen = after
                    return@read finishWithEvidence(selection.label, keepCursor = true)
                }
                // The post-action snapshot is already fresh. Plan while the animation settles.
                if (vision || after.items.isEmpty()) observe()
                else {
                    screen = after
                    plan(null)
                }
            }
        }
        afterChange(85, ::check)
    }

    private fun draw(action: AgentAction.Draw) {
        if (action.canvas != null && !observing) return fail(R.string.agent_needs_screen)
        val canvas = action.canvas?.let { screen?.item(it)?.takeIf(AgentItem::canvas) }
        if (action.canvas != null && canvas == null) return fail(R.string.agent_canvas_missing)
        val count = action.drawing.strokeCount
        if (canvas != null && screen?.source?.clearCanvas(canvas.target) != true) return fail(R.string.agent_canvas_missing)
        val label = if (canvas != null) service.resources.getQuantityString(R.plurals.agent_canvas, count, count, canvas.label)
            else service.resources.getQuantityString(R.plurals.agent_sketch, count, count)
        preview(action, label, if (canvas == null) Decision.DIRECT else Decision.REVIEW) {
            if (!guard()) return@preview
            val current = source ?: return@preview fail(R.string.agent_focus)
            val shown = if (canvas == null) {
                ink.show(action.drawing, strip.bounds) {
                    if (guard()) offerDrawing(action.drawing)
                }
            } else {
                val target = canvas.target
                val area = Rect(target.left, target.top, target.right, target.bottom)
                val approved = screen?.source ?: return@preview fail(R.string.agent_focus)
                val token = generation
                ink.write(action.drawing, area, strip.bounds, {
                    approved.stillMatches(tree.agentSnapshot(current) { generation == token && valid() })
                }) { ok ->
                    if (ok && focused()) finish(text(R.string.agent_ink_sent), PipMood.PAUSED)
                    else fail(R.string.agent_unverified)
                }
            }
            if (!shown) fail(R.string.agent_canvas_missing)
        }
    }

    private fun offerDrawing(drawing: InkDrawing) {
        stop()
        call?.handoff()
        service.clearCursor()
        val token = generation
        val message = service.resources.getQuantityString(R.plurals.agent_drew, drawing.strokeCount, drawing.strokeCount)
        strip.update(PipMood.DONE, text(R.string.agent_done), message,
            R.string.agent_save, finished = true) {
            if (generation != token) return@update
            main.removeCallbacksAndMessages(null)
            strip.update(PipMood.WORKING, text(R.string.agent_done), text(R.string.agent_saving), finished = true)
            service.reads.execute {
                val saved = service.saveDrawing(drawing)
                main.post {
                    if (generation != token) return@post
                    val mood = if (saved) PipMood.DONE else PipMood.ERROR
                    val status = if (saved) R.string.agent_saved else R.string.agent_save_error
                    strip.update(mood, text(R.string.agent_done), text(status), R.string.close, finished = true) {
                        service.showHandle()
                    }
                    main.postDelayed({ service.showHandle() }, 8000)
                }
            }
        }
        main.postDelayed({ service.showHandle() }, 90_000)
    }

    private fun fail(id: Int) = finish(text(id), PipMood.ERROR)

    private fun finish(message: String, mood: PipMood, keepCursor: Boolean = false) {
        if (!active) return
        stop()
        if (!keepCursor) service.clearCursor()
        ink.clear()
        if (call != null) return call.finished(message, mood)
        val state = when (mood) {
            PipMood.DONE -> R.string.agent_done
            PipMood.PAUSED -> R.string.agent_handed_off
            else -> R.string.agent_stopped
        }
        strip.update(mood, text(state), message, R.string.close, finished = true) { service.showHandle() }
        main.postDelayed({ service.showHandle() }, 6_000L)
    }

    private fun stop() {
        active = false
        phase = Phase.FINISHED
        disconnect()
        advance()
        service.watchContent(false)
        main.removeCallbacksAndMessages(null)
        client?.cancel()
        client = null
        pendingClick = false
        screen = null
        apps = emptyList()
        namedApps = emptyList()
    }

    override fun close() {
        stop()
        source = null
        answer.close()
        ink.close()
        service.clearCursor()
        strip.close()
    }
}

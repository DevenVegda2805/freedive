package dev.freedive

import android.graphics.Rect
import android.os.SystemClock.elapsedRealtime
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal data class PipView(val rows: PipRows, val frame: ScreenFrame?, val keyboard: Boolean) {
    val observedAt = elapsedRealtime()
}

// No model text is an intent, component, key code or URI.
internal class PipActions(
    private val service: ControlService,
    private val strip: AgentStrip,
    private val observer: PipObserver,
    private val progress: PipProgress,
    private val goal: String,
    private val directory: PipDirectory,
    private val preview: suspend (String, ControlTarget?, ControlTarget?) -> Unit,
    private val acting: (PipTool) -> Unit
) {
    private val tree = service.tree
    private val running = observer.running
    private val apps = directory.apps
    private val names = directory.labels
    private fun text(id: Int, vararg args: Any) = service.getString(id, *args)

    private fun changed(): Nothing = throw PipRetry(
        "The screen changed before dispatch. No action was sent. Use the new view.", R.string.pip_changed
    )

    private fun commit(tool: PipTool, source: SelectionSource) {
        observer.check(source)
        if (!strip.visible) throw PipStop(R.string.agent_focus)
        acting(tool)
    }

    private fun checkSearch(query: String, origin: SelectionSource) {
        if (!goal.permitsSearchText(query)) throw PipStop(R.string.agent_search_private)
        if (names.isNotEmpty() && apps.none { it.packageName == origin.packageName && it.label in names })
            throw PipStop(R.string.agent_search_scope)
    }

    suspend fun open(
        tool: PipTool.Open, origin: SelectionSource, view: PipView?, returning: ReturnPlace? = null,
        fromLauncher: Boolean = false
    ): Pair<LaunchableApp, PipEffect> {
        progress.checkDispatch(tool, view?.rows?.screen)
        val destination = directory.resolve(tool.name, returning, progress.dispatched)
        val app = destination.app
        if (app.packageName == origin.packageName && view != null) {
            throw PipRetry("Already in that app. Inspect its current controls.")
        }
        val search = tool.search?.let { query ->
            if (app.label !in names || !goal.permitsSearchText(query) || progress.mode == PipMode.OPEN)
                throw PipRetry("No matching public search request. Open the requested app without a query.",
                    R.string.agent_search_scope)
            observer.read {
                AgentLaunch(app.label, app.packageName, Decision.DIRECT, service.appSearchIntent(app, query), app)
            }.takeIf { it.nativeSearch }
        }
        val description = if (search != null) text(R.string.agent_search, app.label, requireNotNull(tool.search))
            else text(R.string.agent_open, app.label)
        preview(description, null, null)
        val intent = observer.read {
            if (fromLauncher && service.homePackage() != origin.packageName) null
            else if (search != null) search.checkedIntent(service)
            else destination.checkedIntent(service)
        }
            ?: throw PipStop(R.string.agent_missing)
        if (view != null) {
            val current = if (fromLauncher) observer.recheck(view.rows) != null else observer.mayLeave(view.rows)
            if (!current) changed()
        }
        if (service.background?.let { it.displayId == null } != true && observer.read(tree::sessionSource) != origin) throw PipStop(R.string.agent_focus)
        commit(tool, origin)
        if (!running()) throw PipStop(R.string.model_cancelled)
        PipTiming.mark("launch_dispatch")
        try {
            val workspace = service.background
            if (workspace == null) service.startActivity(intent)
            else if (!workspace.launch(intent)) throw PipStop(workspace.failure)
        } catch (stop: PipStop) {
            throw stop
        } catch (_: RuntimeException) {
            throw PipStop(R.string.agent_unverified)
        }
        progress.dispatched(tool, view?.rows?.screen)
        PipTiming.mark("verification_start")
        val after = observer.settle(service.background?.previous ?: origin, setOf(app.packageName), opening = app.packageName,
            foregroundOnly = progress.mode == null || progress.mode == PipMode.OPEN || returning != null)
        PipTiming.mark("action_verified")
        val effect = PipEffect(tool, view?.rows?.screen, null, after,
            submittedSearch = tool.search.takeIf { search != null })
        progress.record(description, effect)
        if (tool.search != null) progress.feedback = if (search == null)
            "Opened this app without submitting a search. Use its controls."
            else if (tool.resultsOnly) "Cite the query heading and a matching result."
            else "Search submitted. This does not prove a selection. Continue from the results."
        return app to effect
    }

    private suspend fun fly(binding: PipBinding) = suspendCancellableCoroutine { reply ->
        service.fly(binding.contact, binding.step, binding.drop) {
            if (reply.isActive) {
                service.waitAtContact()
                reply.resume(Unit)
            }
        }
    }

    private suspend fun currentImage(
        view: PipView, target: ControlTarget?, watch: PipReadout?, checkTarget: Boolean = true
    ): ScreenFrame {
        val previous = view.frame ?: throw PipRetry("Current image unavailable. Use labeled rows only.")
        val fresh = observer.image(view.rows.screen) ?: run {
            PipTiming.mark("invalidated_frame")
            changed()
        }
        if (target?.visualOnly == true && fresh.masked &&
            fresh.source.masks.any { it.overlaps(target.left, target.top, target.right, target.bottom) } &&
            !observer.read { PipPixels.visibleContact(fresh, Rect(target.left, target.top, target.right, target.bottom)) })
            throw PipRetry("The control is partly hidden. Choose a clear target.", R.string.agent_ambiguous)
        if (checkTarget && previous.image != fresh.image) {
            if (target == null) changed()
            val same = observer.read {
                if (target in view.rows.gestures) PipPixels.sameListItem(previous, fresh, target)
                else if (target.visualOnly && !previous.source.canCheckTargetPixels(target))
                    PipPixels.sameIconRow(previous, fresh, target)
                else previous.sameTargetPixels(fresh, target)
            }
            if (!same) {
                PipTiming.mark("invalidated_pixels")
                changed()
            }
        }
        if (watch is PipReadout.Area && !observer.read { PipPixels.sameArea(previous, fresh, watch.bounds) }) changed()
        return fresh
    }

    private fun description(binding: PipBinding): String {
        val name = binding.caption?.label ?: binding.target.label.ifBlank {
            text(if (binding.target.editor) R.string.screen_role_field else R.string.screen_role_button)
        }
        return when (val step = binding.step) {
            is ControlStep.Tap -> text(if (step.hold) R.string.step_hold else R.string.step_tap, name)
            is ControlStep.Type -> text(R.string.step_type, step.text, name)
            is ControlStep.Drag -> text(R.string.step_drag, step.source, step.destination)
            is ControlStep.Scroll -> text(when (binding.target.paneMove(step.direction)) {
                PaneMove.UP -> R.string.step_up
                PaneMove.DOWN -> R.string.step_down
                PaneMove.LEFT -> R.string.step_left
                PaneMove.RIGHT -> R.string.step_right
                PaneMove.FORWARD -> R.string.step_forward
                PaneMove.BACKWARD -> R.string.step_backward
            })
            else -> error("No preview")
        }
    }

    suspend fun perform(
        tool: PipTool, view: PipView, visited: Set<String>, queued: Boolean, watch: List<Int>
    ): PipEffect {
        val rows = view.rows
        val origin = rows.source
        val before = rows.screen
        var atDispatch = before
        val readout = view.readout(watch)
        val closingKeyboard = view.keyboard && tool is PipTool.Key &&
            (tool.key == PipKey.BACK || tool.key == PipKey.HIDE_KEYBOARD)
        val priorEntry = if (closingKeyboard || tool is PipTool.Touch && !tool.hold || tool is PipTool.At)
            progress.entry() else null
        suspend fun checkEntry() {
            if (priorEntry != null && !observer.read { tree.agentMatches(origin, priorEntry, running) })
                throw PipStop(R.string.pip_edit)
        }
        var subject: ControlTarget? = null
        var contact: Rect? = null
        var packages = setOf(origin.packageName)
        var opening: String? = null
        var submittedSearch: String? = null
        val summary: String
        val label = if (tool is PipTool.Touch && !tool.hold && tool.anchor == null && !queued)
            rows.targets[tool.ref]?.takeIf { it in rows.gestures } else null
        when {
            label != null || tool is PipTool.At && view.frame != null && rows.locate(tool) == null -> {
                subject = label
                progress.checkDispatch(tool, before, label)
                if (progress.mode != PipMode.ACT) throw PipStop(R.string.agent_read_only)
                val picture = view.frame ?: changed()
                val box = if (label == null) rows.contact(tool as PipTool.At)
                    else Rect(label.left, label.top, label.right, label.bottom)
                if (view.keyboard) throw PipRetry("Hide the keyboard before a visual press.")
                if (!observer.read { PipPixels.visibleContact(picture, box) })
                    throw PipRetry("No distinct visible target here. Choose a labeled control or a clearer point.")
                summary = if (label == null) text(R.string.pip_visual_tap) else text(R.string.step_tap, label.label)
                preview(summary, label, null)
                strip.reveal(box)
                suspendCancellableCoroutine { reply ->
                    service.flyToPoint(box.centerX(), box.centerY()) {
                        if (reply.isActive) {
                            service.waitAtContact()
                            reply.resume(Unit)
                        }
                    }
                }
                val isolated = label?.takeIf { goal.referenceAction() == null && goal.itemPosition() == null &&
                    !goal.hasTimingCondition() && readout == null }
                val frame = currentImage(view, isolated, readout)
                checkEntry()
                val current = observer.recheck(rows) ?: changed()
                if (!frame.fresh() || label != null && label !in current.listGestures()) changed()
                commit(tool, origin)
                val sent = suspendCancellableCoroutine { reply ->
                    service.agentPress(origin, frame, box, strip.bounds, running) {
                        if (reply.isActive) reply.resume(it)
                    }
                }
                if (!sent) throw PipStop(R.string.agent_unverified)
                contact = box
            }
            tool is PipTool.Key -> {
                progress.checkDispatch(tool, before)
                val key = tool.key
                if (service.background != null && key != PipKey.SEARCH) throw PipRetry(
                    "This Android key affects the main phone. Use the app’s own controls.", R.string.pip_work_back)
                summary = text(when (key) {
                    PipKey.BACK -> R.string.agent_back
                    PipKey.HOME -> R.string.agent_home
                    PipKey.HIDE_KEYBOARD -> R.string.agent_hide_keyboard
                    PipKey.SEARCH -> R.string.agent_submit
                })
                if (key == PipKey.HIDE_KEYBOARD && !view.keyboard) throw PipRetry("Keyboard was not visible.")
                if (key == PipKey.BACK && !view.keyboard && before.editorSizes.any { it > 0 })
                    throw PipStop(R.string.pip_edit)
                if (key == PipKey.SEARCH) {
                    val entry = progress.entry()
                    if (entry == null || before.searchField != SearchField(entry.target.node, entry.text) ||
                        progress.lastEffect?.after?.searchField != before.searchField) {
                        throw PipRetry("No verified search entry with a matching search key.", R.string.agent_search_private)
                    }
                    checkSearch(entry.text, origin)
                    submittedSearch = entry.text
                }
                if (key == PipKey.HOME) {
                    opening = observer.read(service::homePackage) ?: throw PipStop(R.string.agent_missing)
                    packages = setOf(opening)
                } else if (key == PipKey.BACK) packages = visited
                preview(summary, null, null)
                checkEntry()
                if (observer.recheck(rows) == null || service.keyboardVisible() != view.keyboard) changed()
                commit(tool, origin)
                val sent = if (key == PipKey.SEARCH) {
                    observer.read { tree.agentSubmitFocusedSearch(origin, before, running) }
                } else {
                    val action = if (key == PipKey.HOME) SystemNavigation.HOME else SystemNavigation.BACK
                    PipTiming.mark("navigation_dispatch")
                    running() && service.performGlobalAction(action.action)
                }
                if (!sent) throw PipStop(R.string.agent_unverified)
            }
            tool is PipTool.Swipe -> {
                subject = tool.ref?.let(rows::target)
                progress.checkDispatch(tool, before, subject)
                if (view.keyboard) throw PipRetry("Keyboard is visible. Hide it before a swipe.", R.string.agent_keyboard_blocking)
                if (subject == null && (before.editorSizes.isNotEmpty() || before.targets.any { it.canScroll() }))
                    throw PipRetry("No swipe sent. Use scroll with the intended pane id and its listed action.")
                if (!before.canAgentSwipe(subject)) throw PipRetry("Choose a different scrollable pane.")
                summary = text(when (tool.direction) {
                    ScrollDirection.UP -> R.string.agent_swipe_up
                    ScrollDirection.DOWN -> R.string.agent_swipe_down
                    ScrollDirection.LEFT -> R.string.agent_swipe_left
                    ScrollDirection.RIGHT -> R.string.agent_swipe_right
                })
                preview(summary, null, null)
                if (observer.recheck(rows) == null) changed()
                commit(tool, origin)
                val sent = suspendCancellableCoroutine<Boolean?> { reply ->
                    service.agentSwipe(origin, before, tool.direction, { strip.bounds }, running,
                        { if (reply.isActive) reply.resume(it) }, subject,
                        noRoute = { if (reply.isActive) reply.resume(null) })
                } ?: throw PipRetry("No swipe sent. There is no clear path. Use a native control or pane instead.")
                if (!sent) throw PipStop(R.string.agent_unverified)
            }
            else -> {
                val binding = rows.bind(tool, goal, progress.mode, view.frame != null, tree.contactSize(before))
                val target = binding.target
                // A launcher tap has an expected destination. Pin the component instead of trusting a shortcut.
                if ((tool is PipTool.Touch && !tool.hold || tool is PipTool.At) && target.visibleName &&
                    apps.any { it.label.equals(target.label, true) } && observer.read(service::homePackage) == origin.packageName) {
                    if (queued || !target.safeForLaunch())
                        throw PipRetry("Choose the app directly with open, using its exact launcher name.")
                    return open(PipTool.Open(target.label), origin, view, fromLauncher = true).second
                }
                subject = target
                if (tool is PipTool.Type && target.isSearchControl()) checkSearch(tool.text, origin)
                progress.checkDispatch(tool, before, target)
                summary = description(binding)
                val contact = binding.contact
                val wasCovered = strip.bounds.contains((contact.left + contact.right) / 2, (contact.top + contact.bottom) / 2)
                preview(summary, contact, binding.drop)
                if (binding.drop != null) {
                    if (observer.recheck(rows) == null) changed()
                    commit(tool, origin)
                    val sent = suspendCancellableCoroutine { reply ->
                        service.agentDrag(origin, before, target, binding.drop, { strip.bounds }, running,
                            { if (reply.isActive) reply.resume(it) })
                    }
                    if (!sent) throw PipStop(R.string.agent_unverified)
                } else {
                    fly(binding)
                    val visual = target.visualOnly || tool is PipTool.At || queued && view.frame != null
                    // A named transport control can remain fixed while its separate readout advances.
                    val tracking = tool is PipTool.Touch && tool.anchor == null && !tool.hold && !queued &&
                        !visual && watch.isEmpty() && priorEntry == null && before.editorSizes.isEmpty() &&
                        target.operation() != null && target.operation() == goal.operation() &&
                        target.listRow == null && target.visibleName && target.clickable &&
                        before.targets.count { it.label.equals(target.label, true) } == 1 &&
                        goal.itemPosition() == null && !goal.hasTimingCondition()
                    val relative = goal.referenceAction() != null && !tracking
                    val checkImage = visual || relative && view.frame != null
                    val frame = if (checkImage || readout is PipReadout.Area)
                        currentImage(view, target.takeUnless { relative }, readout, checkImage) else null
                    val anchored = relative || tool is PipTool.Touch && tool.anchor != null
                    val independent = tool is PipTool.Touch && !tool.hold && !visual && !anchored && !queued &&
                        watch.isEmpty() && priorEntry == null && !target.mayChangeState() &&
                        progress.lastEffect?.refreshed == null &&
                        goal.itemPosition() == null && !goal.hasTimingCondition()
                    checkEntry()
                    suspend fun checked() = observer.recheck(rows, target.takeIf { independent },
                        ticking = target.takeIf { tracking }, observedAt = view.observedAt) ?: changed()
                    var current = checked()
                    if (binding.step !is ControlStep.Scroll && !service.uncovered(origin, contact, strip.bounds)) {
                        // Android can publish the old overlay region after our layout moved.
                        if (wasCovered) {
                            observer.nextEvent(120)
                            suspendCancellableCoroutine { reply ->
                                strip.afterPreview { if (reply.isActive) reply.resume(Unit) }
                            }
                            current = checked()
                        }
                        if (!wasCovered || !service.uncovered(origin, contact, strip.bounds))
                            throw PipRetry("That control is covered. Reposition the view or hide the keyboard.",
                                R.string.agent_keyboard_blocking)
                    }
                    if (frame?.fresh() == false) changed()
                    commit(tool, origin)
                    var attempted = false
                    val result = observer.read {
                        tree.agentPerform(origin, target, binding.step, current, frame = frame, picturedTarget = visual,
                            independentTap = independent, caption = binding.caption,
                            tapContact = contact.takeIf { binding.step is ControlStep.Tap },
                            tickingSince = view.observedAt.takeIf { tracking }, onAttempt = {
                                attempted = true
                                PipTiming.mark("native_attempt")
                            }) {
                            running() && frame?.fresh() != false
                        }
                    }
                    when (result) {
                        is AgentDispatch.Sent -> {
                            // Use the final Android scan so changes before contact cannot prove an effect.
                            atDispatch = result.before
                            service.cursorDispatched()
                        }
                        AgentDispatch.Rejected -> {
                            if (attempted) throw PipStop(R.string.agent_unverified)
                            observer.check(origin)
                            PipTiming.mark(if (frame?.fresh() == false) "frame_expired" else "native_not_sent")
                            changed()
                        }
                        is AgentDispatch.Changed -> {
                            PipTiming.mark("dispatch_surface_changed")
                            changed()
                        }
                    }
                }
            }
        }
        progress.dispatched(tool, atDispatch, subject)
        PipTiming.mark("verification_start")
        var pixels: PipPixels? = null
        val touched = contact ?: subject?.takeIf { tool is PipTool.Touch && !tool.hold || tool is PipTool.At }
            ?.let { Rect(it.left, it.top, it.right, it.bottom) }
        val form = if (tool is PipTool.Touch || tool is PipTool.At) progress.fields.values(atDispatch) else emptyList()
        val input = (tool as? PipTool.Type)?.let { EditorValue(it.text) }
        fun effect(screen: ControlScreen, receipt: VerifiedEntry? = null) =
            PipEffect(tool, atDispatch, receipt?.target ?: subject, screen, receipt != null,
                closingKeyboard, pixels, readout, submittedSearch, priorEntry, progress.returningTo(atDispatch, screen),
                form, rows.targets.values)
        val after = observer.settle(origin, packages, opening, atDispatch,
            movingPane = subject.takeIf { tool is PipTool.Scroll || tool is PipTool.Swipe },
            waitForChange = tool !is PipTool.Type && !closingKeyboard, closingKeyboard = closingKeyboard, readout = readout,
            awaiting = { page ->
                when {
                    input != null -> page.sameApp(atDispatch) && page.targets.none {
                        it.node.source == subject?.node?.source && it.editorValue == input
                    }
                    touched != null -> effect(page).let { it.uncertain || it.waitingForResult }
                    else -> false
                }
            },
            changedPixels = if (touched == null || view.frame == null || atDispatch != before) null else { page ->
                pixels = observer.visualChange(view.frame, page, touched, watch)
                pixels != null
            })
        val entered = if (tool is PipTool.Type && subject != null) {
            val entry = after.entryAfterType(before, subject, tool.text) ?: throw PipStop(R.string.agent_unverified)
            if (!observer.read { tree.agentMatches(origin, entry, running) }) throw PipStop(R.string.pip_edit)
            observer.entered(origin, entry)
            entry
        } else null
        if (closingKeyboard) {
            if (origin.windowId != after.windowId || !before.sameApp(after) || service.keyboardVisible())
                throw PipStop(R.string.agent_keyboard_blocking)
            checkEntry()
        }
        val effect = effect(after, entered)
        PipTiming.mark(when {
            entered != null || closingKeyboard -> "action_verified"
            effect.observed -> "effect_observed"
            effect.refreshed != null -> "row_refreshed"
            effect.expanded -> "choices_appeared"
            else -> "no_effect"
        })
        progress.record(summary, effect)
        return effect
    }
}

private fun ControlTarget.safeForLaunch() = !checkable && !hasDetails && !visualOnly && label.safeActionLabel()

// Semantic actions may use a visible field above the keyboard, never one behind it.
private fun ControlService.uncovered(source: SelectionSource, target: ControlTarget, strip: Rect): Boolean {
    val x = (target.left + target.right) / 2
    val y = (target.top + target.bottom) / 2
    return (background != null || !strip.contains(x, y)) &&
        surface(source, strip, allowKeyboard = true)?.contains(x, y) == true
}

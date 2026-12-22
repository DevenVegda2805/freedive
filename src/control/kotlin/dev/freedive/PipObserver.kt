package dev.freedive

import android.os.SystemClock.elapsedRealtime
import android.os.SystemClock.uptimeMillis
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal class PipStop(val reason: Int, val window: SelectionSource? = null) : RuntimeException()

internal data class PipSnapshot(val screen: ControlScreen, val frame: ScreenFrame?)

internal class PipObserver(
    private val service: ControlService,
    private val updates: Channel<Unit>,
    val running: () -> Boolean
) {
    private val tree = service.tree
    private val worker = service.reads.asCoroutineDispatcher()
    private var observedFrame: ScreenFrame? = null
    private var latest: ControlScreen? = null
    private var latestAt = 0L
    private var settledPanel: Int? = null
    private var refreshedQuestion = false
    private class Query(val source: SelectionSource, val node: ControlNode, val value: EditorValue)
    private var query: Query? = null

    fun entered(source: SelectionSource, entry: VerifiedEntry) {
        query = if (entry.target.isSearchControl()) Query(source, entry.target.node, EditorValue(entry.text)) else null
    }

    fun canPicture(screen: ControlScreen): Boolean {
        if (screen.visionSafe) return true
        if (!screen.canMaskPicture) return false
        if (screen.editorSizes.none { it > 0 }) return true
        val receipt = query ?: return false
        if (receipt.source != SelectionSource(screen.windowId, screen.packageName) ||
            screen.editorSizes.size != 1) return false
        val box = screen.targets.singleOrNull { it.editor } ?: return false
        return box.node == receipt.node && box.isSearchControl() && box.available && !box.editable &&
            box.editorValue == receipt.value && screen.masks.any {
                it.left <= box.left && it.top <= box.top && it.right >= box.right && it.bottom >= box.bottom
            }
    }

    suspend fun <T> read(block: () -> T): T = withContext(worker) {
        if (!running()) throw PipStop(R.string.model_cancelled)
        block()
    }

    fun check(source: SelectionSource) {
        if (!running() || !service.sameWindow(source.windowId)) throw PipStop(R.string.agent_focus)
        if (tree.isProtected(source)) throw PipStop(R.string.agent_private, source)
    }

    suspend fun nextEvent(limit: Long) {
        if (limit > 0) withTimeoutOrNull(limit) { updates.receive() }
    }

    // Retire the old decision before entering here. A package match alone cannot transfer focus.
    suspend fun followPanel(from: SelectionSource, progress: PipProgress): SelectionSource {
        val id = read { tree.activeWindowId() } ?: throw PipStop(R.string.agent_focus)
        if (id == from.windowId) throw PipStop(R.string.agent_focus)
        val until = elapsedRealtime() + 800
        do {
            val next = read { tree.selectionSource() }
            if (next != null) {
                if (next.windowId != id || next.packageName != from.packageName) throw PipStop(R.string.agent_focus)
                val page = sample(next)
                if (page != null && progress.mayFollow(from, page)) {
                    check(next)
                    return next
                }
            }
            if (read { tree.activeWindowId() } != id) throw PipStop(R.string.agent_focus)
            nextEvent(80)
        } while (elapsedRealtime() < until)
        throw PipStop(R.string.agent_focus)
    }

    // Invalidate a slow request on structural change. Passive counters cannot invalidate every tap.
    suspend fun waitForChange(before: ControlScreen, frame: ScreenFrame?, readingPicture: Boolean) {
        val source = SelectionSource(before.windowId, before.packageName)
        // One eager refresh. Subsequent answers still have to pass a fresh evidence check.
        val refresh = readingPicture && !refreshedQuestion
        val watchPixels = refresh && frame != null
        var nextCapture = elapsedRealtime() + 800L
        var interval = 800L
        var sampleAt = elapsedRealtime() + 120L
        while (true) {
            if (watchPixels) nextEvent(nextCapture - elapsedRealtime()) else updates.receive()
            delay((sampleAt - elapsedRealtime()).coerceAtLeast(0L))
            updates.tryReceive()
            val current = sample(source) ?: return PipTiming.mark("tree_unavailable")
            if (before.replacedBy(current)) return PipTiming.mark("surface_replaced")
            if (refresh && !before.sameContent(current)) {
                refreshedQuestion = true
                return PipTiming.mark("text_replaced")
            }
            if (watchPixels && elapsedRealtime() >= nextCapture) {
                val fresh = image(current)
                if (fresh != null && fresh.image != frame?.image) {
                    refreshedQuestion = true
                    return PipTiming.mark("picture_replaced")
                }
                interval = (interval * 2).coerceAtMost(2500L)
                nextCapture = elapsedRealtime() + interval
            }
            sampleAt = elapsedRealtime() + 240L
        }
    }

    private suspend fun sample(source: SelectionSource): ControlScreen? = read {
        if (tree.isProtected(source)) throw PipStop(R.string.agent_private, source)
        val current = try {
            tree.agentObservation(source, true, running)?.screen
        } catch (_: PrivateField) {
            throw PipStop(R.string.pip_private_field, source)
        }
        if (current?.requiresPerson() == true) throw PipStop(R.string.agent_challenge, source)
        current
    }.also { screen ->
        val prior = query
        if (prior != null && (prior.source != source || screen != null && screen.targets.none {
                it.node == prior.node && it.editorValue == prior.value
            })) query = null
    }

    // Wait from the transition, never from the start of the goal.
    suspend fun settle(
        origin: SelectionSource, packages: Set<String>, opening: String? = null,
        before: ControlScreen? = null, waitForChange: Boolean = false, closingKeyboard: Boolean = false,
        readout: PipReadout? = null, movingPane: ControlTarget? = null, foregroundOnly: Boolean = false,
        restore: PointedControl? = null, awaiting: ((ControlScreen) -> Boolean)? = null,
        changedPixels: (suspend (ControlScreen) -> Boolean)? = null
    ): ControlScreen {
        val start = elapsedRealtime()
        val deadline = start + when {
            opening != null -> 8000
            waitForChange -> 3400
            else -> 1800
        }
        var previous: ControlScreen? = null
        var usableSince: Long? = null
        var stableSince = start
        var tries = 0
        var nextCapture = start + CAPTURE_INTERVAL_MS
        var backoff = CAPTURE_INTERVAL_MS
        while (true) {
            val current = read { tree.selectionSource() }
            if (current != null && current.packageName !in packages && current != origin) {
                throw PipStop(R.string.pip_external)
            }
            val screen = if (current == null || opening != null && current.packageName != opening) null
                else sample(current)
            val now = elapsedRealtime()
            val remaining = deadline - now
            var waiting = false
            if (screen != null) {
                val empty = screen.targets.none { it.available && (it.actionable || it.label.isNotBlank()) }
                val loading = screen.targets.any { it.loadingIndicator() }
                val unchanged = before != null && before.sameViewport(screen, movingPane)
                // A status label can change while a field, panel or requested result is still pending.
                val ready = foregroundOnly || !loading && !empty && (!waitForChange || !unchanged) &&
                    awaiting?.invoke(screen) != true
                val stable = previous?.stillMatches(screen) == true
                if (!stable) stableSince = now
                // An unrelated control can appear before the result we asked to observe.
                val samePanel = before != null && before.sameApp(screen) && before.windowId == screen.windowId &&
                    before.windowBounds == screen.windowBounds && before.sameEditorValues(screen)
                val canObservePixels = changedPixels != null && samePanel && screen.visionSafe && service.agentVision
                val awaitPixels = canObservePixels && readout is PipReadout.Area
                val awaitScene = canObservePixels && readout == null && (unchanged || empty)
                waiting = closingKeyboard && current == origin &&
                    (service.keyboardVisible() || restore != null && !restore.restored(screen)) ||
                    awaitPixels || awaitScene && empty || samePanel && readout is PipReadout.Row &&
                    readout.changedOn(screen) == null && screen.targets.any { it.node == readout.target.node }
                // A slow transition must not spend the settling budget before the first usable row.
                if (!ready || waiting) usableSince = null
                else if (usableSince == null || previous?.windowId != screen.windowId) usableSince = now
                val moving = usableSince?.let { now - it >= 700L } == true
                // Android can report the keyboard hidden before restoring the covered rows.
                // A dialog can report its initial scaled bounds twice before the entrance animation ends.
                val newPanel = screen.layer?.panel == true && screen.windowId != settledPanel
                val settled = ready && (moving || if (newPanel) stable && screen.layer?.moving != true && now - stableSince >= 160L
                    else stable || before == null && opening == null && !closingKeyboard)
                if (remaining <= 0 || !waiting && settled) {
                    if (waiting) PipTiming.mark(if (closingKeyboard) "keyboard_timeout" else "readout_timeout")
                    check(SelectionSource(screen.windowId, screen.packageName))
                    return ready(screen)
                }
                if (opening != null && !foregroundOnly && stable && empty && !loading && !waiting &&
                    screen.visionSafe && service.agentVision && now - start >= 1500 && now >= nextCapture) {
                    val picture = image(screen)
                    if (picture != null) {
                        observedFrame = picture
                        return ready(screen)
                    }
                    nextCapture = elapsedRealtime() + backoff
                    backoff = (backoff * 2).coerceAtMost(1200L)
                }
                if (changedPixels != null && stable && (awaitPixels || awaitScene) && !loading && now >= nextCapture) {
                    if (changedPixels(screen)) {
                        check(SelectionSource(screen.windowId, screen.packageName))
                        return ready(screen)
                    }
                    // Some surfaces draw their result later without sending an event.
                    nextCapture = elapsedRealtime() + backoff
                    backoff = (backoff * 2).coerceAtMost(1200L)
                }
            } else usableSince = null
            if (remaining <= 0) throw PipStop(when {
                current == null -> R.string.pip_unavailable_window
                opening != null && current.packageName != opening -> R.string.agent_unverified
                else -> R.string.agent_private
            })
            previous = screen.takeUnless { closingKeyboard && waiting }
            // Coalesce event storms, then probe even when a custom view sends no events.
            val interval = if (!waiting && screen != null && !screen.sameContentOrNull(before)) 65L
                else (40L shl tries.coerceAtMost(3))
            tries++
            val wake = if (waiting && readout is PipReadout.Area && nextCapture > now) minOf(deadline, nextCapture) else deadline
            nextEvent(minOf(interval, wake - elapsedRealtime()))
            if (elapsedRealtime() - now < 16) delay(16)
        }
    }

    private fun ControlScreen.sameContentOrNull(other: ControlScreen?) = other != null && sameContent(other)

    private fun ready(screen: ControlScreen): ControlScreen {
        latest = screen
        settledPanel = screen.windowId.takeIf { screen.layer?.panel == true }
        latestAt = elapsedRealtime()
        PipTiming.mark("screen_ready")
        return screen
    }

    suspend fun visualChange(
        before: ScreenFrame, screen: ControlScreen, contact: android.graphics.Rect, watch: List<Int>
    ): PipPixels? {
        if (!before.source.sameApp(screen) || !screen.visionSafe || !before.source.visionSafe) return null
        val first = image(screen) ?: return null
        if (first.image == before.image) return null
        val second = image(screen) ?: return null
        val difference = read { PipPixels.between(before, first, second, contact, watch) } ?: return null
        observedFrame = second
        PipTiming.mark("visual_change")
        return difference
    }

    suspend fun snapshot(
        source: SelectionSource, last: ControlScreen?, look: PipTool.Look, closingKeyboard: Boolean = false,
        restore: PointedControl? = null
    ): PipSnapshot {
        val verified = latest?.takeIf { !look.wait && it.windowId == source.windowId &&
            it.packageName == source.packageName && elapsedRealtime() - latestAt in 0..120 &&
            updates.tryReceive().isFailure }
        val screen = verified?.also { PipTiming.mark("observation_reused") }
            ?: settle(source, setOf(source.packageName), before = last.takeIf { look.wait },
                waitForChange = look.wait, closingKeyboard = closingKeyboard, restore = restore)
        latest = null
        if (!look.picture || !service.agentVision || !canPicture(screen)) {
            observedFrame = null
            return PipSnapshot(screen, null)
        }
        val observed = observedFrame
        observedFrame = null
        var transient = false
        val frame = observed?.takeIf { screen.stillMatches(it.source) && it.fresh() }
            ?: image(screen) { transient = true }
        if (frame != null) return PipSnapshot(screen, frame)
        // A transition during capture must not leave the model reading the previous tree.
        val fresh = sample(source) ?: throw PipStop(R.string.agent_private)
        if (!fresh.sameEditorValues(screen)) throw PipStop(R.string.pip_edit)
        if ((!transient && screen.stillMatches(fresh)) || !service.agentVision || !canPicture(fresh))
            return PipSnapshot(fresh, null)
        PipTiming.mark("pair_refreshed")
        image(fresh)?.let { return PipSnapshot(fresh, it) }
        val current = sample(source) ?: throw PipStop(R.string.agent_private)
        if (!current.sameEditorValues(fresh)) throw PipStop(R.string.pip_edit)
        return PipSnapshot(current, null)
    }

    suspend fun image(screen: ControlScreen, busy: () -> Unit = {}): ScreenFrame? {
        if (!service.agentVision || !canPicture(screen) ||
            screen.windowBounds?.valid != true) return null
        val source = SelectionSource(screen.windowId, screen.packageName)
        val pause = service.captureInterval.remaining(screen.windowId, uptimeMillis())
        if (pause > 0) delay(pause)
        check(source)
        val frame = suspendCancellableCoroutine<ScreenFrame?> { reply ->
            service.agentImage(screen, { reply.isActive && running() }, onBusy = {
                busy()
                reply.resume(null)
            }, allowMask = true, denied = {
                reply.resumeWith(Result.failure(PipStop(R.string.agent_private)))
            }) { reply.resume(it) }
        } ?: return null
        val current = sample(source)
        return frame.takeIf { it.fresh() && screen.stillMatches(current) }
    }

    suspend fun recognize(page: AgentScreen, frame: ScreenFrame): ScreenText? {
        if (frame.masked || !frame.canReadText(page, elapsedRealtime())) return null
        val text = suspendCancellableCoroutine<ScreenText?> { reply ->
            frame.recognize(page, { reply.isActive && running() }) { reply.resume(it) }
        }
        if (text?.restricted == true) throw PipStop(R.string.agent_private)
        return text?.takeIf { frame.fresh() && page.source.stillMatches(sample(
            SelectionSource(page.source.windowId, page.source.packageName))) }
    }

    private suspend fun current(rows: PipRows, compareLayers: Boolean = true): ControlScreen? {
        check(rows.source)
        val now = sample(rows.source) ?: return invalidated("unavailable")
        val before = rows.screen
        if (!before.sameEditorValues(now)) throw PipStop(R.string.pip_edit)
        if (before.windowBounds != now.windowBounds) return invalidated("bounds")
        if (compareLayers && before.drawingOrder != now.drawingOrder) return invalidated("layers")
        if (before.visionSafe && !now.visionSafe || before.masks != now.masks) return invalidated("privacy")
        return now
    }

    private fun invalidated(reason: String): ControlScreen? {
        PipTiming.mark("invalidated_$reason")
        return null
    }

    private fun changedRow(previous: ControlTarget, current: ControlTarget?): String = when {
        current == null -> "identity"
        previous.node != current.node -> "structure"
        previous.label != current.label -> "content"
        previous.available != current.available -> "availability"
        previous.editorFocused != current.editorFocused -> "editor_focus"
        previous.left != current.left || previous.top != current.top ||
            previous.right != current.right || previous.bottom != current.bottom -> "geometry"
        else -> "state"
    }

    // A launcher intent binds to an installed component. It doesn't touch the source screen.
    suspend fun mayLeave(rows: PipRows) = current(rows) != null

    suspend fun confirms(
        rows: PipRows, ids: List<Int>, valid: (ControlScreen) -> Boolean = { true }, readback: Boolean = false
    ): Boolean {
        val now = current(rows, compareLayers = !readback || ids.isEmpty()) ?: return false
        if (!valid(now) || now.requiresPerson() || !rows.screen.sameApp(now) ||
            rows.screen.windowId != now.windowId) return false
        if (rows.screen.stillMatches(now)) return true
        if (ids.isEmpty()) return false
        return ids.all { id ->
            val cited = rows.targets[id] ?: return false
            val parent = cited.node.path.substringBeforeLast('.', "")
            fun neighbors(screen: ControlScreen) = screen.targets.filter {
                it.node == cited.node || it.label.equals(cited.label, true) ||
                    it.node.path.substringBeforeLast('.', "") == parent && it.alignedWith(cited) ||
                    cited.listRow != null && cited.listRow == it.listRow ||
                    it.left < cited.right && it.top < cited.bottom && it.right > cited.left && it.bottom > cited.top
            }
            if (now.targets.singleOrNull { it.node == cited.node } != cited) return false
            val nearby = neighbors(now)
            if (neighbors(rows.screen) != nearby) return false
            if (rows.screen.drawingOrder == now.drawingOrder) return@all true
            // Reading a result does not authorize another tap. Check every layer of the cited controls.
            fun layers(screen: ControlScreen) = screen.drawingOrder.filterKeys { path ->
                nearby.any { row ->
                    val node = row.node.path
                    path == node || node.startsWith("$path.") || path.startsWith("$node.")
                }
            }
            val prior = layers(rows.screen)
            (prior.containsKey(cited.node.path) && prior == layers(now)).also {
                if (it) PipTiming.mark("result_layers_stable")
            }
        }
    }

    suspend fun recheck(
        rows: PipRows, target: ControlTarget? = null, ticking: ControlTarget? = null, observedAt: Long = 0
    ): ControlScreen? {
        val now = current(rows, compareLayers = target == null) ?: return null
        val before = rows.screen
        if (before.stillMatches(now)) return now
        if (ticking != null && before.separateTick(now, ticking, elapsedRealtime() - observedAt)) {
            PipTiming.mark("stable_control")
            return now
        }
        if (target == null) {
            val row = before.targets.firstOrNull { it !in now.targets }
            return invalidated(when {
                before.layer?.bounds != now.layer?.bounds -> "window_bounds"
                before.layer?.over != now.layer?.over -> "window_parent"
                before.layer?.dialog != now.layer?.dialog -> "dialog_state"
                before.layer != now.layer -> "window_layer"
                before.targets.size != now.targets.size -> "row_count"
                row != null -> "context_" + changedRow(row, now.targets.singleOrNull { it.node == row.node })
                else -> "context"
            })
        }
        val current = now.targets.singleOrNull { it.node == target.node }
        if (current != target) return invalidated("target_" + changedRow(target, current))
        if (!before.sameTargetArea(now, target)) return invalidated("neighbors")
        return now
    }
}

// An app may append a separate notice after the selected page has loaded.
internal fun ControlScreen.detachedNotice(size: Int, target: ControlTarget): Boolean {
    if (size !in 1 until targets.size || !visionSafe || masks.isNotEmpty() || editorSizes.isNotEmpty() ||
        searchField != null || target.listRow != null || !target.navigationOnly(this)) return false
    val prefix = targets.take(size)
    if (target !in prefix || prefix.none { it.selected }) return false
    val bottom = prefix.maxOf { it.bottom }
    val added = targets.drop(size)
    return added.any { !it.actionable && it.visibleName } && added.all {
        it.top >= bottom && it.bottom > it.top && it.left < it.right && !it.editor && !it.selected &&
            !it.node.navigationRole() && !it.checkable && !it.scrollable && !it.draggable && it.listRow == null &&
            it.visibleName && !it.hiddenEffect() && !it.node.path.startsWith(target.node.path + ".")
    }
}

internal fun ControlScreen.sameTargetArea(current: ControlScreen, target: ControlTarget): Boolean {
    if (requiresPerson() || current.requiresPerson() || !sameApp(current) || windowId != current.windowId ||
        windowBounds != current.windowBounds || !sameEditorValues(current) || searchField != current.searchField ||
        visionSafe != current.visionSafe || masks != current.masks || tabRows != current.tabRows || cells != current.cells ||
        target.editor || target.visualOnly || target.listRow != null || target.hasDetails || target.label.isBlank())
        return false
    if (targets.singleOrNull { it.label.equals(target.label, true) } != target ||
        current.targets.singleOrNull { it.label.equals(target.label, true) } != target) return false
    if (current.detachedNotice(targets.size, target) && current.targets.take(targets.size) == targets &&
        drawingOrder.all { (path, layer) -> current.drawingOrder[path] == layer }) return true
    val margin = (target.bottom - target.top).coerceAtLeast(1)
    val parent = target.node.path.substringBeforeLast('.')
    // A distant, passive text leaf can blink during inference. Keep the button's entire branch and hit area.
    fun ControlScreen.independentLeaf(t: ControlTarget): Boolean {
        if (!t.visibleName || t.node.className != "android.widget.TextView" || t.actionable || t.editor ||
            t.checkable || t.selected || t.hasDetails || t.caption != null || t.listRow != null || t.unsafeAction() ||
            t.node == target.caption || t.node.path.startsWith(target.node.path + ".") ||
            target.node.path.startsWith(t.node.path + ".") || t.node.path.substringBeforeLast('.') == parent ||
            targets.any { it.node.path.startsWith(t.node.path + ".") }) return false
        return t.bottom <= target.top - margin || t.top >= target.bottom + margin
    }
    if (drawingOrder == current.drawingOrder &&
        targets.filterNot { independentLeaf(it) } == current.targets.filterNot { current.independentLeaf(it) })
        return true
    if (target.caption != null) return false
    fun relevant(t: ControlTarget): Boolean {
        return t.actionable || t.editor || t.checked != null || t.selected || !t.available ||
            t.node.path.substringBeforeLast('.') == parent ||
            t.right > target.left - margin && t.left < target.right + margin &&
            t.bottom > target.top - margin && t.top < target.bottom + margin
    }
    val old = targets.filter(::relevant)
    val fresh = current.targets.filter(::relevant)
    if (old.size != fresh.size) return false
    // Android can flatten several sections under one parent. Keep the intervening row fixed.
    for (i in old.indices) {
        val a = old[i]
        val b = fresh[i]
        if (a == b) continue
        if (!a.visibleName || !b.visibleName || a.actionable || a.editor || a.checkable || a.selected ||
            a.listRow != null || a.caption != null || a.hasDetails || a.node.className != "android.widget.TextView" ||
            a.node.path.substringBeforeLast('.') != parent || a.right <= b.left || b.right <= a.left ||
            a.copy(label = b.label, left = b.left, right = b.right) != b) return false
        val above = a.bottom <= target.top - margin
        if (!above && a.top < target.bottom + margin) return false
        if (old.indices.none { j ->
                val row = old[j]
                row == fresh[j] && row.node.path.substringBeforeLast('.') == parent &&
                    if (above) row.top >= a.bottom && row.bottom <= target.top
                    else row.top >= target.bottom && row.bottom <= a.top
            }) return false
    }
    if (drawingOrder == current.drawingOrder) return true
    // Only an off-target, passive text leaf may appear or disappear. Never accept reordered layers.
    fun ControlScreen.keepsLayers(other: ControlScreen): Boolean = drawingOrder.all { (path, layer) ->
        val next = other.drawingOrder[path]
        if (next != null) next == layer else targets.singleOrNull { it.node.path == path }?.let {
            !relevant(it) && it.visibleName && it.node.className == "android.widget.TextView" &&
                targets.none { child -> child.node.path.startsWith("$path.") }
        } == true
    }
    return keepsLayers(current) && current.keepsLayers(this)
}

package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.appwidget.AppWidgetHostView
import android.content.Intent
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.Spanned
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction as Action
import android.view.accessibility.AccessibilityWindowInfo as Window
import java.text.DateFormatSymbols
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal inline fun <T> AccessibilityService.withWindows(read: (List<Window>) -> T): T {
    val display = (this as? ControlService)?.workDisplay ?: Display.DEFAULT_DISPLAY
    val all = if (display != Display.DEFAULT_DISPLAY) windowsOnAllDisplays else null
    val current = if (all == null) windows else all[display].orEmpty()
    return try {
        read(current)
    } finally {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < 33) {
            if (all == null) current.forEach { it.recycle() }
            else for (i in 0 until all.size()) all.valueAt(i).forEach { it.recycle() }
        }
    }
}

internal sealed interface AgentDispatch {
    data class Sent(val before: ControlScreen) : AgentDispatch
    data object Rejected : AgentDispatch
    data class Changed(val screen: ControlScreen) : AgentDispatch
}

internal data class AgentObservation(val screen: ControlScreen, val retried: Boolean)

private class StaleRead : RuntimeException()
internal class PrivateField : IllegalArgumentException()

private fun checkScan(available: Boolean, stage: String) {
    if (!available) {
        PipTiming.mark(stage)
        throw IllegalArgumentException(stage)
    }
}

internal class ControlTree(
    private val service: AccessibilityService, private val onProtected: (SelectionSource) -> Unit
) {
    private val lock = service.getSystemService(KeyguardManager::class.java)
    private val power = service.getSystemService(PowerManager::class.java)
    private val displays = service.getSystemService(DisplayManager::class.java)
    private val protectedWindows = ConcurrentHashMap<Int, String>()
    private val dialogs = ConcurrentHashMap<Int, String>()

    fun contactSize(screen: ControlScreen): Int {
        val id = screen.layer?.display ?: Display.DEFAULT_DISPLAY
        val context = if (id == Display.DEFAULT_DISPLAY) service else {
            val display = displays.getDisplay(id) ?: return Int.MAX_VALUE
            service.createDisplayContext(display)
        }
        return kotlin.math.ceil(8 * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    }

    // A modal can hide the underlying window from Android's entire accessibility list.
    fun windowState(event: AccessibilityEvent) {
        val name = event.className?.toString() ?: return
        if (event.windowId >= 0 && (name.endsWith("Dialog") || name.endsWith("PopupWindow"))) {
            dialogs[event.windowId] = event.packageName?.toString() ?: return
            PipTiming.mark("dialog_announced")
        }
    }

    // A known secure window cannot be shared by switching to labels alone.
    fun protect(screen: ControlScreen) {
        if (Looper.myLooper() != Looper.getMainLooper()) return service.mainExecutor.execute { protect(screen) }
        // A dialog can take focus before Android delivers the denial.
        val present = try {
            service.withWindows { windows -> windows.any { it.id == screen.windowId } }
        } catch (_: RuntimeException) {
            false
        }
        if (present) protectedWindows[screen.windowId] = screen.packageName
        // A later task may already have queued labels from this window.
        onProtected(SelectionSource(screen.windowId, screen.packageName))
    }

    fun windowRemoved(id: Int) {
        protectedWindows.remove(id)
        dialogs.remove(id)
    }

    private fun isProtected(id: Int, pkg: String) = protectedWindows[id] == pkg

    internal fun isProtected(source: SelectionSource): Boolean = isProtected(source.windowId, source.packageName)

    fun snapshot(): ControlScreen? = snapshot(null)

    fun snapshot(entry: VerifiedEntry?): ControlScreen? = inspect { screen, scan ->
        screen.takeIf { entry == null || scan.matches(entry.target, entry.text) }
    }

    fun agentSnapshot(source: SelectionSource, running: () -> Boolean): ControlScreen? = try {
        PipTiming.mark("recheck_start")
        inspect(expectedSource = source, agent = true, running = running) { screen, _ -> screen }
    } finally {
        PipTiming.mark("recheck_end")
    }

    fun documentSnapshot(source: SelectionSource, running: () -> Boolean): ControlScreen? =
        inspect(expectedSource = source, agent = true, document = true, running = running) { screen, _ -> screen }

    // Only observation can retry. Each check and each dispatch gets one complete scan.
    fun agentObservation(source: SelectionSource, running: () -> Boolean) =
        agentObservation(source, false, running)

    fun agentObservation(
        source: SelectionSource, reportPrivate: Boolean, running: () -> Boolean
    ): AgentObservation? = try {
        PipTiming.mark("tree_start")
        observe(source, running, reportPrivate)
    } finally {
        PipTiming.mark("tree_end")
    }

    private fun observe(source: SelectionSource, running: () -> Boolean, reportPrivate: Boolean): AgentObservation? {
        var interrupted = false
        val first = inspect(expectedSource = source, agent = true, running = running,
            reportPrivate = reportPrivate, stale = { interrupted = true }) {
            screen, _ -> screen
        }
        if (first != null) return AgentObservation(first, false)
        if (!interrupted || !running() || selectionSource() != source) return null
        return inspect(expectedSource = source, agent = true, running = running, reportPrivate = reportPrivate) {
            screen, _ -> AgentObservation(screen, true)
        }
    }

    fun agentPerform(
        source: SelectionSource, target: ControlTarget, step: ControlStep, observed: ControlScreen,
        pauseElapsed: Long? = null, frame: ScreenFrame? = null, picturedTarget: Boolean = false,
        independentTap: Boolean = false, caption: ControlTarget? = null, tickingSince: Long? = null,
        tapContact: ControlTarget? = null,
        onAttempt: () -> Unit = {},
        running: () -> Boolean
    ): AgentDispatch = inspect(expectedSource = source, agent = true, running = running) { current, scan ->
        if (!observed.stillMatches(current)) {
            val singleTap = step is ControlStep.Tap && !step.hold
            if (!singleTap || !(independentTap && observed.sameTargetArea(current, target) ||
                    tickingSince != null && observed.separateTick(current, target, SystemClock.elapsedRealtime() - tickingSince) ||
                    pauseElapsed != null && observed.counterTick(current, target, pauseElapsed)))
                return@inspect AgentDispatch.Changed(current)
        }
        if (current.targets.singleOrNull { it.node == target.node } != target) return@inspect AgentDispatch.Rejected
        if (tapContact != null && current.tapContact(target, contactSize(current)) != tapContact)
            return@inspect AgentDispatch.Changed(current)
        if (caption != null) {
            if (step !is ControlStep.Tap || step.hold || step.label != caption.label ||
                current.captionParents()[caption] != target) return@inspect AgentDispatch.Rejected
        } else if ((target.visualOnly || step is ControlStep.Tap && target.label.isBlank()) &&
            !current.canTapIcon(target, step, frame, SystemClock.elapsedRealtime(), picturedTarget))
            return@inspect AgentDispatch.Rejected
        if (step is ControlStep.Tap && !(if (step.hold) target.longClickable else target.clickable) ||
            step is ControlStep.Type && !target.editable ||
            step is ControlStep.Scroll && step.direction !in target.scrollActions) return@inspect AgentDispatch.Rejected
        fun ready() = running() && (!target.visualOnly || service.agentVision && frame?.fresh() == true)
        var attempted = false
        val sent = scan.perform(target, step, ::ready) {
            val focused = ready() && selectionSource() == source && ready()
            if (focused && !attempted) {
                attempted = true
                onAttempt()
            }
            focused
        }
        if (sent) AgentDispatch.Sent(current) else AgentDispatch.Rejected
    } ?: AgentDispatch.Rejected

    fun agentMatches(source: SelectionSource, entry: VerifiedEntry, running: () -> Boolean): Boolean =
        inspect(expectedSource = source, agent = true, running = running) { screen, scan ->
            !screen.requiresPerson() && scan.matches(entry.target, entry.text, screen.searchField)
        } == true

    fun agentSubmitSearch(source: SelectionSource, entry: VerifiedEntry, running: () -> Boolean): SearchDispatch =
        inspect(expectedSource = source, agent = true, running = running) { screen, scan ->
            if (screen.requiresPerson()) return@inspect SearchDispatch.CHANGED
            val field = screen.searchField ?: return@inspect SearchDispatch.NO_KEY
            if (field.node != entry.target.node || !scan.matches(entry.target, entry.text, field))
                return@inspect SearchDispatch.CHANGED
            scan.submit(field) { running() && selectionSource() == source && running() }
        } ?: SearchDispatch.CHANGED

    fun agentSubmitFocusedSearch(source: SelectionSource, observed: ControlScreen, running: () -> Boolean): Boolean =
        inspect(expectedSource = source, agent = true, running = running) { screen, scan ->
            val field = observed.searchField ?: return@inspect false
            observed.stillMatches(screen) && scan.submit(field) {
                running() && selectionSource() == source && running()
            } == SearchDispatch.SENT
        } == true

    fun selectedState(source: SelectionSource, label: String, running: () -> Boolean): Boolean? {
        if (!selectableLabel(label) || !running()) return null
        fun observe(): SelectionAnswer? {
            if (!running()) return null
            val probe = SelectionProbe(label)
            return inspect(expectedSource = source, selection = probe, running = running) { screen, _ ->
                if (screen.needsUser) null else probe.answer()
            }
        }
        val first = observe() ?: return null
        return first.takeIf { running() && it == observe() }?.target?.selected
    }

    private val settingsPackage by lazy {
        val flags = android.content.pm.PackageManager.MATCH_SYSTEM_ONLY or android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
        service.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), flags)
            ?.activityInfo?.packageName?.takeUnless { it == "android" }
    }

    fun isSettings(source: SelectionSource) = source.packageName == settingsPackage

    fun selectionSource() = source(allowSettings = false)

    // A user can leave Android Settings without granting any access to its controls.
    fun sessionSource() = source(allowSettings = true)

    fun launchWindow(): LaunchWindow {
        var inaccessible: Int? = null
        var waitingForRoot = false
        var layout: WindowBounds? = null
        val destination = source(allowSettings = true, eligible = { window ->
            val bounds = Rect().also(window::getBoundsInScreen)
            val transition = if (Build.VERSION.SDK_INT >= 34) window.transitionTimeMillis else 0L
            val rotation = displays.getDisplay(window.displayId)?.rotation ?: -1
            layout = WindowBounds(bounds.left, bounds.top, bounds.right, bounds.bottom, rotation, transition)
            window.isActive && window.isFocused && layout?.valid == true
        }) { id, missing ->
            inaccessible = id
            waitingForRoot = missing
        }
        return LaunchWindow(destination, inaccessible, waitingForRoot, layout)
    }

    data class LaunchWindow(
        val destination: SelectionSource?, val inaccessible: Int?, val waitingForRoot: Boolean, val layout: WindowBounds?
    )

    private fun source(
        allowSettings: Boolean, eligible: ((Window) -> Boolean)? = null, blocked: ((Int, Boolean) -> Unit)? = null
    ): SelectionSource? = try {
        active { window, _, _ ->
            if (eligible?.invoke(window) == false) return@active null
            val root = window.root
            try {
                val pkg = root?.packageName?.toString()
                if (pkg != null && service.pipAllows(pkg) && (if (pkg == settingsPackage) allowSettings else controlApp(pkg, service.packageName))) {
                    SelectionSource(window.id, pkg)
                } else {
                    blocked?.invoke(window.id, root == null)
                    null
                }
            } finally {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT < 33) root?.recycle()
            }
        }
    } catch (_: RuntimeException) {
        null
    }

    fun activeWindowId(): Int? = try {
        active { window, _, _ -> window.id }
    } catch (_: RuntimeException) {
        null
    }

    fun initialScreen(windowId: Int): ControlScreen? {
        // The overlay can invalidate Android's first read while it attaches.
        val screen = snapshot() ?: snapshot()
        return screen?.takeIf { it.windowId == windowId }
    }

    fun perform(
        screen: ControlScreen, step: ControlStep, entries: List<VerifiedEntry>, running: () -> Boolean
    ): Boolean {
        val target = screen.resolve(step) ?: return false
        return inspect { current, scan ->
            if (current != screen || !running() || !entries.all { scan.matches(it.target, it.text) }) return@inspect false
            if (step is ControlStep.Drag) drag(screen, scan, target, step, running)
            else scan.perform(target, step, running)
        } == true
    }

    fun agentDrag(
        origin: SelectionSource, screen: ControlScreen, from: ControlTarget, to: ControlTarget,
        running: () -> Boolean, unobscured: () -> Boolean, started: () -> Unit
    ): Boolean = inspect(expectedSource = origin, agent = true, running = running) { current, scan ->
        screen.stillMatches(current) && current.canAgentDrag(from, to) &&
            drag(current, scan, from, ControlStep.Drag(from.label, to.label), running, origin, unobscured, started)
    } == true

    private fun drag(
        screen: ControlScreen, scan: ControlScan, source: ControlTarget, step: ControlStep.Drag,
        running: () -> Boolean, origin: SelectionSource? = null, unobscured: () -> Boolean = { true },
        started: () -> Unit = {}
    ): Boolean {
        fun ready() = running() && (origin == null || selectionSource() == origin) && unobscured() && running()
        if (Build.VERSION.SDK_INT < 32 || screen.decision(step, false, false) != Decision.REVIEW) return false
        val target = screen.resolve(ControlStep.Point(step.destination)) ?: return false
        val node = scan.ready(source, running) ?: return false
        if (node.actionList.none { it.id == Action.ACTION_DRAG_START.id } ||
            node.actionList.any { it.id == Action.ACTION_DRAG_CANCEL.id }) return false
        if (!ready()) return false
        if (origin != null) PipTiming.mark("gesture_dispatch")
        if (!running() || !node.performAction(Action.ACTION_DRAG_START.id)) return false
        var dropped = false
        try {
            started()
            // Android reveals drop actions only after the drag starts.
            dropped = inspect(expectedSource = origin, agent = origin != null, running = running) { current, fresh ->
                if (current != screen || !running()) return@inspect false
                val from = fresh.ready(source, running) ?: return@inspect false
                val to = fresh.ready(target, running) ?: return@inspect false
                from.actionList.any { it.id == Action.ACTION_DRAG_CANCEL.id } &&
                    to.actionList.any { it.id == Action.ACTION_DRAG_DROP.id } &&
                    ready() && to.performAction(Action.ACTION_DRAG_DROP.id)
            } == true
            return dropped
        } finally {
            if (!dropped && node.refresh() && node.windowId == screen.windowId &&
                node.key(source.node.path) == source.node && node.actionList.any { it.id == Action.ACTION_DRAG_CANCEL.id }) {
                node.performAction(Action.ACTION_DRAG_CANCEL.id)
            }
        }
    }

    fun observedAfter(before: ControlScreen, step: ControlStep, next: ControlStep?): ControlScreen? =
        inspect { current, scan ->
            when {
                !before.sameApp(current) -> current
                step is ControlStep.Type -> {
                    val field = before.resolve(step) ?: return@inspect null
                    current.takeIf { scan.matches(field, step.text) }
                }
                next != null -> current.takeIf { before.canContinue(step, next, it) }
                else -> current.takeUnless { it == before }
            }
        }

    private fun <T> inspect(
        expectedSource: SelectionSource? = null, selection: SelectionProbe? = null,
        agent: Boolean = false, document: Boolean = false,
        running: () -> Boolean = { true }, stale: (() -> Unit)? = null,
        reportPrivate: Boolean = false,
        read: (ControlScreen, ControlScan) -> T
    ): T? {
        if (!running()) return null
        val nodes = mutableListOf<Node>()
        return try {
            val fresh = Build.VERSION.SDK_INT >= 33 && service.clearCache()
            val scan = active { window, windows, clip ->
                if (!running() || expectedSource != null && window.id != expectedSource.windowId) return@active null
                val root = window.root ?: return@active null
                nodes.add(root)
                val pkg = root.packageName?.toString() ?: return@active null
                if (!service.pipAllows(pkg) || isProtected(window.id, pkg) || pkg == settingsPackage || !controlApp(pkg, service.packageName) ||
                    expectedSource != null && pkg != expectedSource.packageName) return@active null
                val bounds = Rect().also(window::getBoundsInScreen)
                val viewport = if (agent && Build.VERSION.SDK_INT >= 34 && service.agentVision) {
                    displays.getDisplay(window.displayId)?.let {
                        WindowBounds(bounds.left, bounds.top, bounds.right, bounds.bottom,
                            it.rotation, window.transitionTimeMillis)
                    }
                } else null
                val layer = if (agent) {
                    val dialog = dialogs[window.id] == pkg
                    val over = window.underlyingWindow(windows, bounds)
                    ControlWindow(window.displayId, InkBox(bounds.left, bounds.top, bounds.right, bounds.bottom),
                        over, dialog, (dialog || over != null) && root.isMoving(bounds))
                } else null
                ControlScan(pkg, window.id, nodes, fresh, selection, running, agent, service, viewport, document, layer) {
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .resolveActivity(service.packageManager)?.packageName == pkg
                }.apply { visit(root, "0", clip ?: bounds, true) }
            } ?: return null
            val screen = scan.screen()
            if (Build.VERSION.SDK_INT >= 33) service.clearCache()
            if (!running()) return null
            if (expectedSource != null) {
                if (selectionSource() != expectedSource) return null
            } else if (activeWindowId() != screen.windowId) return null
            if (!running() || isProtected(screen.windowId, screen.packageName)) return null
            read(screen, scan)
        } catch (_: StaleRead) {
            if (agent) PipTiming.mark("tree_stale")
            stale?.invoke()
            null
        } catch (error: IllegalArgumentException) {
            if (agent) PipTiming.mark("tree_rejected")
            if (reportPrivate && error is PrivateField) throw error
            null
        } catch (_: RuntimeException) {
            // Android can invalidate a window at any point during a read.
            if (agent) PipTiming.mark("tree_interrupted")
            null
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) nodes.forEach { it.recycle() }
        }
    }

    // Compare the live projection with the window's intrinsic layout during dialog animation.
    private fun Node.isMoving(bounds: Rect): Boolean {
        if (!refresh()) throw StaleRead()
        if (Build.VERSION.SDK_INT < 34) return false
        val local = Rect().also(this::getBoundsInWindow)
        if (local.isEmpty) return false
        val projected = Rect().also(this::getBoundsInScreen)
        local.offset(bounds.left, bounds.top)
        val moving = local != projected || !bounds.contains(local)
        if (moving) PipTiming.mark("panel_in_motion")
        return moving
    }

    // Identify a smaller foreground panel without reading the content behind it.
    private fun Window.underlyingWindow(windows: List<Window>, bounds: Rect): Int? {
        val below = windows.filter {
            it.displayId == displayId && it.layer < layer && it.type == Window.TYPE_APPLICATION &&
                !it.isInPictureInPictureMode
        }.maxByOrNull { it.layer } ?: return null
        val parent = Rect().also(below::getBoundsInScreen)
        return below.id.takeIf { !bounds.isEmpty && bounds != parent && parent.contains(bounds) }
    }

    private fun <T> active(read: (Window, List<Window>, Rect?) -> T): T? {
        if (!power.isInteractive || lock.isKeyguardLocked || lock.isDeviceLocked) return null
        return service.withWindows { windows ->
            val workspace = (service as? ControlService)?.background
            if (workspace != null) {
                val (app, clip) = workspace.appWindow(windows) ?: return null
                return read(app, windows, clip)
            }
            val window = windows.singleOrNull {
                it.displayId == Display.DEFAULT_DISPLAY && (it.isActive || it.isFocused) &&
                    it.type != Window.TYPE_ACCESSIBILITY_OVERLAY && it.type != Window.TYPE_INPUT_METHOD
            } ?: return null
            if (window.type != Window.TYPE_APPLICATION || window.isInPictureInPictureMode) return null
            read(window, windows, null)
        }
    }
}

// Native nodes live only for the duration of one read.
internal class ControlScan(
    private val pkg: String,
    private val windowId: Int,
    private val nodes: MutableList<Node>,
    private val fresh: Boolean,
    private val selection: SelectionProbe? = null,
    private val running: () -> Boolean = { true },
    private val agent: Boolean = false,
    private val service: AccessibilityService? = null,
    private val windowBounds: WindowBounds? = null,
    private val document: Boolean = false,
    private val layer: ControlWindow? = null,
    isHome: () -> Boolean
) {
    private val home by lazy(LazyThreadSafetyMode.NONE, isHome)
    private val opaqueRegions = mutableListOf<ControlTarget>()
    private val masks = mutableListOf<ScreenMask>()
    private val cells = mutableListOf<ControlTarget>()
    private var visionSafe = agent
    private var needsUser = false
    private val editorSizes = mutableListOf<Int>()
    private val deadline = SystemClock.elapsedRealtime() + 2_000
    private val targets = mutableListOf<ControlTarget>()
    private val drawingOrder = mutableMapOf<String, Int>()
    private val byId = mutableMapOf<ControlNode, Node>()
    private val linkedLabels = mutableSetOf<Node>()
    private var visibleNodes: Set<Node>? = null
    private val tabGroups = mutableMapOf<SelectionCollection, MutableList<SelectionEvidence?>>()
    private val maskedRows = mutableSetOf<SelectionCollection>()
    private val maskedTabs = mutableListOf<Node>()

    fun screen(): ControlScreen {
        if (needsUser) return ControlScreen(pkg, windowId, emptyList(), needsUser = true)
        val uncovered = targets.outsideRegions(opaqueRegions)
        val visible = if (maskedTabs.isEmpty()) uncovered else {
            // Compare names locally. A hidden tab must not make a duplicate look unique.
            val names = maskedTabs.flatMap { listOf(it.text, it.hintText, it.contentDescription) }
                .mapNotNull(::controlLabel)
            uncovered.map { row ->
                if (names.any { it.equals(row.label, true) }) row.copy(available = false) else row
            }
        }
        if (agent) {
            // A clipped subtree can still be referenced by a visible control.
            val readable = visible.filter { it.available }.mapNotNullTo(mutableSetOf()) { byId[it.node] }
            checkScan(readable.containsAll(linkedLabels), "tree_unavailable_label")
            visibleNodes = readable
        }
        val search = if (agent && !needsUser && service != null && Build.VERSION.SDK_INT >= 33) {
            visible.singleOrNull { it.editor && it.available && !it.editable && byId[it.node]?.isFocused == true }
                ?.let { target -> service.searchField(byId.getValue(target.node), target.node) }
        } else null
        val tabs = tabGroups.mapNotNull { (group, cells) ->
            val peers = group.complete(cells)
            if (group in maskedRows && peers == null) throw StaleRead()
            peers?.map { it.node }
        }
        return ControlScreen(pkg, windowId, visible, visionSafe && masks.isEmpty(), editorSizes.toList(), needsUser, search,
            tabs, windowBounds, if (visionSafe) masks.toList() else emptyList(), drawingOrder, cells, layer)
    }

    fun visit(
        node: Node, path: String, clip: Rect, enabled: Boolean, collection: SelectionCollection? = null,
        listSize: Int = 0
    ) {
        // A truncated tree could hide another match.
        checkScan(running(), "tree_cancelled")
        checkScan(nodes.size <= 512 && path.length <= 96, "tree_scan_limit")
        if (SystemClock.elapsedRealtime() >= deadline) throw StaleRead()
        // Android 16 can mark a visible row hidden even after clearing the cache.
        if ((!fresh || !node.isVisibleToUser) && !node.refresh()) throw StaleRead()
        if (!node.isVisibleToUser) return
        val widget = agent && isAgentWidget(pkg, node.packageName?.toString(), node.className) { home }
        val id = node.key(path)
        val tabRow = collection?.takeIf {
            agent && selection == null && it.rows == 1 && it.columns > 1
        }
        val tab = tabRow != null && !widget && id.navigationRole()
        val opaque = checkPrivacy(node, widget, if (tab) id else null) || widget
        if (opaque) visionSafe = false
        val bounds = Rect().also(node::getBoundsInScreen)
        val visible = Rect(bounds)
        if (!visible.intersect(clip)) {
            if (opaque && !widget) throw StaleRead()
            return
        }
        // Sibling order matters for accessibility clicks even with screenshots off.
        if (agent && !opaque) drawingOrder[path] = node.drawingOrder
        val active = enabled && node.isEnabled
        val available = active && clip.contains(bounds)
        val region = if (opaque) id.opaqueRegion(visible.left, visible.top, visible.right, visible.bottom) else null
        if (tabRow != null) {
            // Only the anonymous cell position of a masked tab counts toward the row.
            if (opaque && !widget) {
                maskedRows.add(tabRow)
                maskedTabs.add(node)
                if (verificationCue(node.text) || verificationCue(node.hintText) ||
                    verificationCue(node.contentDescription)) needsUser = true
            }
            val cell = if (tab && node.actionLabel(Node.ACTION_CLICK)?.safeActionLabel() != false) {
                selectionCell(node, region?.node ?: id, bounds, available, tabRow)
            } else null
            tabGroups.getOrPut(tabRow) { mutableListOf() }.add(cell)
        }
        if (region != null) {
            require(targets.size < 160)
            opaqueRegions.add(region)
            targets.add(region)
            return
        }
        if (selection != null) {
            // An observation creates no actionable targets and does not change the normal scan.
            val editor = node.isEditor()
            val associated = if (editor || node.collectionItemInfo != null) associatedLabel(node) else null
            if (node.requestsVerification(editor, associated)) needsUser = true
            if (editor) {
                checkEditorLabels(node.hintText, node.contentDescription, associated)
                return
            }
            if (node.collectionItemInfo != null) {
                selection.record(listOf(node.text, node.contentDescription, node.hintText, associated),
                    collection, selectionCell(node, id, bounds, available, collection))
            }
            val children = if (node.collectionInfo == null) collection else singleChoice(node, id)
            visitChildren(node, path, visible, active, children)
            return
        }
        val row = describe(node, id, bounds, available, listSize)
        byId[id] = node
        val index = targets.size
        // Keep unreadable siblings in the count when evaluating a container.
        val named = row.editor || !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank() ||
            !node.hintText.isNullOrBlank() || row.label.isNotEmpty()
        // Some Android lists report unknown dimensions but still identify individual item bounds.
        val cell = if (agent && !document && !named && !row.actionable && !row.checkable &&
            !node.isHeading && node.childCount > 0 && row.available) node.collectionItemInfo?.takeIf {
                it.rowIndex >= 0 && it.rowSpan == 1 && it.columnIndex == 0 && it.columnSpan == 1
            } else null
        if (cell != null) cells.add(row.copy(collectionIndex = cell.rowIndex))
        if (named || row.actionable || row.checkable) {
            checkScan(index < 160, "tree_target_limit")
            targets.add(row)
        }
        if (row.editor) return
        visitChildren(node, path, visible, active, if (agent) singleChoice(node, id) else null)

        // Many Android rows expose a title inside an otherwise unnamed button.
        if (!document && !named && (row.clickable || row.longClickable)) {
            val children = targets.subList(index + 1, targets.size)
            if (agent && node.childCount == 1 && children.singleOrNull()?.checked != null) {
                val choice = row.spinnerChoice(children.single()) ?: return
                if (byId[choice.node]?.childCount != 0) return
                targets[index] = row.copy(label = choice.label, caption = choice.node, hasDetails = true,
                    longClickable = false, scrollActions = emptyMap())
                // Keep the child's checked state and bounds for the final subtree comparison.
                children[0] = choice.copy(label = "", available = false)
                return
            }
            val title = controlCaption(children) ?: if (agent) row.cardTitle(children) else null
            if (title == null) {
                if (agent && row.wrapsCaptions(children)) targets[index] = row.copy(hasDetails = true)
                return
            }
            targets[index] = row.copy(label = title.label, caption = title.node, hasDetails = children.size > 1)
            children.remove(title)
        }
    }

    private fun visitChildren(
        node: Node, path: String, clip: Rect, active: Boolean, collection: SelectionCollection? = null
    ) {
        val listSize = if (agent) node.collectionInfo?.takeIf { it.columnCount == 1 }?.rowCount ?: 0 else 0
        for (i in 0 until node.childCount) {
            require(running())
            val child = node.getChild(i) ?: throw StaleRead()
            nodes.add(child)
            visit(child, "$path.$i", clip, active, collection, listSize)
        }
    }

    private fun singleChoice(node: Node, id: ControlNode): SelectionCollection? {
        val info = node.collectionInfo ?: return null
        if (info.selectionMode != Node.CollectionInfo.SELECTION_MODE_SINGLE || info.rowCount < 1 ||
            info.columnCount < 1) return null
        return SelectionCollection(id, info.rowCount, info.columnCount)
    }

    private fun selectionCell(
        node: Node, id: ControlNode, bounds: Rect, available: Boolean, collection: SelectionCollection?
    ): SelectionEvidence? {
        if (collection == null) return null
        val item = node.collectionItemInfo ?: return null
        val valid = available && (!node.isCheckable || node.checkedState() != null) &&
            !node.isHeading && item.rowSpan == 1 && item.columnSpan == 1 &&
            item.rowIndex in 0 until collection.rows && item.columnIndex in 0 until collection.columns &&
            item.isSelected == node.isSelected
        return if (valid) SelectionEvidence(
            id, collection, item.rowIndex, item.columnIndex,
            listOf(bounds.left, bounds.top, bounds.right, bounds.bottom), node.isSelected
        ) else null
    }

    // Return true only for a region whose contents and controls must be omitted.
    private fun checkPrivacy(node: Node, widget: Boolean = false, item: ControlNode? = null): Boolean {
        checkScan(node.windowId == windowId && (widget || node.packageName?.toString() == pkg), "tree_foreign_window")
        if (node.isPassword || privateInput(node.inputType) || privateControl(node.className?.toString()))
            privateField("tree_private_control")
        if (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive) privateField("tree_data_sensitive")
        if (!privateControl(node.viewIdResourceName?.substringAfterLast('/'))) return false
        if (item == null || node.collectionItemInfo == null || node.isEditor() || !item.canMaskNavigationId())
            privateField("tree_private_id")
        return true
    }

    private fun privateField(stage: String): Nothing {
        PipTiming.mark(stage)
        throw PrivateField()
    }

    private fun describe(node: Node, id: ControlNode, bounds: Rect, available: Boolean, listSize: Int): ControlTarget {
        val actions = node.actionList.map { it.id }
        val editor = node.isEditor(actions)
        val empty = editor && emptyEditor(node.text, node.hintText, node.isShowingHintText)
        val associated = associatedLabel(node)
        // A filtered or ambiguous label can still be a verification prompt.
        if (node.requestsVerification(editor, associated)) needsUser = true
        val label = if (!agent || editor) {
            node.controlName(editor, empty, associated)
        } else {
            val names = listOfNotNull(node.text, node.contentDescription, node.hintText, associated)
                .filter { it.isNotBlank() }
            val safe = names.map { value ->
                controlLabel(value) ?: if (document) node.documentText(names, actions) else null
            }
            // Keep ambiguous controls out of the action list, without losing the whole screen.
            if (safe.any { it == null } && !node.hasOnlyImageTimestamp(names)) {
                if (visionSafe && available && !document && masks.size < 32 && windowBounds != null &&
                    node.canCoverText(names, actions)) {
                    val padding = maxOf(8, bounds.height() / 4)
                    masks.add(ScreenMask(bounds.left - padding, bounds.top - padding,
                        bounds.right + padding, bounds.bottom + padding))
                } else visionSafe = false
            }
            safe.firstOrNull()?.takeIf { first -> safe.all { first.equals(it, true) } }
        }
        if (needsUser || editor && label == null) visionSafe = false
        if (agent && editor) editorSizes += if (empty) 0 else node.text?.length ?: 0
        val click = node.actionLabel(Node.ACTION_CLICK)
        val hold = node.actionLabel(Node.ACTION_LONG_CLICK)
        val safeClick = click?.safeActionLabel() != false
        val safeHold = hold?.safeActionLabel() != false
        val checked = node.checkedState()
        val row = if (listSize > 0 && available && !editor && !node.isHeading) node.collectionItemInfo?.takeIf {
            it.rowIndex in 0 until listSize && it.rowSpan == 1 && it.columnIndex == 0 && it.columnSpan == 1
        }?.let { ListRow(it.rowIndex, listSize) } else null
        val target = ControlTarget(
            label.orEmpty(), id, bounds.left, bounds.top, bounds.right, bounds.bottom,
            available = available && safeClick && (!node.isCheckable || checked != null),
            clickable = !editor && node.isClickable && Node.ACTION_CLICK in actions,
            longClickable = !editor && node.isLongClickable && Node.ACTION_LONG_CLICK in actions && safeHold,
            clickAction = click?.takeIf { safeClick },
            holdAction = hold?.takeIf { safeHold },
            editor = editor,
            editorValue = if (agent && editor && !empty && !needsUser) node.text?.let { EditorValue(it.toString()) }
                else null,
            editorFocused = editor && node.isFocused,
            editable = empty && node.isEditable && (node.isFocused || Node.ACTION_FOCUS in actions) &&
                (Node.ACTION_SET_TEXT in actions || agent && Build.VERSION.SDK_INT >= 33),
            checked = checked,
            indeterminate = node.isCheckable && checked == null,
            descriptionOnly = editor && label != null && node.hintText.isNullOrBlank() && associated == null,
            selected = node.isSelected,
            draggable = Build.VERSION.SDK_INT >= 32 && !editor &&
                (Action.ACTION_DRAG_START.id in actions || Action.ACTION_DRAG_CANCEL.id in actions),
            scrollActions = if (!editor && node.isScrollable) scrollActions(actions) else emptyMap(),
            listRow = row
        )
        if (editor && !empty) {
            // Only Pip can opt into this mask, after verifying its own search entry.
            if (visionSafe && !document && windowBounds != null && available && target.isSearchControl() &&
                !target.unsafeAction() && target.editorValue != null && masks.size < 32) {
                val pad = maxOf(16, bounds.height() / 2)
                masks.add(ScreenMask(windowBounds.left, bounds.top - pad, windowBounds.right, bounds.bottom + pad))
            } else visionSafe = false
        }
        if (agent && !document && windowBounds != null && target.clickable && label == null &&
            target.visualLeaf(node.text, node.contentDescription, node.hintText, associated, node.childCount,
                allowEditor = true) &&
            node.onlyClick()) return target.copy(visualOnly = true)
        if (!agent || document || !available || label != null || !target.clickable || node.isCheckable ||
            node.isSelected || node.isHeading || node.isScrollable || target.draggable || id.navigationRole() ||
            id.className !in mediaContainers ||
            !node.text.isNullOrEmpty() || !node.hintText.isNullOrEmpty() || associated != null ||
            click != null && !click.equals("play video", true) && !click.equals("play", true) || hold != null ||
            id.viewId?.takeIf { it.isNotEmpty() }?.substringAfterLast('/')?.replace('_', ' ')?.safeActionLabel() == false) return target
        val media = mediaDescription(node.contentDescription) ?: return target
        return target.copy(label = media.title, hasDetails = true, longClickable = false, mediaDescription = media)
    }

    @Suppress("DEPRECATION")
    private fun Node.checkedState(): Boolean? {
        if (!isCheckable) return null
        if (Build.VERSION.SDK_INT < 36) return isChecked
        return when (getChecked()) {
            Node.CHECKED_STATE_FALSE -> false
            Node.CHECKED_STATE_TRUE -> true
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun associatedLabel(node: Node): String? {
        if (Build.VERSION.SDK_INT < 36) return node.labeledBy?.let(::checkedLabel)
        val labels = node.labeledByList
        val first = labels.firstOrNull()?.let(::checkedLabel) ?: return null
        for (index in 1 until labels.size) require(checkedLabel(labels[index]).equals(first, true))
        return first
    }

    private fun checkedLabel(label: Node): String {
        nodes.add(label)
        if (!label.refresh()) throw StaleRead()
        checkPrivacy(label)
        require(!agent || !isWidgetHost(label.className))
        require(label.isVisibleToUser && !label.isEditor())
        if (agent) {
            require(visibleNodes?.contains(label) != false)
            linkedLabels.add(label)
        }
        return requireNotNull(controlName(label.text, label.hintText, label.contentDescription, null))
    }

    private fun refreshed(id: ControlNode): Node {
        val node = byId.getValue(id)
        require(node.refresh() && node.key(id.path) == id)
        require(node.isVisibleToUser && node.isEnabled)
        checkPrivacy(node)
        return node
    }

    fun ready(target: ControlTarget, running: () -> Boolean): Node? {
        if (!target.available) return null
        val node = refreshed(target.node)
        if (drawingOrder[target.node.path]?.let { it != node.drawingOrder } == true) return null
        val bounds = Rect().also(node::getBoundsInScreen)
        val listSize = target.listRow?.count ?: 0
        val current = if (target.caption == null && !target.hasDetails) {
            describe(node, target.node, bounds, true, listSize)
        } else {
            // A newly added sibling can make the previous caption ambiguous.
            val subtree = ControlScan(pkg, windowId, nodes, fresh = false, agent = agent, running = running) { home }
            subtree.visit(node, target.node.path, bounds, true, listSize = listSize)
            if (target.hasDetails) {
                val prefix = target.node.path + "."
                val metadata = targets.filter { it.node.path.startsWith(prefix) }
                if (subtree.targets.drop(1) != metadata) return null
            }
            subtree.targets.firstOrNull()
        }
        return node.takeIf { current == target && SystemClock.elapsedRealtime() < deadline && running() }
    }

    fun perform(
        target: ControlTarget, step: ControlStep, running: () -> Boolean, focused: () -> Boolean = running
    ): Boolean {
        val node = ready(target, running) ?: return false
        if (needsUser || !focused()) return false
        if (agent && (step is ControlStep.Tap || step is ControlStep.Scroll)) {
            PipTiming.mark("gesture_dispatch")
            if (!running()) return false
        }
        return when (step) {
            is ControlStep.Tap -> node.performAction(if (step.hold) Node.ACTION_LONG_CLICK else Node.ACTION_CLICK)
            is ControlStep.TapAt -> node.performAction(Node.ACTION_CLICK)
            is ControlStep.Numbered -> !step.point && node.performAction(Node.ACTION_CLICK)
            is ControlStep.Type -> enter(node, target, step.text, focused)
            is ControlStep.Scroll -> node.performAction(target.scrollActions.getValue(step.direction))
            else -> false
        }
    }

    private fun enter(node: Node, target: ControlTarget, text: String, focused: () -> Boolean): Boolean {
        if (!target.editable || !text.isVisibleValue(MAX_ENTRY) || privateControl(text)) return false
        if (node.maxTextLength >= 0 && text.length > node.maxTextLength) return false
        if (service == null) return false
        return service.enterText(node, text, agent, focused) {
            val current = refreshed(target.node)
            val empty = emptyEditor(current.text, current.hintText, current.isShowingHintText)
            val name = current.controlName(true, empty, associatedLabel(current))
            if ((empty || name != null) && name.orEmpty() != target.label) return@enterText false
            if (!current.hintText.isNullOrBlank() && name == null) return@enterText false
            current.isEditable && (current.maxTextLength < 0 || text.length <= current.maxTextLength) &&
                !needsUser && running()
        }
    }

    fun submit(field: SearchField, focused: () -> Boolean): SearchDispatch {
        if (service == null || Build.VERSION.SDK_INT < 33 || !focused()) return SearchDispatch.CHANGED
        val current = targets.singleOrNull { it.editor && it.node == field.node } ?: return SearchDispatch.CHANGED
        return service.submitSearch(byId.getValue(field.node), field, focused) {
            val node = refreshed(field.node)
            require(node.controlName(true, false, associatedLabel(node)).orEmpty() == current.label)
        }
    }

    fun matches(target: ControlTarget, expected: String, search: SearchField? = null): Boolean {
        val current = targets.singleOrNull { it.node == target.node } ?: return false
        if (!target.matchesAfterEntry(current, focusedSearch = search?.node == target.node)) return false
        val node = refreshed(target.node)
        val bounds = Rect().also(node::getBoundsInScreen)
        if (bounds != Rect(current.left, current.top, current.right, current.bottom)) return false
        if (node.controlName(true, false, associatedLabel(node)).orEmpty() != current.label) return false
        return node.isEditable && !node.isShowingHintText && node.text?.toString() == expected
    }
}

// Exclude links, sensitive data, formatted labels, editors and composite controls entirely.
private fun Node.canCoverText(names: List<CharSequence>, actions: List<Int>): Boolean {
    val name = names.singleOrNull() ?: return false
    if (className?.toString() != "android.widget.TextView" || childCount != 0 || isClickable || isLongClickable ||
        isScrollable || isCheckable || isEditable || isFocused || Node.ACTION_CLICK in actions ||
        Node.ACTION_LONG_CLICK in actions || text != name || name is Spanned && name.hasAmbiguousFormatting()) return false
    if (name.length !in 1..256) return false
    // Check both readings of a line break. The whole rectangle stays hidden in the image.
    val text = name.toString()
    val line = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
    if (!line.isVisibleValue(256) || !safeReplyText(line) || privateControl(line)) return false
    if (line == text) return true
    val joined = text.filterNot { it == '\t' || it == '\n' || it == '\r' }
    return safeReplyText(joined) && !privateControl(joined)
}

// A clipped paragraph still needs a privacy check. Only fully visible rows enter the payload.
internal fun Node.documentText(names: List<CharSequence>, actions: List<Int>): String? {
    val value = names.singleOrNull() ?: return null
    if (text != value || isClickable || isLongClickable || isScrollable || isCheckable || childCount != 0 ||
        isEditor(actions) || Node.ACTION_CLICK in actions || Node.ACTION_LONG_CLICK in actions) return null
    return documentLine(value)
}

// Some photo viewers expose the capture date in a description, outside the pixels.
private val imageTimestamp = Regex(
    """\b(?:\p{L}{3,12} [0-3]?\d,?|[0-3]?\d \p{L}{3,12}) (?:19|20)\d{2},? (?:[01]?\d|2[0-3]):[0-5]\d:[0-5]\d(?: [AP]M)?$""",
    RegexOption.IGNORE_CASE
)

private val mediaContainers = setOf(
    "android.view.ViewGroup", "android.widget.FrameLayout", "android.widget.LinearLayout", "android.widget.RelativeLayout"
)

internal fun Node.hasOnlyImageTimestamp(names: List<CharSequence>): Boolean {
    if (className?.toString() != "android.widget.ImageView" || names.size != 1 || !text.isNullOrBlank()) return false
    val description = contentDescription ?: return false
    if (description is Spanned && description.hasAmbiguousFormatting()) return false
    if (privateControl(description.toString())) return false
    val date = imageTimestamp.find(description) ?: return false
    val month = date.value.dropWhile { !it.isLetter() }.takeWhile(Char::isLetter)
    if (listOf(Locale.getDefault(), Locale.ENGLISH).none { locale ->
            val symbols = DateFormatSymbols.getInstance(locale)
            (symbols.months + symbols.shortMonths).any { it.equals(month, true) }
        }) return false
    // Omit the description from the model. Every other part still passes normal filtering.
    return controlLabel(description.substring(0, date.range.first) + "image") != null
}

// Pixel Launcher reports its own host class above another app's widget content.
internal fun isWidgetHost(className: CharSequence?) = when (className?.toString()) {
    AppWidgetHostView::class.java.name, "com.android.launcher3.widget.LauncherAppWidgetHostView" -> true
    else -> false
}

// Some launchers expose a widget provider's first child without the host view.
internal inline fun isAgentWidget(pkg: String, owner: String?, className: CharSequence?, home: () -> Boolean) =
    if (owner == pkg) isWidgetHost(className) else !owner.isNullOrBlank() && home()

internal fun List<ControlTarget>.outsideRegions(regions: List<ControlTarget>): List<ControlTarget> {
    if (regions.isEmpty()) return toList()
    return map { row ->
        val covered = row.available && regions.any {
            it.left < row.right && it.right > row.left && it.top < row.bottom && it.bottom > row.top
        }
        if (covered) row.copy(available = false) else row
    }
}

// A hidden region can intercept touches and invalidate a sibling caption.
internal fun ControlNode.opaqueRegion(left: Int, top: Int, right: Int, bottom: Int) =
    ControlTarget("", ControlNode(path, source, null, null, null), left, top, right, bottom, available = false, clickable = true)

private fun Node.key(path: String) = ControlNode(
    path, hashCode(), className?.toString(), viewIdResourceName,
    if (Build.VERSION.SDK_INT >= 33) uniqueId else null
)

private fun Node.isEditor(actions: List<Int> = actionList.map { it.id }) =
    isControlEditor(isEditable, inputType, className?.toString(), actions)

private fun Node.requestsVerification(editor: Boolean, associated: CharSequence?) =
    !editor && verificationCue(text) || verificationCue(contentDescription) ||
        verificationCue(hintText) || verificationCue(associated)

private fun Node.onlyClick() = !isLongClickable && !isContextClickable && !isScrollable && !isHeading &&
    !isContentInvalid && collectionItemInfo == null && collectionInfo == null && rangeInfo == null &&
    stateDescription.isNullOrEmpty() && tooltipText.isNullOrEmpty() && error.isNullOrEmpty() &&
    actionList.all { action -> action.label.isNullOrEmpty() && when (action.id) {
        // Android exposes this standard selection pair even on a plain ImageButton.
        Node.ACTION_SELECT, Node.ACTION_CLEAR_SELECTION, Node.ACTION_CLICK,
        Node.ACTION_FOCUS, Node.ACTION_CLEAR_FOCUS, Node.ACTION_ACCESSIBILITY_FOCUS,
        Node.ACTION_CLEAR_ACCESSIBILITY_FOCUS, Action.ACTION_SHOW_ON_SCREEN.id -> true
        else -> false
    } }

// Keep a missing action label distinct from a label rejected by the privacy filter.
private fun Node.actionLabel(action: Int) = actionList.firstOrNull { it.id == action }?.label
    ?.takeUnless { it.isBlank() }?.let { controlLabel(it).orEmpty() }

internal fun isControlEditor(editable: Boolean, inputType: Int, className: String?, actions: List<Int>) =
    editable || inputType != 0 || className?.contains("EditText") == true || Node.ACTION_SET_TEXT in actions

private fun scrollActions(actions: List<Int>): Map<ScrollDirection, Int> = buildMap {
    // Pagers can advertise an axis even when the only scroll action is generic forward.
    fun direction(key: ScrollDirection, scroll: Action, page: Action) {
        if (scroll.id in actions) put(key, scroll.id)
        else if (page.id in actions) put(key, page.id)
    }
    direction(ScrollDirection.UP, Action.ACTION_SCROLL_UP, Action.ACTION_PAGE_UP)
    direction(ScrollDirection.DOWN, Action.ACTION_SCROLL_DOWN, Action.ACTION_PAGE_DOWN)
    direction(ScrollDirection.LEFT, Action.ACTION_SCROLL_LEFT, Action.ACTION_PAGE_LEFT)
    direction(ScrollDirection.RIGHT, Action.ACTION_SCROLL_RIGHT, Action.ACTION_PAGE_RIGHT)
    if (isEmpty()) {
        if (Node.ACTION_SCROLL_FORWARD in actions) put(ScrollDirection.DOWN, Node.ACTION_SCROLL_FORWARD)
        if (Node.ACTION_SCROLL_BACKWARD in actions) put(ScrollDirection.UP, Node.ACTION_SCROLL_BACKWARD)
    }
}

internal fun Node.controlName(editor: Boolean, empty: Boolean, associated: CharSequence?): String? =
    controlName(if (editor) null else text, hintText, contentDescription, associated, editor, empty)

package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.RejectedExecutionException

// A new window can report its initial bounds for most of the entry animation.
internal fun ControlService.windowMotionMs(): Long {
    val scale = Settings.Global.getFloat(contentResolver, Settings.Global.WINDOW_ANIMATION_SCALE, 1f)
    return (resources.getInteger(android.R.integer.config_mediumAnimTime) * scale).toLong().coerceIn(0, 2_000)
}

private fun ControlTarget.sensitive(): Boolean {
    val words = "$label ${node.roleWords}"
    return editor || checkable || words.riskyControl() || words.sensitiveAction() || hiddenEffect()
}

internal fun ControlScreen.canAgentDrag(from: ControlTarget, to: ControlTarget): Boolean {
    if (requiresPerson() || from.sensitive() || to.sensitive()) return false
    val step = ControlStep.Drag(from.label, to.label)
    return resolve(step) == from && resolve(ControlStep.Point(to.label)) == to
}

private fun ControlTarget.blocksSwipe(): Boolean {
    val type = node.className.orEmpty()
    // A button may count a stroke that starts and ends inside it as a click.
    return sensitive() || draggable || clickable || longClickable && !scrollable ||
        type.endsWith("SeekBar") || type.endsWith("RatingBar")
}

internal fun ControlScreen.canAgentSwipe(target: ControlTarget? = null): Boolean {
    if (requiresPerson()) return false
    if (target == null) return targets.any { it.available }
    if (!target.available || target.blocksSwipe() || target.caption != null ||
        targets.singleOrNull { it.node == target.node } != target) return false
    return if (target.label.isEmpty()) {
        target.scrollable && targets.singleOrNull { it.scrollable && it.label.isEmpty() } == target
    } else resolve(ControlStep.Point(target.label)) == target
}

// Android sends a gesture to the topmost touchable window at its coordinates.
internal fun ControlService.surface(source: SelectionSource, strip: Rect, allowKeyboard: Boolean = false): Region? = try {
    val magnifier = magnificationController
    @Suppress("DEPRECATION")
    val normal = when {
        Build.VERSION.SDK_INT >= 34 -> magnifier.magnificationConfig?.isActivated == false
        Build.VERSION.SDK_INT >= 33 -> magnifier.magnificationConfig?.scale == 1f
        else -> magnifier.scale == 1f
    }
    if (!normal || !allowKeyboard && keyboardVisible() || strip.isEmpty || tree.activeWindowId() != source.windowId) null
    else withWindows { windows ->
        val app = windows.singleOrNull { it.id == source.windowId } ?: return@withWindows null
        if (background == null && (!app.isActive || !app.isFocused) || app.displayId != workDisplay ||
            app.type != AccessibilityWindowInfo.TYPE_APPLICATION || app.isInPictureInPictureMode) return@withWindows null
        val region = Region().also(app::getRegionInScreen)
        if (background == null) {
            region.op(area, Region.Op.INTERSECT)
            region.op(strip, Region.Op.DIFFERENCE)
        }
        for (other in windows) {
            if (other.id != app.id && other.displayId == app.displayId && other.layer >= app.layer) {
                region.op(Region().also(other::getRegionInScreen), Region.Op.DIFFERENCE)
            }
        }
        region.takeUnless { it.isEmpty }
    }
} catch (_: RuntimeException) {
    null
}

private fun Region.covers(rect: Rect) = !rect.isEmpty && !Region(rect).op(this, Region.Op.DIFFERENCE)

internal fun ControlService.agentPress(
    source: SelectionSource, frame: ScreenFrame, contact: Rect, bar: Rect,
    running: () -> Boolean, complete: (Boolean) -> Unit
) {
    if (!running() || !agentVision || !frame.fresh() || !frame.shareable ||
        frame.source.masks.any { it.overlaps(contact.left, contact.top, contact.right, contact.bottom) } ||
        surface(source, bar)?.covers(contact) != true) return complete(false)
    val path = Path().apply { moveTo(contact.centerX().toFloat(), contact.centerY().toFloat()) }
    val gesture = GestureDescription.Builder().setDisplayId(workDisplay)
        .addStroke(GestureDescription.StrokeDescription(path, 0, 65L))
        .build()
    val listener = object : AccessibilityService.GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription) = complete(running())
        override fun onCancelled(gestureDescription: GestureDescription) = complete(false)
    }
    val sent = try {
        if (!running() || !frame.fresh()) return complete(false)
        PipTiming.mark("gesture_dispatch")
        dispatchGesture(gesture, listener, null)
    } catch (_: RuntimeException) {
        false
    }
    if (sent) cursorDispatched() else complete(false)
}
private fun ControlTarget.box() = Rect(left, top, right, bottom)

private data class Swipe(val start: PointF, val end: PointF, val corridor: Rect)

// A scoped swipe never falls back to the rest of the screen.
private fun Region.route(direction: ScrollDirection, screen: ControlScreen, margin: Int, scope: ControlTarget?): Swipe? {
    if (scope != null && !op(scope.box(), Region.Op.INTERSECT)) return null
    val area = bounds.apply { inset(margin, margin) }
    val horizontal = direction == ScrollDirection.LEFT || direction == ScrollDirection.RIGHT
    val length = if (horizontal) area.width() else area.height()
    val breadth = if (horizontal) area.height() else area.width()
    if (area.isEmpty || length < 4 * margin || scope == null && breadth < 4 * margin) return null
    for (mask in screen.masks) op(Rect(mask.left, mask.top, mask.right, mask.bottom), Region.Op.DIFFERENCE)
    for (target in screen.targets) {
        val intercepts = scope != null && target != scope && target.actionable &&
            !scope.node.path.startsWith(target.node.path + ".")
        if (intercepts || target.blocksSwipe()) op(target.box(), Region.Op.DIFFERENCE)
    }
    for (lane in listOf(0, -1, 1)) {
        val cx = area.centerX() + if (horizontal) 0 else lane * area.width() / 4
        val cy = area.centerY() + if (horizontal) lane * area.height() / 4 else 0
        val dx = if (horizontal) area.width() / 4 else 0
        val dy = if (horizontal) 0 else area.height() / 4
        val path = Rect(cx - dx, cy - dy, cx + dx, cy + dy)
        val corridor = Rect(path).apply { inset(-margin / 2, -margin / 2) }
        if (!covers(corridor)) continue
        val low = PointF(path.left.toFloat(), path.top.toFloat())
        val high = PointF(path.right.toFloat(), path.bottom.toFloat())
        return when (direction) {
            ScrollDirection.UP, ScrollDirection.LEFT -> Swipe(high, low, corridor)
            ScrollDirection.DOWN, ScrollDirection.RIGHT -> Swipe(low, high, corridor)
        }
    }
    return null
}

private fun ControlService.checkedGesture(work: () -> Boolean, reply: (Boolean) -> Unit) {
    try {
        reads.execute {
            val ok = try { work() } catch (_: RuntimeException) { false }
            mainExecutor.execute { reply(ok) }
        }
    } catch (_: RejectedExecutionException) {
        reply(false)
    }
}

internal fun ControlService.agentSwipe(
    source: SelectionSource, screen: ControlScreen, direction: ScrollDirection, strip: () -> Rect,
    running: () -> Boolean, complete: (Boolean) -> Unit, target: ControlTarget? = null,
    noRoute: () -> Unit = { complete(false) },
    confirm: ((ScreenFrame?) -> Unit) -> Unit = { it(null) }
) {
    if (!running() || !screen.canAgentSwipe(target)) return complete(false)
    val area = surface(source, strip()) ?: return complete(false)
    val swipe = area.route(direction, screen, size / 3, target) ?: return noRoute()
    fun dispatch(frame: ScreenFrame?) {
        checkedGesture({ screen.stillMatches(tree.agentSnapshot(source, running)) }) { same ->
            if (!same || !running() || surface(source, strip())?.covers(swipe.corridor) != true) {
                return@checkedGesture complete(false)
            }
            val path = Path().apply {
                moveTo(swipe.start.x, swipe.start.y)
                lineTo(swipe.end.x, swipe.end.y)
            }
            val gesture = GestureDescription.Builder().setDisplayId(workDisplay)
                .addStroke(GestureDescription.StrokeDescription(path, 0, 300L))
                .build()
            val listener = object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription) = complete(running())
                override fun onCancelled(gestureDescription: GestureDescription) = complete(false)
            }
            PipTiming.mark("gesture_dispatch")
            val sent = try { running() && frame?.fresh() != false && dispatchGesture(gesture, listener, null) } catch (_: RuntimeException) { false }
            if (sent) cursorDispatched() else complete(false)
        }
    }
    flySwipe(swipe.start, swipe.end) {
        if (!running()) return@flySwipe complete(false)
        waitAtContact()
        confirm(::dispatch)
    }
}

internal fun ControlService.agentDrag(
    source: SelectionSource, screen: ControlScreen, from: ControlTarget, to: ControlTarget,
    strip: () -> Rect, running: () -> Boolean, complete: (Boolean) -> Unit,
    confirm: ((ScreenFrame?) -> Unit) -> Unit = { it(null) }
) {
    fun visible(bar: Rect) = surface(source, bar)?.let { it.covers(from.box()) && it.covers(to.box()) } == true
    if (!running() || !screen.canAgentDrag(from, to) || !visible(strip())) return complete(false)
    fun dispatch(frame: ScreenFrame?) {
        val bar = strip()
        fun current() = running() && frame?.fresh() != false
        checkedGesture({
            tree.agentDrag(source, screen, from, to, ::current, { visible(bar) }) {
                mainExecutor.execute { if (running()) cursorDispatched() }
            }
        }) { complete(it && running()) }
    }
    fly(from, ControlStep.Drag(from.label, to.label), to) {
        if (!running()) return@fly complete(false)
        waitAtContact()
        confirm(::dispatch)
    }
}

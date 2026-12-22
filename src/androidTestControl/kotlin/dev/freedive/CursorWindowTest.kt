package dev.freedive

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class CursorWindowTest {
    @Test fun dragBoundsIncludeBothTipsAndIgnoreReadingDirection() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            val cursor = PipCursor(inst.targetContext)
            val side = (600 * cursor.resources.displayMetrics.density).roundToInt()
            val area = Rect(37, 84, side + 37, side + 84)
            val from = PointF(6f, 8f)
            val to = PointF(side * 0.55f, side * 0.6f)
            for (direction in listOf(1, -1)) {
                val swipe = PointF(side * 0.4f * direction, -side * 0.25f)
                cursor.layoutDirection = View.LAYOUT_DIRECTION_LTR
                val travel = cursor.window(area, from, to, swipe, true)
                cursor.layoutDirection = View.LAYOUT_DIRECTION_RTL
                assertEquals(travel, cursor.window(area, from, to, swipe, true))
                assertTrue(travel.contains(6, 8))
                val still = cursor.window(area, from, to, swipe, false)
                assertFalse(still.contains(6, 8))
                assertTrue(travel.contains(still))
                assertTrue(still.contains(to.x.toInt(), to.y.toInt()))
                assertTrue(still.contains((to.x + swipe.x).toInt(), (to.y + swipe.y).toInt()))
                assertTrue(Rect(0, 0, side, side).contains(travel))
            }
        }
    }

    @Test fun accessibilityCanMoveTheFloatingHandleWithoutOpeningPip() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device = UiDevice.getInstance(inst)
        val service = device.awaitControl()
        val handle = By.res(inst.targetContext.packageName, "control_handle")
        val idle = config.waitForIdleTimeout
        var startX = 0
        var startY = 0
        try {
            // A visible stopwatch can keep sending content changes under Pip.
            config.waitForIdleTimeout = 160
            inst.runOnMainSync {
                service.hide()
                check(service.showHandle())
                startX = service.anchorX
                startY = service.anchorY
            }
            val before = checkNotNull(device.wait(Until.findObject(handle), 5000)).visibleBounds
            val left = before.centerX() >= service.area.centerX()
            inst.runOnMainSync {
                val button = WindowInspector.getGlobalWindowViews().firstNotNullOf {
                    it.findViewById<PipButton>(R.id.control_handle)
                }
                val actions = button.createAccessibilityNodeInfo().actionList
                assertTrue(actions.any { it.id == AccessibilityNodeInfo.ACTION_CLICK })
                val moves = actions.associateBy { it.label?.toString() }
                for (label in listOf(R.string.control_move_left, R.string.control_move_right,
                    R.string.control_move_up, R.string.control_move_down)) {
                    assertTrue("Missing ${service.getString(label)}", service.getString(label) in moves)
                }
                val direction = if (left) R.string.control_move_left else R.string.control_move_right
                assertTrue(button.performAccessibilityAction(moves.getValue(service.getString(direction)).id, null))
            }
            assertTrue("Moving Pip must leave the handle on screen", device.wait({
                val bounds = device.findObject(handle)?.visibleBounds
                bounds != null && service.area.contains(bounds) && bounds.top == before.top &&
                    (if (left) bounds.left < before.left else bounds.left > before.left)
            }, 3000))
            assertFalse(device.hasObject(By.res(inst.targetContext.packageName, "screen_panel")))
        } finally {
            inst.runOnMainSync {
                WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull {
                    it.findViewById<PipButton>(R.id.control_handle)
                }?.move?.invoke(startX - service.anchorX, startY - service.anchorY)
                service.hide()
            }
            config.waitForIdleTimeout = idle
            config.uiAutomationFlags = flags
        }
    }

    @Test fun aPointUsesASmallSecureWindowAtTheExactScreenPosition() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val service = UiDevice.getInstance(inst).awaitControl()
        try {
            inst.runOnMainSync {
                service.hide()
                check(service.showHandle())
            }
            val area = service.area
            val inset = (12 * service.resources.displayMetrics.density).roundToInt()
            fun point(x: Int, y: Int, right: Boolean, above: Boolean, nearby: Boolean) {
                val arrived = CountDownLatch(1)
                val target = ControlTarget("Marker", ControlNode("0", 1, "View", null, null),
                    x - 8, y - 7, x + 8, y + 18)
                inst.runOnMainSync { service.pointAtIcon(target) { arrived.countDown() } }
                assertTrue(arrived.await(5, TimeUnit.SECONDS))
                inst.waitForIdleSync()
                inst.runOnMainSync {
                    val cursor = WindowInspector.getGlobalWindowViews().filterIsInstance<PipCursor>().single()
                    val params = cursor.layoutParams as LayoutParams
                    val passive = LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_NOT_FOCUSABLE
                    assertEquals(passive, params.flags and passive)
                    assertEquals(0, params.flags and LayoutParams.FLAG_SECURE)
                    assertEquals(Gravity.getAbsoluteGravity(params.gravity, View.LAYOUT_DIRECTION_LTR),
                        Gravity.getAbsoluteGravity(params.gravity, View.LAYOUT_DIRECTION_RTL))
                    assertTrue(cursor.isShown && cursor.width > 0 && cursor.height > 0)
                    if (nearby) assertTrue("A short flight allocated the full screen",
                        cursor.width * cursor.height < area.width() * area.height() / 2)
                    val origin = IntArray(2).also(cursor::getLocationOnScreen)
                    val image = Bitmap.createBitmap(cursor.width, cursor.height, Bitmap.Config.ARGB_8888)
                    try {
                        cursor.draw(Canvas(image))
                        val px = x - origin[0] + if (right) inset else -inset
                        val py = y - origin[1] + if (above) -inset else inset
                        assertEquals(255, Color.alpha(image.getPixel(px, py)))
                    } finally {
                        image.recycle()
                    }
                }
            }
            val y = area.top + maxOf(service.size, service.anchorY + service.size / 2)
            point(area.centerX(), y, right = true, above = true, nearby = true)
            point(area.left + 8, area.top + 8, right = true, above = false, nearby = false)
            point(area.right - 8, area.top + 8, right = false, above = false, nearby = false)
            point(area.left + 8, area.bottom - 18, right = true, above = true, nearby = false)
            point(area.right - 8, area.bottom - 18, right = false, above = true, nearby = false)
            point(area.right - 8, area.bottom - service.size, right = false, above = true, nearby = true)
        } finally {
            inst.runOnMainSync { service.hide() }
            config.uiAutomationFlags = flags
        }
    }
}

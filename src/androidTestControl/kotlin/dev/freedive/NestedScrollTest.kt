package dev.freedive

import android.content.Intent
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NestedScrollTest {
    @Test fun aNamedChildIdentifiesTheHorizontalStrip() = scroll(ScrollDirection.RIGHT)

    @Test fun aNamedChildIdentifiesTheVerticalList() = scroll(ScrollDirection.DOWN)

    private fun scroll(direction: ScrollDirection) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val launched = inst.startActivitySync(Intent(inst.targetContext, ControlActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val host = inst.afterPipSetup(launched)
        try {
            host.awaitCommandFocus()
            lateinit var list: ScrollView
            lateinit var strip: HorizontalScrollView
            inst.runOnMainSync {
                val width = host.window.decorView.width / 2
                val height = host.window.decorView.height / 2
                val row = LinearLayout(host)
                row.addView(TextView(host).apply { text = "Pines" }, width / 2, -1)
                row.addView(View(host), width * 2, -1)
                strip = HorizontalScrollView(host).apply { addView(row) }
                val column = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
                column.addView(strip, -1, height / 3)
                column.addView(View(host), -1, height * 2)
                list = ScrollView(host).apply {
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    setBackgroundColor(android.graphics.Color.WHITE)
                    addView(column)
                }
                host.addContentView(list, FrameLayout.LayoutParams(width, height, Gravity.CENTER))
            }
            val automation = inst.uiAutomation
            val root = checkNotNull(waitFor(4_000) {
                val child = automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Pines")?.singleOrNull()
                generateSequence(child) { it.parent }.firstOrNull { it.className == ScrollView::class.java.name }
            })
            val scan = ControlScan(host.packageName, root.windowId, mutableListOf(root), fresh = false, agent = true) { false }
            scan.visit(root, "0", Rect().also(root::getBoundsInScreen), true)
            val page = scan.screen().forAgent("Sample")
            assertEquals(2, page.items.count { it.target.scrollable })
            assertTrue(page.items.any { it.label == "Pines" })
            val goal = "Scroll ${direction.name.lowercase()} in Pines"
            val progress = AgentProgress(goal)
            val surface = page.items.single { direction in it.target.scrollActions }
            val action = AgentAction.Scroll(direction, surface.id)
            val bound = checkNotNull(page.bindTarget(action, goal, host.packageName, emptyList(), progress, false))
            assertEquals(Decision.DIRECT, bound.decision)
            assertTrue("The child did not resolve to its ${direction.name} scroll surface",
                progress.acceptsGesture(page, action))
            assertTrue(scan.perform(bound.item.target, bound.step, running = { true }))
            assertTrue(waitUntil(2_000) {
                var moved = false
                inst.runOnMainSync {
                    moved = if (direction == ScrollDirection.DOWN) list.scrollY > 0 && strip.scrollX == 0
                        else strip.scrollX > 0 && list.scrollY == 0
                }
                moved
            })
        } finally {
            inst.runOnMainSync { host.finish() }
        }
    }
}

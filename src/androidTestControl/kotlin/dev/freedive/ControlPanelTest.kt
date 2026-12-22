package dev.freedive

import android.app.UiAutomation
import android.graphics.Rect
import android.net.Uri
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class ControlPanelTest {
    @Test fun aClippedSearchPreviewCannotAuthorizeRun() =
        search("WILLOW MEADOW NORTHWEST WOODED MEADOW SUMMIT WILLOW MEADOW MOUNTAIN RIDGE", clipped = true)

    @Test fun aFullyVisibleQuickSearchStillUsesRun() = search("Pine Hill", clipped = false)

    private fun search(place: String, clipped: Boolean) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        val quick = context.quickNavigation
        try {
            config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
            val device = UiDevice.getInstance(inst)
            val service = device.awaitControl()
            check(ModelSession.current == null)
            device.withPreviewSetting("system font_scale", "2.0") {
                check(waitUntil(5_000) { service.resources.configuration.fontScale == 2f })
                device.executeShellCommand("am start -W -S -n ${inst.context.packageName}/dev.freedive.GestureTargetActivity")
                check(device.wait(Until.hasObject(By.text("Ready")), 5_000))
                device.awaitFixtureSource(service.tree)
                inst.interceptSearches { launches ->
                    try {
                        inst.runOnMainSync {
                            context.quickNavigation = true
                            check(service.showHandle())
                            service.open()
                        }
                        fun view(id: String) = By.res(context.packageName, id)
                        val field = checkNotNull(device.wait(Until.findObject(view("screen_text").enabled(true)), 5_000))
                        // Tall phones can fit the entire query even at the largest font.
                        var restoreViewport = {}
                        if (clipped) inst.runOnMainSync {
                            val preview = WindowInspector.getGlobalWindowViews().firstNotNullOf {
                                it.findViewById<TextView>(R.id.screen_progress)
                            }
                            val viewport = preview.parent.parent as ScrollView
                            val height = viewport.layoutParams.height
                            viewport.layoutParams = viewport.layoutParams.apply {
                                this.height = preview.lineHeight + preview.paddingTop + preview.paddingBottom
                            }
                            restoreViewport = {
                                viewport.layoutParams = viewport.layoutParams.apply { this.height = height }
                            }
                        }
                        field.text = "Search Maps for $place"
                        check(device.wait(Until.hasObject(view("screen_progress").textContains(place)), 3_000))
                        device.waitForIdle()
                        inst.runOnMainSync {
                            val preview = WindowInspector.getGlobalWindowViews().firstNotNullOf {
                                it.findViewById<TextView>(R.id.screen_progress)
                            }
                            val shown = Rect()
                            check(preview.getLocalVisibleRect(shown))
                            check(clipped == (shown.bottom < preview.height - preview.paddingBottom))
                        }
                        device.findObject(view("screen_submit")).click()
                        inst.runOnMainSync { restoreViewport() }
                        device.waitForIdle()
                        if (!clipped) {
                            val launch = checkNotNull(launches.poll(5, TimeUnit.SECONDS))
                            assertTrue(launch.data == Uri.parse("geo:0,0?q=${Uri.encode(place)}"))
                            assertNull(launches.poll(350, TimeUnit.MILLISECONDS))
                            return@interceptSearches
                        }
                        assertTrue("Missing review", waitUntil(5_000) {
                            var review = false
                            inst.runOnMainSync {
                                review = WindowInspector.getGlobalWindowViews().any {
                                    it.findViewById<View>(R.id.screen_approve)?.isShown == true
                                }
                            }
                            review || launches.isNotEmpty()
                        })
                        assertNull("Run launched a clipped query", launches.poll(1_200, TimeUnit.MILLISECONDS))
                        inst.runOnMainSync {
                            val panel = WindowInspector.getGlobalWindowViews().single { it.id == R.id.screen_panel }
                            assertTrue("Review clipped the query", panel.findViewById<TextView>(R.id.screen_progress).fullyReadable())
                            assertTrue("Approval off screen", panel.findViewById<TextView>(R.id.screen_approve).fullyReadable())
                        }
                    } finally {
                        inst.runOnMainSync {
                            service.hide()
                            context.quickNavigation = quick
                        }
                    }
                }
            }
        } finally {
            config.uiAutomationFlags = flags
        }
    }
}

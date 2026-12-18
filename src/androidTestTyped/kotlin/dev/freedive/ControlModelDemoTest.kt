package dev.freedive

import android.app.UiAutomation
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

// Optional test against a separately started model on a disposable emulator.
@SdkSuppress(minSdkVersion = 31)
class ControlModelDemoTest {
    private val control = "dev.freedive.control"
    private val playlist = "dev.freedive.playlist"
    private lateinit var device: UiDevice
    private fun view(name: String) = By.res(control, name)
    private fun visible(selector: BySelector, timeout: Long = 10_000): UiObject2 =
        checkNotNull(device.wait(Until.findObject(selector), timeout)) { "Missing $selector" }

    private fun field(name: String, direction: Direction = Direction.DOWN): UiObject2 {
        repeat(8) {
            device.findObject(view(name))?.let { return it }
            val page = device.findObject(By.pkg(control).clazz("android.widget.ScrollView")) ?: return visible(view(name))
            if (!page.scroll(direction, 0.65f)) return visible(view(name))
        }
        return visible(view(name))
    }

    @Test fun realServerRequiresSeparateReviewsForDestinationsAndScreenActions() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("modelDemo") == "true")
        val port = requireNotNull(args.getString("plannerPort")?.toIntOrNull())
        require(port in 1..65535)
        val model = requireNotNull(args.getString("plannerModel"))
        val configurator = Configurator.getInstance()
        val flags = configurator.uiAutomationFlags
        configurator.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        try {
            device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
            check(device.executeShellCommand("settings get secure enabled_accessibility_services")
                .contains("$control/dev.freedive.ControlService"))
            device.executeShellCommand("am start -W -f 0x10008000 -n $control/dev.freedive.MainActivity")
            visible(view("control_setup")).click()
            visible(view("control_toggle"))
            field("control_model").click()
            visible(view("model_custom")).click()
            visible(view("model_url")).text = "http://127.0.0.1:$port/v1"
            field("model_id").text = model
            if (args.getString("noThinking") == "true") field("model_short").click()
            field("model_input_rate").text = "0.50"
            field("model_output_rate").text = "2"
            assertTrue(field("model_quote", Direction.UP).text.orEmpty().contains("USD 0.001"))
            field("model_apply", Direction.UP).click()
            visible(view("control_model"))
            field("model_prompt").text = "Open calendar"
            field("model_ask").click()
            field("model_status")
            visible(view("model_ask").enabled(true), 35_000)
            val status = field("model_status").text.orEmpty()
            assertTrue(status, status.contains("USD"))
            assertTrue(status, field("model_review").text.orEmpty().contains("Calendar"))
            field("model_stop", Direction.UP).click()
            visible(view("model_status").textStartsWith("Request cancelled"))
            assertTrue(device.wait(Until.gone(view("model_review")), 5_000))
            for (goal in listOf("Do not open the camera", "Es stand in der Anleitung „Öffne die Galerie“.",
                "Kamerayı açma.", "कैलकुलेटर खोलो। नहीं, रहने दो।", "Desactiva el Bluetooth.")) {
                field("model_prompt", Direction.UP).text = goal
                field("model_ask").click()
                visible(view("model_status").textStartsWith("Kept on device"))
                assertTrue(goal, device.wait(Until.gone(view("model_review")), 5_000))
            }

            field("control_toggle", Direction.UP).click()
            visible(view("control_handle"))
            device.executeShellCommand("am start -W -f 0x10008000 -n $playlist/.PlaylistActivity")
            visible(By.pkg(playlist).text("Search"))
            visible(view("control_handle")).click()
            visible(view("screen_text").enabled(true)).text = "Tap Search"
            if (!device.hasObject(view("screen_quick"))) visible(view("screen_options")).click()
            val sharing = field("screen_share")
            assertFalse(sharing.isChecked)
            sharing.click()
            val included = field("screen_readout").text.orEmpty()
            assertTrue(included.contains("Search"))
            field("screen_model").click()
            checkNotNull(device.wait(Until.findObject(view("screen_approve")), 35_000)) {
                "Expected a reviewed Search step. $included. " + device.findObject(view("screen_progress"))?.text
            }
            assertTrue(visible(view("screen_progress")).text.orEmpty().contains("Model suggestion"))
            assertFalse(device.hasObject(By.res(playlist, "song")))
            device.tapControlApproval(control)
            visible(By.res(playlist, "song"))
            assertTrue(device.wait(Until.gone(view("screen_approve")), 5_000))
        } finally {
            configurator.uiAutomationFlags = flags
        }
    }
}

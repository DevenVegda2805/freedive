package dev.freedive

import android.app.UiAutomation
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

// Run from the independent Typed test APK so neither app under test is restarted.
@SdkSuppress(minSdkVersion = 31)
class ControlDemoTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val configurator = Configurator.getInstance()
    private val previous = configurator.uiAutomationFlags
    private val control = "dev.freedive.control"
    private val playlist = "dev.freedive.playlist"
    private lateinit var device: UiDevice
    private fun view(id: String) = By.res(control, id)
    private fun song() = By.res(playlist, "song")
    private fun status() = device.findObject(view("screen_progress"))?.text
    private fun visible(selector: BySelector) = checkNotNull(device.wait(Until.findObject(selector), 15000)) {
        "Missing $selector with status ${status()}"
    }
    private fun tap(id: String) = visible(view(id)).click()

    @Before fun launch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("control") == "true")
        configurator.uiAutomationFlags = previous or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        device = UiDevice.getInstance(instrumentation)
        check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
        check(device.executeShellCommand("settings get secure enabled_accessibility_services")
            .contains("$control/dev.freedive.ControlService"))
        device.findObject(view("screen_cancel"))?.click()
        if (device.hasObject(view("screen_text"))) dismissEntry()
        if (!device.hasObject(view("control_handle"))) {
            device.executeShellCommand("am start -W -f 0x10008000 " +
                "-n $control/dev.freedive.MainActivity")
            device.waitForIdle()
            tap("control_setup")
            visible(view("control_toggle").text("Show the manta"))
            device.waitForIdle()
            tap("control_toggle")
            visible(view("control_handle"))
        }
        device.executeShellCommand("am start -W -f 0x10008000 -n $playlist/.PlaylistActivity")
        visible(By.res(playlist, "search").text("Search").enabled(true))
        device.waitForIdle()
        tap("control_handle")
        visible(view("screen_text").enabled(true))
    }

    private fun dismissEntry() {
        val panel = visible(view("screen_panel")).visibleBounds
        val y = if (panel.top > device.displayHeight / 4) device.displayHeight / 6 else device.displayHeight * 3 / 4
        device.click(10, y)
        visible(view("control_handle"))
    }

    @After fun close() {
        if (!::device.isInitialized) return
        try {
            device.findObject(view("screen_cancel"))?.let {
                it.click()
                visible(view("control_handle"))
            }
            if (device.hasObject(view("control_handle"))) {
                tap("control_handle")
                visible(view("screen_voice").enabled(true))
            }
            if (!device.hasObject(view("screen_text"))) return
            if (!device.hasObject(view("screen_hide"))) {
                val button = device.findObject(view("screen_submit")) ?: visible(view("screen_voice").enabled(true))
                button.longClick()
            }
            tap("screen_hide")
            assertTrue(device.wait(Until.gone(view("screen_panel")), 3000))
            assertFalse(device.hasObject(view("control_handle")))
        } finally {
            configurator.uiAutomationFlags = previous
        }
    }

    private fun enter(text: String) {
        val input = visible(view("screen_text").enabled(true))
        input.text = text
        assertEquals(text, input.text)
        tap("screen_submit")
    }

    @Test fun dragKeepsTheOverlaySmallAndDoesNotOpenIt() {
        dismissEntry()
        val start = visible(view("control_handle")).visibleBounds
        val x = if (start.centerX() > device.displayWidth / 2) device.displayWidth / 4 else device.displayWidth * 3 / 4
        val y = device.displayHeight / 3
        device.swipe(start.centerX(), start.centerY(), x, y, 35)
        val end = visible(view("control_handle")).visibleBounds
        assertTrue(end.contains(x, y))
        assertTrue(end.width() <= device.displayWidth / 5)
        assertFalse(device.hasObject(view("screen_panel")))
        tap("control_handle")
        visible(view("screen_text"))
        val prompt = visible(view("screen_panel")).visibleBounds
        assertTrue(prompt.contains(x, y))
        assertTrue(prompt.height() <= end.height() + 1)
        assertFalse(device.hasObject(view("screen_cancel")))
        assertFalse(device.hasObject(view("screen_options")))
        assertTrue(device.hasObject(view("screen_voice")))
    }

    private fun showKeyboard(field: UiObject2) {
        field.click()
        val automation = instrumentation.getUiAutomation(configurator.uiAutomationFlags)
        val keyboard = Rect()
        val deadline = SystemClock.uptimeMillis() + 5000L
        do {
            automation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                ?.getBoundsInScreen(keyboard)
            if (!keyboard.isEmpty && field.visibleBounds.bottom <= keyboard.top) break
            SystemClock.sleep(80L)
        } while (SystemClock.uptimeMillis() < deadline)
        assertFalse("Keyboard never appeared", keyboard.isEmpty)
        assertTrue(field.visibleBounds.bottom <= keyboard.top)
    }

    @Test fun submitWithKeyboardOpenWaitsForTheAppToRegainFocus() {
        showKeyboard(visible(view("screen_text")))
        enter("Tap Search")
        visible(song())
        visible(view("control_handle"))
        assertFalse(device.hasObject(view("screen_panel")))
    }

    @Test fun typingStaysAboveTheKeyboardAndRestoresTheAnchor() {
        val field = visible(view("screen_text"))
        val original = field.visibleBounds
        showKeyboard(field)
        field.text = "Tap Search"
        assertFalse(device.hasObject(view("screen_voice")))
        visible(view("screen_submit"))
        device.pressBack()
        device.waitForIdle()
        assertEquals(original, field.visibleBounds)
        assertEquals("Tap Search", field.text)
        tap("screen_submit")
        visible(song())
        visible(view("control_handle"))
    }

    @Test fun settingsAllowsLocalAnswersButNoScreenActions() {
        dismissEntry()
        device.executeShellCommand("am start -W -a android.settings.SETTINGS")
        visible(By.pkg("com.android.settings"))
        device.waitForIdle()
        tap("control_handle")
        visible(view("screen_voice").enabled(true))
        assertFalse(device.hasObject(view("screen_progress")))
        enter("18 times 4")
        visible(view("screen_progress").text("18 × 4 = 72"))
        visible(view("screen_submit")).longClick()
        visible(view("screen_hide"))
        assertFalse(device.hasObject(view("screen_inspect")))
        assertFalse(device.hasObject(view("screen_share")))
        tap("screen_options")
        enter("Scroll down")
        visible(view("screen_progress").textStartsWith("No readable app"))
        assertFalse(device.hasObject(view("screen_approve")))
        assertTrue(device.hasObject(By.pkg("com.android.settings")))
    }

    @Test fun scrollMovesTheAppThenReturnsToTheManta() {
        dismissEntry()
        try {
            device.setOrientationLandscape()
            visible(By.pkg(playlist).scrollable(true))
            device.waitForIdle()
            val heading = By.pkg(playlist).text("Playlists")
            visible(heading)
            tap("control_handle")
            enter("Scroll down")
            visible(view("control_handle"))
            visible(By.pkg(playlist).text("Add duplicate"))
            assertFalse(device.hasObject(heading))
            assertFalse(device.hasObject(view("screen_panel")))
        } finally {
            // Rotation recreates both the app and the floating window.
            device.setOrientationPortrait()
            visible(By.pkg(playlist).text("Search"))
            visible(view("control_handle"))
            device.waitForIdle()
            device.unfreezeRotation()
        }
    }

    @Test fun stopBeforeArrivalLeavesSearchClosed() {
        // Put Stop over a live card so a tap through the overlay would open it.
        dismissEntry()
        val start = visible(view("control_handle")).visibleBounds
        val title = By.res(playlist, "weekend_title")
        val card = visible(title).visibleBounds
        if (!card.contains(start.centerX(), start.centerY())) {
            device.swipe(start.centerX(), start.centerY(), card.centerX(), card.centerY(), 35)
        }
        val anchor = visible(view("control_handle")).visibleCenter
        assertTrue(card.contains(anchor.x, anchor.y))
        tap("control_handle")
        visible(view("screen_text").enabled(true)).text = "Tap Search"
        val run = visible(view("screen_submit")).visibleCenter
        device.click(run.x, run.y)
        device.click(anchor.x, anchor.y)
        visible(view("control_handle"))
        assertFalse(device.wait(Until.hasObject(song()), 1800))
        assertTrue("Stop opened the playlist underneath", device.hasObject(title))
        visible(By.pkg(playlist).text("Search"))
    }

    @Test fun planSearchesAndVerifiesVisibleResults() {
        enter("Tap Search then type “Sea Glass” into “Song” then tap Find")
        val preview = visible(view("screen_progress"))
        val message = preview.text.orEmpty()
        assertTrue(message, message.contains("Sea Glass"))
        val inset = visible(view("screen_cancel")).visibleBounds.width() / 6
        assertTrue(preview.visibleBounds.left >= inset && preview.visibleBounds.right <= device.displayWidth - inset)
        visible(view("screen_approve"))
        assertFalse(visible(song()).text == "Sea Glass")
        tap("screen_approve")
        visible(By.pkg(playlist).text("4:08"))
        assertEquals("Sea Glass", visible(song()).text)
        visible(view("control_handle"))
        assertFalse(device.hasObject(view("screen_panel")))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun planWaitsForTheVisibleResult() {
        enter("Tap Search then type “Sea Glass” into “Song” then tap Find then wait for “4:08”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Wait for “4:08”"))
        tap("screen_approve")
        visible(view("screen_progress").text("4 of 4 · Found “4:08”."))
        visible(By.pkg(playlist).text("4:08"))
        assertEquals("Sea Glass", visible(song()).text)
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun stopCancelsOneWaitAndTheNextWaitExpiresIndependently() {
        enter("Wait for Narwhal")
        visible(view("screen_cancel"))
        assertFalse(device.hasObject(view("screen_panel")))
        tap("screen_cancel")
        tap("control_handle")
        enter("Wait for Dolphin")
        visible(view("screen_progress").text("Did not see “Dolphin” within 5 seconds."))
        visible(By.pkg(playlist).text("Search"))
        assertFalse(device.hasObject(song()))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun stopDuringReviewLeavesTheFieldEmpty() {
        enter("Tap Search then type “Sea Glass” into “Song” then tap Find")
        visible(view("screen_approve"))
        tap("screen_cancel")
        visible(view("control_handle"))
        assertFalse(visible(song()).text == "Sea Glass")
        assertFalse(device.hasObject(By.pkg(playlist).text("4:08")))
    }

    @Test fun editingTheVerifiedFieldCancelsTheNextStep() {
        visible(view("screen_voice")).longClick()
        tap("screen_quick")
        tap("screen_options")
        enter("Tap Search then type “Sea Glass” into “Song” then tap Find")
        tap("screen_approve")
        visible(view("screen_progress").textContains("2 of 3"))
        tap("screen_approve")
        visible(view("screen_progress").textContains("3 of 3"))
        assertEquals("Sea Glass", visible(song()).text)
        visible(song()).text = "Golden Hour"
        assertEquals("Golden Hour", visible(song()).text)
        tap("screen_approve")
        visible(view("screen_progress").textStartsWith("Android declined"))
        assertFalse(device.hasObject(By.pkg(playlist).text("3:42")))
    }

    @Test fun rejectsMissingTargetAndAnInvalidSecondCommand() {
        enter("Tap Search then send a message")
        visible(view("screen_progress").textStartsWith("No exact command"))
        visible(By.pkg(playlist).text("Search"))
        assertFalse(device.hasObject(song()))
        enter("Tap Narwhal")
        visible(view("screen_progress").textStartsWith("No unique"))
        assertFalse(device.hasObject(view("screen_approve")))
    }
}

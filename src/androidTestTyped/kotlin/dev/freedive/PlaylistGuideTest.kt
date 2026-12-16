package dev.freedive

import android.view.KeyEvent
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

// Drive both apps from the separate typed test process on a disposable emulator.
@SdkSuppress(minSdkVersion = 31)
class PlaylistGuideTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val fixture = "dev.freedive.playlist"
    private val assistant = "dev.freedive.assistant"
    private val detail = By.res(fixture, "weekend_detail")
    private val approve = By.pkg(assistant).text("Confirm")
    private val field = By.pkg(assistant).clazz("android.widget.EditText")

    private fun visible(selector: BySelector) =
        checkNotNull(device.wait(Until.findObject(selector), 5000)) { "Missing $selector" }

    @Before fun launch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("playlist") == "true")
        check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
        check(device.executeShellCommand("settings get secure voice_interaction_service").trim()
            .startsWith("$assistant/")) { "Select Freedive as assistant on the test emulator" }
        device.executeShellCommand("am start -W -S -n $fixture/.PlaylistActivity")
        visible(By.res(fixture, "weekend_title"))
    }

    private fun guide() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(field).text = "Where is Weekend?"
        visible(By.pkg(assistant).text("Find")).click()
    }

    private fun preview() {
        guide()
        visible(By.textStartsWith("Found Weekend"))
        assertFalse(device.hasObject(approve))
        val open = visible(By.pkg(assistant).text("Open it"))
        val previous = open.visibleCenter
        open.click()
        visible(By.text("Open Weekend in Playlists?"))
        assertFalse(visible(approve).visibleBounds.contains(previous.x, previous.y))
        assertFalse(device.hasObject(detail))
    }

    private fun stop() {
        visible(By.pkg(assistant).text("Stop")).click()
        assertTrue(device.wait(Until.gone(field), 3000))
    }

    private fun done() {
        val finish = By.pkg(assistant).text("Done")
        visible(finish)
        assertFalse(device.hasObject(field))
        assertFalse(device.hasObject(approve))
        visible(finish).click()
        assertTrue(device.wait(Until.gone(finish), 3000))
    }

    @Test fun offlineAnswersStayAboveTheSourceAndRevokeAnEarlierApproval() {
        preview()
        val find = By.pkg(assistant).text("Find")
        fun ask(question: String) {
            visible(field).text = question
            visible(find).click()
            assertFalse(device.hasObject(approve))
            assertFalse(device.hasObject(detail))
        }

        ask("What is 15% of 80?")
        visible(By.pkg(assistant).text("15% × 80 = 12"))
        ask("5英里转公里")
        visible(By.pkg(assistant).text("5 mi = 8.04672 km"))
        ask("东京现在几点？")
        visible(By.pkg(assistant).textContains("UTC+09:00"))
        ask("Open it")
        visible(By.pkg(assistant).textStartsWith("Try “Where is Search?"))
        assertFalse(device.hasObject(approve))
        stop()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun answerEditsAndChainedQuestionsCannotOpenAPlaylist() {
        visible(By.pkg(fixture).text("Ask assistant")).click()
        visible(By.textStartsWith("Freedive · Try"))
        visible(field).text = "十八乘以四"
        val find = By.pkg(assistant).text("Find")
        val answer = By.pkg(assistant).text("18 × 4 = 72")
        visible(find).click()
        visible(answer)
        visible(field).text = "18 times 4 then open Weekend"
        assertTrue(device.wait(Until.gone(answer), 1500))
        visible(find).click()
        visible(By.pkg(assistant).textStartsWith("Try “Where is Search?"))
        assertFalse(device.hasObject(answer))
        assertFalse(device.hasObject(approve))
        stop()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun opensOnePlaylistAfterApproval() {
        preview()
        visible(approve).click()
        visible(By.textStartsWith("Verified · Weekend"))
        done()
        visible(detail)
        visible(By.pkg(fixture).text("Golden Hour"))
        visible(By.pkg(fixture).text("Back")).click()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun fixtureButtonOpensTheSelectedAssistant() {
        visible(By.pkg(fixture).text("Ask assistant")).click()
        visible(By.textStartsWith("Freedive · Try"))
        visible(field).text = "Please open Weekend"
        visible(By.pkg(assistant).text("Find")).click()
        visible(By.text("Open Weekend in Playlists?"))
        visible(approve)
        stop()
        assertFalse(device.hasObject(detail))
    }

    @Test fun unsupportedLabelRemainsGuideOnly() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.textStartsWith("Freedive · Try"))
        visible(field).text = "Open Playlists"
        visible(By.pkg(assistant).text("Find")).click()
        visible(By.textStartsWith("Guide only"))
        assertFalse(device.hasObject(approve))
        stop()
        assertFalse(device.hasObject(detail))
    }

    @Test fun protectedActivityDoesNotReuseTheLastSnapshot() {
        preview()
        stop()
        device.executeShellCommand("am start -W -n dev.freedive/.MainActivity")
        visible(By.pkg("dev.freedive").text("Practice list"))
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.textStartsWith("No readable labels"))
        visible(field).text = "Open Weekend"
        visible(By.pkg(assistant).text("Find")).click()
        visible(By.textStartsWith("No exact match"))
        assertFalse(device.hasObject(approve))
        stop()
    }

    @Test fun editAndStopRevokeApproval() {
        preview()
        visible(field).text = "Open something else"
        assertTrue(device.wait(Until.gone(approve), 1500))
        stop()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun editButtonRevokesApprovalWithoutChangingText() {
        preview()
        visible(By.pkg(assistant).text("Edit")).click()
        visible(By.pkg(assistant).text("Find"))
        assertFalse(device.hasObject(approve))
        assertFalse(device.hasObject(detail))
        stop()
    }

    @Test fun stopBeforeConfirmDoesNotOpen() {
        preview()
        stop()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @SdkSuppress(minSdkVersion = 32)
    @Test fun switchingAppsDismissesThePreview() {
        preview()
        device.executeShellCommand("am start -W -a android.settings.SETTINGS")
        assertTrue(device.wait(Until.gone(field), 3000))
        assertFalse(device.hasObject(approve))
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun duplicateLabelCannotAuthorize() {
        visible(By.text("Add duplicate")).click()
        visible(By.text("Remove duplicate"))
        guide()
        visible(By.textStartsWith("Multiple matches"))
        assertFalse(device.hasObject(approve))
        assertFalse(device.hasObject(By.pkg(assistant).text("Open it")))
        stop()
        assertFalse(device.hasObject(detail))
    }

    @Test fun replacementWithSameLabelRevokesApproval() {
        visible(By.text("Replace in 15s")).click()
        preview()
        assertTrue(device.wait(Until.gone(approve), 18000))
        visible(By.textStartsWith("Playlist changed"))
        done()
        visible(By.textStartsWith("New mix"))
        assertFalse(device.hasObject(detail))
    }
}

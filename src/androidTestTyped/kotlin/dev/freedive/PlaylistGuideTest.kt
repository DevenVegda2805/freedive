package dev.freedive

import android.app.KeyguardManager
import android.os.Build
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
    private val shortcut = By.pkg(assistant).text("Find Weekend")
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
        visible(By.pkg(assistant).text("Labels"))
        visible(field).text = "Where is Weekend?"
        visible(By.pkg(assistant).text("Find")).click()
    }

    @Test fun shortcutOnlyGuidesUntilOpenAndConfirm() {
        visible(By.pkg(fixture).text("Ask assistant")).click()
        visible(shortcut).click()
        visible(By.textStartsWith("Found Weekend"))
        assertFalse(device.hasObject(approve))
        assertFalse(device.hasObject(detail))
        visible(By.pkg(assistant).text("Open it")).click()
        visible(By.text("Open Weekend in Playlists?"))
        assertFalse(device.hasObject(detail))
        visible(approve).click()
        visible(By.textStartsWith("Verified · Weekend"))
        done()
        visible(detail)
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.pkg(assistant).text("Labels"))
        assertFalse(device.hasObject(shortcut))
        stop()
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

    @Test fun anUnmatchedDraftCannotCarryWeekendIntoAFollowUp() {
        guide()
        visible(By.textStartsWith("Found Weekend"))
        visible(field).text = "Where is Monday?"
        visible(By.pkg(assistant).text("Find"))
        visible(field).text = "Open it"
        visible(By.pkg(assistant).text("Find")).click()
        visible(By.pkg(assistant).text("Find a target first."))
        assertFalse(device.hasObject(approve))
        stop()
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
        visible(By.pkg(assistant).text("Find a target first."))
        assertFalse(device.hasObject(approve))
        stop()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun meetingTimesShowBothLocalDatesAndRefuseUnknownOffsets() {
        visible(By.pkg(fixture).text("Ask assistant")).click()
        visible(shortcut)
        val find = By.pkg(assistant).text("Find")
        visible(field).text = "2025-01-01 奥克兰 00:15 转檀香山时间"
        visible(find).click()
        val answer = By.pkg(assistant).textContains("Honolulu · 01:15 UTC-10:00")
        val result = visible(answer).text.orEmpty()
        assertTrue(result, result.contains("January 1, 2025") && result.contains("December 31, 2024"))
        assertFalse(device.hasObject(approve))
        visible(field).text = "2024-11-03 01:30 New York to London"
        visible(find).click()
        visible(By.pkg(assistant).textContains("UTC-04:00 or UTC-05:00"))
        assertFalse(device.hasObject(answer))
        assertFalse(device.hasObject(approve))
        stop()
        visible(By.res(fixture, "weekend_title"))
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

    @SdkSuppress(minSdkVersion = 32)
    @Test fun replacementAfterEditingRevokesOnlyTheScreenTargets() {
        visible(By.text("Replace in 15s")).click()
        preview()
        visible(field).text = "5 miles to km"
        visible(By.pkg(assistant).text("Find")).click()
        val result = By.pkg(assistant).text("5 mi = 8.04672 km")
        visible(result)
        assertFalse(device.hasObject(approve))
        assertTrue(device.wait(Until.gone(By.pkg(assistant).text("Labels")), 18000))
        assertTrue(device.hasObject(result))
        assertFalse(device.hasObject(approve))
        stop()
        visible(By.textStartsWith("New mix"))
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

    @Test fun aPhoneRequestOpensASeparateReviewAndStopsThere() {
        visible(By.pkg(fixture).text("Ask assistant")).click()
        visible(shortcut)
        visible(field).text = "打开相机"
        val preview = By.pkg(assistant).text("Preview")
        visible(preview)
        visible(By.pkg(assistant).text("Review Camera in Freedive."))
        assertFalse(device.hasObject(approve))
        visible(preview).click()
        visible(By.res(assistant, "status").text("Open Camera in Android?"))
        visible(By.res(assistant, "command").text("Open Camera"))
        assertTrue(visible(By.res(assistant, "confirm")).isEnabled)
        visible(By.res(assistant, "stop")).click()
        assertFalse(visible(By.res(assistant, "confirm")).isEnabled)
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(approve))
    }

    private fun requestReview(text: String) {
        visible(By.pkg(fixture).text("Ask assistant")).click()
        visible(shortcut)
        visible(field).text = text
        visible(By.pkg(assistant).text("Preview")).click()
    }

    @Test fun placeAndDateReviewsKeepTheExactTargetUntilEditedOrStopped() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(shortcut)
        visible(field).text = "在地图上搜索Tide Park"
        visible(By.pkg(assistant).text("Review a map search for “Tide Park” in Freedive."))
        assertFalse(device.hasObject(approve))
        visible(By.pkg(assistant).text("Preview")).click()
        val confirm = By.res(assistant, "confirm")
        visible(By.res(assistant, "status").text(
            "Search for “Tide Park”? The map app will receive this text and may go online."))
        assertTrue(visible(confirm).isEnabled)
        visible(By.res(assistant, "command").text("Search maps for Tide Park")).text = "Search maps for Reef Park"
        assertFalse(visible(confirm).isEnabled)
        visible(By.res(assistant, "preview")).click()
        visible(By.res(assistant, "status").textStartsWith("Search for “Reef Park”?"))
        visible(By.res(assistant, "stop")).click()
        assertFalse(visible(confirm).isEnabled)
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))

        requestReview("打开日历 2028-02-29")
        visible(By.res(assistant, "command").text("Open calendar on 2028-02-29"))
        visible(By.res(assistant, "status").text("Open 2028-02-29 in your calendar?"))
        assertTrue(visible(confirm).isEnabled)
        visible(By.res(assistant, "stop")).click()
        assertFalse(visible(confirm).isEnabled)
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
    }

    @Test fun placeAndDateReviewsRequireOneCommandOutsideTheLabelFilter() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.pkg(assistant).text("Labels")).click()
        val preview = By.pkg(assistant).text("Preview")
        val find = By.pkg(assistant).text("Find")
        for (text in listOf("Search maps for Tide Park", "Open calendar on 2027-05-18")) {
            visible(field).text = text
            visible(find).click()
            assertFalse(device.hasObject(preview))
            assertFalse(device.hasObject(approve))
        }
        visible(By.pkg(assistant).text("Back")).click()
        visible(field).text = "Open calendar on 2027-05-18"
        visible(By.pkg(assistant).text("Review the calendar for 2027-05-18 in Freedive."))
        visible(preview)
        for (invalid in listOf("Open calendar on 2027-02-29", "Search maps for Tide Park then open Camera")) {
            visible(field).text = invalid
            visible(find).click()
            assertFalse(device.hasObject(preview))
            assertFalse(device.hasObject(approve))
        }
        stop()
    }

    @Test fun aSuggestionMustBeChosenBeforeItsSeparatePreview() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(shortcut)
        val find = By.pkg(assistant).text("Find")
        val preview = By.pkg(assistant).text("Preview")
        visible(field).text = "Open the sound settings for me."
        visible(find).click()
        visible(By.pkg(assistant).text("Did you mean “Open Sound settings”?"))
        assertFalse(device.hasObject(approve))
        visible(field).text = "Take me to the camera"
        visible(find).click()
        visible(By.pkg(assistant).text("Did you mean “Open Camera”?"))
        visible(preview)
        assertFalse(device.hasObject(approve))
        visible(field).text = "Take me to camera and maps"
        visible(find).click()
        visible(By.textStartsWith("Try “Where is Search?"))
        assertFalse(device.hasObject(preview))
        visible(field).text = "带我去日历"
        visible(find).click()
        visible(By.pkg(assistant).text("Did you mean “Open Calendar”?"))
        assertFalse(device.hasObject(approve))
        visible(preview).click()
        visible(By.res(assistant, "command").text("Open Calendar"))
        visible(By.res(assistant, "status").text("Open Calendar in Android?"))
        assertTrue(visible(By.res(assistant, "confirm")).isEnabled)
        visible(By.res(assistant, "stop")).click()
        assertFalse(visible(By.res(assistant, "confirm")).isEnabled)
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
    }

    @Test fun labelsAndMissingScreensCannotOfferPhoneSuggestions() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        val labels = By.pkg(assistant).text("Labels")
        val find = By.pkg(assistant).text("Find")
        val preview = By.pkg(assistant).text("Preview")
        visible(labels).click()
        visible(field).text = "Take me to the camera"
        visible(find).click()
        assertFalse(device.hasObject(preview))
        visible(By.pkg(assistant).text("Back")).click()
        visible(field).text = "Take me to the camera"
        visible(find).click()
        visible(preview)
        stop()
        device.executeShellCommand("am start -W -n dev.freedive/.MainActivity")
        visible(By.pkg("dev.freedive").text("Practice list"))
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.textStartsWith("No readable labels"))
        visible(field).text = "Take me to the camera"
        visible(find).click()
        visible(By.textStartsWith("No readable labels"))
        assertFalse(device.hasObject(preview))
        assertFalse(device.hasObject(approve))
        stop()
    }

    @Test fun explicitAppReviewShowsThePackageAndRequiresFreshConfirmation() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(shortcut)
        visible(field).text = "Launch app Playlists"
        visible(By.pkg(assistant).text("Look up the app “Playlists” in Freedive."))
        assertFalse(device.hasObject(approve))
        visible(By.pkg(assistant).text("Preview")).click()
        val question = By.res(assistant, "status").textContains(fixture)
        val confirm = By.res(assistant, "confirm")
        assertTrue(visible(question).text.orEmpty().contains("Playlists"))
        assertTrue(visible(confirm).isEnabled)
        val command = By.res(assistant, "command")
        visible(command).text = "Launch app Settings"
        assertFalse(visible(confirm).isEnabled)
        visible(command).text = "启动应用 Playlists"
        assertFalse(visible(confirm).isEnabled)
        visible(By.res(assistant, "preview")).click()
        visible(question)
        visible(By.res(assistant, "stop")).click()
        assertFalse(visible(confirm).isEnabled)
        visible(By.res(assistant, "preview")).click()
        visible(question)
        visible(By.res(assistant, "confirm").enabled(true)).click()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun appRequestsCannotUseTheLabelFilterOrFallBackToSettings() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.pkg(assistant).text("Labels")).click()
        visible(field).text = "Launch app Playlists"
        visible(By.pkg(assistant).text("Find")).click()
        assertFalse(device.hasObject(By.pkg(assistant).text("Preview")))
        visible(By.pkg(assistant).text("Back")).click()
        visible(field).text = "Launch app Settings"
        visible(By.pkg(assistant).text("Look up the app “Settings” in Freedive."))
        visible(field).text = "Please launch  app Settings"
        visible(By.pkg(assistant).text("Find")).click()
        visible(By.textStartsWith("Try “Where is Search?"))
        assertFalse(device.hasObject(approve))
        visible(field).text = "启动应用 FreediveMissingFixture"
        visible(By.pkg(assistant).text("Preview")).click()
        visible(By.res(assistant, "status").textStartsWith("No matching app"))
        assertFalse(visible(By.res(assistant, "confirm")).isEnabled)
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
    }

    @Test fun secondReviewAfterHomeShowsOnlyTheNewRequest() {
        requestReview("Open Camera")
        visible(By.res(assistant, "status").text("Open Camera in Android?"))
        assertTrue(visible(By.res(assistant, "confirm")).isEnabled)
        device.pressHome()
        assertTrue(device.wait(Until.gone(approve), 3000))
        device.executeShellCommand("am start -W -n $fixture/.PlaylistActivity")
        requestReview("Timer 2 min")
        visible(By.res(assistant, "status").textStartsWith("Start a 02:00 countdown?"))
        visible(By.res(assistant, "command").text("Timer 2 min"))
        assertTrue(visible(By.res(assistant, "confirm")).isEnabled)
        assertFalse(device.hasObject(By.res(assistant, "timer_status")))
        visible(By.res(assistant, "stop")).click()
        assertFalse(visible(By.res(assistant, "confirm")).isEnabled)
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
    }

    @Test fun secondReviewAfterHandoffDoesNotResurfaceSettings() {
        requestReview("Open Wi-Fi settings")
        visible(By.res(assistant, "status").text("Open Wi-Fi settings in Android?"))
        val wifi = device.executeShellCommand("settings get global wifi_on")
        visible(By.res(assistant, "confirm")).click()
        visible(By.pkg("com.android.settings"))
        device.executeShellCommand("am start -W -n $fixture/.PlaylistActivity")
        requestReview("Open Camera")
        visible(By.res(assistant, "status").text("Open Camera in Android?"))
        assertTrue(visible(By.res(assistant, "confirm")).isEnabled)
        assertTrue(wifi == device.executeShellCommand("settings get global wifi_on"))
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
    }

    @Test fun timerReviewIsEditableAndWaitsForConfirmation() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(shortcut)
        visible(field).text = "倒计时2分钟"
        visible(By.pkg(assistant).text("Review a 02:00 countdown in Freedive."))
        assertFalse(device.hasObject(approve))
        visible(By.pkg(assistant).text("Preview")).click()
        val confirm = By.res(assistant, "confirm")
        val countdown = By.res(assistant, "timer_status")
        visible(By.res(assistant, "status").textStartsWith("Start a 02:00 countdown?"))
        assertTrue(visible(confirm).isEnabled)
        assertFalse(device.hasObject(countdown))
        visible(By.res(assistant, "command").text("Timer 2 min")).text = "Timer 90 seconds"
        assertFalse(visible(confirm).isEnabled)
        visible(By.res(assistant, "preview")).click()
        visible(By.res(assistant, "status").textStartsWith("Start a 01:30 countdown?"))
        visible(By.res(assistant, "stop")).click()
        assertFalse(visible(confirm).isEnabled)
        assertFalse(device.hasObject(countdown))
        visible(By.res(assistant, "preview")).click()
        visible(confirm).click()
        visible(By.res(assistant, "timer_control").text("Pause")).click()
        visible(By.res(assistant, "timer_control").text("Resume"))
        visible(By.res(assistant, "timer_status").textEndsWith("Paused"))
        assertFalse(visible(confirm).isEnabled)
        visible(By.res(assistant, "stop")).click()
        assertTrue(device.wait(Until.gone(countdown), 3000))
        assertFalse(visible(confirm).isEnabled)
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
    }

    @Test fun timerRequestsRequireOneValidDurationAndAReadableCommandScreen() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.pkg(assistant).text("Labels")).click()
        val preview = By.pkg(assistant).text("Preview")
        visible(field).text = "Timer 2 minutes"
        visible(By.pkg(assistant).text("Find")).click()
        assertFalse(device.hasObject(preview))
        visible(By.pkg(assistant).text("Back")).click()
        for (invalid in listOf("Timer 25 hours", "Timer 5 minutes then open camera")) {
            visible(field).text = invalid
            visible(By.pkg(assistant).text("Find")).click()
            visible(By.textStartsWith("Try “Where is Search?"))
            assertFalse(device.hasObject(preview))
        }
        visible(field).text = "Timer 2 minutes"
        visible(preview)
        stop()
        device.executeShellCommand("am start -W -n dev.freedive/.MainActivity")
        visible(By.pkg("dev.freedive").text("Practice list"))
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.textStartsWith("No readable labels"))
        visible(field).text = "Timer 2 minutes"
        visible(By.pkg(assistant).text("Find")).click()
        visible(By.textStartsWith("No readable labels"))
        assertFalse(device.hasObject(preview))
        assertFalse(device.hasObject(approve))
        stop()
    }

    @Test fun aPhoneRequestNeedsFreshConfirmationAfterEdits() {
        visible(By.pkg(fixture).text("Ask assistant")).click()
        visible(shortcut)
        val preview = By.pkg(assistant).text("Preview")
        visible(field).text = "Open Wi-Fi settings"
        visible(preview)
        visible(field).text = "Open Wi-Fi settings then open camera"
        visible(By.pkg(assistant).text("Find")).click()
        assertFalse(device.hasObject(preview))
        assertFalse(device.hasObject(approve))
        visible(field).text = "Open Wi-Fi settings"
        visible(preview).click()
        visible(By.res(assistant, "status").text("Open Wi-Fi settings in Android?"))
        val confirm = By.res(assistant, "confirm")
        assertTrue(visible(confirm).isEnabled)
        visible(By.res(assistant, "command")).text = "Open camera"
        assertFalse(visible(confirm).isEnabled)
        visible(By.res(assistant, "command")).text = "Open Wi-Fi settings"
        assertFalse(visible(confirm).isEnabled)
        val wifi = device.executeShellCommand("settings get global wifi_on")
        visible(By.res(assistant, "preview")).click()
        visible(confirm).click()
        visible(By.pkg("com.android.settings"))
        assertTrue(wifi == device.executeShellCommand("settings get global wifi_on"))
        device.pressBack()
        visible(By.res(assistant, "status").textStartsWith("Handed off"))
        assertFalse(visible(confirm).isEnabled)
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
    }

    @Test fun assistWithoutScreenContextAllowsOnlyLocalAnswers() {
        val setting = "secure assist_structure_enabled"
        fun readSetting() = device.executeShellCommand("settings get $setting").trim()
        val previous = readSetting()
        check(previous in setOf("0", "1", "null")) { "Unexpected assist_structure_enabled value" }
        try {
            device.executeShellCommand("settings put $setting 0")
            check(readSetting() == "0") { "Could not disable screen context" }
            device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
            visible(field)
            val disabled = By.pkg(assistant).textStartsWith("Screen context is off")
            visible(disabled)
            assertFalse(device.hasObject(By.pkg(assistant).text("Labels")))
            assertFalse(device.hasObject(shortcut))
            val find = By.pkg(assistant).text("Find")
            visible(field).text = "18 times 4"
            visible(find).click()
            visible(By.pkg(assistant).text("18 × 4 = 72"))
            for (request in listOf("Take me to the camera", "Open Weekend", "Launch app Playlists", "Timer 5 min")) {
                visible(field).text = request
                visible(find).click()
                visible(disabled)
                assertFalse(device.hasObject(By.pkg(assistant).text("Preview")))
                assertFalse(device.hasObject(approve))
            }
            stop()
            visible(By.res(fixture, "weekend_title"))
            assertFalse(device.hasObject(detail))
        } finally {
            if (previous == "null") device.executeShellCommand("settings delete $setting")
            else device.executeShellCommand("settings put $setting $previous")
            if (device.hasObject(field)) device.pressHome()
            check(readSetting() == previous) { "Could not restore screen context" }
        }
    }

    @Test fun protectedActivityDoesNotReuseTheLastSnapshot() {
        preview()
        stop()
        device.executeShellCommand("am start -W -n dev.freedive/.MainActivity")
        visible(By.pkg("dev.freedive").text("Practice list"))
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.textStartsWith("No readable labels"))
        assertFalse(device.hasObject(shortcut))
        visible(field).text = "Open Weekend"
        visible(By.pkg(assistant).text("Find")).click()
        visible(By.textStartsWith("No exact match"))
        assertFalse(device.hasObject(approve))
        visible(field).text = "Launch app Playlists"
        visible(By.pkg(assistant).text("Find")).click()
        visible(By.textStartsWith("No readable labels"))
        assertFalse(device.hasObject(By.pkg(assistant).text("Preview")))
        for (request in listOf("Open camera", "Search maps for Tide Park", "Open calendar on 2027-05-18")) {
            visible(field).text = request
            visible(By.pkg(assistant).text("Find")).click()
            visible(By.textStartsWith("No readable labels"))
            assertFalse(device.hasObject(By.pkg(assistant).text("Preview")))
            assertFalse(device.hasObject(approve))
        }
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

    @Test fun switchingAppsDismissesThePreview() {
        preview()
        device.executeShellCommand("am start -W -a android.settings.SETTINGS")
        assertTrue(device.wait(Until.gone(field), 3000))
        assertFalse(device.hasObject(approve))
        device.pressBack()
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun expiredSnapshotDismissesApproval() {
        preview()
        assertTrue(device.wait(Until.gone(field), 48_000))
        assertFalse(device.hasObject(approve))
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(detail))
    }

    @Test fun lockAndWakeDiscardApproval() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(!context.getSystemService(KeyguardManager::class.java).isKeyguardSecure)
        preview()
        try {
            device.sleep()
            assertTrue(device.wait(Until.gone(field), 5000))
        } finally {
            device.wakeUp()
            device.executeShellCommand("wm dismiss-keyguard")
        }
        visible(By.res(fixture, "weekend_title"))
        assertFalse(device.hasObject(field))
        assertFalse(device.hasObject(approve))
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

    @Test fun enterSubmitsOnlyTheLabelQuestion() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(By.pkg(assistant).text("Labels"))
        visible(field).click()
        visible(field).text = "Where is Weekend?"
        device.pressEnter()
        visible(By.textStartsWith("Found Weekend"))
        visible(By.pkg(assistant).text("Open it"))
        assertFalse(device.hasObject(approve))
        stop()
        assertFalse(device.hasObject(detail))
    }

    @Test fun replacementWithSameLabelRevokesApproval() {
        visible(By.text("Replace in 15s")).click()
        preview()
        assertTrue(device.wait(Until.gone(approve), 18000))
        if (Build.VERSION.SDK_INT >= 32) {
            visible(By.textStartsWith("Playlist changed"))
            done()
        } else {
            assertTrue(device.wait(Until.gone(field), 3000))
            visible(By.textStartsWith("The tracks changed"))
        }
        visible(By.textStartsWith("New mix"))
        assertFalse(device.hasObject(detail))
    }
}

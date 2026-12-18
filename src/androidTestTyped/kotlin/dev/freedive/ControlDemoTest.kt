package dev.freedive

import android.app.Activity
import android.app.UiAutomation
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Condition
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

// The button can appear in the accessibility tree before the panel expands.
internal fun UiDevice.tapControlApproval(control: String) {
    val approval = By.res(control, "screen_approve").enabled(true)
    val panel = By.res(control, "screen_panel")
    var last: Rect? = null
    val settled = Condition<UiDevice, UiObject2?> { ui ->
        val button = ui.findObject(approval)
        val bounds = button?.visibleBounds
        val ready = bounds != null && !bounds.isEmpty && bounds == last &&
            ui.findObject(panel)?.visibleBounds?.contains(bounds) == true
        last = bounds
        if (ready) button else null
    }
    checkNotNull(wait(settled, 15_000)) { "Approval did not settle inside the panel" }.click()
}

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

    private var board: Activity? = null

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
            if (!device.hasObject(view("screen_hide"))) openOptions()
            device.findObject(view("screen_quick").checked(false))?.let {
                it.click()
                visible(view("screen_quick").checked(true))
            }
            tap("screen_hide")
            assertTrue(device.wait(Until.gone(view("screen_panel")), 3000))
            assertFalse(device.hasObject(view("control_handle")))
        } finally {
            board?.let { instrumentation.runOnMainSync { it.finish() } }
            configurator.uiAutomationFlags = previous
        }
    }

    private fun enter(text: String) {
        val input = visible(view("screen_text").enabled(true))
        input.text = text
        assertEquals(text, input.text)
        tap("screen_submit")
    }

    private fun reopen() {
        visible(view("control_handle")).click()
        visible(view("screen_text").enabled(true))
    }

    private fun openOptions() {
        val button = device.findObject(view("screen_submit")) ?: visible(view("screen_voice").enabled(true))
        button.longClick()
        visible(view("screen_options"))
    }

    private fun turnOffQuickNavigation() {
        openOptions()
        visible(view("screen_quick").checked(true)).click()
        visible(view("screen_quick").checked(false))
        tap("screen_options")
        assertTrue(device.wait(Until.gone(view("screen_options")), 3000))
    }

    @Test fun searchPreviewFollowsEditsAndStopKeepsTheCurrentApp() {
        turnOffQuickNavigation()
        val field = visible(view("screen_text"))
        field.text = "Search for coral"
        visible(view("screen_progress").text("Search Google for “coral”"))
        field.text = "Find manta rays on YouTube"
        visible(view("screen_progress").text("Search YouTube for “manta rays”"))
        tap("screen_submit")
        visible(view("screen_approve"))
        assertEquals("Search YouTube for “manta rays”", status())
        tap("screen_cancel")
        visible(view("control_handle"))
        visible(By.res(playlist, "search"))
    }

    private fun openFields(extra: String = "searchEditors", marker: String = "Golden Hour") {
        dismissEntry()
        device.executeShellCommand("am start -S -W -n dev.freedive.test/dev.freedive.GuideLabelsActivity " +
            "--ez $extra true")
        visible(By.pkg("dev.freedive.test").text(marker))
        tap("control_handle")
        visible(view("screen_text").enabled(true))
    }

    @RequiresApi(32)
    private fun openDragBoard(moveTarget: Boolean) {
        dismissEntry()
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val host = instrumentation.startActivitySync(intent)
        board = host
        instrumentation.runOnMainSync { host.showDragBoard(moveTarget) }
        visible(By.pkg("dev.freedive").text("Blue Reef"))
        tap("control_handle")
        visible(view("screen_text"))
    }

    @Test @SdkSuppress(minSdkVersion = 32)
    fun aReviewedDragUsesTheNamedNativeDropTarget() {
        openDragBoard(moveTarget = false)
        enter("Drag “Blue Reef” to “Weekend”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Weekend"))
        visible(By.pkg("dev.freedive").text("Ready"))
        device.tapControlApproval(control)
        visible(By.pkg("dev.freedive").text("Added Blue Reef"))
        assertTrue(device.wait(Until.gone(view("screen_approve")), 5000))
    }

    @Test @SdkSuppress(minSdkVersion = 32)
    fun changingTheDropTargetCancelsTheNativeDrag() {
        openDragBoard(moveTarget = true)
        enter("Drag “Blue Reef” to “Weekend”")
        device.tapControlApproval(control)
        visible(By.pkg("dev.freedive").text("Cancelled move"))
        assertFalse(device.hasObject(By.pkg("dev.freedive").text("Added Blue Reef")))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun typingHereShowsTheOnlyFieldAndNeverOverwritesIt() {
        enter("Tap Search")
        visible(song())
        reopen()
        enter("Type “Sea Glass”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Song"))
        assertFalse(visible(song()).text == "Sea Glass")
        device.tapControlApproval(control)
        reopen()
        assertEquals("Sea Glass", visible(song()).text)
        enter("Type here Reef")
        visible(view("screen_progress").textStartsWith("No unique"))
        assertEquals("Sea Glass", visible(song()).text)
    }

    @Test fun typingHereNeverChoosesBetweenEditors() {
        openFields()
        enter("Type here Sea Glass")
        visible(view("screen_progress").textStartsWith("No unique"))
        assertFalse(device.hasObject(view("screen_approve")))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").text("Sea Glass")))
    }

    @Test fun scrollUntilStopsAtTheFirstVisibleMatchAndRespectsReview() {
        openFields("longList", "Start")
        enter("Scroll down until Start")
        visible(view("screen_progress").text("Found “Start”."))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").text("Blue Reef")))
        enter("Scroll down until “Blue Reef”")
        visible(view("screen_progress").text("Found “Blue Reef”."))
        visible(By.pkg("dev.freedive.test").text("Blue Reef"))
        turnOffQuickNavigation()
        enter("Scroll up until Start")
        visible(view("screen_approve"))
        tap("screen_cancel")
        visible(By.pkg("dev.freedive.test").text("Blue Reef"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").text("Start")))
    }

    @Test fun aChineseWithdrawalCancelsBeforeTyping() {
        openFields()
        enter("在搜索输入海浪 请停")
        visible(view("screen_progress").textStartsWith("Try “Search for"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").textContains("海浪")))
        enter("在搜索输入“海浪 请停”")
        visible(By.pkg("dev.freedive.test").text("海浪 请停"))
        visible(view("control_handle"))
    }

    @Test fun aTranslatedStopIsOnlyTypedWhenQuoted() {
        openFields()
        enter("Escribe hola cancelar en Buscar")
        visible(view("screen_progress").textStartsWith("Try “Search for"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").textContains("hola")))
        enter("Escribe “hola cancelar” en Buscar")
        visible(By.pkg("dev.freedive.test").text("hola cancelar"))
        visible(view("control_handle"))
    }

    @Test fun aNavigationButtonNameCannotAuthorizeEntry() {
        openFields()
        enter("Type Sunset into Expand")
        visible(view("screen_approve"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").text("Sunset")))
    }

    @Test fun translatedConsequentialActionsStayManual() {
        openFields()
        enter("Tocca “Elimina”")
        visible(view("screen_progress").textStartsWith("Complete this sensitive step"))
        assertFalse(device.hasObject(view("screen_approve")))
        visible(By.pkg("dev.freedive.test").text("Elimina"))
    }

    @Test fun aTranslatedPasswordLabelStopsInspection() {
        openFields("privateEditor", "Senha")
        enter("Inspect screen")
        visible(view("screen_progress").textStartsWith("No readable app"))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun anUnrelatedCounterCannotAdvanceAPlan() {
        openFields("unrelatedChange", "One")
        enter("Tap Search then tap Find")
        visible(By.pkg("dev.freedive.test").text("Two"))
        visible(view("screen_progress").textStartsWith("Android accepted"))
        visible(By.pkg("dev.freedive.test").text("Find"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").text("Activated")))
    }

    @Test fun aFilledEditorWithTheSameHintStillMakesTheNameAmbiguous() {
        openFields()
        openOptions()
        tap("screen_inspect")
        assertFalse(visible(view("screen_readout")).text.orEmpty().contains("Golden Hour"))
        enter("Type Sea Glass into Search")
        visible(view("screen_progress").textStartsWith("No unique"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").text("Sea Glass")))
        visible(By.pkg("dev.freedive.test").text("Golden Hour"))
    }

    @Test fun aSingleSearchRequestFindsAndReadsOneRowLocally() {
        enter("Search this app for “Sea Glass”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Sea Glass"))
        assertFalse(visible(song()).text == "Sea Glass")
        device.tapControlApproval(control)
        visible(By.pkg(playlist).text("4:08"))
        reopen()
        enter("Read the row for “Sea Glass”")
        visible(view("screen_progress").text("02 · Sea Glass · 4:08"))
        assertFalse(device.hasObject(view("screen_approve")))
        enter("Search this app for “Golden Hour”")
        visible(view("screen_progress").textStartsWith("I need a Search button"))
        assertEquals("Sea Glass", visible(song()).text)
        assertFalse(device.hasObject(By.pkg(playlist).text("3:42")))
    }

    @Test fun oneLookupReadsPlaylistsAfterOnlyTheSongReview() {
        enter("Look up “Sea Glass” in this app")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Song"))
        assertFalse(visible(song()).text == "Sea Glass")
        device.tapControlApproval(control)
        visible(view("screen_progress").text("02 · Sea Glass · 4:08"))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun quickLookupWaitsForTheRowWithoutAReview() {
        openFields("delayedLookup", "Find")
        enter("Search here for “Blue Reef” then read its row")
        visible(By.pkg("dev.freedive.test").text("Loading"))
        visible(view("screen_progress").text("Blue Reef · 3:48"))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun stopDuringLookupIgnoresTheLateRow() {
        openFields("delayedLookup", "Find")
        enter("Look up “Blue Reef” here")
        visible(By.pkg("dev.freedive.test").text("Loading"))
        tap("screen_cancel")
        visible(view("control_handle"))
        visible(By.pkg("dev.freedive.test").text("3:48"))
        assertFalse(device.hasObject(view("screen_panel")))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun changedQueryCannotSupplyAResult() {
        openFields("editedLookup", "Find")
        enter("Look up “Blue Reef” here")
        visible(By.pkg("dev.freedive.test").text("Another song"))
        visible(view("screen_progress").textStartsWith("The screen changed."))
        visible(By.pkg("dev.freedive.test").text("3:48"))
        assertFalse(status().orEmpty().contains("Blue Reef"))
    }

    @Test fun aSingleSearchRequestStopsBeforeAnUnfamiliarField() {
        enter("在此应用搜索“Sea Glass”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Song"))
        tap("screen_cancel")
        assertFalse(visible(song()).text == "Sea Glass")
        assertFalse(device.hasObject(By.pkg(playlist).text("4:08")))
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
        val height = field.visibleBounds.height()
        field.click()
        val automation = instrumentation.getUiAutomation(configurator.uiAutomationFlags)
        val keyboard = Rect()
        val deadline = SystemClock.uptimeMillis() + 5000L
        do {
            keyboard.setEmpty()
            automation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                ?.getBoundsInScreen(keyboard)
            val bounds = field.visibleBounds
            if (!keyboard.isEmpty && bounds.height() == height && bounds.bottom <= keyboard.top) return
            SystemClock.sleep(80L)
        } while (SystemClock.uptimeMillis() < deadline)
        val bounds = field.visibleBounds
        if (!keyboard.isEmpty) device.pressBack()
        error("Expected a $height px field above the keyboard. Got $bounds with keyboard $keyboard")
    }

    @Test fun submitWithKeyboardOpenWaitsForTheAppToRegainFocus() {
        showKeyboard(visible(view("screen_text")))
        enter("Tap Search")
        visible(song())
        visible(view("control_handle"))
        assertFalse(device.hasObject(view("screen_panel")))
    }

    @Test fun typingStaysAboveTheKeyboardAndRestoresTheAnchor() {
        dismissEntry()
        val handle = visible(view("control_handle")).visibleBounds
        // A repeated run can start at the previous drop point.
        val width = device.displayWidth
        val x = if (handle.centerX() > width / 2) width / 3 else 2 * width / 3
        val y = device.displayHeight - 2 * handle.height()
        assertTrue(device.swipe(handle.centerX(), handle.centerY(), x, y, 35))
        val dropped = visible(view("control_handle")).visibleBounds
        assertTrue("Manta at $dropped missed ($x, $y)", dropped.contains(x, y))
        reopen()
        val prompt = visible(view("screen_panel")).visibleBounds
        assertTrue("Prompt at $prompt missed ($x, $y)", prompt.contains(x, y))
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
        assertEquals(dropped, visible(view("control_handle")).visibleBounds)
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
        device.tapControlApproval(control)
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
        device.tapControlApproval(control)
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

    @Test fun numberedSearchRequiresInspectionAndReviewAndExpiresOnChange() {
        enter("Tap #1")
        visible(view("screen_progress").textStartsWith("Numbers work only locally"))
        assertFalse(device.hasObject(view("screen_approve")))
        openOptions()
        tap("screen_inspect")
        val list = visible(view("screen_readout")).text.orEmpty()
        val number = checkNotNull(Regex("""#([0-9]+) Button · Search""").find(list)).groupValues[1]
        enter("Point to #$number")
        visible(view("screen_progress").textStartsWith("Marked"))
        assertFalse(device.hasObject(song()))
        enter("Tap number $number")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Search” · #$number"))
        assertFalse(device.hasObject(song()))
        device.tapControlApproval(control)
        visible(song())
        reopen()
        assertFalse(visible(view("screen_text")).text == "Tap number $number")
        enter("Tap #$number")
        visible(view("screen_progress").textStartsWith("Numbers work only locally"))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun cancellingAndReopeningKeepsQuickNavigationOff() {
        turnOffQuickNavigation()
        enter("Tap Search")
        visible(view("screen_approve"))
        tap("screen_cancel")
        reopen()
        enter("Tap Search")
        visible(view("screen_approve"))
        assertFalse(device.hasObject(song()))
        tap("screen_cancel")
        reopen()
        openOptions()
        visible(view("screen_quick").checked(false)).click()
        visible(view("screen_quick").checked(true))
        tap("screen_options")
        enter("Tap Search")
        visible(song())
        visible(view("control_handle"))
    }

    @Test fun editingTheVerifiedFieldCancelsTheNextStep() {
        turnOffQuickNavigation()
        enter("Tap Search then type “Sea Glass” into “Song” then tap Find")
        val preview = visible(view("screen_progress")).text.orEmpty()
        assertTrue(preview, preview.contains("1 of 3"))
        device.tapControlApproval(control)
        visible(view("screen_progress").textContains("2 of 3"))
        device.tapControlApproval(control)
        visible(view("screen_progress").textContains("3 of 3"))
        assertEquals("Sea Glass", visible(song()).text)
        visible(song()).text = "Golden Hour"
        assertEquals("Golden Hour", visible(song()).text)
        device.tapControlApproval(control)
        visible(view("screen_progress").textStartsWith("Android declined"))
        assertFalse(device.hasObject(By.pkg(playlist).text("3:42")))
    }

    @Test fun durationQuestionsNeverOpenSearchOrReadAnotherTrack() {
        enter("How long is Sea Glass?")
        visible(view("screen_progress").textStartsWith("I need one visible row"))
        visible(By.pkg(playlist).text("Search"))
        assertFalse(device.hasObject(song()))
        dismissEntry()
        visible(By.pkg(playlist).text("Weekend")).click()
        visible(By.pkg(playlist).text("4:08"))
        reopen()
        enter("How long is Sea Glass?")
        visible(view("screen_progress").text("4:08"))
        enter("“Golden Hour”有多长？")
        visible(view("screen_progress").text("3:42"))
        assertFalse(device.hasObject(view("screen_approve")))
        assertFalse(device.hasObject(song()))
    }

    @Test fun paraphrasedDurationQuestionsBindToOneVisiblePlaylistTrack() {
        enter("How long does Sea Glass run?")
        visible(view("screen_progress").textStartsWith("I need one visible row"))
        visible(By.pkg(playlist).text("Search"))
        assertFalse(device.hasObject(song()))
        dismissEntry()
        visible(By.pkg(playlist).text("Weekend")).click()
        visible(By.pkg(playlist).text("4:08"))
        reopen()
        enter("How long does Sea Glass run?")
        visible(view("screen_progress").text("4:08"))
        enter("What’s Golden Hour’s track length?")
        visible(view("screen_progress").text("3:42"))
        enter("Sea Glass这首歌多长？")
        visible(view("screen_progress").text("4:08"))
        enter("How long does Glass run?")
        visible(view("screen_progress").textStartsWith("I need one visible row"))
        visible(By.pkg(playlist).text("Tracks"))
        assertFalse(device.hasObject(view("screen_approve")))
        assertFalse(device.hasObject(song()))
    }

    @Test fun aNamedPlaylistOpensOnlyAfterReview() {
        enter("Tap Weekend then wait for Tracks")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Weekend"))
        assertFalse(device.hasObject(By.pkg(playlist).text("Tracks")))
        device.tapControlApproval(control)
        visible(By.pkg(playlist).text("Tracks"))
        visible(view("screen_progress").textStartsWith("2 of 2"))
    }

    @Test fun portugueseCommandsUseTheSameLiveFields() {
        enter("Toque em “Search” → Digite “Sea Glass” em “Song” → Toque em “Find”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Sea Glass"))
        device.tapControlApproval(control)
        visible(By.pkg(playlist).text("4:08"))
        assertEquals("Sea Glass", visible(song()).text)
        visible(view("control_handle"))
    }

    @Test fun rejectsMissingTargetAndAnInvalidSecondCommand() {
        enter("Tap Search then send a message")
        visible(view("screen_progress").textStartsWith("Try “Search for"))
        visible(By.pkg(playlist).text("Search"))
        assertFalse(device.hasObject(song()))
        enter("Tap Narwhal")
        visible(view("screen_progress").textStartsWith("No unique"))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    private fun waitForArtwork() {
        // Non-touchable overlays are absent from UiAutomator's window list.
        // Stop announces the mark only after WindowManager has accepted it.
        var state: String? = null
        val shown = Condition<UiDevice, Boolean> { ui ->
            state = ui.findObject(view("screen_cancel"))?.accessibilityNodeInfo?.stateDescription?.toString()
            state == "Screen annotation"
        }
        if (!device.wait(shown, 5000)) error("No annotation: $state, status=" + status())
    }

    @Test fun overlayNeverTapsAndStopClearsIt() {
        enter("Write “Try later” near Weekend")
        waitForArtwork()
        assertFalse(device.hasObject(view("screen_approve")))
        tap("screen_cancel")
        visible(view("control_handle"))
        assertFalse(device.hasObject(view("screen_cancel")))
        assertFalse(device.hasObject(By.res(playlist, "weekend_detail")))
    }

    @Test @SdkSuppress(minSdkVersion = 32)
    fun anInPlaceRefreshDismissesTheDrawing() {
        openDragBoard(moveTarget = false)
        enter("Draw a heart")
        waitForArtwork()
        val host = checkNotNull(board)
        instrumentation.runOnMainSync {
            host.setContentView(android.widget.TextView(host).apply { text = "Different screen" })
        }
        assertTrue(device.wait(Until.hasObject(view("control_handle")), 4000))
        assertFalse(device.hasObject(view("screen_cancel")))
    }
}

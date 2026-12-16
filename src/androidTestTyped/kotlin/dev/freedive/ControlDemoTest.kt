package dev.freedive

import android.app.Activity
import android.app.UiAutomation
import android.content.Intent
import androidx.annotation.RequiresApi
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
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
    private fun visible(selector: BySelector) = checkNotNull(device.wait(Until.findObject(selector), 8000)) {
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
        device.findObject(view("screen_hide"))?.click()
        if (!device.hasObject(view("control_handle"))) {
            device.executeShellCommand("am start -W -f 0x10008000 " +
                "-n $control/dev.freedive.MainActivity")
            tap("control_setup")
            tap("control_toggle")
            visible(view("control_handle"))
        }
        device.executeShellCommand("am start -S -W -n $playlist/.PlaylistActivity")
        visible(By.pkg(playlist).text("Search"))
        tap("control_handle")
        visible(view("screen_text"))
    }

    private var board: Activity? = null

    @After fun close() {
        if (!::device.isInitialized) return
        try {
            device.findObject(view("screen_hide"))?.click()
            if (device.hasObject(view("control_handle"))) {
                tap("control_handle")
                tap("screen_hide")
            }
        } finally {
            board?.let { instrumentation.runOnMainSync { it.finish() } }
            configurator.uiAutomationFlags = previous
        }
    }

    private fun enter(text: String) {
        val input = visible(view("screen_text"))
        input.text = text
        assertEquals(text, input.text)
        tap("screen_submit")
    }

    private fun openFields(extra: String = "searchEditors", marker: String = "Golden Hour") {
        tap("screen_cancel")
        visible(view("control_handle"))
        device.executeShellCommand("am start -S -W -n dev.freedive.test/dev.freedive.GuideLabelsActivity " +
            "--ez $extra true")
        visible(By.pkg("dev.freedive.test").text(marker))
        tap("control_handle")
        if (extra != "privateEditor") visible(view("screen_text"))
    }

    @RequiresApi(32)
    private fun openDragBoard(moveTarget: Boolean) {
        tap("screen_cancel")
        visible(view("control_handle"))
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
        tap("screen_approve")
        visible(By.pkg("dev.freedive").text("Added Blue Reef"))
        assertTrue(device.wait(Until.gone(view("screen_approve")), 5000))
    }

    @Test @SdkSuppress(minSdkVersion = 32)
    fun changingTheDropTargetCancelsTheNativeDrag() {
        openDragBoard(moveTarget = true)
        enter("Drag “Blue Reef” to “Weekend”")
        tap("screen_approve")
        visible(By.pkg("dev.freedive").text("Cancelled move"))
        assertFalse(device.hasObject(By.pkg("dev.freedive").text("Added Blue Reef")))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun typingHereShowsTheOnlyFieldAndNeverOverwritesIt() {
        enter("Tap Search")
        visible(song())
        visible(view("screen_progress").textStartsWith("1 of 1"))
        enter("Type “Sea Glass”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Song"))
        assertFalse(visible(song()).text == "Sea Glass")
        tap("screen_approve")
        visible(view("screen_progress").textStartsWith("1 of 1"))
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
        tap("screen_quick")
        enter("Scroll up until Start")
        visible(view("screen_approve"))
        tap("screen_cancel")
        visible(By.pkg("dev.freedive.test").text("Blue Reef"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").text("Start")))
    }

    @Test fun aChineseWithdrawalCancelsBeforeTyping() {
        openFields()
        enter("在搜索输入海浪 请停")
        visible(view("screen_progress").textStartsWith("No exact command"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").textContains("海浪")))
        enter("在搜索输入“海浪 请停”")
        visible(By.pkg("dev.freedive.test").text("海浪 请停"))
        visible(view("screen_progress").textStartsWith("1 of 1"))
    }

    @Test fun aTranslatedStopIsOnlyTypedWhenQuoted() {
        openFields()
        enter("Escribe hola cancelar en Buscar")
        visible(view("screen_progress").textStartsWith("No exact command"))
        assertFalse(device.hasObject(By.pkg("dev.freedive.test").textContains("hola")))
        enter("Escribe “hola cancelar” en Buscar")
        visible(By.pkg("dev.freedive.test").text("hola cancelar"))
        visible(view("screen_progress").textStartsWith("1 of 1"))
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
        tap("screen_approve")
        visible(By.pkg(playlist).text("4:08"))
        visible(view("screen_progress").textStartsWith("3 of 3"))
        enter("Read the row for “Sea Glass”")
        visible(view("screen_progress").text("02 · Sea Glass · 4:08"))
        assertFalse(device.hasObject(view("screen_approve")))
        enter("Search this app for “Golden Hour”")
        visible(view("screen_progress").textStartsWith("I need a Search button"))
        assertEquals("Sea Glass", visible(song()).text)
        assertFalse(device.hasObject(By.pkg(playlist).text("3:42")))
    }

    @Test fun aSingleSearchRequestStopsBeforeAnUnfamiliarField() {
        enter("在此应用搜索“Sea Glass”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Song"))
        tap("screen_cancel")
        assertFalse(visible(song()).text == "Sea Glass")
        assertFalse(device.hasObject(By.pkg(playlist).text("4:08")))
    }

    @Test fun planSearchesAndVerifiesVisibleResults() {
        enter("Tap Search then type “Sea Glass” into “Song” then tap Find")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Sea Glass"))
        assertFalse(visible(song()).text == "Sea Glass")
        tap("screen_approve")
        visible(By.pkg(playlist).text("4:08"))
        assertEquals("Sea Glass", visible(song()).text)
        visible(view("screen_progress").textStartsWith("3 of 3"))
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
        visible(view("screen_progress").textContains("Wait for “Narwhal”"))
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
        tap("screen_approve")
        visible(song())
        visible(view("screen_progress").textStartsWith("1 of 1"))
        assertFalse(visible(view("screen_text")).text == "Tap number $number")
        enter("Tap #$number")
        visible(view("screen_progress").textStartsWith("Numbers work only locally"))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    @Test fun editingTheVerifiedFieldCancelsTheNextStep() {
        tap("screen_quick")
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

    @Test fun aNamedPlaylistOpensOnlyAfterReview() {
        enter("Tap Weekend then wait for Tracks")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Weekend"))
        assertFalse(device.hasObject(By.pkg(playlist).text("Tracks")))
        tap("screen_approve")
        visible(By.pkg(playlist).text("Tracks"))
        visible(view("screen_progress").textStartsWith("2 of 2"))
    }

    @Test fun portugueseCommandsUseTheSameLiveFields() {
        enter("Toque em “Search” → Digite “Sea Glass” em “Song” → Toque em “Find”")
        visible(view("screen_approve"))
        assertTrue(status().orEmpty().contains("Sea Glass"))
        tap("screen_approve")
        visible(By.pkg(playlist).text("4:08"))
        assertEquals("Sea Glass", visible(song()).text)
        visible(view("screen_progress").textStartsWith("3 of 3"))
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

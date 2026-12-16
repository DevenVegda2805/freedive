package dev.freedive

import android.view.KeyEvent
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

@SdkSuppress(minSdkVersion = 31)
class GuideFinderTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val assistant = "dev.freedive.assistant"
    private val fixture = "dev.freedive.playlist"
    private val field = By.pkg(assistant).clazz("android.widget.EditText")
    private val box = By.pkg(assistant).desc("Highlighted label")
    private val weekend = By.res(fixture, "weekend_title")
    private var launched = false

    private fun control(label: String) = By.pkg(assistant).text(label)
    private fun visible(selector: BySelector) =
        checkNotNull(device.wait(Until.findObject(selector), 5000)) { "Missing $selector" }

    @Before fun launch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("playlist") == "true")
        check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
        check(device.executeShellCommand("settings get secure voice_interaction_service").trim()
            .startsWith("$assistant/"))
        device.executeShellCommand("am start -W -S -n $fixture/.PlaylistActivity")
        visible(weekend)
        launched = true
    }

    @After fun stop() {
        if (!launched) return
        device.findObject(control("Stop"))?.click()
        assertTrue(device.wait(Until.gone(field), 3000))
        assertFalse(device.hasObject(By.res(fixture, "weekend_detail")))
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test fun guideFollowsTheAssistantsLanguageOverAnEnglishApp() {
        fun locales() = device.executeShellCommand("cmd locale get-app-locales $assistant --user 0").trim()
        assumeTrue(locales().endsWith("[]"))
        try {
            device.executeShellCommand("cmd locale set-app-locales $assistant --user 0 --locales zh-CN")
            assertTrue(locales().endsWith("[zh-CN]"))
            device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
            visible(control("查找 Weekend"))
            visible(control("屏幕文字")).click()
            visible(control("Weekend")).click()
            visible(By.pkg(assistant).desc("已标出文字的位置"))
            visible(control("停止")).click()
            assertTrue(device.wait(Until.gone(field), 3000))
        } finally {
            device.executeShellCommand("cmd locale set-app-locales $assistant --user 0")
            assertTrue(locales().endsWith("[]"))
        }
    }

    @Test fun labelFiltersAndAppNamesCannotOpenPhoneReviews() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(control("Labels")).click()
        visible(field).text = "Open camera"
        visible(control("Find")).click()
        visible(control("Back"))
        assertFalse(device.hasObject(control("Preview")))
        assertFalse(device.hasObject(control("Confirm")))
        visible(control("Back")).click()
        for (text in listOf("Could you launch app Settings?", "Launch \u00a0app Settings", "Launch \u3000app Settings")) {
            visible(field).text = text
            assertEquals(text, visible(field).text)
            assertFalse(text, device.hasObject(control("Preview")))
            visible(control("Find")).click()
            visible(By.textStartsWith("Try “Where is Search?"))
            assertFalse(text, device.hasObject(control("Confirm")))
        }
    }

    @Test fun draftsOnlyPointAndAnEditClearsTheMatch() {
        val title = visible(weekend).visibleBounds
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(control("Find Weekend"))
        visible(field).click()
        visible(field).text = "Where is Weekend?"
        visible(control("Match found. Tap Find to check."))
        assertTrue(visible(box).visibleBounds.contains(title.centerX(), title.centerY()))
        assertTrue(visible(field).isFocused)
        assertFalse(device.hasObject(control("Open it")))
        assertFalse(device.hasObject(control("Confirm")))
        visible(field).text = "Where is Week"
        assertTrue(device.wait(Until.gone(box), 1500))
        visible(field).text = "Open Weekend"
        visible(box)
        assertFalse(device.hasObject(control("Confirm")))
        visible(field).text = "Open it"
        visible(control("Find")).click()
        visible(By.textStartsWith("Try “Where is Search?"))
        assertFalse(device.hasObject(box))
        assertFalse(device.hasObject(control("Confirm")))
        visible(field).text = ""
        visible(control("Find Weekend"))
    }

    @Test fun aDifferentDraftCannotRedirectAnEarlierHint() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(control("Find Weekend")).click()
        visible(control("Open it"))
        visible(field).text = "Where is Playlists?"
        visible(control("Match found. Tap Find to check."))
        visible(field).text = "Open it"
        visible(control("Find")).click()
        visible(By.textStartsWith("Try “Where is Search?"))
        assertFalse(device.hasObject(control("Confirm")))
    }

    @Test fun filterShowsOnlyTheChosenLabelAndNeverGrantsApproval() {
        val title = visible(weekend).visibleBounds
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(control("Labels")).click()
        assertFalse(device.hasObject(control("Find Weekend")))
        visible(field).click()
        visible(field).text = "week"
        visible(control("Find")).click()
        visible(By.textStartsWith("Tap a label or type"))
        assertFalse(device.hasObject(box))
        visible(control("Weekend")).click()
        visible(By.textStartsWith("Found in the snapshot"))
        val mark = visible(box).visibleBounds
        assertTrue(mark.contains(title.centerX(), title.centerY()))
        assertTrue(title.contains(mark.centerX(), mark.centerY()))
        assertFalse(device.hasObject(control("Open it")))
        assertFalse(device.hasObject(control("Confirm")))
        visible(field).text = "Open it"
        assertTrue(device.wait(Until.gone(box), 1500))
        visible(control("Find")).click()
        visible(By.textStartsWith("Try “Where is Search?"))
        assertFalse(device.hasObject(control("Confirm")))
    }

    @Test fun stopWhileFilteringDismissesTheGuide() {
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(control("Labels")).click()
        visible(field).text = "停止"
        visible(control("Find")).click()
        assertTrue(device.wait(Until.gone(field), 3000))
    }

    @Test fun matchingCopiesAreDisabledAndStopIsReachableWhileFiltering() {
        visible(By.pkg(fixture).text("Add duplicate")).click()
        visible(By.pkg(fixture).text("Remove duplicate"))
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(control("Labels"))
        assertFalse(device.hasObject(control("Find Weekend")))
        visible(field).text = "Find Weekend"
        visible(control("Freedive · Ready"))
        assertFalse(device.hasObject(box))
        visible(control("Labels")).click()
        visible(field).click()
        visible(field).text = "Weekend"
        assertFalse(visible(control("Weekend × 2")).isEnabled)
        visible(control("Find")).click()
        visible(By.textStartsWith("Multiple matches"))
        assertFalse(device.hasObject(box))
        assertFalse(device.hasObject(control("Confirm")))
        visible(control("Stop")).click()
        assertTrue(device.wait(Until.gone(field), 3000))
    }

    @Test fun switchingAppsDismissesDuplicateLabels() {
        visible(By.pkg(fixture).text("Add duplicate")).click()
        visible(By.pkg(fixture).text("Remove duplicate"))
        device.pressKeyCode(KeyEvent.KEYCODE_ASSIST)
        visible(control("Labels")).click()
        visible(control("Weekend × 2"))
        device.executeShellCommand("am start -W -a android.settings.SETTINGS")
        assertTrue(device.wait(Until.gone(By.pkg(assistant)), 3000))
        visible(By.pkg("com.android.settings"))
        device.pressBack()
        visible(weekend)
    }
}

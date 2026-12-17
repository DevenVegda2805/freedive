package dev.freedive

import android.graphics.Rect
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

@SdkSuppress(minSdkVersion = 31)
class GuideInkTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val assistant = "dev.freedive.assistant"
    private val fixture = "dev.freedive.playlist"
    private val field = By.pkg(assistant).clazz("android.widget.EditText")
    private val ink = By.pkg(assistant).desc("Screen annotation")
    private val weekend = By.res(fixture, "weekend_title")

    private fun button(text: String) = By.pkg(assistant).clazz("android.widget.Button").text(text)
    private fun visible(selector: BySelector) =
        checkNotNull(device.wait(Until.findObject(selector), 5000)) { "Missing $selector" }

    @Before fun launch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("playlist") == "true")
        check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
        check(device.executeShellCommand("settings get secure voice_interaction_service").trim()
            .startsWith("$assistant/"))
        device.executeShellCommand("am start -W -S -n $fixture/.PlaylistActivity")
        visible(weekend)
    }

    private fun askAssistant() {
        device.openGuideTools(fromPlaylist = true)
        visible(button("Labels"))
    }

    private fun find(text: String, marked: Boolean = true) {
        if (device.hasObject(ink)) {
            visible(By.pkg(assistant).desc("Edit")).click()
            assertTrue(device.wait(Until.gone(ink), 1500))
        }
        visible(field).text = text
        assertTrue(text, device.wait(Until.gone(ink), 1500))
        visible(button("Find")).click()
        if (marked) {
            visible(ink)
            visible(By.pkg(assistant).desc("Edit"))
            assertFalse(device.hasObject(field))
        } else {
            visible(button("Find"))
            assertFalse(text, device.hasObject(ink))
        }
        assertFalse(text, device.hasObject(button("Open it")))
        assertFalse(text, device.hasObject(button("Confirm")))
    }

    private fun stop() {
        visible(if (device.hasObject(ink)) By.pkg(assistant).desc("Stop") else button("Stop")).click()
        assertTrue(device.wait(Until.gone(field), 3000))
        assertTrue(device.wait(Until.gone(ink), 3000))
        visible(weekend)
        assertFalse(device.hasObject(By.res(fixture, "weekend_detail")))
    }

    @Test fun markingAPlaylistClearsItsEarlierHint() {
        askAssistant()
        visible(button("Find Weekend")).click()
        visible(button("Open it"))
        find("Circle Weekend")
        find("Open it", marked = false)
        find("指向 Weekend")
        find("Underline Weekend")
        stop()
    }

    @Test fun drawingNeverCreatesAnAction() {
        askAssistant()
        find("Draw a wave")
        find("Open it", marked = false)
        find("画星星")
        find("Draw a heart then open Weekend", marked = false)
        find("Draw a heart")
        stop()
    }

    @Test fun duplicateLabelsCannotBeMarked() {
        visible(By.pkg(fixture).text("Add duplicate")).click()
        visible(By.pkg(fixture).text("Remove duplicate"))
        askAssistant()
        find("Circle Weekend", marked = false)
        stop()
    }

    @Test fun captionsAvoidTheAnchorAndStopAndDisappearOnEdit() {
        val label = visible(weekend).visibleBounds
        askAssistant()
        val note = By.pkg(assistant).textContains("Try later")
        find("Write “Try later” near Weekend")
        val card = visible(note).visibleBounds
        assertFalse(Rect.intersects(label, card))
        assertFalse(Rect.intersects(visible(By.pkg(assistant).desc("Stop")).visibleBounds, card))
        find("Open it", marked = false)
        assertFalse(device.hasObject(note))
        find("在 Weekend 旁写“收藏”")
        val chinese = By.pkg(assistant).textContains("收藏")
        visible(chinese)
        stop()
        assertFalse(device.hasObject(chinese))
    }
}

package dev.freedive

import android.graphics.Rect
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
class GuideMoveTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val assistant = "dev.freedive.assistant"
    private val fixture = "dev.freedive.playlist"
    private val field = By.pkg(assistant).clazz("android.widget.EditText")
    private val up = By.pkg(assistant).desc("Move guide to top")
    private val down = By.pkg(assistant).desc("Move guide to bottom")
    private val weekend = By.res(fixture, "weekend_title")
    private var launched = false

    private fun control(text: String) = By.pkg(assistant).text(text)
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
        ask()
    }

    private fun ask() {
        device.openGuideTools(fromPlaylist = true)
        visible(control("Find Weekend"))
        visible(up)
    }

    private fun stop() {
        visible(control("Stop")).click()
        assertTrue(device.wait(Until.gone(field), 3000))
        visible(weekend)
        assertFalse(device.hasObject(By.res(fixture, "weekend_detail")))
    }

    @After fun cleanup() {
        if (launched && device.hasObject(control("Stop"))) stop()
    }

    private fun swipe(selector: BySelector, direction: Int) {
        val grip = visible(selector).visibleBounds
        val x = grip.centerX()
        val y = grip.centerY()
        assertTrue(device.swipe(x, y, x, y + direction * grip.height() * 2, 18))
    }

    @Test fun compactPromptAcceptsTypingWithoutOpeningTheTools() {
        stop()
        visible(By.pkg(fixture).text("Ask assistant")).click()
        val mic = By.res(assistant, "screen_voice")
        val run = By.res(assistant, "screen_submit")
        val icon = visible(mic).visibleBounds
        val input = visible(field)
        assertTrue(icon.right - input.visibleBounds.left < device.displayWidth * 0.8)
        assertFalse(device.hasObject(up))
        assertFalse(device.hasObject(control("Stop")))
        assertFalse(device.hasObject(control("Find Weekend")))
        assertFalse(device.hasObject(By.res(assistant, "pill_logo")))
        input.text = "18 × 4"
        visible(run).click()
        visible(control("18 × 4 = 72"))
        assertFalse(device.hasObject(control("Stop")))
        assertFalse(device.hasObject(up))
        visible(field).text = "1 + 2"
        assertTrue(device.wait(Until.gone(control("18 × 4 = 72")), 2000))
        visible(run).longClick()
        visible(up)
        assertEquals("1 + 2", visible(field).text)
        stop()
    }

    @Test fun tapAndVerticalSwipesKeepTheDraftFocusAndStop() {
        val initial = visible(field).visibleCenter.y
        visible(up).click()
        visible(down)
        assertTrue(visible(field).visibleCenter.y < initial)
        visible(field).click()
        visible(field).text = "Where is Week"
        visible(control("Freedive · Ready"))
        val top = visible(field).visibleCenter.y
        swipe(down, 1)
        visible(up)
        assertTrue(visible(field).visibleCenter.y > top)
        assertTrue(visible(field).isFocused)
        assertEquals("Where is Week", visible(field).text)
        visible(control("Stop"))
        swipe(up, -1)
        visible(down)
        assertEquals("Where is Week", visible(field).text)
        visible(field).text = "18 × 4"
        visible(control("Find")).click()
        visible(control("18 × 4 = 72"))
        visible(down)
        assertFalse(device.hasObject(control("Confirm")))
        stop()
        ask()
        assertTrue(visible(field).visibleCenter.y > top)
    }

    @Test fun highlightsPreviewsAndInkLockMovementUntilEdit() {
        visible(up).click()
        visible(down)
        visible(control("Find Weekend")).click()
        val box = visible(By.pkg(assistant).desc("Highlighted label")).visibleBounds
        assertFalse(Rect.intersects(box, visible(field).visibleBounds))
        assertFalse(Rect.intersects(box, visible(control("Stop")).visibleBounds))
        locked()
        visible(control("Open it")).click()
        visible(control("Confirm"))
        locked()
        visible(control("Edit")).click()
        visible(down)
        visible(field).text = "Draw a heart"
        visible(control("Find")).click()
        val ink = By.pkg(assistant).desc("Screen annotation")
        visible(ink)
        assertFalse(device.hasObject(up))
        assertFalse(device.hasObject(down))
        visible(By.pkg(assistant).desc("Stop"))
        assertFalse(device.hasObject(control("Confirm")))
        visible(By.pkg(assistant).desc("Edit")).click()
        assertTrue(device.wait(Until.gone(ink), 2000))
        visible(down)
        stop()
    }

    private fun locked() {
        assertFalse(device.hasObject(up))
        assertFalse(device.hasObject(down))
        visible(control("Stop"))
    }
}

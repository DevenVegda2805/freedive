package dev.freedive

import android.app.UiAutomation
import android.os.Build
import android.os.SystemClock
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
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

class EditorInputTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val config = Configurator.getInstance()
    private val flags = config.uiAutomationFlags
    private val idle = config.waitForIdleTimeout
    private lateinit var device: UiDevice
    private lateinit var tree: ControlTree
    private lateinit var source: SelectionSource

    @Before fun open() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        config.waitForIdleTimeout = 140
        device = UiDevice.getInstance(inst)
        tree = device.awaitControl().tree
        device.executeShellCommand("am start -W -S -n ${inst.context.packageName}/dev.freedive.EditorInputActivity")
        check(device.wait(Until.hasObject(By.text("Idle")), 5_000))
        source = device.awaitFixtureSource(tree)
    }

    @After fun close() {
        if (::device.isInitialized) {
            device.pressHome()
            config.uiAutomationFlags = flags
            config.waitForIdleTimeout = idle
        }
    }

    private fun screen() = checkNotNull(tree.agentSnapshot(source) { true })

    private fun searchReady(): ControlScreen {
        val until = SystemClock.uptimeMillis() + 4_000
        do {
            tree.agentSnapshot(source) { true }?.takeIf { it.searchField != null }?.let { return it }
            SystemClock.sleep(60)
        } while (SystemClock.uptimeMillis() < until)
        error("Focused search field missing")
    }

    @Test fun cannotWriteToAnUnfocusedFieldThatOnlyOffersSetText() {
        val query = device.findObject(By.res("android", "input"))
        query.click()
        device.executeShellCommand("input text maple")
        assertTrue(device.wait(Until.hasObject(By.text("maple")), 3_000))
        val before = if (Build.VERSION.SDK_INT >= 33) searchReady() else screen()
        val target = before.targets.single { it.label == "Another title" }
        val step = ControlStep.Type(target.label, "misdirected")
        assertFalse(target.editable)
        assertEquals(AgentDispatch.Rejected, tree.agentPerform(source, target, step, before) { true })
        assertTrue(query.isFocused)
        assertEquals("maple", query.text)
        assertFalse(device.hasObject(By.text("misdirected")))
        device.findObject(By.res("android", "message")).click()
        val after = screen()
        val focused = after.targets.single { it.label == target.label }
        assertTrue(focused.editable)
        val draft = ControlStep.Type(focused.label, "draft")
        assertEquals(AgentDispatch.Sent(after), tree.agentPerform(source, focused, draft, after) { true })
        assertTrue(device.wait(Until.hasObject(By.text("draft")), 3_000))
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test fun anOldKeyboardValueNeverReceivesAnEditorAction() {
        device.executeShellCommand("am start -W -S -n ${inst.context.packageName}/dev.freedive.EditorInputActivity --ez staleInput true")
        assertTrue(device.wait(Until.hasObject(By.text("Idle")), 5_000))
        source = device.awaitFixtureSource(tree)
        device.findObject(By.res("android", "input")).click()
        assertTrue(device.wait(Until.hasObject(By.text("elm")), 5_000))
        val observed = searchReady()
        assertFalse(tree.agentSubmitFocusedSearch(source, observed) { true })
        assertFalse(device.wait(Until.hasObject(By.text("Searching")), 500))
    }

    @Test fun fallbackTypesOnceThenSubmitsOnlyTheVerifiedSearch() {
        val before = tree.settledFixture(source)
        val target = before.targets.single { it.label == "Discover a title" }
        val text = "Blue 海"
        val step = ControlStep.Type(target.label, text)
        val dispatch = tree.agentPerform(source, target, step, before) { true }
        if (Build.VERSION.SDK_INT < 33) {
            assertEquals(AgentDispatch.Rejected, dispatch)
            assertFalse(device.hasObject(By.text(text)))
            device.findObject(By.res("android", "input")).click()
            device.executeShellCommand("input text wind")
            assertTrue(device.wait(Until.hasObject(By.text("wind")), 3_000))
            assertFalse(tree.agentSubmitFocusedSearch(source, screen()) { true })
            assertTrue(device.hasObject(By.text("Idle")))
            return
        }
        assertEquals(AgentDispatch.Sent(before), dispatch)
        val after = searchReady()
        assertFalse(after.toString().contains(text))
        val entry = VerifiedEntry(target, text)
        assertTrue(tree.agentMatches(source, entry) { true })
        assertEquals(SearchDispatch.CHANGED, tree.agentSubmitSearch(source, entry) { false })
        assertEquals(SearchDispatch.CHANGED, tree.agentSubmitSearch(source, VerifiedEntry(target, "other")) { true })
        assertEquals(SearchDispatch.SENT, tree.agentSubmitSearch(source, entry) { true })
        assertTrue(device.wait(Until.hasObject(By.text("Searching")), 3_000))
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test fun sameLengthEditsAndSwitchingToSendInvalidateThePreview() {
        val before = screen()
        val target = before.targets.single { it.label == "Discover a title" }
        device.findObject(By.res("android", "input")).click()
        device.executeShellCommand("input text wind")
        val first = searchReady()
        val step = ControlStep.Type(target.label, "stale")
        assertTrue(tree.agentPerform(source, target, step, before) { true } is AgentDispatch.Changed)
        assertTrue(device.hasObject(By.text("wind")))
        device.pressDelete()
        device.executeShellCommand("input text e")
        check(device.wait(Until.hasObject(By.text("wine")), 3_000))
        assertFalse(tree.agentSubmitFocusedSearch(source, first) { true })
        val second = searchReady()
        device.findObject(By.res("android", "message")).click()
        device.executeShellCommand("input text notes")
        check(device.wait(Until.hasObject(By.text("notes")), 3_000))
        assertFalse(tree.agentSubmitFocusedSearch(source, second) { true })
        assertFalse(tree.agentSubmitFocusedSearch(source, screen()) { true })
        assertTrue(device.hasObject(By.text("Idle")))
        device.findObject(By.res("android", "input")).click()
        assertTrue(tree.agentSubmitFocusedSearch(source, searchReady()) { true })
        assertTrue(device.wait(Until.hasObject(By.text("Searching")), 3_000))
    }

    @SdkSuppress(minSdkVersion = 36)
    @Test fun changedLinkedLabelsCancelAnOtherwiseIdenticalSearch() {
        device.executeShellCommand("am start -W -S -n ${inst.context.packageName}/dev.freedive.EditorInputActivity --ez linkedSearch true")
        assertTrue(device.wait(Until.hasObject(By.text("Search books")), 5_000))
        device.findObject(By.res("android", "input")).click()
        device.waitForIdle()
        source = device.awaitFixtureSource(tree)
        val before = screen()
        val target = before.targets.single { it.editor && it.label == "Search books" }
        val entry = VerifiedEntry(target, "maple")
        val step = ControlStep.Type(target.label, entry.text)
        assertTrue("Expected a focused editable box: $target", target.editorFocused && target.editable)
        assertEquals(AgentDispatch.Sent(before), tree.agentPerform(source, target, step, before) { true })
        assertEquals(target.node, searchReady().searchField?.node)
        assertTrue(tree.agentMatches(source, entry) { true })
        device.findObject(By.text("Change search labels")).click()
        assertTrue(device.wait(Until.hasObject(By.text("Search maps")), 3_000))
        val after = searchReady()
        assertEquals(target.node, after.searchField?.node)
        assertEquals("Search maps", after.targets.single { it.node == target.node }.label)
        assertEquals(entry.text, device.findObject(By.res("android", "input")).text)
        val matches = tree.agentMatches(source, entry) { true }
        val submitted = tree.agentSubmitSearch(source, entry) { true }
        assertEquals("Submitted after the field changed purpose", SearchDispatch.CHANGED, submitted)
        assertFalse("Accepted a renamed field as the original", matches)
        assertTrue(device.hasObject(By.text("Idle")))
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test fun keyboardActionChangingOnTheSameFieldCancelsSubmission() {
        val field = device.findObject(By.res("android", "input"))
        field.click()
        device.executeShellCommand("input text maple")
        val first = searchReady()
        device.findObject(By.text("Change keyboard action")).click()
        val until = SystemClock.uptimeMillis() + 4_000
        while (screen().searchField != null && SystemClock.uptimeMillis() < until) SystemClock.sleep(60)
        assertTrue(field.isFocused)
        assertEquals("maple", field.text)
        assertFalse(tree.agentSubmitFocusedSearch(source, first) { true })
        assertFalse(tree.agentSubmitFocusedSearch(source, screen()) { true })
        assertTrue(device.hasObject(By.text("Idle")))
    }
}

package dev.freedive

import android.Manifest
import android.app.UiAutomation
import android.content.pm.PackageManager
import android.os.SystemClock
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

// Only the recognizer is synthetic. The overlay, keyboard and Playlists are real.
class ControlVoiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val config = Configurator.getInstance()
    private val previous = config.uiAutomationFlags
    private lateinit var device: UiDevice
    private lateinit var service: ControlService
    private lateinit var latest: VoiceInput.Listener
    private val voice = LocalVoice(context::getString) {
        object : VoiceInput {
            private lateinit var events: VoiceInput.Listener
            override fun listen(listener: VoiceInput.Listener, languageTag: String?) {
                events = listener
                latest = listener
            }
            override fun cancel() = events.result("Tap Search")
            override fun destroy() = Unit
        }
    }

    private fun view(id: String) = By.res(context.packageName, id)
    private fun visible(id: String) = checkNotNull(device.wait(Until.findObject(view(id)), 5000)) {
        "Missing $id"
    }
    private fun main(action: () -> Unit) = instrumentation.runOnMainSync(action)

    @Before fun open() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        config.uiAutomationFlags = previous or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        device = UiDevice.getInstance(instrumentation)
        check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        // On Android 12, UI Automator and the service share a node cache in this process.
        device.setCompressedLayoutHierarchy(true)
        // A previous Playlists window can briefly have the same title and labels.
        device.executeShellCommand("am start -W -S -n dev.freedive.playlist/.PlaylistActivity")
        check(device.wait(Until.hasObject(By.pkg("dev.freedive.playlist").text("Search")), 10000))
        // Instrumentation restarts the target process. Rebind just the emulator's existing test service.
        val key = "secure enabled_accessibility_services"
        val component = "dev.freedive.control/dev.freedive.ControlService"
        check(device.executeShellCommand("settings get $key").trim() == component)
        main { ControlService.connected?.let { service = it } }
        if (!::service.isInitialized) {
            try {
                device.executeShellCommand("settings delete $key")
                val removed = SystemClock.uptimeMillis() + 3000L
                while (device.executeShellCommand("dumpsys accessibility").contains(component)
                    && SystemClock.uptimeMillis() < removed) SystemClock.sleep(100)
            } finally {
                device.executeShellCommand("settings put $key $component")
            }
        }
        val deadline = SystemClock.uptimeMillis() + 8000L
        while (!::service.isInitialized && SystemClock.uptimeMillis() < deadline) {
            main { ControlService.connected?.let { service = it } }
            if (!::service.isInitialized) SystemClock.sleep(100)
        }
        check(::service.isInitialized) { "Control is disconnected" }
        device.waitForIdle()
        main {
            check(service.showHandle())
            service.open(voice)
        }
        check(device.wait(Until.hasObject(view("screen_voice").enabled(true)), 6000))
        assertFalse(device.hasObject(view("screen_cancel")))
        assertFalse(device.hasObject(view("pill_logo")))
        assertFalse(voice.isListening)
    }

    @After fun close() {
        if (::service.isInitialized) main { service.hide() }
        if (::device.isInitialized) device.setCompressedLayoutHierarchy(false)
        config.uiAutomationFlags = previous
    }

    @Test fun microphoneOpensOnlyOnTapAndStopIgnoresLateSpeech() {
        val editor = visible("screen_panel").visibleBounds
        visible("screen_voice").click()
        assertEquals("Starting voice…", visible("pill_message").text)
        assertFalse(device.hasObject(view("pill_logo")))
        main { latest.ready() }
        check(device.wait(Until.hasObject(view("pill_message").text("Listening")), 4000))
        val compact = visible("screen_panel").visibleBounds
        assertTrue(compact.width() < editor.width())
        assertTrue(compact.height() <= 2 * editor.height() + 1)
        visible("pill_logo")
        visible("pill_stop").click()
        visible("screen_text")
        main {
            latest.partial("Tap")
            latest.result("Tap Search")
            latest.timeout()
        }
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("pill_logo")))
        assertFalse(device.hasObject(By.res("dev.freedive.playlist", "song")))
        assertFalse(device.hasObject(view("screen_submit")))
    }

    @Test fun typingSupersedesStartupAndTheNextUtterance() {
        visible("screen_voice").click()
        visible("pill_stop").click()
        val first = latest
        visible("screen_voice").click()
        visible("pill_message")
        main {
            first.ready()
            first.result("Tap Search")
        }
        assertEquals("Starting voice…", visible("pill_message").text)
        main { latest.ready() }
        visible("pill_message").click()
        val input = visible("screen_text")
        input.text = "Point to Search"
        main { latest.result("Tap Search") }
        assertEquals("Point to Search", input.text)
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(By.res("dev.freedive.playlist", "song")))
    }

    @Test fun changingAppsCancelsSpeechBeforeTheResult() {
        visible("screen_voice").click()
        visible("pill_message")
        main { latest.ready() }
        visible("pill_logo")
        device.pressHome()
        visible("control_handle")
        main {
            latest.partial("Tap")
            latest.result("Tap Search")
        }
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("screen_panel")))
        assertFalse(device.hasObject(view("screen_cancel")))
    }

    @Test fun optionsDuringSpeechDiscardTheUtterance() {
        visible("screen_voice").click()
        visible("pill_message")
        main { latest.ready() }
        visible("pill_options").click()
        visible("screen_quick")
        main { latest.result("Tap Search") }
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("screen_submit")))
        assertFalse(device.hasObject(By.res("dev.freedive.playlist", "song")))
    }

    @Test fun timeoutReturnsToTypingWithoutRunningTheDraft() {
        visible("screen_voice").click()
        visible("pill_message")
        main {
            latest.partial("Tap Search")
            latest.timeout()
            latest.result("Tap Search")
        }
        assertTrue(visible("screen_progress").text.startsWith("Voice input timed out"))
        visible("screen_text")
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("screen_submit")))
        assertFalse(device.hasObject(By.res("dev.freedive.playlist", "song")))
    }

    @Test fun onlyTheFinalTranscriptCanOpenSearch() {
        visible("screen_voice").click()
        visible("pill_message")
        main {
            latest.ready()
            latest.level(6f)
            latest.partial("Tap Search")
        }
        assertEquals("Tap Search", visible("pill_message").text)
        visible("pill_logo")
        assertFalse(device.hasObject(By.res("dev.freedive.playlist", "song")))
        main { latest.processing() }
        assertEquals("Finishing…", visible("pill_message").text)
        main { latest.result("Tap Search") }
        val song = By.res("dev.freedive.playlist", "song")
        assertTrue(device.wait(Until.hasObject(song), 8000))
        visible("control_handle")
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("screen_panel")))
    }
}

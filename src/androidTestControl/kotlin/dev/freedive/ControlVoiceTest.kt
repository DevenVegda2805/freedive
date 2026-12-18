package dev.freedive

import android.Manifest
import android.app.UiAutomation
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.net.InetAddress
import java.net.ServerSocket
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

// Only the recognizer is synthetic. Observe the real launcher and Clock.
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
            override fun cancel() = events.result("Open Clock")
            override fun destroy() = Unit
        }
    }

    private val clock by lazy {
        AppDirectory(context).entries().first { it.packageName == "com.android.deskclock" ||
            it.packageName == "com.google.android.deskclock" }.packageName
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
        device.pressHome()
        service = device.awaitControl()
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
            latest.partial("Open")
            latest.result("Open Clock")
            latest.timeout()
        }
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("pill_logo")))
        assertFalse(device.hasObject(By.pkg(clock)))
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
            first.result("Open Clock")
        }
        assertEquals("Starting voice…", visible("pill_message").text)
        main { latest.ready() }
        visible("pill_message").click()
        val input = visible("screen_text")
        input.text = "Point to Clock"
        main { latest.result("Open Clock") }
        assertEquals("Point to Clock", input.text)
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(By.pkg(clock)))
    }

    @Test fun changingAppsCancelsSpeechBeforeTheResult() {
        visible("screen_voice").click()
        visible("pill_message")
        main { latest.ready() }
        visible("pill_logo")
        device.executeShellCommand("am start -W -a android.settings.SETTINGS")
        visible("control_handle")
        main {
            latest.partial("Open")
            latest.result("Open Clock")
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
        main { latest.result("Open Clock") }
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("screen_submit")))
        assertFalse(device.hasObject(By.pkg(clock)))
    }

    @Test fun timeoutReturnsToTypingWithoutRunningTheDraft() {
        visible("screen_voice").click()
        visible("pill_message")
        main {
            latest.partial("Open Clock")
            latest.timeout()
            latest.result("Open Clock")
        }
        assertTrue(visible("screen_progress").text.startsWith("Voice input timed out"))
        visible("screen_text")
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("screen_submit")))
        assertFalse(device.hasObject(By.pkg(clock)))
    }

    private fun withLiveVoice(run: (ServerSocket) -> Unit) {
        val original = ModelSession.current
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 6000
            try {
                main {
                    service.hide()
                    val config = PlannerConfig("http://127.0.0.1:${server.localPort}/v1", "realtime/demo")
                    ModelSession.current = ModelSession(config, null)
                    context.agentScreenAccess = true
                    context.agentLive = true
                    check(service.showHandle())
                    service.open(voice)
                }
                check(device.wait(Until.hasObject(view("screen_voice").enabled(true)), 6000))
                visible("screen_voice").click()
                run(server)
            } finally {
                main {
                    service.hide()
                    ModelSession.current = original
                }
            }
        }
    }

    @Test fun spokenDraftDisconnectsLiveWhileRecognitionContinues() = withLiveVoice { server ->
        val goal = "Draft an email thanking the team"
        server.accept().use { socket ->
            val peer = RealtimeChannelTest.Peer(socket)
            val first = peer.item().getJSONArray("content").getJSONObject(0)
            assertTrue(JSONObject(first.getString("text")).has("untrusted_screen"))
            main { latest.partial("Draft an email") }
            assertEquals("Draft an email", visible("pill_message").text)
            assertTrue(peer.disconnected())
            main { latest.partial("Draft a note") }
            assertEquals("Draft a note", visible("pill_message").text)
            main { latest.processing() }
            assertEquals(context.getString(R.string.pill_finishing), visible("pill_message").text)
            assertTrue(voice.isListening)
        }
        main { latest.result(goal) }
        server.accept().use { socket ->
            val peer = RealtimeChannelTest.Peer(socket)
            val request = peer.begin()
            assertEquals(1, request.length())
            val first = request.getJSONObject(0).getJSONArray("content").getJSONObject(0)
            val payload = JSONObject(first.getString("text"))
            assertEquals(setOf("goal"), payload.keys().asSequence().toSet())
            assertEquals(goal, payload.getString("goal"))
            peer.done("""{"subject":"Thanks","body":"Thank you for your help!"}""")
            assertEquals("Thanks", visible("pip_draft_subject").text)
        }
    }

    @Test fun replacingTextWhileListeningDiscardsLateSpeech() {
        main { service.hide() }
        device.withTypedEditor(service) { editor ->
            withLiveVoice { server ->
                server.accept().use { socket ->
                    val peer = RealtimeChannelTest.Peer(socket)
                    peer.item()
                    assertTrue(voice.isListening)
                    editor.text = "dog"
                    assertEquals(context.getString(R.string.agent_focus), visible("screen_progress").text)
                    assertTrue(peer.disconnected())
                    main { latest.result("Open Clock") }
                    assertFalse(voice.isListening)
                    assertFalse(device.hasObject(view("agent_panel")))
                    assertEquals("dog", editor.text)
                }
            }
        }
    }

    @Test fun onlyTheFinalTranscriptCanOpenClock() {
        visible("screen_voice").click()
        visible("pill_message")
        main {
            latest.ready()
            latest.level(6f)
            latest.partial("Open Clock")
        }
        assertEquals("Open Clock", visible("pill_message").text)
        visible("pill_logo")
        assertFalse(device.hasObject(By.pkg(clock)))
        main { latest.processing() }
        assertEquals("Finishing…", visible("pill_message").text)
        main { latest.result("Open Clock") }
        assertTrue(device.wait(Until.hasObject(By.pkg(clock)), 8000))
        visible("control_handle")
        assertFalse(voice.isListening)
        assertFalse(device.hasObject(view("screen_panel")))
    }
}

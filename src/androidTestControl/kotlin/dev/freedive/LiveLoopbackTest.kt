package dev.freedive

import android.Manifest
import android.app.UiAutomation
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.IOException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoFrame
import org.webrtc.VideoTrack

private const val TEST_KEY = "example-key"

// Opt in on an empty emulator and choose the full screen in Android's share dialog.
// Both ends of the call run in the test process. No endpoint receives a request.
class LiveLoopbackTest {
    @Test fun liveScreenVoiceAndStop() {
        val options = InstrumentationRegistry.getArguments()
        assumeTrue(options.getString("liveLoopback") == "true")
        val hardware = options.getString("liveHardware") == "true"
        if (!hardware) checkEmulator()
        val cancelRetry = options.getString("liveCancelRetry") == "true"
        val retry = cancelRetry || options.getString("liveRetry") == "true"
        val disconnect = options.getString("liveDisconnect") == "true"
        val gemini = options.getString("liveGemini") == "true"
        val rejectedVideo = options.getString("liveRejectedVideo") == "true"
        require(!rejectedVideo || !gemini && !retry && !disconnect)
        val invalidSession = options.getString("liveInvalidSession") == "true"
        val screenOff = options.getString("liveScreenOff")
        val changedStorage = options.getString("liveChangedStorage") == "true"
        val unexpectedStorage = options.getString("liveUnexpectedStorage") == "true"
        val unsolicitedTool = options.getString("liveGeminiTool") == "true"
        val spokenStop = options.getString("liveGeminiStop") == "true"
        val preMedia = options.getString("livePreMedia") == "true"
        val stalled = options.getString("liveStalled") == "true"
        val resizeStall = options.getString("liveResizeStall") == "true"
        val terminal = options.getString("liveTerminal") == "true"
        require(!terminal || !hardware && !retry && !resizeStall && !disconnect)
        require(!resizeStall || !gemini && !retry && !stalled)
        val pacing = options.getString("livePacing") == "true"
        if (pacing) require(!hardware && !gemini && !disconnect && !stalled && !retry)
        val touchStop = options.getString("liveTouchStop") == "true"
        val audioGate = gemini || resizeStall || touchStop || rejectedVideo || invalidSession || unexpectedStorage || changedStorage ||
            screenOff != null || preMedia || options.getString("liveAudioGate") == "true"
        if (screenOff != null || changedStorage) {
            require(!gemini && !invalidSession && !unexpectedStorage && !preMedia && !retry)
            require(if (changedStorage) screenOff == null else screenOff in setOf("pending", "active"))
        }
        require(!unexpectedStorage || !gemini && !invalidSession && !preMedia && !retry)
        require(!preMedia || !gemini && !invalidSession && !retry)
        require(!gemini || !retry && !hardware)
        require(!unsolicitedTool || gemini && !invalidSession)
        require(!spokenStop || gemini && !invalidSession && !unsolicitedTool)
        require(!audioGate || !hardware && !cancelRetry && !disconnect)
        require(!disconnect || !cancelRetry) { "Use separate runs for cancellation and peer loss" }
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        val idle = config.waitForIdleTimeout
        val previous = ModelSession.current
        val quick = context.quickNavigation
        val classic = context.classicPlanner
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device = UiDevice.getInstance(inst)
        val controls = device.awaitControl()
        val audio = context.getSystemService(AudioManager::class.java)
        fun playing() = audio.activePlaybackConfigurations.any {
            it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA &&
                it.audioAttributes.contentType == AudioAttributes.CONTENT_TYPE_SPEECH
        }
        fun projection(): String {
            val state = device.executeShellCommand("dumpsys media_projection")
            check(state.contains("MEDIA PROJECTION MANAGER"))
            return state.substringAfter("Media Projection:").trim()
        }
        val server = SecondPeer(retry, audioGate, gemini, rejectedVideo)
        val http = OkHttpClient.Builder().addInterceptor(server).build()
        val offerFinished = CountDownLatch(1)
        // OkHttp becomes idle after onFailure queues the retry.
        if (cancelRetry || rejectedVideo) http.dispatcher.idleCallback = Runnable { offerFinished.countDown() }
        val transport = ModelTransport(http)
        val provider = if (gemini) ModelProvider.GEMINI else ModelProvider.OPENAI
        val planner = if (gemini) "gemini-2.5-flash" else "example"
        val model = ModelSession(PlannerConfig(provider.url, planner, TEST_KEY, provider = provider), null, transport)
        val parsed = AtomicBoolean()
        val resizing = AtomicBoolean()
        val waiting = CountDownLatch(1)
        val releaseFrame = CountDownLatch(1)
        val blockedUi = AtomicBoolean()
        val awaitingClose = AtomicBoolean()
        try {
            PipTiming.onStage = { stage ->
                if (stage == "live_parse_end" && awaitingClose.get()) waiting.countDown()
                if (resizeStall && stage == "projection_resize") resizing.set(true)
                if (resizing.get() && stage == "projection_frame") {
                    waiting.countDown()
                    releaseFrame.await(10, SECONDS)
                }
                if (stage == "live_parse_start") {
                    parsed.set(true)
                    if (Looper.myLooper() == Looper.getMainLooper()) blockedUi.set(true)
                }
            }
            // A running clock can keep the accessibility event stream busy.
            config.waitForIdleTimeout = 140
            inst.runOnMainSync {
                controls.hide()
                ModelSession.current = model
                context.agentScreenAccess = true
                context.quickNavigation = true
                context.classicPlanner = false
            }
            device.pressHome()
            if (disconnect || cancelRetry || audioGate) {
                check(projection() == "null") { "Use an emulator with no other projection" }
                check(audio.activeRecordingConfigurations.isEmpty()) { "Use an emulator with an idle mic" }
                if (audioGate) check(!playing()) { "Use an emulator with no other speech playback" }
            }
            val screen = inst.startActivitySync(Intent(context, LiveSettings::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            screen.awaitCommandFocus()
            val start = checkNotNull(device.wait(Until.findObject(By.res(context.packageName, "live_action")), 4000))
            if (gemini) assertEquals(context.getString(R.string.gemini_start), start.text)
            start.click()
            if (cancelRetry) {
                assertTrue("Missing initial offer failure", offerFinished.await(75, SECONDS))
                inst.runOnMainSync {
                    assertTrue(LiveCallService.active)
                    val stop = WindowInspector.getGlobalWindowViews()
                        .mapNotNull { it.findViewById<View>(R.id.screen_cancel) }.single { it.isShown }
                    assertTrue(stop.performClick())
                    assertFalse(LiveCallService.active)
                }
                assertFalse("A cancelled retry connected", server.connected.await(1, SECONDS))
                assertEquals("A second offer left the app after Stop", 1, server.attempts)
                assertEquals("null", projection())
                assertTrue(audio.activeRecordingConfigurations.isEmpty())
                assertTrue(server.requested.isEmpty())
                return
            }
            if (rejectedVideo) {
                assertTrue("Missing answer", offerFinished.await(75, SECONDS))
                assertTrue("Rejected video left the session running", device.wait({ !LiveCallService.active }, 3000))
                assertEquals("null", projection())
                assertTrue(audio.activeRecordingConfigurations.isEmpty())
                assertTrue(server.requested.isEmpty())
                assertEquals(1L, server.connected.count)
                assertEquals(1, server.attempts)
                return
            }
            assertTrue("No WebRTC offer or screen consent", server.connected.await(75, SECONDS))
            assertEquals(if (retry || gemini) 2 else 1, server.attempts)
            if (audioGate) {
                assertFalse("Audio started before the session was accepted", device.wait({
                    playing() || audio.activeRecordingConfigurations.isNotEmpty()
                }, 1000) == true)
                if (gemini) {
                    assertEquals("events", server.channelLabel)
                    assertEquals("null", projection())
                    assertEquals("Screen sent before interaction.connected", 2L, server.video.count)
                }
                if (invalidSession || unexpectedStorage) {
                    server.send(when {
                        gemini -> """{"event_type":"interaction.connected","interaction_id":"wrong"}"""
                        unexpectedStorage -> """{"type":"session.started","session":{"id":"live_test","store":true}}"""
                        else -> """{"type":"session.started","session":{"id":"another_session"}}"""
                    })
                    assertTrue("Unexpected session accepted", device.wait({ !LiveCallService.active }, 3000))
                    if (gemini) server.confirmCancellation()
                    if (unexpectedStorage) assertTrue("Missing session.close", server.stopped.await(4, SECONDS))
                    assertEquals("null", projection())
                    assertEquals(2L, server.video.count)
                    assertFalse(playing())
                    assertTrue(audio.activeRecordingConfigurations.isEmpty())
                    assertTrue(server.requested.isEmpty())
                    return
                }
            }
            if (screenOff == "pending") {
                device.sleep()
                assertTrue("Session survived screen off", device.wait({ !LiveCallService.active }, 4000))
                assertEquals("null", projection())
                device.wakeUp()
                assertFalse(LiveCallService.active)
                assertTrue(audio.activeRecordingConfigurations.isEmpty())
                assertTrue(server.requested.isEmpty())
                assertEquals(2L, server.video.count)
                assertEquals(1, server.attempts)
                return
            }
            val ready = if (gemini) """{"event_type":"interaction.connected"}"""
                else """{"type":"session.started","session":{"id":"live_test"}}"""
            if (preMedia) {
                // Queue all three events while the main thread cannot start capture.
                inst.runOnMainSync {
                    server.send(ready)
                    server.request("too_early", "Open Clock", 0)
                    assertFalse(server.video.await(150, MILLISECONDS))
                    assertEquals(2L, server.video.count)
                    assertTrue(audio.activeRecordingConfigurations.isEmpty())
                }
            } else server.send(ready)
            assertTrue("No decoded screen video", server.video.await(10, SECONDS))
            assertTrue("No audio packets", server.heardAudio())
            assertTrue("No validated session events", parsed.get())
            assertFalse("Live event parsed on the UI thread", blockedUi.get())
            if (stalled) {
                // The events arrive together and wait behind a busy main thread.
                inst.runOnMainSync {
                    server.request("queued", "Open Clock", 0)
                    android.os.SystemClock.sleep(3300)
                }
                assertEquals("An expired voice command reached the planner", null, server.requested.poll(2, SECONDS))
                assertTrue("The stalled session stayed active", device.wait({ !LiveCallService.active }, 4000))
                assertTrue("Projection survived the stall", device.wait({ projection() == "null" }, 4000))
                assertTrue("Audio survived the stall", device.wait({
                    !playing() && audio.activeRecordingConfigurations.isEmpty()
                }, 4000))
                return
            }
            if (preMedia) {
                assertEquals("A transcript from before capture reached the planner", null, server.requested.poll(2, SECONDS))
                assertTrue("A delegation from before capture was acknowledged", server.acknowledged.isEmpty())
                assertTrue(LiveCallService.active)
            }
            if (audioGate) assertTrue("No remote playout after connection", device.wait({ playing() }, 3000))
            if (terminal || disconnect || gemini || changedStorage || screenOff != null) {
                assertTrue("Android did not report Pip's projection", projection().contains(context.packageName))
                assertTrue("Android did not report audio capture", device.wait({
                    audio.activeRecordingConfigurations.isNotEmpty()
                }, 3000))
            }
            if (terminal) {
                val closed = if (gemini) """{"event_type":"interaction.completed"}""" else """{"type":"session.closed"}"""
                inst.runOnMainSync {
                    awaitingClose.set(true)
                    server.send(closed)
                    assertTrue("No close event", waiting.await(2, SECONDS))
                    assertTrue("The mic waited for UI cleanup", waitUntil(1700) {
                        audio.activeRecordingConfigurations.isEmpty()
                    })
                }
                assertTrue("The session survived its peer", device.wait({ !LiveCallService.active }, 4000))
                assertTrue("Screen sharing survived close", device.wait({ projection() == "null" }, 4000))
                assertTrue(server.requested.isEmpty())
                return
            }
            if (resizeStall) {
                device.executeShellCommand("am start -W -a android.settings.SETTINGS")
                device.setOrientationLeft()
                assertTrue("No resized capture", waiting.await(3, SECONDS))
                server.request("resized", "Open Clock", 1000)
                assertEquals("The old screen authorized a command", null, server.requested.poll(1, SECONDS))
                assertTrue("A frozen screen stayed live", device.wait({ !LiveCallService.active }, 5000))
                releaseFrame.countDown()
                assertTrue("Projection survived the stalled frame", device.wait({ projection() == "null" }, 4000))
                assertTrue("Audio survived the stalled frame", device.wait({
                    !playing() && audio.activeRecordingConfigurations.isEmpty()
                }, 4000))
                assertTrue(server.requested.isEmpty())
                assertEquals("android.settings.SETTINGS did not stay open", "com.android.settings", device.currentPackageName)
                return
            }
            fun rotateScreen() {
                // Launchers can stay locked in portrait.
                device.executeShellCommand("am start -W -a android.settings.SETTINGS")
                device.setOrientationLeft()
                assertTrue("Display stayed in portrait", waitUntil(3000) { device.displayWidth > device.displayHeight })
                assertTrue("Rotation ended the live session", LiveCallService.active)
                assertTrue("Missing landscape video after rotation", server.landscape.await(10, SECONDS))
                device.setOrientationNatural()
                assertTrue("Display stayed in landscape", waitUntil(3000) { device.displayHeight > device.displayWidth })
                assertTrue("Missing portrait video after rotation", server.portrait.await(10, SECONDS))
                assertTrue(LiveCallService.active)
            }
            val stop = By.res(context.packageName, "screen_cancel")
            if (options.getString("liveFontScale") == "true") {
                fun captionSize(): Float {
                    var px = 0f
                    inst.runOnMainSync {
                        px = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull {
                            it.findViewById<TextView>(R.id.screen_progress)
                        }?.textSize ?: 0f
                    }
                    return px
                }
                val original = captionSize()
                val scale = controls.resources.configuration.fontScale
                val larger = scale < 1.4f
                val size = if (larger) 1.5f else 1f
                check(original > 0f)
                device.withPreviewSetting("system font_scale", size.toString()) {
                    check(waitUntil(5000) { controls.resources.configuration.fontScale == size })
                    assertTrue("Live caption kept its old size", waitUntil(3000) {
                        val current = captionSize()
                        if (larger) current > original else current in 1f..<original
                    })
                    assertTrue("Font change ended the call", LiveCallService.active)
                    assertTrue(device.wait(Until.hasObject(stop), 3000))
                }
                assertTrue("Caption did not return to its original size", waitUntil(5000) {
                    controls.resources.configuration.fontScale == scale && captionSize() == original
                })
                assertTrue("Font change dropped the screen grant", projection().contains(context.packageName))
            }
            if (pacing) {
                server.measureRedraws(device, inst.context.packageName, options.getString("liveLastFrame") == "true")
                checkNotNull(device.wait(Until.findObject(stop), 4000)).click()
                assertTrue(server.stopped.await(4, SECONDS))
                assertTrue(device.wait({ projection() == "null" }, 4000))
                assertTrue(device.wait({ audio.activeRecordingConfigurations.isEmpty() }, 4000))
                assertTrue(server.requested.isEmpty())
                device.pressHome()
                return
            }
            if (gemini) {
                fun caption(source: String, text: String, beforeStop: () -> Unit = {}) {
                    server.send("""{"event_type":"output.transcript.start","transcript_id":"t_$source","source":"$source"}""")
                    server.send("""{"event_type":"output.transcript.delta","transcript_id":"t_$source","transcription_type":"final","text":"$text"}""")
                    val line = By.res(context.packageName, if (source == "model") "pip_answer_text" else "screen_progress").text(text)
                    assertTrue("Missing $source caption", device.wait(Until.hasObject(line), 3000))
                    beforeStop()
                    server.send("""{"event_type":"output.transcript.stop","transcript_id":"t_$source"}""")
                }
                if (spokenStop) {
                    assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.CAMERA))
                    caption("user", "Stop sharing.") { rotateScreen() }
                } else {
                    caption("user", "What color is the circle?")
                    caption("model", "The circle is blue.")
                    assertTrue(LiveCallService.active)
                    if (unsolicitedTool) {
                        server.send("""{"event_type":"function_call","call_id":"unexpected","name":"open","arguments":{"app":"Clock"}}""")
                    } else {
                        checkNotNull(device.wait(Until.findObject(stop), 4000)).click()
                    }
                }
                server.confirmCancellation()
                assertTrue(device.wait(Until.gone(stop), 2000))
                assertFalse(LiveCallService.active)
                assertTrue("Projection survived Stop", device.wait({ projection() == "null" }, 4000))
                assertTrue("Audio survived Stop", device.wait({
                    !playing() && audio.activeRecordingConfigurations.isEmpty()
                }, 4000))
                if (spokenStop) assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.CAMERA))
                return
            }
            val apps = AppDirectory(context).entries()
            val clock = apps.first { it.packageName in setOf("com.android.deskclock", "com.google.android.deskclock") }
            val contacts = apps.first { it.packageName in setOf("com.android.contacts", "com.google.android.contacts") }
            rotateScreen()
            device.pressHome()
            device.waitForIdle()
            server.send("""{"type":"session.output_transcript.delta","delta":"Open Contacts","start_ms":0,"end_ms":100}""")
            server.send("""{"type":"session.delegation.created","offset_ms":200,"delegation":{"id":"no_input","type":"delegation","target":"client"}}""")
            val refused = JSONObject(checkNotNull(server.replies.poll(3, SECONDS)))
            assertEquals(context.getString(R.string.call_repeat), refused.getString("content"))
            assertTrue(server.requested.isEmpty())
            server.request("one", "Open Clock", 1000)
            assertEquals("Open Clock", server.requested.poll(8, SECONDS))
            assertTrue("Clock did not open", device.wait(Until.hasObject(By.pkg(clock.packageName)), 8000))
            val result = JSONObject(checkNotNull(server.replies.poll(10, SECONDS)))
            assertEquals("one", result.getString("delegation_id"))
            assertEquals("session.commentary.append", result.getString("type"))
            assertEquals(context.getString(R.string.pip_opened, clock.label), result.getString("content"))
            assertEquals(listOf("no_input", "one"), server.acknowledged.toList())
            server.request("draw", "Sketch a paper plane", 3000)
            assertEquals("Sketch a paper plane", server.requested.poll(8, SECONDS))
            val drawing = JSONObject(checkNotNull(server.replies.poll(10, SECONDS)))
            assertEquals("draw", drawing.getString("delegation_id"))
            assertEquals(context.resources.getQuantityString(R.plurals.agent_drew, 2, 2), drawing.getString("content"))
            assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_save))), 4000))
            assertTrue(device.hasObject(By.desc(context.getString(R.string.stop))))
            assertTrue(LiveCallService.active)
            server.request("two", "Open Contacts", 5000)
            assertEquals("Open Contacts", server.requested.poll(8, SECONDS))
            if (screenOff != null || changedStorage) {
                assertTrue(LiveCallService.active)
                if (changedStorage) {
                    server.send("""{"type":"session.updated","session":{"id":"live_test","store":true}}""")
                } else device.sleep()
                assertTrue("Session survived interruption", device.wait({ !LiveCallService.active }, 4000))
                assertTrue("Still projecting", device.wait({ projection() == "null" }, 4000))
                assertTrue("Audio survived interruption", device.wait({
                    !playing() && audio.activeRecordingConfigurations.isEmpty()
                }, 4000))
                if (screenOff != null) {
                    device.wakeUp()
                    device.executeShellCommand("wm dismiss-keyguard")
                }
            } else if (disconnect) {
                assertTrue(LiveCallService.active)
                server.disconnect()
                assertTrue("Peer loss did not end the call", device.wait({ !LiveCallService.active }, 15_000))
                assertTrue("Projection survived peer loss", device.wait({ projection() == "null" }, 4000))
                assertTrue("Audio capture survived peer loss", device.wait({
                    audio.activeRecordingConfigurations.isEmpty()
                }, 4000))
            } else if (touchStop) {
                val button = By.res(context.packageName, "agent_action").text(context.getString(R.string.stop))
                checkNotNull(device.wait(Until.findObject(button), 4000)).whileHeld(cancel = true) {
                    assertTrue("Sharing stayed active until release", device.wait({ !LiveCallService.active }, 1200))
                    assertTrue("Projection survived Stop", device.wait({ projection() == "null" }, 3000))
                    assertTrue("Audio survived Stop", device.wait({
                        !playing() && audio.activeRecordingConfigurations.isEmpty()
                    }, 3000))
                }
                assertTrue("No session close", server.stopped.await(4, SECONDS))
            } else {
                checkNotNull(device.wait(Until.findObject(stop), 4000)).click()
                assertTrue("No session close", server.stopped.await(4, SECONDS))
            }
            assertTrue("Planner request was not cancelled", device.wait({ server.cancelled() }, 3000))
            server.release.countDown()
            assertTrue("Delayed response was not returned", server.delayed.await(4, SECONDS))
            controls.requests.submit {}.get(4, SECONDS)
            inst.waitForIdleSync()
            assertTrue(device.wait(Until.gone(stop), 2000))
            assertFalse(LiveCallService.active)
            if (audioGate) assertTrue("Remote playout survived Stop", device.wait({ !playing() }, 3000))
            val frames = server.decodedFrames
            assertFalse(device.wait(Until.hasObject(By.pkg(contacts.packageName)), 1000))
            if (screenOff != null || changedStorage) assertEquals("New screen frames after teardown", frames, server.decodedFrames)
            assertEquals(clock.packageName, device.currentPackageName)
            assertTrue(server.requested.isEmpty())
            assertEquals("No automatic reconnect after ending a call", if (retry) 2 else 1, server.attempts)
        } finally {
            releaseFrame.countDown()
            PipTiming.onStage = null
            if (screenOff != null && !device.isScreenOn) device.wakeUp()
            device.unfreezeRotation()
            server.release.countDown()
            inst.runOnMainSync {
                controls.hide()
                ModelSession.current = previous
                context.quickNavigation = quick
                context.classicPlanner = classic
            }
            server.close()
            config.uiAutomationFlags = flags
            config.waitForIdleTimeout = idle
            context.flushControlOptions()
        }
    }
}

private class SecondPeer(
    private val retry: Boolean, private val audioGate: Boolean, private val gemini: Boolean,
    private val rejectedVideo: Boolean
) : Interceptor, PeerConnection.Observer, SdpObserver, DataChannel.Observer {
    @Volatile var attempts = 0
        private set
    val connected = CountDownLatch(1)
    @Volatile var decodedFrames = 0
        private set
    val video = CountDownLatch(2)
    val landscape = CountDownLatch(1)
    val portrait = CountDownLatch(1)
    val stopped = CountDownLatch(1)
    val requested = LinkedBlockingQueue<String>()
    val acknowledged = LinkedBlockingQueue<String>()
    val replies = LinkedBlockingQueue<String>()
    val release = CountDownLatch(1)
    val delayed = CountDownLatch(1)
    @Volatile private var blocked: Call? = null
    private val gathered = CountDownLatch(1)
    private var factory: PeerConnectionFactory? = null
    private var sound: AudioSource? = null
    private var track: AudioTrack? = null
    private lateinit var peer: PeerConnection
    private lateinit var pipe: DataChannel
    val channelLabel get() = pipe.label()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!gemini && request.url.encodedPath == "/v1/live/sessions") {
            attempts++
            if (retry && attempts == 1) throw UnknownHostException("Synthetic offline start")
        }
        val body = JSONObject(Buffer().apply { request.body!!.writeTo(this) }.readUtf8())
        val result = if (gemini) interaction(request, body) else when (request.url.encodedPath) {
            "/v1/live/sessions" -> {
                if (body.getJSONObject("session").opt("store") != false) throw IOException("Expected store=false")
                val sdp = answer(body.getJSONObject("transport").getString("sdp"))
                JSONObject().put("session", JSONObject().put("id", "live_test").put("store", false))
                    .put("transport", JSONObject().put("type", "webrtc").put("sdp", sdp))
            }
            "/v1/chat/completions" -> {
                val input = JSONObject(body.getJSONArray("messages").getJSONObject(1).getString("content"))
                val goal = input.getString("goal")
                if (goal == "Open Contacts") blocked = chain.call()
                requested.add(goal)
                val action = JSONObject.quote(when (goal) {
                    "Open Clock" -> """{"tool":"do","open":"Clock","mode":"open"}"""
                    "Sketch a paper plane" -> """{"tool":"annotate","draw":[[0,3,9,31,89,9,58,85,43,57,9,31],[3,2,43,57,89,9]]}"""
                    "Open Contacts" -> {
                        if (!release.await(35, SECONDS)) throw IOException("Timed out waiting for shutdown")
                        delayed.countDown()
                        """{"tool":"do","open":"Contacts","mode":"open"}"""
                    }
                    else -> throw IOException("Unexpected voice goal")
                })
                JSONObject("""{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":$action}}]}""")
            }
            else -> throw IOException("Unexpected endpoint")
        }
        return Response.Builder().request(request).code(200).message("OK").protocol(Protocol.HTTP_1_1)
            .body(result.toString().toResponseBody()).build()
    }

    private fun interaction(request: Request, body: JSONObject): JSONObject {
        val root = "https://generativelanguage.googleapis.com/v1beta/interactions"
        val expected = when (++attempts) {
            1 -> root
            2 -> "$root/live_test:webrtc"
            else -> throw IOException("Unexpected request in conversation-only mode")
        }
        if (request.url.toString() != expected || request.method != "POST" ||
            request.headers("x-goog-api-key") != listOf(TEST_KEY) || request.header("Authorization") != null ||
            request.headers.any { (name, value) -> !name.equals("x-goog-api-key", true) && TEST_KEY in value } ||
            body.toString().contains(TEST_KEY)) throw IOException("Unexpected Gemini request")
        if (attempts == 1) {
            if (body.optString("model") != "gemini-live-1" || body.opt("store") != false ||
                body.has("tools") || body.has("delegations")) throw IOException("Unexpected interaction config")
            return JSONObject("""{"id":"live_test","model":"gemini-live-1","status":"idle","store":false}""")
        }
        val offer = body.optString("offer_sdp")
        if (body.length() != 1 || !offer.startsWith("v=0")) throw IOException("Expected an SDP offer")
        return JSONObject().put("interaction_id", "live_test").put("answer_sdp", answer(offer))
    }

    private fun answer(sdp: String): String {
        val rtc = PeerConnectionFactory.builder().setVideoDecoderFactory(DefaultVideoDecoderFactory(null))
            .createPeerConnectionFactory().also { factory = it }
        val settings = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        peer = checkNotNull(rtc.createPeerConnection(settings, this))
        peer.setAudioRecording(false)
        peer.setAudioPlayout(false)
        if (audioGate) {
            // Negotiate a remote audio track without opening a second microphone.
            val source = rtc.createAudioSource(MediaConstraints()).also { sound = it }
            val muted = rtc.createAudioTrack("silent", source).also { track = it }
            check(muted.setEnabled(false))
            peer.addTrack(muted)
        }
        peer.setRemoteDescription(this, SessionDescription(SessionDescription.Type.OFFER, sdp))
        if (!gathered.await(10, SECONDS)) throw IOException("No local answer")
        val answer = peer.localDescription.description
        return if (rejectedVideo) answer.replace(Regex("m=video [0-9]+ "), "m=video 0 ") else answer
    }

    fun confirmCancellation() {
        assertTrue("Missing interaction.cancel", stopped.await(4, SECONDS))
        assertEquals("Unexpected HTTP call during the interaction", 2, attempts)
        assertTrue("Unexpected data channel message or failed cancellation handshake", replies.isEmpty())
    }

    fun request(id: String, text: String, time: Int) {
        send("""{"type":"session.input_transcript.delta","delta":"$text","start_ms":$time,"end_ms":${time + 500}}""")
        send("""{"type":"session.delegation.created","offset_ms":${time + 600},"delegation":{"id":"$id","type":"delegation","target":"client"}}""")
    }

    fun send(json: String) {
        check(pipe.send(DataChannel.Buffer(ByteBuffer.wrap(json.toByteArray()), false)))
    }

    fun heardAudio(): Boolean {
        val packet = CountDownLatch(1)
        peer.getStats { report ->
            if (report.statsMap.values.any {
                it.type == "inbound-rtp" && it.members["kind"] == "audio" &&
                    (it.members["bytesReceived"] as? Number)?.toLong()?.let { bytes -> bytes > 0 } == true
            }) packet.countDown()
        }
        return packet.await(2, SECONDS)
    }

    override fun onDataChannel(channel: DataChannel) {
        pipe = channel
        channel.registerObserver(this)
        onStateChange()
    }

    override fun onStateChange() {
        if (pipe.state() == DataChannel.State.OPEN) connected.countDown()
    }
    override fun onBufferedAmountChange(amount: Long) = Unit
    override fun onMessage(buffer: DataChannel.Buffer) {
        val message = ByteArray(buffer.data.remaining()).also { buffer.data.get(it) }.decodeToString()
        val event = JSONObject(message)
        if (gemini) {
            if (buffer.binary || event.length() != 1 || event.optString("event_type") != "interaction.cancel") {
                replies.add("unexpected event")
                return
            }
            // Answer before the drain timeout even if UI Automator is waiting for idle.
            Handler(Looper.getMainLooper()).post {
                if (stopped.count == 0L || runCatching { send("""{"event_type":"interaction.cancelled"}""") }.isFailure) {
                    replies.add("failed or duplicate cancellation")
                }
                stopped.countDown()
            }
            return
        }
        when (event.getString("type")) {
            "session.close" -> stopped.countDown()
            "session.thinking.append" -> acknowledged.add(event.getString("delegation_id"))
            else -> replies.add(message)
        }
    }
    @Volatile private var probe: ((VideoFrame) -> Unit)? = null

    private fun videoBytes(): Long {
        val result = LinkedBlockingQueue<Long>(1)
        peer.getStats { report ->
            val bytes = report.statsMap.values.filter {
                it.type == "inbound-rtp" && it.members["kind"] == "video"
            }.sumOf { (it.members["bytesReceived"] as? Number)?.toLong() ?: 0 }
            result.offer(bytes)
        }
        return checkNotNull(result.poll(2, SECONDS)).also { check(it > 0) }
    }

    // Observe one luminance value, only during a synthetic transition. No image leaves the receiver.
    fun measureRedraws(device: UiDevice, pkg: String, single: Boolean) {
        val mode = if (single) " --ez lastFrame true" else ""
        device.executeShellCommand("am start -W -n $pkg/dev.freedive.GestureTargetActivity --ez redraw true$mode")
        check(device.wait(Until.hasObject(By.pkg(pkg).desc("Test surface")), 5000))
        SystemClock.sleep(2500)
        var received = videoBytes()
        repeat(4) {
            val start = SystemClock.elapsedRealtime()
            val frames = decodedFrames
            val cpu = Process.getElapsedCpuTime()
            SystemClock.sleep(3000)
            val bytes = videoBytes()
            Log.i("PipTiming", "stillMs=${SystemClock.elapsedRealtime() - start} decoded=${decodedFrames - frames} " +
                "processCpuMs=${Process.getElapsedCpuTime() - cpu} payloadBytes=${bytes - received}")
            received = bytes
        }
        val previous = decodedFrames
        repeat(12) { index ->
            val light = index % 2 == 0
            val result = LinkedBlockingQueue<Long>(1)
            probe = { frame ->
                frame.buffer.toI420()?.let { pixels ->
                    try {
                        val center = pixels.height / 2 * pixels.strideY + pixels.width / 2
                        val y = pixels.dataY[center].toInt() and 255
                        if (if (light) y > 195 else y < 50) result.offer(SystemClock.elapsedRealtime())
                    } finally {
                        pixels.release()
                    }
                }
            }
            val start = SystemClock.elapsedRealtime()
            check(device.click(device.displayWidth / 2, device.displayHeight / 2))
            val end = checkNotNull(result.poll(3, SECONDS)) { "Missing update $index" }
            probe = null
            Log.i("PipTiming", "redrawToDecoderMs=${end - start}")
            if (single) assertTrue("Final update was skipped until redrawing resumed", end - start < 1000)
            SystemClock.sleep(if (single) 2700 else 400)
        }
        Log.i("PipTiming", "changes=12 decoded=${decodedFrames - previous} payloadBytes=${videoBytes() - received}")
    }

    override fun onTrack(transceiver: RtpTransceiver) {
        (transceiver.receiver.track() as? VideoTrack)?.addSink { frame ->
            decodedFrames++
            probe?.invoke(frame)
            video.countDown()
            if (frame.rotatedWidth > frame.rotatedHeight) landscape.countDown()
            else if (landscape.count == 0L) portrait.countDown()
        }
    }

    override fun onCreateSuccess(answer: SessionDescription) = peer.setLocalDescription(this, answer)
    override fun onSetSuccess() {
        if (peer.signalingState() == PeerConnection.SignalingState.HAVE_REMOTE_OFFER) {
            peer.createAnswer(this, MediaConstraints())
        }
    }
    override fun onCreateFailure(message: String) = Unit
    override fun onSetFailure(message: String) = Unit
    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
        if (state == PeerConnection.IceGatheringState.COMPLETE) gathered.countDown()
    }
    override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
    override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
    override fun onIceCandidate(candidate: IceCandidate) = Unit
    override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) = Unit
    override fun onAddStream(stream: MediaStream) = Unit
    override fun onRemoveStream(stream: MediaStream) = Unit
    override fun onRenegotiationNeeded() = Unit

    fun cancelled() = blocked?.isCanceled() == true

    fun disconnect() = peer.close()

    fun close() {
        if (::pipe.isInitialized) {
            pipe.unregisterObserver()
            pipe.dispose()
        }
        if (::peer.isInitialized) peer.dispose()
        track?.dispose()
        sound?.dispose()
        factory?.dispose()
    }
}

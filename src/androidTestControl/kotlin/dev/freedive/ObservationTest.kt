package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.UiAutomation
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.Choreographer
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

// The test app owns all screen content. No provider receives these images.
class ObservationTest {
    private enum class Scenario {
        LABEL, PIXELS, OVERLAP, QUEUED, REFRESH, REVOKE, OUTSIDE, PROTECTED, SENSITIVE, REALTIME_RETRY, REALTIME_CHANGE,
        REALTIME_PROTECTED, REALTIME_CONTROLS, REALTIME_STATIC, REALTIME_REVISED, ANSWER, APPROVE, STALLED, SECOND_CHANGE,
        PROTECTED_PAIR, LATE_DENIAL, QUEUED_DENIAL, INITIAL_DENIAL, STALLED_DRAG, REALTIME_PREDICTION, REALTIME_FINAL,
        REALTIME_DROP, REALTIME_INVALIDATED, REALTIME_HANDOFF, NOISY, NOISY_PIXELS, NOISY_TREE, DRAG_FLIGHT, REALTIME_NOISY,
        NATIVE_DISTANT, NATIVE_NEAR, NATIVE_INSIDE, NATIVE_RELATIVE, NATIVE_REVOKED,
        MOVING_PANEL, MOVING_NEIGHBOR, NEW_REGION
    }

    private class Request(val call: Call, content: Any) {
        val sent = SystemClock.elapsedRealtime()
        val cancelled = CountDownLatch(1)
        private val parts = content as? JSONArray
        val payload = JSONObject(parts?.getJSONObject(0)?.getString("text") ?: content as String)
        val image = parts?.getJSONObject(1)?.let { it.optJSONObject("image_url")?.getString("url") ?: it.getString("image_url") }
        val reply = LinkedBlockingQueue<String>()

        fun checkFrame(status: String) {
            val rows = payload.getJSONArray("screen")
            assertTrue((0 until rows.length()).any { rows.getJSONArray(it).getString(1) == status })
            val centers = payload.getJSONArray("centers")
            assertEquals(3, centers.length())
            val expected = mapOf("Draft" to 167, status to 500, "Folder" to 833)
            for (index in 0 until centers.length()) {
                val center = centers.getJSONArray(index)
                val row = rows.getJSONArray(center.getInt(0) - 1)
                val x = expected.getValue(row.getString(1))
                assertTrue(center.getInt(1) in (x - 45)..(x + 45))
                assertTrue(center.getInt(2) in 400..600)
            }
            val url = checkNotNull(image) { "Missing checked screenshot" }
            assertTrue(url.startsWith(TEST_JPEG_HEADER))
            val data = Base64.decode(url.substringAfter(','), Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            assertTrue(bounds.outWidth in 1..960 && bounds.outHeight in 1..960)
        }
    }

    private fun checkMiddleRow(image: String, blue: Boolean = false) {
        val data = Base64.decode(image.substringAfter(','), Base64.DEFAULT)
        val bitmap = checkNotNull(BitmapFactory.decodeByteArray(data, 0, data.size))
        try {
            assertTrue("Wrong middle row colour", (0 until bitmap.height).any {
                val pixel = bitmap.getPixel(bitmap.width * 2 / 5, it)
                if (Color.green(pixel) >= 60) false
                else if (blue) Color.blue(pixel) > 190 && Color.red(pixel) < 60
                else Color.red(pixel) > 190 && Color.blue(pixel) < 60
            })
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun aChangedScreenCancelsInferenceAndUsesOneNewCheckedImage() = observe(Scenario.LABEL)

    @Test fun unchangedEventsDoNotCauseContinuousRecaptureDuringInference() = observe(Scenario.NOISY)

    @Test fun slowTreeReadsDoNotHideNewPixelsUnderConstantRowEvents() = observe(Scenario.NOISY_TREE)

    @Test fun slowEncodingDoesNotHideNewPixelsUnderConstantRowEvents() = observe(Scenario.NOISY_PIXELS)

    @Test fun aPixelChangeWithoutNewLabelsReplacesTheObsoleteImage() = observe(Scenario.PIXELS)

    @Test fun anInterruptedCaptureKeepsThePreviousImageForComparisonOnly() = observe(Scenario.OVERLAP)

    @Test fun anExpiredImageIsCheckedAgainWhenAQueuedRequestCanFinallyStart() = observe(Scenario.QUEUED)

    @Test fun aSlowAccountRefreshCannotUploadAnExpiredImage() = observe(Scenario.REFRESH)

    @Test fun revokedVisionCancelsThePendingImageWithoutAnotherRequest() = observe(Scenario.REVOKE)

    @Test fun outsideAccessibilityClicksCancelInsteadOfReplanning() = observe(Scenario.OUTSIDE)

    @Test fun secureWindowDenialDoesNotFallBackToUploadingLabels() = observe(Scenario.PROTECTED)

    @Test fun aVisibleQuestionCannotStartInferenceOnASecureWindow() = observe(Scenario.PROTECTED, immediate = true)

    @Test fun aSecondSecureWindowCannotClearTheFirstDenial() = observe(Scenario.PROTECTED_PAIR)

    @Test fun aLateDenialStillProtectsTheInactiveWindow() = observe(Scenario.LATE_DENIAL)

    @Test fun aLateSecureDenialCancelsTheQueuedControlsUpload() = observe(Scenario.QUEUED_DENIAL)

    @Test fun aLateSecureDenialInvalidatesTheFirstVisibleSnapshot() = observe(Scenario.INITIAL_DENIAL)

    @Test fun controlsOnlyExcludesPasswordSurfacesWithoutTakingAnImage() = observe(Scenario.SENSITIVE)

    @Test fun aRealtimeRetryUsesTheSameCheckedImageWithoutUploadingItTwice() = observe(Scenario.REALTIME_RETRY)

    @Test fun aChangedLiveImageRetiresTheOldConnectionBeforeSendingNewPixels() = observe(Scenario.REALTIME_CHANGE)

    @Test fun protectedWindowClosesAWarmConnectionWithoutPublishingAnyRows() = observe(Scenario.REALTIME_PROTECTED)

    @Test fun aVisualAnswerCannotRaceTheNextImageCheck() = observe(Scenario.ANSWER)

    @Test fun aPixelChangeDuringReviewInvalidatesTheVisualApproval() = observe(Scenario.APPROVE)

    @Test fun aDistantColorChangeKeepsAnExactNativeTap() = observe(Scenario.NATIVE_DISTANT)

    @Test fun anInferredNativeButtonSurvivesOngoingDistantMotion() = observe(Scenario.MOVING_PANEL)

    @Test fun motionNextToAnInferredButtonStopsDispatch() = observe(Scenario.MOVING_NEIGHBOR)

    @Test fun newMotionAfterReviewCannotBorrowEarlierMotion() = observe(Scenario.NEW_REGION)

    @Test fun aColorChangeBesideTheNativeButtonStopsTheTap() = observe(Scenario.NATIVE_NEAR)

    @Test fun aColorChangeInsideTheNativeButtonStopsTheTap() = observe(Scenario.NATIVE_INSIDE)

    @Test fun aNamedTapWithASpatialConditionNeedsTheFullImage() = observe(Scenario.NATIVE_RELATIVE)

    @Test fun aNamedTapCannotSurviveRevokedVisionConsent() = observe(Scenario.NATIVE_REVOKED)

    @Test fun aFrameThatExpiresInTheDispatchQueueCannotAuthorizeAHold() = observe(Scenario.STALLED)

    @Test fun aFrameThatExpiresAtDispatchCannotStartANativeDrag() = observe(Scenario.STALLED_DRAG)

    @Test fun pixelsChangedDuringCursorFlightCannotAuthorizeADrag() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        observe(Scenario.DRAG_FLIGHT)
    }

    @Test fun aSecondPixelChangeCannotAuthorizeTheReplacementAnswer() = observe(Scenario.SECOND_CHANGE)

    @Test fun initialLiveControlsDoNotImplyScreenshotConsent() = observe(Scenario.REALTIME_CONTROLS)

    @Test fun aStaticLiveScreenSurvivesASlowConnectionWithoutDuplicateUploads() = observe(Scenario.REALTIME_STATIC)

    @Test fun noisyLiveControlsPublishOnlyTheNewStablePixels() = observe(Scenario.REALTIME_NOISY)

    @Test fun aPrivateCorrectionRetractsPendingLiveSpeechBeforeConnection() = observe(Scenario.REALTIME_REVISED)

    @Test fun aPrivateCorrectionRetractsAnUnsentPredictionBeforeConnection() = observe(Scenario.REALTIME_PREDICTION)

    @Test fun aCorrectedFinalRetractsPendingSpeechBeforeConnection() = observe(Scenario.REALTIME_FINAL)

    @Test fun aDisconnectedSocketStopsListeningCaptureBeforeFinalSpeech() = observe(Scenario.REALTIME_DROP)

    @Test fun anInvalidatedLiveScreenCannotLeaveOnDelayedUpgrade() = observe(Scenario.REALTIME_INVALIDATED)

    @Test fun retiredListeningRowsCannotLeaveOnDelayedUpgrade() = observe(Scenario.REALTIME_HANDOFF)

    // Delay Android's actual callback without blocking the service's main thread.
    private fun delayedDenial(service: ControlService, source: SelectionSource): Runnable {
        check(Build.VERSION.SDK_INT >= 34)
        val screen = checkNotNull(service.tree.agentSnapshot(source) { true })
        val callbacks = LinkedBlockingQueue<Runnable>()
        val capture = object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                screenshot.hardwareBuffer.close()
                error("Android captured a secure window")
            }

            override fun onFailure(errorCode: Int) {
                assertEquals(AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW, errorCode)
                service.tree.protect(screen)
            }
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            service.takeScreenshotOfWindow(source.windowId, { callbacks.add(it) }, capture)
        }
        return checkNotNull(callbacks.poll(4000, MILLISECONDS))
    }

    private fun checkQueuedDenial(
        service: ControlService, source: SelectionSource, goal: String, pending: LinkedBlockingQueue<Request>, initial: Boolean
    ) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val denial = delayedDenial(service, source)
        fun start() = inst.runOnMainSync {
            service.agentVision = false
            check(service.startGoal(goal))
        }
        val first = if (initial) null else {
            start()
            checkNotNull(pending.poll(5000, MILLISECONDS)).also { assertFalse(it.payload.has("screen")) }
        }
        val barrier = if (initial) "tree_end" else "prepare_request"
        val preparing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        try {
            PipTiming.onStage = { stage ->
                if (stage == barrier && preparing.count > 0) {
                    preparing.countDown()
                    resume.await(6000, MILLISECONDS)
                }
            }
            if (first == null) start() else first.reply.add("""{"inspect":true}""")
            assertTrue("Observation did not reach $barrier", preparing.await(5000, MILLISECONDS))
            inst.runOnMainSync(denial)
            assertNull(service.tree.agentSnapshot(source) { true })
        } finally {
            PipTiming.onStage = null
            resume.countDown()
        }
        val upload = pending.poll(1500, MILLISECONDS)
        assertFalse("Queued labels left after a secure denial", upload?.payload?.has("screen") == true)
    }

    private fun checkProtectedPair(service: ControlService, first: SelectionSource, device: UiDevice, late: Boolean) {
        val inst = InstrumentationRegistry.getInstrumentation()
        fun denied(source: SelectionSource) {
            val screen = checkNotNull(service.tree.agentSnapshot(source) { true })
            val blocked = CountDownLatch(1)
            inst.runOnMainSync {
                service.agentImage(screen, { true }, denied = { blocked.countDown() }) {}
            }
            assertTrue("Android did not deny capture", blocked.await(4000, MILLISECONDS))
            assertNull(service.tree.agentSnapshot(source) { true })
        }
        val pending = if (late) delayedDenial(service, first) else null
        if (pending == null) denied(first)
        change(service, first, false)
        assertTrue(device.wait(Until.hasObject(By.text("Protected dialog")), 4000))
        device.waitForIdle(1200)
        val second = checkNotNull(service.tree.selectionSource())
        assertTrue(first.windowId != second.windowId)
        assertTrue("Android removed the first window", service.windows.any { it.id == first.windowId })
        if (pending == null) denied(second) else inst.runOnMainSync(pending)
        device.pressBack()
        assertTrue(device.wait(Until.gone(By.text("Protected dialog")), 4000))
        device.waitForIdle(1200)
        assertEquals(first, service.tree.selectionSource())
        inst.runOnMainSync { service.agentVision = false }
        assertNull("The first secure window became readable", service.tree.agentSnapshot(first) { true })
        assertNull(service.tree.snapshot())
    }

    private fun staleAnswer(
        service: ControlService, device: UiDevice, pending: LinkedBlockingQueue<Request>, observed: Request, second: Boolean
    ) {
        val stale = if (second) "The middle row is red." else "The middle row is white."
        observed.reply.add("""{"answer":"$stale"}""")
        val replacement = pending.poll(if (second) 400 else 1800, MILLISECONDS)
        assertFalse("Displayed a stale image answer", device.hasObject(By.text(stale)))
        if (replacement != null) {
            assertFalse("A third request was sent", second)
            replacement.checkFrame("Ready")
            checkMiddleRow(checkNotNull(replacement.image))
            replacement.reply.add("""{"answer":"The middle row is red."}""")
            assertTrue(device.wait(Until.hasObject(By.text("The middle row is red.")), 5000))
        } else {
            assertTrue(device.wait(Until.hasObject(By.text(service.getString(R.string.agent_focus))), 4000))
        }
        assertTrue(pending.isEmpty())
    }

    private fun checkDelayedRequest(
        service: ControlService, source: SelectionSource, device: UiDevice,
        first: Request, pending: LinkedBlockingQueue<Request>, refresh: CountDownLatch?
    ) {
        val releaseRequest = refresh ?: CountDownLatch(1)
        val releaseRead = CountDownLatch(1)
        try {
            // Hold the next inference behind a previous job, then stall accessibility refreshes.
            if (refresh == null) service.requests.execute { releaseRequest.await(10_000, MILLISECONDS) }
            first.reply.add("""{"inspect":true}""")
            assertTrue(device.wait(Until.hasObject(By.text(service.getString(R.string.agent_seeing))), 5000))
            val blocked = CountDownLatch(1)
            service.reads.execute {
                blocked.countDown()
                releaseRead.await(6000, MILLISECONDS)
            }
            assertTrue(blocked.await(1500, MILLISECONDS))
            SystemClock.sleep(MAX_FRAME_AGE_MS + 100)
            change(service, source, false)
            releaseRequest.countDown()
            assertNull("The queued turn sent a stale screenshot", pending.poll(600, MILLISECONDS))
        } finally {
            releaseRequest.countDown()
            releaseRead.countDown()
        }
        val current = checkNotNull(pending.poll(5000, MILLISECONDS))
        current.checkFrame("Ready")
        checkMiddleRow(checkNotNull(current.image))
        current.reply.add("""{"answer":"The middle row is red."}""")
        assertTrue(device.wait(Until.hasObject(By.text("The middle row is red.")), 5000))
    }

    private fun checkStaticFeed(server: ServerSocket, service: ControlService, source: SelectionSource, scenario: Scenario) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val model = checkNotNull(ModelSession.current)
        val channel = model.connectRealtime()
        val lost = CountDownLatch(1)
        val feed = LiveFeed(service, model, channel, lost = {
            channel.close()
            lost.countDown()
        })
        val observed = checkNotNull(service.tree.agentSnapshot(source) { true })
            .forAgent(service.appLabel(source.packageName))
        fun after(time: Long): ScreenFrame {
            val until = SystemClock.elapsedRealtime() + 5000
            while (SystemClock.elapsedRealtime() < until) {
                var frame: ScreenFrame? = null
                inst.runOnMainSync { frame = feed.frameFor(observed) }
                frame?.takeIf { it.capturedAt > time }?.let { return it }
                SystemClock.sleep(20)
            }
            error("The live fixture did not produce a checked frame")
        }
        try {
            server.soTimeout = 5000
            server.accept().use { socket ->
                if (scenario == Scenario.REALTIME_HANDOFF) {
                    val goal = "Read the row"
                    val read = CountDownLatch(1)
                    try {
                        PipTiming.onStage = { if (it == "tree_end") read.countDown() }
                        inst.runOnMainSync { feed.listen(source.windowId) }
                        assertTrue(read.await(3_000, MILLISECONDS))
                        service.reads.submit {}.get(3_000, MILLISECONDS)
                    } finally {
                        PipTiming.onStage = null
                    }
                    inst.runOnMainSync {
                        feed.speech(goal)
                        assertSame(channel, feed.finish(goal)?.channel)
                    }
                    change(service, source, false)
                    val reply = service.requests.submit<PlannerResult> {
                        channel.next(AgentTurn(goal, null, emptyList(), emptyList()))
                    }
                    val peer = RealtimeChannelTest.Peer(socket)
                    var heard = false
                    peer.begin(whileListening = true) { item ->
                        val payload = JSONObject(item.getJSONArray("content").getJSONObject(0).getString("text"))
                        assertFalse("Retired controls were uploaded", payload.has("untrusted_screen"))
                        if (payload.optString("partial_speech") == goal) heard = true
                    }
                    assertTrue("The mic was never ready", heard)
                    peer.done("""{"inspect":true}""")
                    assertNull(reply.get(3_000, MILLISECONDS).error)
                    return
                }
                inst.runOnMainSync { feed.listen(source.windowId) }
                val first = after(0)
                if (scenario == Scenario.REALTIME_NOISY) {
                    val peer = RealtimeChannelTest.Peer(socket)
                    val original = peer.item()
                    assertTrue(first.image == original.getJSONArray("content").getJSONObject(1).getString("image_url"))
                    val events = Handler(Looper.getMainLooper())
                    val noise = object : Runnable {
                        override fun run() {
                            feed.changed(source.windowId)
                            events.postDelayed(this, 100)
                        }
                    }
                    val encoded = CountDownLatch(1)
                    val resume = CountDownLatch(1)
                    val reads = AtomicInteger()
                    val captures = AtomicInteger()
                    try {
                        PipTiming.onStage = { stage ->
                            if (stage == "tree_start") reads.incrementAndGet()
                            if (stage == "capture_start") captures.incrementAndGet()
                            if (stage == "encoded") {
                                encoded.countDown()
                                resume.await(4000, MILLISECONDS)
                                SystemClock.sleep(155)
                            }
                        }
                        // The red frame becomes obsolete during encoding. Only blue survives the later events.
                        change(service, source, false)
                        inst.runOnMainSync { feed.changed(source.windowId) }
                        assertTrue(encoded.await(3000, MILLISECONDS))
                        change(service, source, false)
                        inst.runOnMainSync { noise.run() }
                        resume.countDown()
                        assertEquals(original.getString("id"), peer.deleted())
                        val blue = peer.item().getJSONArray("content")
                        assertEquals(2, blue.length())
                        checkMiddleRow(blue.getJSONObject(1).getString("image_url"), blue = true)
                        assertTrue(holds(1000) { channel.available })
                        channel.speech("Read the row")
                        val next = peer.item().getJSONArray("content").getJSONObject(0).getString("text")
                        assertEquals("Read the row", JSONObject(next).getString("partial_speech"))
                    } catch (timeout: SocketTimeoutException) {
                        throw AssertionError("The stable live image never arrived after $captures captures and $reads reads", timeout)
                    } finally {
                        resume.countDown()
                        PipTiming.onStage = null
                        inst.runOnMainSync { events.removeCallbacks(noise) }
                    }
                    return
                }
                if (scenario == Scenario.REALTIME_INVALIDATED) {
                    val resume = CountDownLatch(1)
                    try {
                        // Let the connection open before the replacement observation can finish.
                        service.reads.execute { resume.await(6000, MILLISECONDS) }
                        change(service, source, false)
                        inst.runOnMainSync {
                            feed.changed(source.windowId)
                            assertNull(feed.frameFor(observed))
                        }
                        assertTrue("The previous image expired before the upgrade", first.fresh())
                        channel.speech("Read the row")
                        val peer = RealtimeChannelTest.Peer(socket)
                        val next = peer.item().getJSONArray("content").getJSONObject(0)
                        assertEquals("An invalidated screen was uploaded", "Read the row",
                            JSONObject(next.getString("text")).optString("partial_speech"))
                        resume.countDown()
                        val replacement = peer.item().getJSONArray("content")
                        assertEquals(2, replacement.length())
                        val screen = JSONObject(replacement.getJSONObject(0).getString("text")).getString("untrusted_screen")
                        assertTrue(screen.contains("Held"))
                        assertFalse(screen.contains("Ready"))
                    } finally {
                        resume.countDown()
                    }
                    return
                }
                if (scenario == Scenario.REALTIME_DROP) {
                    val peer = RealtimeChannelTest.Peer(socket)
                    assertEquals(2, peer.item().getJSONArray("content").length())
                    socket.close()
                    val until = SystemClock.elapsedRealtime() + 3000
                    while (channel.available && SystemClock.elapsedRealtime() < until) SystemClock.sleep(10)
                    assertFalse("The socket did not detect peer loss", channel.available)
                    val captured = CountDownLatch(1)
                    try {
                        PipTiming.onStage = { if (it == "capture_start") captured.countDown() }
                        assertTrue("Capture continued after the listening socket disconnected", lost.await(3000, MILLISECONDS))
                        assertEquals("A new capture started after peer loss", 1L, captured.count)
                        var final: ListeningState? = null
                        inst.runOnMainSync { final = feed.finish("Read the row") }
                        assertNull("Final speech reused the failed channel", final)
                    } finally {
                        PipTiming.onStage = null
                    }
                    return
                }
                if (scenario == Scenario.REALTIME_FINAL) {
                    val goal = "Read the row"
                    val discarded = "Read the status"
                    var state: ListeningState? = null
                    inst.runOnMainSync {
                        feed.speech(discarded)
                        // Android can deliver a final result without another partial.
                        state = feed.finish(goal)
                    }
                    val connection = checkNotNull(state?.channel)
                    val reply = service.requests.submit<PlannerResult> {
                        connection.next(AgentTurn(goal, null, emptyList(), emptyList()))
                    }
                    val peer = RealtimeChannelTest.Peer(socket)
                    val input = peer.begin(whileListening = true) { item ->
                        val text = item.getJSONArray("content").getJSONObject(0).getString("text")
                        assertFalse("The discarded partial was uploaded after final speech",
                            JSONObject(text).optString("partial_speech") == discarded)
                    }
                    val content = input.getJSONObject(input.length() - 1).getJSONArray("content")
                    assertEquals(goal, JSONObject(content.getJSONObject(0).getString("text")).getString("goal"))
                    peer.done("""{"answer":"The row says Ready."}""")
                    assertNull(reply.get(3000, MILLISECONDS).error)
                    return
                }
                if (scenario != Scenario.REALTIME_STATIC) {
                    if (scenario == Scenario.REALTIME_PREDICTION) {
                        inst.runOnMainSync { feed.speech("Read the status") }
                        // Keep the upgrade pending past the speech debounce and verify the prediction is waiting.
                        after(SystemClock.elapsedRealtime() + 300)
                        val idle = CountDownLatch(1)
                        service.requests.execute { idle.countDown() }
                        assertFalse("No prediction queued before the correction", idle.await(80, MILLISECONDS))
                        inst.runOnMainSync { feed.speech("Read the password") }
                    } else {
                        inst.runOnMainSync {
                            feed.speech("Read the status")
                            feed.speech("Read the password")
                        }
                    }
                    val peer = RealtimeChannelTest.Peer(socket)
                    assertEquals(2, peer.item().getJSONArray("content").length())
                    channel.speech("Read the row")
                    val next = peer.item().getJSONArray("content").getJSONObject(0)
                    assertEquals("Read the row", JSONObject(next.getString("text")).getString("partial_speech"))
                    return
                }
                val fresh = after(first.capturedAt + MAX_FRAME_AGE_MS)
                assertTrue(first.image == fresh.image)
                channel.speech("Read the status")
                val peer = RealtimeChannelTest.Peer(socket)
                val content = peer.item().getJSONArray("content")
                assertEquals("The static image was never published", 2, content.length())
                assertTrue(fresh.image == content.getJSONObject(1).getString("image_url"))
                val speech = peer.item().getString("id")
                assertTrue(fresh.image == after(fresh.capturedAt).image)
                channel.speech("Read the status aloud")
                assertEquals("A duplicate image replaced the first", speech, peer.deleted())
                assertEquals(1, peer.item().getJSONArray("content").length())
            }
        } finally {
            inst.runOnMainSync { feed.close() }
            channel.close()
        }
    }

    private fun checkRealtime(server: ServerSocket, device: UiDevice, update: (() -> Unit)?) {
        server.soTimeout = 6000
        fun RealtimeChannelTest.Peer.photo(): Pair<String, String> {
            val published = item()
            val picture = published.getJSONArray("content").getJSONObject(1)
            assertEquals("input_image", picture.getString("type"))
            val image = picture.getString("image_url")
            assertTrue(image.startsWith(TEST_JPEG_HEADER))
            return published.getString("id") to image
        }
        fun RealtimeChannelTest.Peer.decision(id: String, retry: Boolean) {
            val input = begin()
            assertEquals("item_reference", input.getJSONObject(0).get("type"))
            assertEquals(id, input.getJSONObject(0).get("id"))
            assertFalse("The same JPEG was sent twice", input.toString().contains("input_image"))
            val content = input.getJSONObject(1).getJSONArray("content")
            val payload = JSONObject(content.getJSONObject(0).getString("text"))
            assertEquals(3, payload.getJSONArray("centers").length())
            assertEquals(retry, input.toString().contains("lastResult"))
        }
        fun RealtimeChannelTest.Peer.answer() {
            done("""{"answer":"The status says Ready."}""")
            assertTrue(device.wait(Until.hasObject(By.text("The status says Ready.")), 5000))
        }
        val previous = server.accept().use { socket ->
            val peer = RealtimeChannelTest.Peer(socket)
            val (id, image) = peer.photo()
            peer.decision(id, retry = false)
            if (update == null) {
                peer.done("""{"inspect":true}""")
                peer.decision(id, retry = true)
                return peer.answer()
            }
            update()
            assertTrue("New pixels went to the obsolete request", peer.disconnected())
            image
        }
        server.accept().use { socket ->
            val peer = RealtimeChannelTest.Peer(socket)
            val (id, image) = peer.photo()
            assertFalse("Old pixels reached the replacement", image == previous)
            peer.decision(id, retry = true)
            peer.answer()
        }
    }

    // Android reports both click actions as outside touches. A fixture update must avoid those.
    private fun change(service: ControlService, source: SelectionSource, intervene: Boolean): Long {
        val root = checkNotNull(service.windows.single { it.id == source.windowId }.root)
        val node = root.findAccessibilityNodeInfosByText(if (intervene) "Folder" else "Draft").single()
        assertEquals(source.packageName, node.packageName.toString())
        val changed = SystemClock.elapsedRealtime()
        val action = if (intervene) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_SELECT
        assertTrue(node.performAction(action))
        return changed
    }

    private fun changeDuringCapture(service: ControlService, source: SelectionSource): Long {
        val inst = InstrumentationRegistry.getInstrumentation()
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val until = SystemClock.elapsedRealtime() + 5000
        // Stall the verification read of the next background capture until its pixels expire.
        var waiting = true
        try {
            while (waiting && SystemClock.elapsedRealtime() < until) {
                inst.runOnMainSync {
                    val remaining = service.captureInterval.remaining(source.windowId, SystemClock.uptimeMillis())
                    if (remaining >= CAPTURE_INTERVAL_MS - 20) {
                        waiting = false
                        service.reads.execute {
                            reading.countDown()
                            release.await(5000, MILLISECONDS)
                        }
                    }
                }
                if (waiting) SystemClock.sleep(3)
            }
            assertTrue("No background capture began", reading.await(1000, MILLISECONDS))
            SystemClock.sleep(MAX_FRAME_AGE_MS + 100)
            return change(service, source, false)
        } finally {
            release.countDown()
        }
    }

    private fun checkNativeTap(
        scenario: Scenario, service: ControlService, source: SelectionSource, device: UiDevice, observed: Request
    ) {
        val inst = InstrumentationRegistry.getInstrumentation()
        assertTrue(observed.image?.startsWith(TEST_JPEG_HEADER) == true)
        val rows = observed.payload.getJSONArray("screen")
        val label = if (scenario == Scenario.NATIVE_INSIDE) "Ready" else "Browse"
        val row = (0 until rows.length()).map(rows::getJSONArray).single { it.getString(1) == label }
        assertTrue(row.getString(2).contains("tap"))
        val sent = AtomicInteger()
        val changed = AtomicBoolean()
        val sample = CountDownLatch(1)
        PipTiming.onStage = {
            if (it == "gesture_dispatch") sent.incrementAndGet()
            if (it == "visual_target_changed") changed.set(true)
            if (it == "visual_motion_sample") sample.countDown()
        }
        if (scenario in setOf(Scenario.MOVING_PANEL, Scenario.MOVING_NEIGHBOR, Scenario.NEW_REGION)) {
            change(service, source, false)
            assertTrue("Missing in-flight observation", sample.await(4000, MILLISECONDS))
            assertFalse("Decorative motion retired the request", observed.call.isCanceled())
        }
        observed.reply.add("""{"tap":${row.getInt(0)}}""")
        val approve = By.res(inst.targetContext.packageName, "screen_approve").enabled(true)
        assertTrue("No review for the named button", device.wait(Until.hasObject(approve), 5000))
        // ACTION_SELECT recolors the status row without changing the node tree.
        change(service, source, false)
        device.waitForIdle(600)
        if (scenario == Scenario.NATIVE_REVOKED) {
            inst.runOnMainSync { service.agentVision = false }
            val review = By.res(inst.targetContext.packageName, "screen_approve")
            assertTrue("Review survived lost vision consent", device.wait(Until.gone(review), 4000))
            assertFalse(device.wait(Until.hasObject(By.pkg(source.packageName).text("Loading")), 500))
            assertTrue(device.hasObject(By.pkg(source.packageName).text("Ready")))
            assertEquals(0, sent.get())
            return
        }
        device.findObject(approve).click()
        if (scenario == Scenario.NATIVE_DISTANT || scenario == Scenario.MOVING_PANEL) {
            assertTrue("Distant pixels cancelled the unique named tap",
                device.wait(Until.hasObject(By.pkg(source.packageName).text("Loading")), 4000))
            assertEquals(1, sent.get())
        } else {
            assertTrue(device.wait(Until.hasObject(By.text(service.getString(R.string.agent_focus))), 4000))
            assertTrue("Missing final pixel check", changed.get())
            assertEquals(0, sent.get())
            assertTrue(device.hasObject(By.pkg(source.packageName).text("Ready")))
            assertTrue(device.hasObject(By.pkg(source.packageName).text("Draft")))
        }
    }

    private fun observe(scenario: Scenario, immediate: Boolean = false) {
        assumeTrue(Build.VERSION.SDK_INT >= 34)
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        val idle = config.waitForIdleTimeout
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        config.waitForIdleTimeout = 140
        val device = UiDevice.getInstance(inst)
        val service = device.awaitControl()
        val previous = ModelSession.current
        val pending = LinkedBlockingQueue<Request>()
        val quick = service.quickNavigation
        val classic = service.classicPlanner
        val nativeTap = scenario in setOf(Scenario.NATIVE_DISTANT, Scenario.NATIVE_NEAR, Scenario.NATIVE_INSIDE,
            Scenario.NATIVE_RELATIVE, Scenario.NATIVE_REVOKED, Scenario.MOVING_PANEL, Scenario.MOVING_NEIGHBOR,
            Scenario.NEW_REGION)
        val drag = scenario == Scenario.STALLED_DRAG || scenario == Scenario.DRAG_FLIGHT
        val reviewGesture = scenario == Scenario.APPROVE || scenario == Scenario.STALLED || drag
        val listening = scenario in setOf(Scenario.REALTIME_STATIC, Scenario.REALTIME_REVISED,
            Scenario.REALTIME_PREDICTION, Scenario.REALTIME_FINAL, Scenario.REALTIME_DROP, Scenario.REALTIME_INVALIDATED,
            Scenario.REALTIME_HANDOFF, Scenario.REALTIME_NOISY)
        val realtime = listening || scenario in setOf(Scenario.REALTIME_RETRY, Scenario.REALTIME_CHANGE,
            Scenario.REALTIME_PROTECTED, Scenario.REALTIME_CONTROLS)
        val server = if (realtime) ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")) else null
        val refresh = if (scenario == Scenario.REFRESH) CountDownLatch(1) else null
        var credentials = 0
        fun token() = JSONObject().put("access_token", "example").put("refresh_token", "example-refresh")
            .put("scope", "chatgpt.tokens.use.direct").put("token_type", "Bearer").put("expires_in", 1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            fun received(body: String) = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
            if (refresh != null && chain.request().url.encodedPath.endsWith("/token")) {
                if (++credentials == 2) check(refresh.await(10_000, MILLISECONDS))
                return@addInterceptor received(token().toString())
            }
            val json = JSONObject(Buffer().apply { chain.request().body!!.writeTo(this) }.readUtf8())
            val content = if (refresh == null) json.getJSONArray("messages").getJSONObject(1).get("content")
                else json.getJSONArray("input").getJSONObject(0).get("content")
            val request = Request(chain.call(), content)
            pending.add(request)
            val until = SystemClock.elapsedRealtime() + 10_000
            var reply: String? = null
            while (!request.call.isCanceled() && reply == null && SystemClock.elapsedRealtime() < until) {
                reply = request.reply.poll(25, MILLISECONDS)
            }
            if (request.call.isCanceled()) request.cancelled.countDown()
            val text = JSONObject.quote(reply ?: """{"answer":"Old observation"}""")
            if (refresh != null) {
                val part = """{"type":"output_text","text":$text}"""
                val item = """{"type":"message","status":"completed","role":"assistant","content":[$part]}"""
                received("""data: {"type":"response.completed","response":{"status":"completed","output":[$item]}}""")
            } else received("""{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":$text}}]}""")
        }.build()
        try {
            val target = "${inst.context.packageName}/dev.freedive.GestureTargetActivity"
            val pixelOnly = nativeTap || scenario in setOf(Scenario.PIXELS, Scenario.OVERLAP, Scenario.QUEUED, Scenario.REFRESH,
                Scenario.REALTIME_CHANGE, Scenario.ANSWER, Scenario.APPROVE, Scenario.STALLED, Scenario.STALLED_DRAG,
                Scenario.SECOND_CHANGE, Scenario.NOISY_PIXELS, Scenario.NOISY_TREE, Scenario.DRAG_FLIGHT, Scenario.REALTIME_NOISY)
            val windowFlags = when (scenario) {
                Scenario.NATIVE_DISTANT, Scenario.NATIVE_RELATIVE, Scenario.NATIVE_REVOKED ->
                    " --es actionOutcome stalled --ez topDrop true"
                Scenario.NATIVE_NEAR -> " --es actionOutcome stalled"
                Scenario.MOVING_PANEL, Scenario.MOVING_NEIGHBOR, Scenario.NEW_REGION ->
                    " --es actionOutcome stalled --ez simpleButton true" +
                        (if (scenario != Scenario.MOVING_NEIGHBOR) " --ez topDrop true" else "") +
                        (if (scenario == Scenario.NEW_REGION) " --ez anotherRegion true" else "")
                Scenario.NATIVE_INSIDE -> " --es row Ready"
                Scenario.PROTECTED, Scenario.REALTIME_PROTECTED, Scenario.QUEUED_DENIAL,
                Scenario.INITIAL_DENIAL -> " --ez protectedWindow true"
                Scenario.PROTECTED_PAIR, Scenario.LATE_DENIAL -> " --ez protectedWindow true --ez protectedPair true"
                Scenario.SENSITIVE -> " --ez sensitive true"
                Scenario.NOISY, Scenario.NOISY_PIXELS, Scenario.NOISY_TREE -> " --ez noisy true"
                else -> ""
            }
            device.executeShellCommand("am start -W -S -n $target --ez observation $pixelOnly$windowFlags")
            assertTrue(device.wait(Until.hasObject(By.text("Ready")), 5000))
            val source = device.awaitFixtureSource(service.tree)
            val goal = when (scenario) {
                Scenario.NATIVE_DISTANT, Scenario.NATIVE_NEAR, Scenario.NATIVE_REVOKED -> "Tap Browse"
                Scenario.NATIVE_INSIDE -> "Tap Ready"
                Scenario.MOVING_PANEL, Scenario.MOVING_NEIGHBOR, Scenario.NEW_REGION -> "Find new collections"
                Scenario.NATIVE_RELATIVE -> "Tap \"Browse\" above the white row"
                Scenario.APPROVE, Scenario.STALLED -> "Hold Folder if the middle row is white"
                Scenario.STALLED_DRAG, Scenario.DRAG_FLIGHT -> "Move Draft to Folder if the middle row is white"
                Scenario.ANSWER, Scenario.SECOND_CHANGE -> "What color is the middle row?"
                Scenario.INITIAL_DENIAL -> "What is on this screen?"
                Scenario.PROTECTED -> if (immediate) "What does this screen say?" else "Read the row"
                Scenario.QUEUED_DENIAL, Scenario.SENSITIVE -> "Read the row"
                else -> "What does this screen say?"
            }
            var started = SystemClock.elapsedRealtime()
            inst.runOnMainSync {
                service.hide()
                val model = when {
                    server != null -> PlannerConfig("http://127.0.0.1:${server.localPort}/v1", "realtime/demo")
                    refresh != null -> PlannerConfig(ModelProvider.CHATGPT.url, "vision", provider = ModelProvider.CHATGPT,
                        account = ProviderAccount.chatGpt("example-client", token()))
                    else -> PlannerConfig("http://127.0.0.1:8080/v1", "vision")
                }
                ModelSession.current = ModelSession(model, null, ModelTransport(http))
                // This suite exercises the original inspect protocol and center coordinates.
                service.classicPlanner = true
                if (scenario == Scenario.REALTIME_PREDICTION) service.quickNavigation = true
                if (nativeTap || reviewGesture) service.quickNavigation = false
                service.agentScreenAccess = true
                service.agentVision = scenario !in setOf(Scenario.SENSITIVE, Scenario.REALTIME_CONTROLS, Scenario.REALTIME_HANDOFF)
                service.agentLive = server != null
                started = SystemClock.elapsedRealtime()
                if (!listening && scenario !in setOf(Scenario.REALTIME_PROTECTED, Scenario.PROTECTED_PAIR,
                        Scenario.LATE_DENIAL, Scenario.QUEUED_DENIAL, Scenario.INITIAL_DENIAL)) {
                    check(service.startGoal(goal))
                }
            }
            if (scenario == Scenario.PROTECTED_PAIR || scenario == Scenario.LATE_DENIAL) {
                return checkProtectedPair(service, source, device, scenario == Scenario.LATE_DENIAL)
            }
            if (scenario == Scenario.QUEUED_DENIAL || scenario == Scenario.INITIAL_DENIAL) {
                return checkQueuedDenial(service, source, goal, pending, scenario == Scenario.INITIAL_DENIAL)
            }
            if (listening) return checkStaticFeed(checkNotNull(server), service, source, scenario)
            if (scenario == Scenario.REALTIME_PROTECTED) {
                val model = checkNotNull(ModelSession.current)
                val channel = model.connectRealtime()
                checkNotNull(server).apply { soTimeout = 5000 }.accept().use { socket ->
                    val peer = RealtimeChannelTest.Peer(socket)
                    inst.runOnMainSync {
                        check(service.showHandle())
                        check(service.beginAgent(goal, model, source.windowId, ListeningState(channel)))
                    }
                    assertTrue("Secure labels or images reached a live connection", peer.disconnected())
                }
                assertTrue(device.wait(Until.hasObject(By.text(service.getString(R.string.agent_private))), 3000))
                return
            }
            if (scenario == Scenario.REALTIME_CONTROLS) {
                checkNotNull(server).apply { soTimeout = 5000 }.accept().use { socket ->
                    val peer = RealtimeChannelTest.Peer(socket)
                    var rows = false
                    val input = peer.begin(whileListening = true) { item ->
                        assertFalse(item.toString().contains("input_image"))
                        rows = rows || item.toString().contains("Folder")
                    }
                    assertFalse(input.toString().contains("input_image"))
                    assertTrue(rows || input.toString().contains("Folder"))
                    peer.done("""{"answer":"The status says Ready."}""")
                    assertTrue(device.wait(Until.hasObject(By.text("The status says Ready.")), 5000))
                }
                return
            }
            if (server != null) {
                val update: (() -> Unit)? = if (pixelOnly) ({ change(service, source, false) }) else null
                return checkRealtime(server, device, update)
            }
            if (immediate) {
                assertTrue(device.wait(Until.hasObject(By.text(service.getString(R.string.agent_private))), 5000))
                assertNull(pending.poll(1500, MILLISECONDS))
                assertNull(service.tree.agentSnapshot(source) { true })
                return
            }
            val first = checkNotNull(pending.poll(6000, MILLISECONDS))
            if (scenario == Scenario.QUEUED || refresh != null) {
                return checkDelayedRequest(service, source, device, first, pending, refresh)
            }
            if (scenario == Scenario.PROTECTED || scenario == Scenario.SENSITIVE) {
                assertFalse(first.payload.has("screen"))
                first.reply.add("""{"inspect":true}""")
                assertTrue("A protected screen reached the model", pending.poll(1500, MILLISECONDS) == null)
                assertTrue(device.wait(Until.hasObject(By.text(service.getString(R.string.agent_private))), 3000))
                inst.runOnMainSync { service.agentVision = false }
                assertNull(service.tree.agentSnapshot(source) { true })
                assertNull(service.tree.snapshot())
                return
            }
            val observed = if (first.payload.has("screen")) first else {
                started = SystemClock.elapsedRealtime()
                first.reply.add("""{"inspect":true}""")
                checkNotNull(pending.poll(6000, MILLISECONDS))
            }
            Log.i("PipTiming", "checkedImageMs=${observed.sent - started}")
            if (nativeTap) return checkNativeTap(scenario, service, source, device, observed)
            observed.checkFrame("Ready")
            if (reviewGesture) {
                val rows = observed.payload.getJSONArray("screen")
                val folder = (0 until rows.length()).map(rows::getJSONArray).single { it.getString(1) == "Folder" }
                if (drag) {
                    val draft = (0 until rows.length()).map(rows::getJSONArray).single { it.getString(1) == "Draft" }
                    observed.reply.add("""{"drag":${draft.getInt(0)},"to":${folder.getInt(0)}}""")
                } else observed.reply.add("""{"hold":${folder.getInt(0)}}""")
                val approve = By.res(inst.targetContext.packageName, "screen_approve").enabled(true)
                assertTrue(device.wait(Until.hasObject(approve), 5000))
                if (scenario == Scenario.DRAG_FLIGHT) {
                    val dispatched = AtomicBoolean()
                    val checked = AtomicBoolean()
                    val edited = CountDownLatch(1)
                    val root = checkNotNull(service.windows.single { it.id == source.windowId }.root)
                    val draft = root.findAccessibilityNodeInfosByText("Draft").single()
                    // A UI Automator click can return after the entire cursor flight.
                    PipTiming.onStage = { stage ->
                        if (stage == "gesture_dispatch") dispatched.set(true)
                        if (stage == "visual_target_changed") checked.set(true)
                        if (stage == "approval_consumed") {
                            val clock = Choreographer.getInstance()
                            val until = SystemClock.uptimeMillis() + 2500
                            fun onCursorFrame() {
                                if (WindowInspector.getGlobalWindowViews().any { it is PipCursor && it.isShown }) {
                                    if (draft.performAction(AccessibilityNodeInfo.ACTION_SELECT)) edited.countDown()
                                } else if (SystemClock.uptimeMillis() < until) {
                                    clock.postFrameCallback { onCursorFrame() }
                                }
                            }
                            clock.postFrameCallback { onCursorFrame() }
                        }
                    }
                    device.findObject(approve).click()
                    assertTrue("No change during flight", edited.await(3000, MILLISECONDS))
                    assertTrue("Missed the pixel change", waitUntil(4000) { checked.get() || dispatched.get() })
                    assertTrue("Expected visual revalidation to reject the drag", checked.get())
                    assertFalse("The gesture started", dispatched.get())
                } else if (scenario == Scenario.STALLED || drag) {
                    val blocked = CountDownLatch(1)
                    val resume = CountDownLatch(1)
                    fun stall() {
                        blocked.countDown()
                        resume.await(6000, MILLISECONDS)
                    }
                    try {
                        PipTiming.onStage = { stage ->
                            if (drag && stage == "gesture_dispatch") stall()
                            if (!drag && stage == "visual_target_verified") service.reads.execute { stall() }
                        }
                        device.findObject(approve).click()
                        assertTrue("Did not reach the checked action", blocked.await(4000, MILLISECONDS))
                        change(service, source, false)
                        SystemClock.sleep(MAX_FRAME_AGE_MS + 40)
                    } finally {
                        PipTiming.onStage = null
                        resume.countDown()
                    }
                } else {
                    change(service, source, false)
                    device.waitForIdle(600)
                    device.findObject(approve)?.click()
                }
                val receipt = if (drag) "Drag started" else "Held"
                assertFalse("A stale frame authorized $receipt", device.wait(Until.hasObject(By.text(receipt)), 1200))
                assertTrue(device.wait(Until.hasObject(By.text(service.getString(R.string.agent_focus))), 4000))
                assertTrue(device.hasObject(By.text("Ready")))
                assertTrue(pending.isEmpty())
                return
            }
            if (scenario == Scenario.ANSWER) {
                change(service, source, false)
                return staleAnswer(service, device, pending, observed, second = false)
            }
            assertTrue(pending.poll(1250, MILLISECONDS) == null)
            assertFalse(observed.call.isCanceled())
            val reads = AtomicInteger()
            val images = AtomicInteger()
            if (scenario == Scenario.NOISY) {
                change(service, source, false)
                fun allocated() = checkNotNull(Debug.getRuntimeStat("art.gc.bytes-allocated")).toLong()
                val cpu = Process.getElapsedCpuTime()
                val bytes = allocated()
                val start = SystemClock.elapsedRealtime()
                try {
                    PipTiming.onStage = {
                        if (it == "tree_start") reads.incrementAndGet()
                        if (it == "capture_start") images.incrementAndGet()
                    }
                    assertNull(pending.poll(5_000, MILLISECONDS))
                } finally {
                    PipTiming.onStage = null
                }
                Log.i("PipTiming", "noisyMs=${SystemClock.elapsedRealtime() - start} cpuMs=${Process.getElapsedCpuTime() - cpu} " +
                    "bytes=${allocated() - bytes} reads=$reads images=$images")
                assertFalse(observed.call.isCanceled())
            }
            if (scenario == Scenario.REVOKE) {
                inst.runOnMainSync { service.agentVision = false }
                assertTrue("Provider work continued after revocation", observed.cancelled.await(3500, MILLISECONDS))
                assertTrue(pending.poll(500, MILLISECONDS) == null)
                return
            }

            val intervene = scenario == Scenario.OUTSIDE
            val slow = when (scenario) {
                Scenario.NOISY_TREE -> "tree_end"
                Scenario.NOISY_PIXELS -> "encoded"
                else -> null
            }
            val recaptured = AtomicInteger()
            val firstRetry = CountDownLatch(1)
            if (slow != null) {
                val cancelled = AtomicBoolean()
                PipTiming.onStage = {
                    if (it == "inference_cancelled") cancelled.set(true)
                    if (it == slow && !cancelled.get()) SystemClock.sleep(155)
                    if (it == "capture_start" && cancelled.get()) recaptured.incrementAndGet()
                    if (scenario == Scenario.NOISY_PIXELS && it == "encoded" && recaptured.get() == 1) {
                        firstRetry.countDown()
                        SystemClock.sleep(155)
                    }
                }
                change(service, source, false)
            }
            val changed = if (scenario == Scenario.OVERLAP) changeDuringCapture(service, source)
                else change(service, source, intervene)
            if (!pixelOnly) assertTrue(device.wait(Until.hasObject(By.text("Held")), 3000))
            assertTrue("The previous screen is still being processed", observed.cancelled.await(3500, MILLISECONDS))
            if (scenario == Scenario.NOISY_PIXELS) {
                // One last content event interrupts the first replacement. The row stays red.
                assertTrue(firstRetry.await(2000, MILLISECONDS))
                change(service, source, false)
            }
            if (intervene) {
                assertTrue(pending.poll(500, MILLISECONDS) == null)
                return
            }
            val fresh = checkNotNull(pending.poll(3500, MILLISECONDS)) {
                val progress = By.res(inst.targetContext.packageName, "screen_progress")
                "No updated request. Pip status ${device.findObject(progress)?.text}"
            }
            if (slow != null) {
                val expected = if (scenario == Scenario.NOISY_PIXELS) 2 else 1
                assertTrue("The interrupted image had no fresh replacement", recaptured.get() >= expected)
            }
            Log.i("PipTiming", "updatedImageMs=${fresh.sent - changed}")
            val status = if (pixelOnly) "Ready" else "Held"
            fresh.checkFrame(status)
            if (pixelOnly) checkMiddleRow(checkNotNull(fresh.image))
            assertFalse(fresh.image == observed.image)
            if (scenario == Scenario.SECOND_CHANGE) {
                change(service, source, false)
                fresh.cancelled.await(CAPTURE_INTERVAL_MS * 3, MILLISECONDS)
                return staleAnswer(service, device, pending, fresh, second = true)
            }
            fresh.reply.add("""{"answer":"The status says $status."}""")
            assertTrue(device.wait(Until.hasObject(By.text("The status says $status.")), 5000))
            assertTrue(pending.isEmpty())
            if (scenario == Scenario.NOISY) {
                assertTrue("$reads scans on a static page", reads.get() in 1..32)
                assertTrue("$images captures on a static page", images.get() in 1..8)
            }
        } finally {
            PipTiming.onStage = null
            inst.runOnMainSync {
                service.hide()
                if (scenario == Scenario.REALTIME_PREDICTION || nativeTap || reviewGesture) service.quickNavigation = quick
                service.classicPlanner = classic
                ModelSession.current = previous
            }
            server?.close()
            device.pressHome()
            config.uiAutomationFlags = flags
            config.waitForIdleTimeout = idle
        }
    }
}

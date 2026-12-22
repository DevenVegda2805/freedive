package dev.freedive

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.CapturerObserver
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.RtpTransceiver.RtpTransceiverDirection
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoFrame
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import org.webrtc.pipEncoders

private const val MAX_FPS = 20
private const val IDLE_FPS = 8
private const val VIDEO_SAMPLE_NS = 750_000_000L
private const val MAX_EVENT_BYTES = 256 * 1024

// Rate limit on the capture thread so a final update can survive the end of an animation.
internal class ProjectionPacing {
    var fps = MAX_FPS
        private set
    private var lastNs = 0L
    private var earlierNs = 0L
    var outputNs = 0L
        private set
    private var width = 0
    private var height = 0
    private var requestedAt = 0L
    private var quietUntil = 0L
    private var frames = -1L
    private var payload = 0L
    private var lastSample = 0L
    private var smallDelta = 0L
    private var nextNs = 0L

    // Keep cadence across uneven display intervals. Restart immediately after a gap or rotation.
    fun delayNs(time: Long, immediate: Boolean): Long {
        val period = 1_000_000_000L / fps
        val wait = nextNs - time
        if (!immediate && wait in 1 until period) return wait
        nextNs = if (!immediate && wait <= 0 && wait > -period) nextNs + period else time + period
        return 0
    }

    fun sampleDue(time: Long): Boolean {
        if (time - requestedAt < VIDEO_SAMPLE_NS) return false
        requestedAt = time
        return true
    }

    // Small delta frames suggest repeated pixels. A missing sample restores the normal rate.
    fun encoded(time: Long, count: Long, bytes: Long) {
        if (time != requestedAt) return
        val sent = count - frames
        val received = bytes - payload
        val current = frames >= 0 && sent >= 4 && received > 0 && time - lastSample < 2 * VIDEO_SAMPLE_NS
        // A larger display can cost more even on identical redraws. Require two similar samples.
        val average = if (current) received / sent else 0L
        val small = average in 1..(64L + width.toLong() * height / 4096)
        val steady = small && smallDelta > 0 && kotlin.math.abs(average - smallDelta) <= smallDelta / 4
        quietUntil = if (current && (received <= sent * 64 || steady)) {
            time + 2 * VIDEO_SAMPLE_NS
        } else 0L
        smallDelta = if (small) average else 0L
        lastSample = time
        frames = count
        payload = bytes
    }

    fun accept(timestampNs: Long, w: Int, h: Int): Boolean {
        val rotated = w != width || h != height
        if (!rotated && timestampNs in 1..lastNs) {
            if (lastNs - timestampNs < VIDEO_SAMPLE_NS) return false
            // One late texture is not proof that the capture clock restarted.
            if (earlierNs == 0L || timestampNs <= earlierNs) {
                earlierNs = timestampNs
                return false
            }
        }
        if (rotated || timestampNs in 1..lastNs) {
            width = w
            height = h
            lastNs = if (rotated) 0 else earlierNs
            requestedAt = 0
            quietUntil = 0
            frames = -1
            smallDelta = 0
            fps = MAX_FPS
        }
        if (timestampNs <= 0) return true
        earlierNs = 0
        val interval = timestampNs - lastNs
        // Keep the encoder timeline monotonic without copying the texture.
        outputNs = if (lastNs == 0L) maxOf(timestampNs, outputNs + 1) else outputNs + interval
        if (lastNs > 0) {
            if (interval >= 500_000_000L || timestampNs < quietUntil) fps = IDLE_FPS
            else if (interval < 125_000_000L) fps = MAX_FPS
        }
        lastNs = timestampNs
        return true
    }
}

// Keep the screen's aspect ratio and fit a 720p H.264 encoder in either orientation.
internal fun captureDimensions(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val ratio = minOf(1.0, 720.0 / minOf(width, height), 1280.0 / maxOf(width, height))
    fun even(pixels: Int) = (pixels * ratio / 2).roundToInt().coerceAtLeast(1) * 2
    return even(width) to even(height)
}

internal class LivePeer(
    private val context: Context,
    private val permission: Intent,
    private val onOffer: (String) -> Unit,
    private val onEvent: (JSONObject, Boolean) -> Unit,
    private val onFailure: () -> Unit,
    private val onVideoStopped: () -> Unit,
    provider: ModelProvider = ModelProvider.OPENAI
) : AutoCloseable {
    private val gemini = when (provider) {
        ModelProvider.OPENAI -> false
        ModelProvider.GEMINI -> true
        else -> throw IllegalArgumentException("Unsupported live provider")
    }
    private val main = Handler(Looper.getMainLooper())
    private val worker = Handler(HandlerThread("Pip media").apply { start() }.looper)
    private val stopped = AtomicBoolean()
    @Volatile private var mediaStarted = false
    @Volatile private var closed = false
    @Volatile private var open = false
    private val connected get() = open && !stopped.get()
    val readyForActions get() = connected && format?.forwarded == true
    @Volatile private var audioDevice: JavaAudioDeviceModule? = null
    private var egl: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var connection: PeerConnection? = null
    private var channel: DataChannel? = null
    private var audio: AudioSource? = null
    private var mic: AudioTrack? = null
    private var video: VideoSource? = null
    private var screen: VideoTrack? = null
    private var videoSender: RtpTransceiver? = null
    private var texture: SurfaceTextureHelper? = null
    private var capture: ScreenCapturerAndroid? = null
    private var offered = false
    private var session: LiveSessionEvents? = null
    private var draining = false
    private class ScreenFormat(val size: Pair<Int, Int>) {
        @Volatile var forwarded = false
    }
    @Volatile private var format: ScreenFormat? = null
    private val displays = context.getSystemService(DisplayManager::class.java)

    private fun work(block: () -> Unit) {
        if (stopped.get()) return
        worker.post {
            if (stopped.get()) return@post
            try {
                block()
            } catch (_: RuntimeException) {
                fail()
            } catch (_: LinkageError) {
                fail()
            }
        }
    }

    fun start() = work {
        check(factory == null)
        initialize(context.applicationContext)
        val graphics = EglBase.create().also { egl = it }.eglBaseContext
        val device = JavaAudioDeviceModule.builder(context.applicationContext)
            .setAudioRecordErrorCallback(audioErrors).setAudioTrackErrorCallback(audioErrors)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .createAudioDeviceModule()
        audioDevice = device
        device.setMicrophoneMute(true)
        device.setSpeakerMute(true)
        val rtc = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(pipEncoders(graphics))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(graphics))
            .setAudioDeviceModule(device).createPeerConnectionFactory()
        factory = rtc
        if (stopped.get()) return@work
        val config = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val peer = checkNotNull(rtc.createPeerConnection(config, observer))
        connection = peer
        peer.setAudioRecording(false)
        peer.setAudioPlayout(false)
        val sound = rtc.createAudioSource(MediaConstraints()).also { audio = it }
        val track = rtc.createAudioTrack("microphone", sound).also { mic = it }
        check(track.setEnabled(false))
        peer.addTrack(track)
        val type = MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO
        val direction = RtpTransceiver.RtpTransceiverInit(RtpTransceiverDirection.SEND_ONLY)
        val sender = peer.addTransceiver(type, direction).also { videoSender = it }
        if (!gemini) {
            val h264 = rtc.getRtpSenderCapabilities(type).codecs.filter { it.name.equals("H264", true) }
            check(h264.isNotEmpty() && sender.setCodecPreferences(h264).isSuccess)
        }
        channel = peer.createDataChannel(if (gemini) "events" else "oai-events", DataChannel.Init())
        checkNotNull(channel).registerObserver(events)
        peer.createOffer(descriptions, MediaConstraints())
        worker.postDelayed({ if (!offered) fail() }, 10_000)
    }

    private val descriptions = object : SdpObserver {
        override fun onCreateFailure(message: String) = fail()
        override fun onSetFailure(message: String) = fail()
        override fun onCreateSuccess(offer: SessionDescription) = work {
            connection!!.setLocalDescription(this, offer)
        }
        override fun onSetSuccess() = Unit
    }

    private val observer = object : PeerConnection.Observer {
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
            if (state == PeerConnection.IceGatheringState.COMPLETE) work {
                if (offered) return@work
                val sdp = connection!!.localDescription.description
                check((gemini || sdp.contains("H264/")) && sdp.contains("m=video ") &&
                    sdp.contains("m=audio ") && sdp.contains("m=application "))
                offered = true
                main.post { if (!stopped.get()) onOffer(sdp) }
            }
        }
        override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
            if (state == PeerConnection.PeerConnectionState.DISCONNECTED ||
                state == PeerConnection.PeerConnectionState.FAILED ||
                state == PeerConnection.PeerConnectionState.CLOSED) fail()
        }
        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceCandidate(candidate: IceCandidate) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) = Unit
        override fun onAddStream(stream: MediaStream) = Unit
        override fun onRemoveStream(stream: MediaStream) = Unit
        override fun onDataChannel(channel: DataChannel) = Unit
        override fun onRenegotiationNeeded() = Unit
    }

    fun answer(id: String, sdp: String) = work {
        check(offered && session == null)
        session = LiveSessionEvents(id, gemini)
        connection!!.setRemoteDescription(descriptions, SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    private val events = object : DataChannel.Observer {
        override fun onBufferedAmountChange(amount: Long) = Unit
        override fun onStateChange() = work {
            when (channel!!.state()) {
                DataChannel.State.OPEN -> open = true
                DataChannel.State.CLOSING, DataChannel.State.CLOSED -> fail()
                else -> Unit
            }
        }
        override fun onMessage(buffer: DataChannel.Buffer) {
            // A queued transcript cannot predate this microphone.
            val receivedAt = SystemClock.elapsedRealtime()
            val duringCapture = mediaStarted
            if (buffer.binary || buffer.data.remaining() !in 1..MAX_EVENT_BYTES) return fail()
            // The native buffer is valid only during this callback.
            val bytes = ByteArray(buffer.data.remaining()).also { buffer.data.get(it) }
            worker.post parse@{
                if (stopped.get() && !draining) return@parse
                // Validate in transport order without holding WebRTC or the UI thread.
                val event = try {
                    PipTiming.mark("live_parse_start")
                    checkedObject(bytes.decodeToString(throwOnInvalidSequence = true))
                } catch (_: Exception) {
                    return@parse fail()
                } finally {
                    PipTiming.mark("live_parse_end")
                }
                if (stopped.get()) {
                    if (draining && closingEvent(event)) release()
                    return@parse
                }
                open = true
                // Revoke dispatch and mute the mic even when the UI thread is blocked.
                val ready = try {
                    checkNotNull(session).opensSession(event)
                } catch (_: Exception) {
                    return@parse fail()
                }
                if (!ready && !duringCapture) return@parse
                main.post {
                    if (stopped.get()) return@post
                    // Adjacent events can both wait behind a blocked UI thread.
                    if (duringCapture && SystemClock.elapsedRealtime() - receivedAt > DELEGATION_WINDOW_MS) {
                        PipTiming.mark("live_event_expired")
                        fail()
                    } else onEvent(event, ready)
                }
            }
        }
    }

    fun send(event: String): Boolean {
        if (!connected || event.length !in 1..MAX_EVENT_BYTES) return false
        work {
            val data = event.encodeToByteArray()
            val pipe = channel!!
            check(data.size <= MAX_EVENT_BYTES && pipe.bufferedAmount() < MAX_EVENT_BYTES)
            check(pipe.send(DataChannel.Buffer(ByteBuffer.wrap(data), false)))
        }
        return true
    }

    // The selected provider must confirm the session before capture starts.
    fun enableMedia(onEnabled: () -> Unit) = work {
        val sender = videoSender!!
        check(session != null && capture == null && channel!!.state() == DataChannel.State.OPEN)
        check(sender.currentDirection == RtpTransceiverDirection.SEND_ONLY)
        val rtc = factory!!
        val source = rtc.createVideoSource(true).also { video = it }
        val track = rtc.createVideoTrack("screen", source).also { screen = it }
        check(sender.sender.setTrack(track, false))
        val helper = checkNotNull(SurfaceTextureHelper.create("Pip screen", egl!!.eglBaseContext))
        texture = helper
        val sink = source.capturerObserver
        val capturer = ScreenCapturerAndroid(permission, projection)
        val pacing = ProjectionPacing()
        capturer.initialize(helper, context, object : CapturerObserver by sink {
            private var pending: ScreenFormat? = null
            private var pendingTime = 0L
            private var refreshing = false
            private val flush = Runnable {
                if (!stopped.get() && pending != null && pending === format) {
                    refreshing = true
                    helper.forceFrame()
                }
            }

            override fun onFrameCaptured(frame: VideoFrame) {
                val expected = format ?: return
                if (stopped.get() || frame.rotatedWidth != expected.size.first ||
                    frame.rotatedHeight != expected.size.second) return
                val lastUpdate = refreshing && pending === expected && frame.timestampNs == pendingTime
                refreshing = false
                if (!lastUpdate && !pacing.accept(frame.timestampNs, frame.rotatedWidth, frame.rotatedHeight)) return
                val time = if (frame.timestampNs > 0) pacing.outputNs else System.nanoTime()
                if (pacing.sampleDue(time)) work {
                    connection!!.getStats(sender.sender) { report ->
                        val stream = report.statsMap.values.firstOrNull { it.type == "outbound-rtp" } ?: return@getStats
                        val count = stream.members["framesEncoded"] as? Number ?: return@getStats
                        val bytes = stream.members["bytesSent"] as? Number ?: return@getStats
                        if (!stopped.get()) helper.handler.post {
                            pacing.encoded(time, count.toLong(), bytes.toLong())
                        }
                    }
                }
                val delay = pacing.delayNs(time, !expected.forwarded || lastUpdate)
                if (delay > 0) {
                    // Keep only the newest texture. A new delivery cancels the idle refresh.
                    if (pending !== expected) {
                        helper.handler.removeCallbacks(flush)
                        helper.handler.postDelayed(flush, delay / 1_000_000L + 17)
                    }
                    pending = expected
                    pendingTime = frame.timestampNs
                    return
                }
                if (pending != null) helper.handler.removeCallbacks(flush)
                pending = null
                if (!expected.forwarded) PipTiming.mark("projection_frame")
                if (stopped.get() || format !== expected) return
                if (time == frame.timestampNs) sink.onFrameCaptured(frame)
                else sink.onFrameCaptured(VideoFrame(frame.buffer, frame.rotation, time, frame.frameMetadata))
                expected.forwarded = true
            }
        })
        capture = capturer
        if (stopped.get()) return@work
        val (width, height) = screenSize().also { format = ScreenFormat(it) }
        PipTiming.mark("projection_start")
        capturer.startCapture(width, height, MAX_FPS)
        if (Build.VERSION.SDK_INT < 34) displays.registerDisplayListener(rotation, worker)
        if (stopped.get()) return@work
        check(mic!!.setEnabled(true))
        connection!!.setAudioRecording(true)
        connection!!.setAudioPlayout(true)
        synchronized(stopped) {
            if (stopped.get()) return@work
            audioDevice!!.setMicrophoneMute(false)
            audioDevice!!.setSpeakerMute(false)
            main.post { if (!stopped.get()) onEnabled() }
            mediaStarted = true
            PipTiming.mark("media_started")
        }
        // A negotiated encoder can still reject the first frame on some devices.
        worker.postDelayed({
            work {
                connection!!.getStats(sender.sender) { report ->
                    val sent = report.statsMap.values.any { stat ->
                        val bytes = stat.members["bytesSent"] as? Number
                        stat.type == "outbound-rtp" && bytes != null && bytes.toLong() > 0L
                    }
                    if (!sent) fail()
                    if (BuildConfig.DEBUG && !stopped.get()) {
                        val stats = report.statsMap
                        val transport = stats.values.firstOrNull { it.type == "transport" }
                        val selected = transport?.members?.get("selectedCandidatePairId") as? String
                        val seconds = stats[selected]?.members?.get("currentRoundTripTime") as? Number
                        seconds?.let { PipTiming.roundTrip(it.toDouble()) }
                    }
                }
            }
        }, 6000)
    }

    private fun screenSize(): Pair<Int, Int> {
        val display = checkNotNull(displays.getDisplay(Display.DEFAULT_DISPLAY))
        val window = context.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val bounds = window.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        return captureDimensions(bounds.width(), bounds.height())
    }

    private fun resize(next: Pair<Int, Int>) {
        if (next == format?.size) return
        val expected = ScreenFormat(next)
        format = expected
        PipTiming.mark("projection_resize")
        // Changing the capture format can block the media worker on a texture.
        main.postDelayed({
            if (!stopped.get() && format === expected && !expected.forwarded) {
                PipTiming.mark("projection_stalled")
                fail()
            }
        }, 4000)
        capture!!.changeCaptureFormat(next.first, next.second, MAX_FPS)
    }

    private val projection = object : MediaProjection.Callback() {
        override fun onStop() = end(onVideoStopped)
        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
            if (!isVisible) end(onVideoStopped)
        }
        override fun onCapturedContentResize(width: Int, height: Int) = work {
            resize(captureDimensions(width, height))
        }
    }

    private val rotation = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) work { resize(screenSize()) }
        }
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
    }

    private val audioErrors = object : JavaAudioDeviceModule.AudioRecordErrorCallback,
        JavaAudioDeviceModule.AudioTrackErrorCallback {
        override fun onWebRtcAudioRecordInitError(error: String) = fail()
        override fun onWebRtcAudioRecordError(error: String) = fail()
        override fun onWebRtcAudioRecordStartError(code: JavaAudioDeviceModule.AudioRecordStartErrorCode,
            error: String) = fail()
        override fun onWebRtcAudioTrackInitError(error: String) = fail()
        override fun onWebRtcAudioTrackError(error: String) = fail()
        override fun onWebRtcAudioTrackStartError(code: JavaAudioDeviceModule.AudioTrackStartErrorCode,
            error: String) = fail()
    }

    private fun fail() = end(onFailure)

    private fun closingEvent(event: JSONObject) = if (gemini) {
        event.optString("event_type") in setOf("interaction.cancelled", "interaction.completed")
    } else event.optString("type") == "session.closed"

    private fun end(report: (() -> Unit)?) {
        synchronized(stopped) {
            if (!stopped.compareAndSet(false, true)) return
            audioDevice?.setMicrophoneMute(true)
            audioDevice?.setSpeakerMute(true)
        }
        worker.postAtFrontOfQueue {
            worker.removeCallbacksAndMessages(null)
            // Drop all media first. The channel can drain without an active microphone.
            runCatching { connection?.setAudioRecording(false) }
            runCatching { connection?.setAudioPlayout(false) }
            runCatching { screen?.setEnabled(false) }
            draining = open && runCatching {
                val event = if (gemini) """{"event_type":"interaction.cancel"}""" else """{"type":"session.close"}"""
                channel?.send(DataChannel.Buffer(ByteBuffer.wrap(event.encodeToByteArray()), false)) == true
            }.getOrDefault(false)
            runCatching { if (Build.VERSION.SDK_INT < 34) displays.unregisterDisplayListener(rotation) }
            runCatching { capture?.stopCapture() }
            runCatching { capture?.dispose() }
            runCatching { texture?.dispose() }
            if (draining) worker.postDelayed(::release, 1000) else release()
        }
        if (report != null) main.postAtFrontOfQueue { if (!closed) report() }
    }

    private fun release() {
        draining = false
        runCatching { channel?.unregisterObserver() }
        runCatching { channel?.dispose() }
        runCatching { connection?.dispose() }
        runCatching { screen?.dispose() }
        runCatching { video?.dispose() }
        runCatching { mic?.dispose() }
        runCatching { audio?.dispose() }
        runCatching { factory?.dispose() }
        runCatching { audioDevice?.release() }
        runCatching { egl?.release() }
        worker.looper.quit()
    }

    override fun close() {
        closed = true
        end(null)
    }

    private companion object {
        private var initialized = false

        @Synchronized fun initialize(context: Context) {
            if (initialized) return
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context)
                .createInitializationOptions())
            initialized = true
        }
    }
}

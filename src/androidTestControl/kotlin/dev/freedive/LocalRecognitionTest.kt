package dev.freedive

import android.Manifest
import android.app.UiAutomation
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

// Use an empty emulator with host audio disabled. An engine can ignore EXTRA_AUDIO_SOURCE.
@SdkSuppress(minSdkVersion = 33)
class LocalRecognitionTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val options = InstrumentationRegistry.getArguments()
    private val context = inst.targetContext
    private val clock = options.getString("speechClock") == "true"
    private val results = LinkedBlockingQueue<Result<String>>()

    private fun recognition(message: String = "No final recognition result") =
        checkNotNull(results.poll(15, TimeUnit.SECONDS)) { message }.getOrThrow()

    @Before fun checkDevice() {
        assumeTrue(options.getString("syntheticSpeech") == "true")
        check(Build.VERSION.SDK_INT >= 33)
        check(Build.FINGERPRINT.contains("emu") || Build.MODEL.startsWith("sdk", true))
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        check(SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) { "No on-device recognizer installed" }
    }

    private fun pcm(name: String) = File(context.cacheDir, "pip-$name.pcm").also {
        check(it.length() in 3200..320_000L && it.length() % 2 == 0L) {
            "Provide ${it.name} as mono 16 kHz signed little-endian 16-bit PCM"
        }
    }

    private fun voice(interrupt: Boolean = false): LocalVoice {
        val files = ArrayDeque<File>()
        files.add(pcm("synthetic"))
        if (interrupt) files.add(pcm("stop"))
        return LocalVoice(context::getString) { files.removeFirstOrNull()?.let { input(it) } }
    }

    private fun input(file: File?, after: CountDownLatch? = null): VoiceInput {
        check(Build.VERSION.SDK_INT >= 33)
        val (source, sink) = ParcelFileDescriptor.createPipe()
        val closed = CountDownLatch(1)
        val android = AndroidVoiceInput(SpeechRecognizer.createOnDeviceSpeechRecognizer(context), context) { tag ->
            // Deliver a 20 ms buffer at a time, as an audio source would.
            thread(name = "Synthetic speech", isDaemon = true) {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(sink).use { output ->
                        val frame = ByteArray(640)
                        // Feed silence while waiting for the next turn, including during an answer.
                        while (file == null || after?.count == 1L) {
                            output.write(frame)
                            if (closed.await(20, TimeUnit.MILLISECONDS)) return@thread
                        }
                        val audio = checkNotNull(file).readBytes()
                        val samples = ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        // Identify the synthetic speech bounds independently of the recognizer.
                        val audible = (audio.indices step frame.size).filter { start ->
                            (start / 2 until minOf(start + frame.size, audio.size) / 2).any {
                                kotlin.math.abs(samples[it].toInt()) >= 328
                            }
                        }
                        for (start in audio.indices step frame.size) {
                            if (closed.count == 0L) return@thread
                            output.write(audio, start, minOf(frame.size, audio.size - start))
                            if (start == audible.firstOrNull()) PipTiming.mark("fixture_voice")
                            if (start == audible.lastOrNull()) PipTiming.mark("fixture_last_voice")
                            if (closed.await(20, TimeUnit.MILLISECONDS)) return@thread
                        }
                    }
                } catch (_: IOException) {
                    // The recognizer may close the pipe as soon as it has a result.
                }
            }
            speechIntent(tag)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16_000)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        }
        return object : VoiceInput by android {
            override fun checkLocale(languageTag: String?, result: (SpeechSupport) -> Unit) {
                android.checkLocale(languageTag) { support ->
                    if (closed.count == 0L) return@checkLocale
                    result(support)
                    if (support in setOf(SpeechSupport.PENDING, SpeechSupport.DOWNLOADABLE,
                            SpeechSupport.UNAVAILABLE, SpeechSupport.UNSUPPORTED)) {
                        results.offer(Result.failure(IllegalStateException("On-device speech pack $languageTag is $support")))
                    }
                }
            }

            override fun listen(listener: VoiceInput.Listener, languageTag: String?) {
                android.listen(object : VoiceInput.Listener by listener {
                    override fun result(text: String?) {
                        if (closed.count == 0L) return
                        listener.result(text)
                        results.offer(Result.success(text.orEmpty()))
                    }
                    override fun error(code: Int) {
                        if (closed.count == 0L) return
                        listener.error(code)
                        results.offer(Result.failure(IllegalStateException("Speech recognition failed with code $code")))
                    }
                }, languageTag)
            }
            override fun destroy() {
                closed.countDown()
                source.close()
                sink.close()
                android.destroy()
            }
        }
    }

    private fun verifyRecognition(expectClock: Boolean) {
        val result = recognition()
        if (expectClock) {
            assertTrue("Expected the Clock request", result.contains("clock", true) && result.contains("stopwatch", true))
        } else assertTrue("Expected a Stop request", isVoiceFollowUpStop(result))
    }

    @Test fun syntheticStopThroughTheOnDeviceRecognizer() {
        assumeTrue(options.getString("speechPlannerPort") == null && options.getString("agentPort") == null)
        val voice = voice()
        val activity = inst.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            var final = false
            inst.runOnMainSync {
                voice.language = SpeechLanguage.ENGLISH
                voice.start({}, { final = true }, {})
            }
            val check = options.getString("speechExpected")
            if (check == null) verifyRecognition(clock)
            else {
                val result = recognition()
                assertTrue("Speech did not match the synthetic clip", words(result) == words(check))
            }
            assertTrue("The recognizer did not deliver a final", final)
            assertFalse(voice.isListening)
        } finally {
            inst.runOnMainSync {
                voice.cancel()
                activity.finish()
            }
        }
    }

    private fun view(id: String) = By.res(context.packageName, id)

    private fun words(text: String) = text.lowercase().replace(Regex("[_ .,!?]+"), " ").trim()

    private fun localPlanner(): PlannerConfig {
        assumeTrue(options.getString("agentSynthetic") == "true" && options.getString("agentPort") != null)
        val port = requireNotNull(options.getString("agentPort")?.toIntOrNull())
        val prefix = options.getString("agentBase")?.also { require(it.matches(Regex("[a-zA-Z0-9_-]{1,64}"))) }
        val url = "http://127.0.0.1:$port" + (prefix?.let { "/$it" } ?: "") + "/v1"
        val planner = PlannerConfig(url, requireNotNull(options.getString("agentModel")))
        require(port in 1..65535 && planner.isValid && !planner.isRealtime)
        return planner
    }

    @Test fun interruptedConversationThroughTheControlPanel() {
        assumeTrue(options.getString("speechGoals") != null)
        val planner = localPlanner()
        val url = planner.baseUrl
        val goals = requireNotNull(options.getString("speechGoals")).split(',').map(::words)
        require(goals.size == 3 && goals.distinct().size == 3 && goals.all(::validAgentGoal))

        val correct = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val stop = CountDownLatch(1)
        val clips = ArrayDeque(listOf(
            pcm("first") to null, pcm("correction") to correct,
            null to null, // Silent monitor during the corrected request.
            pcm("continue") to resume, pcm("stop") to stop
        ))
        val voice = LocalVoice(context::getString) {
            clips.removeFirstOrNull()?.let { (clip, gate) -> input(clip, gate) }
        }

        val pending = LinkedBlockingQueue<Call>()
        val sent = LinkedBlockingQueue<Call>()
        val permits = List(goals.size) { CountDownLatch(1) }
        val attempts = AtomicInteger()
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .eventListener(object : EventListener() {
                override fun requestBodyEnd(call: Call, byteCount: Long) {
                    sent.offer(call)
                }
            }).addInterceptor { chain ->
                val index = attempts.getAndIncrement()
                val call = chain.call()
                pending.offer(call)
                if (index !in permits.indices || !permits[index].await(6, TimeUnit.SECONDS) || call.isCanceled()) {
                    throw IOException("Unexpected synthetic request")
                }
                val reply = chain.proceed(chain.request())
                // Keep fast model replies in flight until the spoken correction or Stop.
                if (index != 1) {
                    val deadline = SystemClock.uptimeMillis() + 12_000
                    while (!call.isCanceled() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(20)
                }
                reply
            }.build()

        withPanel(ModelSession(planner, null, ModelTransport(client)), voice, interrupt = true) { device, service ->
            val heard = mutableListOf<String>()
            fun submit(answer: String? = null): Call {
                val index = heard.size
                val result = recognition("No final for turn ${index + 1}").trim()
                check(words(result) == goals[index]) { "Unexpected speech on turn ${index + 1}" }
                val call = checkNotNull(pending.poll(6, TimeUnit.SECONDS)) { "Missing request for turn ${index + 1}" }
                val request = call.request()
                check(request.method == "POST" && request.url.toString() == "$url/chat/completions")
                check(request.header("Authorization") == null && device.currentPackageName == "dev.freedive")
                val body = JSONObject(Buffer().apply { checkNotNull(request.body).writeTo(this) }.readUtf8())
                val messages = body.getJSONArray("messages")
                check(body.getString("model") == planner.model && messages.length() == 2)
                val input = JSONObject(messages.getJSONObject(1).getString("content"))
                // Only recognized goals and verified synthetic conversation data may leave.
                check(input.length() == index + 1 && input.getString("goal") == result)
                if (index > 0) {
                    val previous = input.getJSONObject("previous")
                    val first = if (index == 1) previous else {
                        check(previous.length() == 2 && previous.getString("goal") == heard[1] &&
                            previous.getString("answer") == answer)
                        val earlier = input.getJSONArray("earlier")
                        check(earlier.length() == 1)
                        earlier.getJSONObject(0)
                    }
                    check(first.length() == 3 && first.getString("goal") == heard[0] &&
                        first.getString("answer").isEmpty() && first.getString("status") == "interrupted")
                }
                heard.add(result)
                permits[index].countDown()
                check(sent.poll(6, TimeUnit.SECONDS) === call) { "No POST for turn ${index + 1}" }
                return call
            }

            val first = submit()
            correct.countDown()
            submit()
            assertTrue("The first request survived correction", first.isCanceled())
            val answer = checkNotNull(device.wait(Until.findObject(view("pip_answer_text")), 15_000)) {
                "The corrected request did not produce an answer"
            }.text
            check(!answer.isNullOrBlank())
            options.getString("agentExpected")?.let { check(words(answer).contains(words(it))) }
            assertTrue(device.wait(Until.hasObject(view("pill_stop")), 4000))
            assertEquals(2, attempts.get())
            resume.countDown()
            val continuation = submit(answer)
            stop.countDown()
            verifyRecognition(expectClock = false)
            assertTrue(device.wait(Until.hasObject(view("control_handle")), 4000))
            assertTrue("Stop missed the continuation", continuation.isCanceled())
            service.requests.submit {}.get(6, TimeUnit.SECONDS)
            inst.waitForIdleSync()
            assertEquals(3, attempts.get())
            assertEquals("dev.freedive", device.currentPackageName)
            assertFalse(device.hasObject(view("screen_approve")))
            assertFalse(device.hasObject(view("pip_answer_text")))
            inst.runOnMainSync { assertTrue(clips.isEmpty() && !voice.isListening) }
        }
    }

    private fun withPanel(
        model: ModelSession, voice: LocalVoice, interrupt: Boolean, quickNavigation: Boolean = !interrupt,
        verify: (UiDevice, ControlService) -> Unit
    ) {
        val ui = Configurator.getInstance()
        val flags = ui.uiAutomationFlags
        val idle = ui.waitForIdleTimeout
        val previous = ModelSession.current
        val language = VoicePreference.language
        val quick = context.quickNavigation
        val handsFree = context.followUpVoiceEnabled
        val corrections = context.interruptibleVoiceEnabled
        ui.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        ui.waitForIdleTimeout = 120
        try {
            val device = UiDevice.getInstance(inst)
            val service = device.awaitControl()
            inst.runOnMainSync {
                service.hide()
                ModelSession.current = model
                context.agentScreenAccess = true
                VoicePreference.language = SpeechLanguage.ENGLISH
                context.followUpVoiceEnabled = interrupt
                context.interruptibleVoiceEnabled = interrupt
                context.quickNavigation = quickNavigation
            }
            if (interrupt) {
                device.openTypedApp()
                assertTrue(device.wait(Until.hasObject(By.res("dev.freedive", "command")), 6000))
                if (service.keyboardVisible()) device.pressBack()
                service.awaitKeyboard(false)
            } else device.pressHome()
            device.waitForIdle()
            inst.runOnMainSync {
                check(service.showHandle())
                service.open(voice)
            }
            checkNotNull(device.wait(Until.findObject(view("screen_voice").enabled(true)), 6000)).click()
            verify(device, service)
        } finally {
            inst.runOnMainSync {
                ControlService.connected?.hide()
                voice.cancel()
                ModelSession.current = previous
                VoicePreference.language = language
                context.followUpVoiceEnabled = handsFree
                context.interruptibleVoiceEnabled = corrections
                context.quickNavigation = quick
            }
            ui.uiAutomationFlags = flags
            ui.waitForIdleTimeout = idle
            context.flushControlOptions()
        }
    }

    @Test fun spokenStopwatchConversationAcrossWindows() {
        assumeTrue(options.getString("speechSequence") == "true")
        val planner = localPlanner()
        val clockApp = AppDirectory(context).entries().single { it.packageName in
            setOf("com.android.deskclock", "com.google.android.deskclock") }.packageName
        val start = "open clock then go to the stopwatch and start it"
        val pause = "pause it"
        val duration = "how long did it run for"
        val clips = ArrayDeque(listOf("clock-start", "clock-pause", "clock-elapsed", "stop").map(::pcm))
        val voice = LocalVoice(context::getString) {
            if (ControlService.connected?.voiceStatus != null) input(null)
            else clips.removeFirstOrNull()?.let { input(it) }
        }
        val measured = AtomicInteger()
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                val request = chain.request()
                check(request.header("Authorization") == null && request.url.host == "127.0.0.1")
                val body = JSONObject(Buffer().apply { checkNotNull(request.body).writeTo(this) }.readUtf8())
                val turn = JSONObject(body.getJSONArray("messages").getJSONObject(1).getString("content"))
                check(!turn.has("availableApps"))
                if (turn.has("screen")) check(turn.getString("app") == "Clock")
                when (words(turn.getString("goal"))) {
                    start -> Unit
                    duration -> {
                        check(words(turn.getJSONObject("previous").getString("goal")) == pause)
                        measured.set(turn.getInt("secondsBetweenActions"))
                    }
                    else -> throw IOException("Unexpected goal or a lost Pause reference")
                }
                chain.proceed(request)
            }.build()
        withPanel(ModelSession(planner, null, ModelTransport(client)), voice, interrupt = true,
            quickNavigation = true) { device, _ ->
            fun control(label: String) = device.hasObject(By.pkg(clockApp).desc(label)) ||
                device.hasObject(By.pkg(clockApp).text(label))
            fun heard(expected: String) {
                val result = recognition("Missing speech for $expected")
                assertTrue("Recognition missed $expected", words(result) == expected)
            }
            fun transition(label: String, expected: String) {
                assertTrue("No transition to $expected", device.wait({
                    assertFalse("Unexpected review for $label", it.hasObject(view("screen_approve")))
                    device.currentPackageName == clockApp && control(expected) && !control(label)
                }, 35_000))
            }
            heard(start)
            transition("Start", "Pause")
            val running = SystemClock.elapsedRealtime()
            heard(pause)
            transition("Pause", "Start")
            val elapsed = SystemClock.elapsedRealtime() - running
            heard(duration)
            val answer = checkNotNull(device.wait(Until.findObject(view("pip_answer_text")), 25_000)).text
            assertTrue("Clock readings disagree", kotlin.math.abs(elapsed - measured.get() * 1000L) < 2000L)
            val durationText = Regex("""\b(\d+(?:\.\d+)?|[a-z]+)\s+seconds?\b""", RegexOption.IGNORE_CASE)
                .find(answer)?.groupValues?.get(1)?.lowercase()
            val numberWords = listOf("zero", "one", "two", "three", "four", "five", "six", "seven",
                "eight", "nine", "ten", "eleven", "twelve")
            val answered = durationText?.toDoubleOrNull() ?: numberWords.indexOf(durationText).toDouble()
            assertTrue("The displayed duration must agree with Clock",
                answered > 0 && kotlin.math.abs(elapsed - answered * 1000) < 2000)
            android.util.Log.i("PipTiming", "spokenStopwatchMs=$elapsed measuredSeconds=${measured.get()} answerSeconds=$answered")
            verifyRecognition(expectClock = false)
            assertTrue(device.wait(Until.hasObject(view("control_handle")), 5000))
            assertTrue(control("Start") && !control("Pause"))
            assertFalse(device.hasObject(view("screen_approve")))
            inst.runOnMainSync { assertTrue(clips.isEmpty() && !voice.isListening) }
        }
    }

    // Only the explicit local planner receives the final goal and authorized test controls.
    @Test fun recognizedClockRequestThroughTheControlPanel() {
        assumeTrue(clock && options.getString("speechPlannerPort") != null)
        val port = requireNotNull(options.getString("speechPlannerPort")?.toIntOrNull())
        val model = requireNotNull(options.getString("speechPlannerModel"))
        require(port in 1..65535 && model.validModelId())
        val planner = PlannerConfig("http://127.0.0.1:$port/v1", model)
        require(planner.isValid && !planner.isRealtime)
        val interrupt = options.getString("speechInterrupt") == "true"
        val voice = voice(interrupt)
        val app = AppDirectory(context).entries().single { it.packageName in
            setOf("com.android.deskclock", "com.google.android.deskclock") }.packageName
        withPanel(ModelSession(planner, null), voice, interrupt) { device, _ ->
            verifyRecognition(expectClock = true)
            if (interrupt) {
                verifyRecognition(expectClock = false)
                assertTrue(device.wait(Until.hasObject(view("control_handle")), 3000))
                assertFalse(device.hasObject(view("screen_approve")))
                assertFalse(device.wait(Until.hasObject(By.pkg(app)), 1500))
                assertFalse(voice.isListening)
                return@withPanel
            }
            val success = context.getString(R.string.agent_done)
            val stopped = context.getString(R.string.agent_stopped)
            assertTrue("The spoken task did not complete", device.wait({
                it.hasObject(view("agent_state").text(success)) || it.hasObject(view("agent_state").text(stopped)) ||
                    it.hasObject(view("screen_approve")) || it.hasObject(view("pip_answer_text"))
            }, 60_000))
            assertFalse("This action requires a user review", device.hasObject(view("screen_approve")))
            assertEquals(success, device.findObject(view("agent_state"))?.text)
            assertEquals(app, device.currentPackageName)
            fun selected() = By.pkg(app).selected(true)
            assertTrue("The Stopwatch tab is not selected", device.hasObject(selected().desc("Stopwatch")) ||
                device.hasObject(selected().text("Stopwatch")) ||
                device.hasObject(selected().hasDescendant(By.text("Stopwatch"))) ||
                device.hasObject(selected().hasDescendant(By.desc("Stopwatch"))))
        }
    }
}

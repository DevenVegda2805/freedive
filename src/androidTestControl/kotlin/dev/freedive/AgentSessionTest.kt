package dev.freedive

import android.app.UiAutomation
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

// A controlled local response lets the test stop the real overlay during a request.
class AgentSessionTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val previous = ModelSession.current
    private val quick = context.quickNavigation
    private val config = Configurator.getInstance()
    private val flags = config.uiAutomationFlags
    private val delay = config.waitForIdleTimeout
    private lateinit var device: UiDevice
    private lateinit var service: ControlService
    private lateinit var server: ServerSocket
    private lateinit var lastRequest: JSONObject

    private fun main(block: () -> Unit) = inst.runOnMainSync(block)
    private fun view(id: String) = By.res(context.packageName, id)
    private fun visible(id: String) = checkNotNull(device.wait(Until.findObject(view(id)), 6_000)) {
        "Missing $id. Pip status ${device.findObject(view("screen_progress"))?.text}"
    }
    private fun ready(label: Int) = checkNotNull(device.wait(
        Until.findObject(view("agent_action").text(context.getString(label)).enabled(true)), 6_000
    ))

    @Before fun connect() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        config.waitForIdleTimeout = 140
        device = UiDevice.getInstance(inst)
        service = device.awaitControl()
        server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 8_000 }
        main {
            service.hide()
            ModelSession.current = ModelSession(PlannerConfig("http://127.0.0.1:${server.localPort}/v1", "test"), null)
            context.agentScreenAccess = false
            context.quickNavigation = true
        }
        device.pressHome()
        device.waitForIdle()
    }

    @After fun restore() {
        if (::server.isInitialized) {
            server.close()
            main {
                service.hide()
                ModelSession.current = previous
                context.quickNavigation = quick
            }
        }
        config.uiAutomationFlags = flags
        config.waitForIdleTimeout = delay
    }

    private fun request(goal: String, start: Boolean = true): Socket {
        if (start) main { check(service.startGoal(goal)) }
        val socket = try {
            server.accept()
        } catch (timeout: SocketTimeoutException) {
            val status = device.findObject(view("screen_progress"))?.text
            throw AssertionError("No request for $goal. Pip status $status", timeout)
        }
        return socket.apply { readGoal(goal) }
    }

    private fun Socket.readGoal(goal: String) {
        soTimeout = 5_000
        val input = getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
        val length = headers.single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
        val json = JSONObject(ByteArray(length) { input.read().toByte() }.decodeToString())
        val sent = JSONObject(json.getJSONArray("messages").getJSONObject(1).getString("content"))
        lastRequest = sent
        assertEquals(goal, sent.getString("goal"))
        if (!context.agentScreenAccess) assertFalse(sent.has("screen"))
        if (!context.agentScreenAccess) assertFalse(sent.has("namedApps"))
    }

    private fun Socket.reply(action: String) {
        val json = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":${JSONObject.quote(action)}}}]}"""
        getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$json".toByteArray())
    }

    // Launcher suggestions may arrive while the model is replying.
    private fun answerCard(goal: String, reply: String) {
        val app = lastRequest.getString("app")
        val until = SystemClock.uptimeMillis() + 6_000
        server.soTimeout = 160
        while (!device.hasObject(view("pip_answer_text")) && SystemClock.uptimeMillis() < until) {
            val next = try {
                server.accept()
            } catch (_: SocketTimeoutException) {
                continue
            }
            next.use {
                it.readGoal(goal)
                assertEquals(app, lastRequest.getString("app"))
                assertTrue(lastRequest.getString("lastResult").startsWith("The screen changed"))
                it.reply(reply)
            }
        }
        assertEquals(JSONObject(reply).getString("answer"), visible("pip_answer_text").text)
    }

    private fun Socket.lateReply() {
        try {
            reply("""{"open":"Clock"}""")
        } catch (_: IOException) {
            // Android may already have disconnected the cancelled request.
        }
    }

    private fun assertWatching(expected: Boolean) {
        main {
            val mask = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SELECTED or AccessibilityEvent.TYPE_VIEW_SCROLLED
            val types = service.serviceInfo.eventTypes
            assertEquals(if (expected) mask else 0, types and mask)
            assertTrue(types and AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED != 0)
        }
    }

    @Test fun leaveAnEditorWithTheKeyboardOpenAndVerifyHome() = device.withTypedEditor(service) { editor ->
        main { context.agentScreenAccess = true }
        editor.click()
        device.waitForIdle()
        assertTrue("The input method must be showing", service.keyboardVisible())
        val goal = "Take me out to the launcher without changing the draft"
        request(goal).use { it.reply("""{"home":true}""") }
        assertTrue("Home did not reach the launcher", device.wait(
            Until.hasObject(By.pkg(device.launcherPackageName).depth(0)), 6_000
        ))
        assertFalse(device.hasObject(view("agent_action").text(context.getString(R.string.agent_allow))))
        device.executeShellCommand("am start -W -n dev.freedive/.MainActivity")
        val restored = device.wait(Until.findObject(By.res("dev.freedive", "command")), 5_000)
        assertEquals("cat", restored?.text)
    }

    @Test fun backFromAnUnrelatedAppRequiresNoExtraTapInQuickMode() {
        main { context.agentScreenAccess = true }
        device.executeShellCommand("am start -W -a android.intent.action.MAIN -c android.intent.category.APP_CALENDAR")
        val app = device.currentPackageName
        if (app == device.launcherPackageName) {
            assumeTrue(device.executeShellCommand("pm path dev.freedive").startsWith("package:"))
            device.executeShellCommand("am start -W -n dev.freedive/.MainActivity")
        }
        device.waitForIdle()
        val goal = "Return to the previous screen"
        request(goal).use { it.reply("""{"inspect":true}""") }
        request(goal, false).use { it.reply("""{"back":true}""") }
        assertTrue("Back should leave the app", device.wait(
            Until.hasObject(By.pkg(device.launcherPackageName).depth(0)), 6_000
        ))
        assertFalse(device.hasObject(view("agent_action").text(context.getString(R.string.agent_allow))))
    }

    @Test fun screenObservationStopsOnPauseAndOnAnswer() {
        val question = "Explain this screen"
        assertWatching(false)
        main { context.agentScreenAccess = true }
        request(question).use {
            assertFalse(lastRequest.has("screen"))
            assertWatching(false)
            it.reply("""{"inspect":true}""")
        }
        request(question, start = false).use {
            assertTrue(lastRequest.has("screen"))
            assertWatching(true)
            ready(R.string.pause).click()
            ready(R.string.resume)
            assertWatching(false)
        }
        ready(R.string.resume).click()
        val reply = """{"answer":"This is your home screen."}"""
        request(question, start = false).use {
            assertWatching(true)
            it.reply(reply)
        }
        answerCard(question, reply)
        assertWatching(false)
        visible("pip_answer_close").click()
        visible("control_handle")
        assertWatching(false)
    }

    @Test fun anUnexpectedAppProposalCannotLaunchWithoutReview() {
        val home = device.currentPackageName
        main {
            context.agentScreenAccess = true
            context.agentVision = true
        }
        request("hi").use {
            assertEquals(setOf("goal"), lastRequest.keys().asSequence().toSet())
            assertWatching(false)
            it.reply("""{"open":"Clock"}""")
        }
        assertTrue(device.wait(Until.hasObject(view("screen_approve").enabled(true)), 6_000))
        assertEquals(home, device.currentPackageName)
        main { service.hide() }
        assertWatching(false)
    }

    @Test fun anImperativeCanBeAnsweredWithoutUsingThePhone() {
        val goal = "Show me a haiku about rain"
        val text = "Rain taps on the glass."
        main { context.agentScreenAccess = true }
        request(goal).use {
            it.reply("""{"answer":"$text"}""")
        }
        assertEquals(text, visible("pip_answer_text").text)
        assertEquals(setOf("goal"), lastRequest.keys().asSequence().toSet())
        assertWatching(false)
    }

    @Test fun aFragmentCanBeAnsweredOrClarifiedWithoutScreenAccess() {
        for ((goal, answer) in listOf(
            "hi" to "Hey there!",
            "three pints in cups" to "Six cups.",
            "the other one" to "Which one do you mean?",
            "Qué tal Pip" to "¡Todo bien!",
            "What is a sketch?" to "A quick, rough drawing."
        )) {
            request(goal).use {
                assertEquals(setOf("goal"), lastRequest.keys().asSequence().toSet())
                it.reply("""{"answer":"$answer"}""")
            }
            assertEquals(answer, visible("pip_answer_text").text)
            visible("pip_answer_close").click()
            visible("control_handle")
        }
    }

    @Test fun anInspectionCannotGrantItselfScreenAccess() {
        val home = device.currentPackageName
        request("the button at the top").use { it.reply("""{"inspect":true}""") }
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_needs_screen))), 6_000))
        assertWatching(false)
        assertEquals(home, device.currentPackageName)
    }

    @Test fun anUnfamiliarRequestCanAskForContextButCannotActWithoutReview() {
        val home = device.currentPackageName
        main { context.agentScreenAccess = true }
        val goal = "Hey Pip, pull up Clock"
        request(goal).use {
            assertEquals(setOf("goal"), lastRequest.keys().asSequence().toSet())
            it.reply("""{"inspect":true}""")
        }
        request(goal, start = false).use {
            assertTrue(lastRequest.has("screen"))
            it.reply("""{"open":"Clock"}""")
        }
        val approve = device.wait(Until.findObject(view("screen_approve").enabled(true)), 6_000)
        assertNotNull("Expected review. Pip status ${device.findObject(view("screen_progress"))?.text}", approve)
        assertEquals(home, device.currentPackageName)
    }

    @Test fun aQuestionCannotLaunchAnUnrequestedSearch() {
        val goal = "Why do bees dance?"
        request(goal).use { it.reply("""{"search":"GOOGLE","query":"bees"}""") }
        request(goal, start = false).use { it.reply("""{"answer":"To share directions."}""") }
        assertEquals("To share directions.", visible("pip_answer_text").text)
        assertWatching(false)
    }

    @Test fun aCompleteSearchGetsACorrectionInsteadOfAConfirmationQuestion() {
        val goal = "Look for kingfishers on YouTube"
        val home = device.currentPackageName
        request(goal).use { it.reply("""{"answer":"Which kingfisher video did you mean?"}""") }
        request(goal, start = false).use {
            assertTrue(lastRequest.has("lastResult"))
            assertFalse(lastRequest.has("screen"))
            assertFalse(device.hasObject(view("pip_answer")))
            assertFalse(device.hasObject(view("screen_approve")))
            visible("screen_cancel").click()
        }
        visible("control_handle")
        assertEquals(home, device.currentPackageName)
    }

    private val draftGoal = "Draft an email to Jo asking to move rehearsal to Friday at six"
    private val subject = "Rehearsal on Friday"
    private val body = "Hi Jo,\n\nCould we move rehearsal to Friday at six?"
    private val draft = JSONObject().put("subject", subject).put("body", body).toString()

    @Test fun aDraftUsesOnlyTheGoalAndStaysOnHomeUntilDismissed() {
        val home = device.currentPackageName
        main {
            context.agentScreenAccess = true
            context.agentVision = true
        }
        request(draftGoal).use {
            assertEquals(setOf("goal"), lastRequest.keys().asSequence().toSet())
            assertWatching(false)
            it.reply(draft)
        }
        assertEquals(subject, visible("pip_draft_subject").text)
        assertEquals(body, visible("pip_answer_text").text)
        assertTrue(visible("pip_draft_copy").isEnabled)
        visible("pip_draft_open")
        assertEquals(home, device.currentPackageName)
        visible("pip_answer_close").click()
        visible("control_handle")
        assertFalse(device.hasObject(view("pip_draft_subject")))
        assertEquals(home, device.currentPackageName)
    }

    @Test fun draftContentCannotAuthorizeAnAppOrScreenAction() {
        val home = device.currentPackageName
        main { context.agentScreenAccess = true }
        val refused = view("screen_progress").text(context.getString(R.string.agent_manual))
        for ((goal, action) in listOf(
            draftGoal to """{"open":"Clock"}""",
            draftGoal to """{"tap":1}""",
            draftGoal to """{"inspect":true}"""
        )) {
            request(goal).use { it.reply(action) }
            assertTrue(goal, device.wait(Until.hasObject(refused), 6_000))
            assertFalse(device.hasObject(view("pip_draft_subject")))
            assertEquals(home, device.currentPackageName)
            ready(R.string.close).click()
            visible("control_handle")
        }
    }

    @Test fun aSiteSearchCannotBeReplacedWithALauncherTapOrAnotherSite() {
        val home = device.currentPackageName
        main { context.agentScreenAccess = true }
        val refused = view("screen_progress").text(context.getString(R.string.agent_manual))
        for (action in listOf(
            """{"tap":1}""",
            """{"search":"GOOGLE","query":"meteor showers"}""",
            """{"search":"YOUTUBE","query":"comets"}"""
        )) {
            request("Find meteor showers on YouTube").use {
                assertEquals(setOf("goal"), lastRequest.keys().asSequence().toSet())
                it.reply(action)
            }
            assertTrue(action, device.wait(Until.hasObject(refused), 6_000))
            assertEquals(home, device.currentPackageName)
            ready(R.string.close).click()
            visible("control_handle")
        }
    }

    @Test fun explainingAnInstalledAppDoesNotLaunchIt() {
        val goal = "What does Clock do?"
        val before = device.currentPackageName
        main { context.agentScreenAccess = true }
        request(goal).use { it.reply("""{"inspect":true}""") }
        val reply = """{"answer":"It keeps time."}"""
        request(goal, start = false).use {
            assertTrue(lastRequest.has("screen"))
            it.reply(reply)
        }
        answerCard(goal, reply)
        assertEquals(before, device.currentPackageName)
    }

    @Test fun aPoliteTabRequestReachesTheNamedApp() {
        val goal = "Can you switch to the Timer tab in Clock?"
        main { context.agentScreenAccess = true }
        request(goal).use {
            assertFalse(lastRequest.has("screen"))
            it.reply("""{"open":"Clock"}""")
        }
        request(goal, start = false).use {
            assertEquals("Clock", lastRequest.optString("app"))
            assertTrue(lastRequest.has("screen"))
            it.reply("""{"blocked":true}""")
        }
    }

    @Test fun oneReplyCanNameTheAppAndItsVerifiedFinalTab() {
        val clock = checkNotNull(resolveApp("Clock", AppDirectory(context).entries()))
        val goal = "Show me the Timer tab in Clock"
        main { context.agentScreenAccess = true }
        request(goal).use { it.reply("""{"open":"Clock","target":"Timer"}""") }
        val done = view("screen_progress").text(context.getString(R.string.agent_evidence, "Timer"))
        val finished = device.wait(Until.hasObject(done), 6_000)
        assertEquals(clock.packageName, device.currentPackageName)
        // Some Clock versions expose plain buttons instead of a verifiable tab group.
        if (!finished) {
            val source = checkNotNull(service.tree.selectionSource())
            val page = checkNotNull(service.tree.agentSnapshot(source) { true }).forAgent("Clock")
            assertEquals(clock.packageName, source.packageName)
            assertTrue("A native Timer tab should finish in one reply", page.namedTarget(goal, "Timer") == null)
            request(goal, start = false).use {
                assertEquals("Clock", lastRequest.getString("app"))
                val rows = lastRequest.getJSONArray("screen")
                assertTrue((0 until rows.length()).any { rows.getJSONArray(it).getString(1).equals("Timer", true) })
                it.reply("""{"blocked":true}""")
            }
            return
        }
        val selected = By.pkg(clock.packageName).selected(true)
        assertTrue(device.hasObject(selected.desc("Timer")) ||
            device.hasObject(By.selected(true).text("Timer")) ||
            device.hasObject(By.selected(true).hasDescendant(By.text("Timer"))))
    }

    @Test fun aTargetFromTheWrongRequestIsNotTapped() {
        val goal = "Where is the stopwatch in Clock?"
        val clock = checkNotNull(resolveApp("Clock", AppDirectory(context).entries()))
        main { context.agentScreenAccess = true }
        request(goal).use { it.reply("""{"open":"Clock","target":"Alarm"}""") }
        request(goal, start = false).use {
            assertEquals("Clock", lastRequest.getString("app"))
            it.reply("""{"tap":1}""")
        }
        assertTrue(device.wait(Until.hasObject(view("screen_progress").text(context.getString(R.string.agent_manual))), 6_000))
        assertEquals(clock.packageName, device.currentPackageName)
    }

    @Test fun liveModeNeedsFreshConsentAfterRevocationOrModelChange() {
        fun session() = ModelSession(PlannerConfig("http://127.0.0.1:8080/v1", "realtime/demo"), null)
        main {
            ModelSession.current = session()
            context.agentLive = true
            assertFalse(context.agentLive)
            context.agentScreenAccess = true
            assertFalse(context.agentLive)
            context.agentLive = true
            assertTrue(context.agentLive)
            context.agentScreenAccess = false
            context.agentScreenAccess = true
            assertFalse(context.agentLive)
            context.agentLive = true
            ModelSession.current = session()
            context.agentScreenAccess = true
            assertFalse(context.agentLive)
        }
    }

    @Test fun openingAnAppAloneCannotCompleteALaterSearch() {
        val goal = "Open Clock, then search Google for leaf sheep"
        main { context.agentScreenAccess = true }
        request(goal).use {
            assertFalse(lastRequest.has("screen"))
            assertEquals(setOf("goal"), lastRequest.keys().asSequence().toSet())
            it.reply("""{"open":"Clock"}""")
        }
        request(goal, start = false).use {
            val rows = lastRequest.getJSONArray("screen")
            val item = (0 until rows.length()).map(rows::getJSONArray).first { row ->
                "selected" in row.getString(2) || row.getString(2) == "read"
            }
            it.reply(JSONObject().put("done", item.getString(1)).toString())
        }
        request(goal, start = false).use {
            assertTrue(lastRequest.optString("lastResult").contains("search"))
            it.reply("""{"blocked":true}""")
        }
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_unverified))), 6_000))
    }

    @Test fun aSelectedTabDoesNotProveAnActivityHasStarted() {
        val goal = "Open Clock, then start the stopwatch"
        main { context.agentScreenAccess = true }
        request(goal).use { it.reply("""{"open":"Clock"}""") }
        fun stopwatch(): JSONArray {
            val rows = lastRequest.getJSONArray("screen")
            val matches = (0 until rows.length()).map(rows::getJSONArray).filter {
                it.getString(1).equals("Stopwatch", true)
            }
            return matches.firstOrNull { "selected" in it.getString(2) }
                ?: checkNotNull(matches.singleOrNull { "tap" in it.getString(2) }) {
                    "Expected a stopwatch control, found ${matches.map { it.getString(2) }}"
                }
        }
        val next = request(goal, start = false)
        val row = stopwatch()
        val result = if ("selected" in row.getString(2)) next else {
            next.use { it.reply("""{"select":${row.getInt(0)}}""") }
            request(goal, start = false)
        }
        result.use {
            assertTrue("selected" in stopwatch().getString(2))
            it.reply("""{"done":"Stopwatch"}""")
        }
        request(goal, start = false).use {
            assertTrue(lastRequest.has("lastResult"))
            it.reply("""{"blocked":true}""")
        }
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_unverified))), 6_000))
    }

    @Test fun stopDiscardsAnOutstandingReply() {
        val before = device.currentPackageName
        request("Open Clock").use { request ->
            assertWatching(false)
            visible("screen_cancel").click()
            visible("control_handle")
            request.lateReply()
        }
        SystemClock.sleep(1_300)
        assertFalse(device.hasObject(view("agent_panel")))
        assertEquals(before, device.currentPackageName)
    }

    @Test fun pauseCancelsTheFirstTurnAndResumeMakesANewRequest() {
        val goal = "Open Clock"
        request(goal).use { stale ->
            ready(R.string.pause).click()
            ready(R.string.resume)
            stale.lateReply()
        }
        ready(R.string.resume).click()
        request(goal, start = false).use { it.reply("""{"blocked":true}""") }
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_declined))), 6_000))
        assertFalse(device.hasObject(By.pkg("com.google.android.deskclock")))
    }

    @Test fun previewUsesOneApprovalAndRejectsAChangedModel() {
        main { context.quickNavigation = false }
        request("Open Clock").use { it.reply("""{"open":"Clock"}""") }
        val allow = checkNotNull(device.wait(Until.findObject(view("screen_approve").enabled(true)), 6_000))
        main { ModelSession.current = previous }
        if (device.hasObject(view("screen_approve"))) allow.click()
        assertTrue(device.wait(Until.gone(view("screen_approve")), 5_000))
        assertFalse(device.hasObject(By.pkg("com.google.android.deskclock")))
    }

    @Test fun replacingTextWithTheSameLengthCancelsPendingApproval() = device.withTypedEditor(service) { editor ->
        main {
            context.agentScreenAccess = true
            context.quickNavigation = false
        }
        request("Open Clock").use { it.reply("""{"open":"Clock"}""") }
        assertTrue(device.wait(Until.hasObject(view("screen_approve").enabled(true)), 6_000))
        editor.text = "dog"
        val stopped = view("screen_progress").text(context.getString(R.string.agent_focus))
        assertTrue(device.wait(Until.hasObject(stopped), 3_000))
        assertFalse(device.hasObject(view("screen_approve")))
        assertEquals("dog", editor.text)
        assertWatching(false)
    }

    @Test fun goalOnlySessionDoesNotAcceptScreenActions() {
        request("Find my camera").use { it.reply("""{"tap":1}""") }
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_needs_screen))), 6_000))
        assertFalse(device.hasObject(view("screen_approve")))
    }

    private fun Socket.sendInk(last: Boolean) {
        val data = if (last) ",[4,3,20,65,80,65]]}" else """{"draw":[[0,3,20,35,80,35]"""
        val reason = if (last) "\"stop\"" else "null"
        val message = buildString {
            if (!last) append("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n")
            append("""data: {"choices":[{"index":0,"delta":{"content":${JSONObject.quote(data)}},"finish_reason":$reason}]}""")
            append("\n\n")
            if (last) append("data: [DONE]\n\n")
        }
        getOutputStream().write(message.toByteArray())
    }

    private fun paper() = WindowInspector.getGlobalWindowViews().filterIsInstance<PipInkView>().singleOrNull()

    private fun Socket.previewInk(): PipInkView {
        sendInk(last = false)
        var preview: PipInkView? = null
        val deadline = SystemClock.uptimeMillis() + 6_000
        while (SystemClock.uptimeMillis() < deadline) {
            main { preview = paper()?.takeIf { it.isShown && it.lines.size == 1 } }
            if (preview != null) break
            SystemClock.sleep(40)
        }
        assertFalse(device.hasObject(view("agent_action").text(context.getString(R.string.agent_save))))
        return checkNotNull(preview) { "The first stroke never appeared while the stream was open" }
    }

    @Test fun streamingInkStopsImmediatelyAndOnlyOffersSaveForACompleteDrawing() {
        val goal = "Draw two parallel lines"
        request(goal).use { socket ->
            val preview = socket.previewInk()
            visible("screen_cancel").click()
            visible("control_handle")
            main { assertFalse(preview.isAttachedToWindow) }
            try {
                socket.sendInk(last = true)
            } catch (_: IOException) {
                // Stop can close the connection before the last line.
            }
        }
        val page = request(goal).use { socket ->
            socket.previewInk().also { socket.sendInk(last = true) }
        }
        ready(R.string.agent_save)
        main {
            assertTrue(paper() === page)
            assertEquals(2, page.lines.size)
        }
    }

    @Test fun losingThePaperStopsStreamingAndDiscardsLateStrokes() {
        request("Draw two parallel lines").use { socket ->
            val paper = socket.previewInk()
            main { service.getSystemService(WindowManager::class.java).removeViewImmediate(paper) }
            val error = context.getString(R.string.agent_paper_lost)
            assertTrue(device.wait(Until.hasObject(view("screen_progress").text(error)), 6_000))
            try {
                socket.sendInk(last = true)
            } catch (_: IOException) {
                // Cancelling the request may already have closed the socket.
            }
        }
        device.waitForIdle()
        main { assertTrue(paper() == null) }
        assertFalse(device.hasObject(view("agent_action").text(context.getString(R.string.agent_save))))
    }

    @Test fun anAnswerWithoutScreenAccessCanBeMovedAndDismissed() {
        val text = "A waggle dance tells the hive where to find food."
        request("Why do bees dance?").use { it.reply("""{"answer":"$text"}""") }
        assertEquals(text, visible("pip_answer_text").text)
        assertFalse(device.hasObject(view("screen_approve")))
        val handle = visible("pip_answer_drag")
        val start = handle.visibleCenter.y
        handle.click()
        val deadline = SystemClock.uptimeMillis() + 3_000
        while (SystemClock.uptimeMillis() < deadline && visible("pip_answer_drag").visibleCenter.y == start) {
            SystemClock.sleep(40)
        }
        assertTrue(visible("pip_answer_drag").visibleCenter.y != start)
        visible("pip_answer_close").click()
        visible("control_handle")
        assertFalse(device.hasObject(view("pip_answer_text")))
    }
}

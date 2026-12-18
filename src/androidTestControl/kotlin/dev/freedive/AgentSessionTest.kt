package dev.freedive

import android.app.UiAutomation
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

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

    private fun main(block: () -> Unit) = inst.runOnMainSync(block)
    private fun view(id: String) = By.res(context.packageName, id)
    private fun visible(id: String) = checkNotNull(device.wait(Until.findObject(view(id)), 6_000)) { id }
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
        val connection = server.accept().apply { soTimeout = 5_000 }
        val input = connection.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
        val length = headers.single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
        val json = JSONObject(ByteArray(length) { input.read().toByte() }.decodeToString())
        val sent = JSONObject(json.getJSONArray("messages").getJSONObject(1).getString("content"))
        assertEquals(goal, sent.getString("goal"))
        assertFalse(sent.has("screen"))
        assertFalse(sent.has("namedApps"))
        return connection
    }

    private fun Socket.reply(action: String) {
        val json = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":${JSONObject.quote(action)}}}]}"""
        getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$json".toByteArray())
    }

    private fun Socket.lateReply() {
        try {
            reply("""{"open":"Clock"}""")
        } catch (_: IOException) {
            // Android may already have disconnected the cancelled request.
        }
    }

    @Test fun stopDiscardsAnOutstandingReply() {
        val before = device.currentPackageName
        request("Open Clock").use { request ->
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
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_needs_screen))), 6_000))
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

    @Test fun goalOnlySessionDoesNotAcceptScreenActions() {
        request("Find my camera").use { it.reply("""{"tap":1}""") }
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_needs_screen))), 6_000))
        assertFalse(device.hasObject(view("screen_approve")))
    }
}

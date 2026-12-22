package dev.freedive

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

// A controlled local response lets the test stop the real overlay during a request.
abstract class SessionFixture(private val classic: Boolean) {
    internal val inst = InstrumentationRegistry.getInstrumentation()
    internal val context = inst.targetContext
    internal val previous = ModelSession.current
    private val quick = context.quickNavigation
    private val savedPlanner = context.classicPlanner
    private val config = Configurator.getInstance()
    private val flags = config.uiAutomationFlags
    private val delay = config.waitForIdleTimeout
    internal lateinit var device: UiDevice
    internal lateinit var service: ControlService
    internal lateinit var server: ServerSocket
    internal lateinit var lastRequest: JSONObject
    internal lateinit var instructions: String

    internal fun main(block: () -> Unit) = inst.runOnMainSync(block)
    internal fun view(id: String) = By.res(context.packageName, id)
    internal fun status() = try {
        "Pip status ${device.findObject(view("screen_progress"))?.text}"
    } catch (_: androidx.test.uiautomator.StaleObjectException) {
        "Pip status changed"
    }
    internal fun visible(id: String) = checkNotNull(device.wait(Until.findObject(view(id)), 6_000)) { "Missing $id. ${status()}" }
    internal fun shows(selector: BySelector, timeout: Long = 6_000) {
        if (!device.wait(Until.hasObject(selector), timeout)) throw AssertionError("Missing $selector. ${status()}")
    }
    internal fun ready(label: Int) = checkNotNull(device.wait(
        Until.findObject(view(if (label == R.string.screen_allow) "screen_approve" else "agent_action").text(context.getString(label)).enabled(true)), 6_000
    )) { "Missing ${context.getString(label)}. Pip status ${device.findObject(view("screen_progress"))?.text}" }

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
            context.classicPlanner = classic
            context.agentScreenAccess = false
            context.quickNavigation = true
        }
        device.pressHome()
        val launcher = checkNotNull(device.launcherPackageName)
        assertTrue("Home did not take focus", waitUntil(6_000) { service.tree.sessionSource()?.packageName == launcher })
        // A review stops when the screen changes, so let the Home animation finish first.
        device.waitForIdle(3_000)
    }

    internal fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("chatPictures") != "true") return
        device.waitForIdle()
        val bitmap = inst.getUiAutomation(Configurator.getInstance().uiAutomationFlags).takeScreenshot()
        try {
            context.cacheDir.resolve("chat-$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    internal fun typedApp(): LaunchableApp {
        assumeTrue("Install the typed debug APK", device.executeShellCommand("pm path dev.freedive").startsWith("package:"))
        return context.agentDirectory().entries().single { it.packageName == "dev.freedive" }
    }

    internal fun withSearchFixture(block: () -> Unit) {
        fun enable(enabled: Boolean) {
            val target = "${inst.context.packageName}/dev.freedive.GestureTargetActivity"
            device.executeShellCommand("am start -W -f 0x10008000 -n $target --ez testSearch $enabled")
            device.pressHome()
            device.waitForIdle()
        }
        try {
            enable(true)
            check(waitUntil(3_000) { context.agentDirectory().entries().uniqueApp("Meadow Index") != null })
            main { context.agentScreenAccess = true }
            block()
        } finally {
            main { service.hide() }
            enable(false)
        }
    }

    @After fun restore() {
        if (::server.isInitialized) {
            server.close()
            main {
                service.hide()
                context.classicPlanner = savedPlanner
                ModelSession.current = previous
                context.quickNavigation = quick
            }
            context.flushControlOptions()
        }
        config.uiAutomationFlags = flags
        config.waitForIdleTimeout = delay
    }

    internal fun Socket.sendInk(last: Boolean, first: String = """{"draw":[[0,3,20,35,80,35]""") {
        val data = if (last) ",[4,3,20,65,80,65]]}" else first
        val reason = if (last) "\"stop\"" else "null"
        val message = buildString {
            if (!last) append("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n")
            append("""data: {"choices":[{"index":0,"delta":{"content":${JSONObject.quote(data)}},"finish_reason":$reason}]}""")
            append("\n\n")
            if (last) append("data: [DONE]\n\n")
        }
        getOutputStream().write(message.toByteArray())
    }

    internal fun paper() = WindowInspector.getGlobalWindowViews().filterIsInstance<PipInkView>().singleOrNull()

    internal fun request(goal: String, start: Boolean = true): Socket {
        if (start) main { check(service.startGoal(goal)) }
        // A cold launch and its screen check can outlast the first model turn.
        val deadline = SystemClock.uptimeMillis() + if (start) 8_000 else 18_000
        fun accept(): Socket {
            server.soTimeout = (deadline - SystemClock.uptimeMillis()).coerceAtLeast(1).toInt()
            return try {
                server.accept()
            } catch (timeout: SocketTimeoutException) {
                val status = device.findObject(view("screen_progress"))?.text
                throw AssertionError("No request for $goal. Pip status $status", timeout)
            }
        }
        // A frame can expire after connect but before the first byte is sent.
        val socket = accept()
        if (socket.readGoal(goal, allowEmpty = true)) return socket
        socket.close()
        return accept().apply { readGoal(goal) }
    }

    internal var receivedImage = false
    internal var picture: String? = null

    internal fun Socket.readGoal(goal: String, allowEmpty: Boolean = false): Boolean {
        soTimeout = 5_000
        val input = getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val request = input.readLine()
        if (request == null && allowEmpty) return false
        check(request != null && request.startsWith("POST ")) { "Expected an HTTP POST" }
        val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
        val length = headers.single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
        val json = JSONObject(ByteArray(length) { input.read().toByte() }.decodeToString())
        instructions = json.getJSONArray("messages").getJSONObject(0).getString("content")
        val content = json.getJSONArray("messages").getJSONObject(1)
        val parts = content.optJSONArray("content")
        receivedImage = parts != null
        picture = null
        val sent = if (parts == null) JSONObject(content.getString("content")) else {
            assertTrue(context.agentVision)
            assertEquals(2, parts.length())
            val image = parts.getJSONObject(1).getJSONObject("image_url").getString("url")
            assertTrue(image.startsWith("data:image/jpeg"))
            if (!classic) picture = image
            JSONObject(parts.getJSONObject(0).getString("text"))
        }
        lastRequest = sent
        if (InstrumentationRegistry.getArguments().getString("contextSizes") == "true") {
            fun size(vararg names: String) = names.sumOf { sent.opt(it)?.toString()?.toByteArray()?.size ?: 0 }
            val screen = size("screen", "siblings", "panesWithChildren", "ocr", "changed", "visualChange")
            val prior = size("history", "previous", "earlier", "earlierViews", "paper")
            val schema = json.optJSONArray("tools")?.toString()?.toByteArray()?.size ?: 0
            val pictureBytes = parts?.getJSONObject(1)?.getJSONObject("image_url")?.getString("url")?.length ?: 0
            Log.i("PipInput", "body=$length instructions=${instructions.toByteArray().size} tools=$schema " +
                "rows=$screen history=$prior image=$pictureBytes")
        }
        assertEquals(goal, sent.getString("goal"))
        if (!context.agentScreenAccess) assertFalse(sent.has("screen"))
        if (!context.agentScreenAccess) assertFalse(sent.has("namedApps"))
        return true
    }

    internal fun Socket.reply(action: String) {
        val json = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":${JSONObject.quote(action)}}}]}"""
        val body = json.toByteArray()
        val header = "HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        getOutputStream().write(header.toByteArray() + body)
    }

    internal fun row(label: String): JSONArray {
        val rows = lastRequest.getJSONArray("screen")
        return (0 until rows.length()).map(rows::getJSONArray).single { it.getString(1) == label }
    }
}

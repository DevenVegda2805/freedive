package dev.freedive

import android.app.Activity
import android.app.Instrumentation
import android.app.SearchManager
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ModelReviewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val previous = ModelSession.current
    private val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5_000 }
    private lateinit var host: Activity
    private val prompt get() = host.findViewById<EditText>(R.id.model_prompt)
    private val ask get() = host.findViewById<View>(R.id.model_ask)
    private val review get() = host.findViewById<TextView>(R.id.model_review)
    private val status get() = host.findViewById<TextView>(R.id.model_status).text.toString()

    @Before fun start() {
        ModelSession.current = ModelSession(PlannerConfig("http://127.0.0.1:${server.localPort}/v1", "demo"),
            TokenRates.parse("0.50", "2"))
        host = instrumentation.startActivitySync(Intent(context, ControlActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        host.awaitCommandFocus()
    }

    @After fun close() {
        server.close()
        instrumentation.runOnMainSync {
            if (::host.isInitialized) host.finish()
            ModelSession.current = previous
        }
    }

    private fun request(goal: String = "Open calendar"): Socket {
        instrumentation.runOnMainSync {
            prompt.setText(goal)
            assertTrue(ask.performClick())
            assertFalse(ask.isEnabled)
            assertFalse(review.isShown)
        }
        val socket = server.accept()
        socket.soTimeout = 5_000
        val reader = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
        val length = headers.single { it.startsWith("Content-Length:", ignoreCase = true) }
            .substringAfter(':').trim().toInt()
        val body = JSONObject(ByteArray(length) { reader.read().toByte() }.decodeToString())
        assertEquals(ModelSession.current?.config?.model, body.getString("model"))
        val sent = JSONObject(body.getJSONArray("messages").getJSONObject(1).getString("content"))
        assertEquals(goal, sent.getString("goal"))
        assertEquals(0, sent.getJSONArray("labels").length())
        return socket
    }

    private fun reply(id: String) = respond("Open calendar", """[{"open":"$id"}]""")

    private fun respond(goal: String, content: String) {
        request(goal).use { socket ->
            val body = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":${JSONObject.quote(content)}}}],"usage":{"prompt_tokens":1000,"completion_tokens":250}}"""
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$body".toByteArray())
        }
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < deadline) {
            var returned = false
            instrumentation.runOnMainSync { returned = ask.isEnabled }
            if (returned) return
            SystemClock.sleep(25)
        }
        error("No response from the model screen")
    }

    @Test fun onlyQuickSearchesLaunchWithoutConfirmationAndStopCancelsThePreview() {
        val launches = LinkedBlockingQueue<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult {
                launches.add(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        val previousQuick = context.quickNavigation
        fun search() = respond("Where can I learn about puffins?", """[{"search":"GOOGLE","query":"puffins"}]""")
        instrumentation.addMonitor(monitor)
        try {
            context.quickNavigation = false
            search()
            instrumentation.runOnMainSync { assertTrue(review.isShown) }
            assertNull(launches.poll(SEARCH_PREVIEW_MS + 250, TimeUnit.MILLISECONDS))

            context.quickNavigation = true
            search()
            instrumentation.runOnMainSync {
                assertFalse(review.isShown)
                assertTrue(status.contains("puffins"))
                host.findViewById<View>(R.id.model_stop).performClick()
            }
            assertNull(launches.poll(SEARCH_PREVIEW_MS + 250, TimeUnit.MILLISECONDS))

            // Launch last because Android pauses the host while delivering the intercepted result.
            search()
            val intent = requireNotNull(launches.poll(4, TimeUnit.SECONDS))
            assertEquals("puffins", intent.getStringExtra(SearchManager.QUERY) ?: intent.data?.getQueryParameter("q"))
        } finally {
            instrumentation.removeMonitor(monitor)
            context.quickNavigation = previousQuick
        }
    }

    @Test fun listSelectAndAskUseTheSameServerWithoutSharingAGoalDuringSetup() {
        val device = UiDevice.getInstance(instrumentation)
        fun field(id: String) = checkNotNull(device.wait(Until.findObject(By.res(context.packageName, id)), 5000)) { id }
        instrumentation.runOnMainSync { host.findViewById<View>(R.id.control_model).performClick() }
        field("model_list").click()
        server.accept().use { socket ->
            socket.soTimeout = 5000
            val reader = socket.getInputStream().bufferedReader()
            assertEquals("GET /v1/models HTTP/1.1", reader.readLine())
            val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            assertFalse(headers.any { it.startsWith("Authorization:", true) || it.startsWith("Content-Length:", true) })
            val body = """{"data":[{"id":"first"},{"id":"chosen-model"}]}"""
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$body".toByteArray())
        }
        field("model_filter").text = "chosen"
        assertTrue(device.wait(Until.gone(By.text("first")), 5000))
        checkNotNull(device.wait(Until.findObject(By.text("chosen-model")), 5000)).click()
        assertEquals("chosen-model", field("model_id").text)
        field("model_apply").click()
        field("control_model")
        host.awaitCommandFocus()
        assertEquals("chosen-model", ModelSession.current?.config?.model)
        reply("CALENDAR")
        instrumentation.runOnMainSync { assertTrue(review.isShown) }
    }

    @Test fun estimateAndReviewAreVisibleUntilAnEdit() {
        reply("CALENDAR")
        instrumentation.runOnMainSync {
            assertTrue(host.hasWindowFocus())
            assertTrue(status.contains("USD 0.001"))
            assertTrue(review.isShown)
            assertEquals(host.getString(R.string.model_open, Destination.CALENDAR.displayName(host)), review.text)
            prompt.setText("Open Files")
            assertFalse(review.isShown)
            assertTrue(status.isEmpty())
        }
    }

    @Test fun rejectMismatchedReplyAndKeepTheUsageEstimate() {
        reply("CAMERA")
        instrumentation.runOnMainSync {
            assertTrue(status.contains(host.getString(R.string.model_format)))
            assertTrue(status.contains("USD 0.001"))
            assertFalse(review.isShown)
        }
    }

    @Test fun stopAndRefusalLeaveNoActionToReview() {
        request().use {
            instrumentation.runOnMainSync {
                host.findViewById<View>(R.id.model_stop).performClick()
                assertTrue(ask.isEnabled)
                assertFalse(review.isShown)
                assertEquals(host.getString(R.string.model_cancelled), status)
            }
        }
        instrumentation.runOnMainSync {
            prompt.setText("Please do not open the calendar")
            ask.performClick()
            assertEquals(host.getString(R.string.model_refused), status)
            assertTrue(ask.isEnabled)
            assertFalse(review.isShown)
        }
    }
}

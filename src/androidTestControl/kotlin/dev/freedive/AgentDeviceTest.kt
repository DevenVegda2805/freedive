package dev.freedive

import android.app.UiAutomation
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

// Opt in only on a dedicated, empty device. The host provides a real model through adb reverse.
class AgentDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private lateinit var device: UiDevice
    private fun view(id: String) = By.res(context.packageName, id)
    private fun visible(selector: BySelector, seconds: Int = 8): UiObject2 =
        checkNotNull(device.wait(Until.findObject(selector), seconds * 1000L)) { "Missing $selector" }

    private fun field(id: String): UiObject2 {
        repeat(5) {
            device.findObject(view(id))?.let { return it }
            val page = device.findObject(By.pkg(context.packageName).clazz("android.widget.ScrollView"))
                ?: return visible(view(id))
            if (!page.scroll(Direction.DOWN, .55f)) return visible(view(id))
        }
        return visible(view(id))
    }

    private fun chooseModel() {
        val port = requireNotNull(args.getString("agentPort")?.toIntOrNull())
        require(port in 1..65535)
        val model = requireNotNull(args.getString("agentModel"))
        device.executeShellCommand("am start -W -n ${context.packageName}/dev.freedive.ControlActivity")
        visible(view("control_model")).click()
        visible(view("model_servers")).click()
        field("model_custom").click()
        visible(view("model_url")).text = "http://127.0.0.1:$port/v1"
        field("model_list").click()
        visible(By.text(model)).click()
        field("model_apply").click()
        visible(view("pip_settings")).click()
        val access = visible(view("agent_screen_access").enabled(true))
        if (!access.isChecked) access.click()
        visible(view("agent_screen_access").checked(true))
        if (args.getString("agentVision") == "true") {
            val vision = visible(view("agent_vision").enabled(true))
            if (!vision.isChecked) vision.click()
            visible(view("agent_vision").checked(true))
        }
        device.pressBack()
        visible(view("control_toggle")).click()
        visible(view("control_handle"))
    }

    private fun enterGoal(request: String) {
        device.pressHome()
        device.waitForIdle()
        visible(view("control_handle")).click()
        visible(view("screen_text").enabled(true)).text = request
    }

    private fun fromHome(request: String): String {
        enterGoal(request)
        visible(view("screen_submit").enabled(true)).click()
        val end = SystemClock.elapsedRealtime() + 150_000
        var last = ""
        while (SystemClock.elapsedRealtime() < end) {
            val answer = device.findObject(view("pip_answer_text"))?.text
            if (!answer.isNullOrBlank()) return answer
            val status = device.findObject(view("agent_state"))?.text
            val detail = device.findObject(view("screen_progress"))?.text
            val message = "$status / $detail"
            if (message != last) Log.i("AgentDeviceTest", message)
            last = message
            check(!device.hasObject(view("screen_approve"))) { "Unexpected confirmation for $request" }
            if (status == context.getString(R.string.agent_done) && !detail.isNullOrBlank()) return detail
            if (status == context.getString(R.string.agent_stopped) || status == context.getString(R.string.agent_handed_off)) {
                error(message)
            }
            SystemClock.sleep(180)
        }
        error("No completion. Last status $last")
    }

    // Measure the actual submit handler through completion without UI Automator idle waits.
    private fun timedRequest(index: Int, request: String, expected: String): Boolean {
        enterGoal(request)
        visible(view("screen_submit").enabled(true))
        fun find(id: Int) = WindowInspector.getGlobalWindowViews()
            .firstNotNullOfOrNull { it.findViewById<View>(id)?.takeIf(View::isShown) }
        fun label(id: Int) = (find(id) as? TextView)?.text?.toString()
        var start = 0L
        instrumentation.runOnMainSync {
            val button = checkNotNull(find(R.id.screen_submit))
            start = SystemClock.elapsedRealtime()
            check(button.isEnabled && button.performClick())
        }
        var first = 0L
        var last = ""
        val done = context.getString(R.string.agent_done)
        val stopped = context.getString(R.string.agent_stopped)
        val handoff = context.getString(R.string.agent_handed_off)
        val waiting = listOf(R.string.agent_starting, R.string.agent_thinking, R.string.agent_seeing,
            R.string.agent_retry, R.string.agent_wait).map { context.getString(it) }
        var passed = false
        while (SystemClock.elapsedRealtime() - start < 60_000L) {
            var ended = false
            instrumentation.runOnMainSync {
                val elapsed = SystemClock.elapsedRealtime() - start
                val status = label(R.id.agent_state)
                val detail = label(R.id.screen_progress).orEmpty()
                val reply = label(R.id.pip_answer_text)
                ended = status == done || status == stopped || status == handoff ||
                    find(R.id.screen_approve) != null || !reply.isNullOrEmpty()
                passed = status == done && detail.contains(expected, ignoreCase = true) ||
                    reply?.contains(expected, ignoreCase = true) == true
                if (status != null && detail.isNotEmpty() && last != detail) {
                    last = detail
                    if (first == 0L && !ended && detail !in waiting) first = elapsed
                }
            }
            if (ended) break
            SystemClock.sleep(16)
        }
        val elapsed = SystemClock.elapsedRealtime() - start
        // Read the receiving app separately, outside the timed interval.
        args.getString("agentTabPackage")?.let { pkg ->
            val label = Regex(Regex.escape(expected), RegexOption.IGNORE_CASE).toPattern()
            fun tab() = By.pkg(pkg).selected(true)
            passed = passed && device.currentPackageName == pkg && (
                device.hasObject(tab().desc(label)) || device.hasObject(tab().text(label)) ||
                    device.hasObject(tab().hasDescendant(By.text(label))) ||
                    device.hasObject(tab().hasDescendant(By.desc(label)))
                )
        }
        Log.i("PipTiming", "run=$index firstPreviewMs=$first totalMs=$elapsed verified=$passed")
        instrumentation.runOnMainSync { ControlService.connected?.showHandle() }
        return passed
    }

    @Test fun followARequestFromTheLauncher() {
        assumeTrue(args.getString("agentPort") != null)
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        val idle = config.waitForIdleTimeout
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        config.waitForIdleTimeout = 160
        device = UiDevice.getInstance(instrumentation)
        try {
            device.awaitControl()
            chooseModel()
            args.getString("agentTrials")?.let { trials ->
                val goals = trials.split(',').map { it.split('=', limit = 2) }
                require(goals.size in 1..30 && goals.all { it.size == 2 && it.all(String::isNotBlank) })
                val results = goals.mapIndexed { i, (goal, expected) ->
                    timedRequest(i + 1, goal.replace('_', ' '), expected.replace('_', ' '))
                }
                assertTrue("Verified ${results.count { it }}/${results.size}", results.all { it })
                return
            }
            val request = args.getString("agentGoal")?.replace('_', ' ') ?: "Take me to the stopwatch in Clock"
            val detail = fromHome(request)
            if (args.getString("agentGoal") == null) {
                visible(By.pkg("com.google.android.deskclock").textContains("Stopwatch"))
                visible(By.pkg("com.google.android.deskclock").descContains("Start"))
            } else {
                args.getString("agentExpected")?.let { expected ->
                    assertTrue(detail, detail.contains(expected.replace('_', ' '), true))
                }
            }
        } finally {
            instrumentation.runOnMainSync { ControlService.connected?.hide() }
            config.uiAutomationFlags = flags
            config.waitForIdleTimeout = idle
        }
    }
}

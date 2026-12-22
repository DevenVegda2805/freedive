package dev.freedive

import android.app.UiAutomation
import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assume.assumeTrue
import org.junit.Test

// Report app-process work while a disposable window stays still. No network or model calls.
class ObservationCostTest {
    @Test fun namedControls() {
        val options = InstrumentationRegistry.getArguments()
        assumeTrue(options.getString("observationCost") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val rows = (1..AGENT_MAX_ITEMS).map { index ->
            ControlTarget("Collection $index", ControlNode("0.$index", index, "View", null, null),
                10, index * 24, 610, index * 24 + 24, clickable = true)
        }
        val screen = ControlScreen("example.local", 1, rows).forAgent("Archive")
        val task = AgentProgress("Tap Collection ${rows.size}")
        val times = LongArray(60)
        repeat(times.size + 10) { i ->
            inst.runOnMainSync {
                val started = SystemClock.elapsedRealtimeNanos()
                check(task.acceptsButton(screen, rows.last(), hold = false))
                check(!task.acceptsButton(screen, rows.first(), hold = false))
                if (i >= 10) times[i - 10] = SystemClock.elapsedRealtimeNanos() - started
            }
        }
        times.sort()
        Log.i("PipTiming", "labelPairs=${times.size} rows=${rows.size} " +
            "p50us=${times[29] / 1000} p95us=${times[56] / 1000} maxUs=${times.last() / 1000}")
    }

    @Test fun stationaryWindow() {
        val options = InstrumentationRegistry.getArguments()
        assumeTrue(options.getString("observationCost") == "true" && Build.VERSION.SDK_INT >= 34)
        val inst = InstrumentationRegistry.getInstrumentation()
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val prior = ModelSession.current
        var feed: LiveFeed? = null
        fun allocated() = checkNotNull(Debug.getRuntimeStat("art.gc.bytes-allocated")).toLong()
        try {
            val device = UiDevice.getInstance(inst)
            check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
            val service = device.awaitControl()
            inst.runOnMainSync { service.hide() }
            val fixture = "${inst.context.packageName}/dev.freedive.GestureTargetActivity"
            device.executeShellCommand("am start -W -S -n $fixture --es row Ochre")
            val origin = device.awaitFixtureSource(service.tree)
            check(service.tree.agentSnapshot(origin) { true }?.visionSafe == true)
            val lost = AtomicBoolean()
            val model = ModelSession(PlannerConfig("http://127.0.0.1:8080/v1", "vision"), null)
            inst.runOnMainSync {
                ModelSession.current = model
                service.agentScreenAccess = true
                service.agentVision = true
                feed = LiveFeed(service, model, null, { lost.set(true) }, task = true)
                feed!!.follow(origin.windowId)
            }
            SystemClock.sleep(5000)
            repeat(12) { index ->
                check(!lost.get() && service.tree.sessionSource() == origin)
                val start = SystemClock.elapsedRealtime()
                val cpu = Process.getElapsedCpuTime()
                val bytes = allocated()
                SystemClock.sleep(15_000)
                val delta = allocated() - bytes
                val used = Process.getElapsedCpuTime() - cpu
                val duration = SystemClock.elapsedRealtime() - start
                check(!lost.get() && service.tree.sessionSource() == origin)
                Log.i("PipCost", "sample=${index + 1} start=$start ms=$duration cpuMs=$used bytes=$delta")
            }
        } finally {
            inst.runOnMainSync {
                feed?.close()
                ModelSession.current = prior
            }
            config.uiAutomationFlags = flags
        }
    }
}

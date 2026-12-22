package dev.freedive

import android.app.UiAutomation
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaRouter
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

// Opt in only on a disposable emulator. Loop silence and restore its media level.
class MediaPlaybackTest {
    @Test fun stopExternalAdjustmentAndOneStepInEachMode() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticMedia") == "true")
        checkEmulator()
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        val delay = config.waitForIdleTimeout
        val old = ModelSession.current
        val quick = context.quickNavigation
        val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(16_000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(32_000).build()
        var initial: Int? = null
        var route: MediaRouter.RouteInfo? = null
        try {
            config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
            config.waitForIdleTimeout = 120
            val device = UiDevice.getInstance(inst)
            val service = device.awaitControl()
            device.pressHome()
            device.waitForIdle()
            assertEquals(32_000, track.write(ByteArray(32_000), 0, 32_000))
            assertEquals(AudioTrack.SUCCESS, track.setLoopPoints(0, 16_000, -1))
            track.play()
            fun level(): MediaLevel? {
                var result: MediaLevel? = null
                inst.runOnMainSync { result = MediaLevel.current(context) }
                return result
            }
            inst.runOnMainSync {
                service.hide()
                ModelSession.current = ModelSession(PlannerConfig("http://127.0.0.1:1/v1", "fixture"), null)
                context.quickNavigation = false
                route = context.getSystemService(MediaRouter::class.java).getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
                initial = route?.volume
            }
            val start = requireNotNull(initial)
            require(start >= 2)
            assertTrue("Missing an active adjustable local output", device.wait({ level()?.index == start }, 4000))
            fun view(id: String) = By.res(context.packageName, id)
            fun review() {
                inst.runOnMainSync { check(service.startGoal("Lower media volume a little")) }
                assertTrue(device.wait(Until.hasObject(view("screen_approve").enabled(true)), 4000))
                assertEquals(start, level()?.index)
                assertTrue(device.findObject(view("screen_progress")).text.contains("$start → ${start - 1}"))
            }
            fun click(name: String) = checkNotNull(device.findObject(view(name))).click()
            review()
            click("screen_cancel")
            assertTrue(device.wait(Until.gone(view("screen_approve")), 3000))
            assertEquals(start, level()?.index)
            review()
            inst.runOnMainSync { route?.requestUpdateVolume(-1) }
            assertTrue(device.wait({ level()?.index == start - 1 }, 3000))
            click("screen_approve")
            assertTrue(device.wait(Until.hasObject(view("agent_state").text(context.getString(R.string.agent_stopped))), 3000))
            assertEquals(start - 1, level()?.index)
            inst.runOnMainSync { route?.requestUpdateVolume(1) }
            assertTrue(device.wait({ level()?.index == start }, 3000))
            review()
            click("screen_approve")
            assertTrue(device.wait(Until.hasObject(view("agent_state").text(context.getString(R.string.agent_done))), 4000))
            assertFalse(device.hasObject(view("screen_approve")))
            assertEquals(start - 1, level()?.index)
            inst.runOnMainSync {
                service.hide()
                context.quickNavigation = true
                check(service.startGoal("Raise media volume one step"))
            }
            assertTrue(device.wait(Until.hasObject(view("agent_state").text(context.getString(R.string.agent_done))), 4000))
            assertFalse(device.hasObject(view("screen_approve")))
            assertEquals(start, level()?.index)
        } finally {
            inst.runOnMainSync {
                ControlService.connected?.hide()
                if (initial != null && route?.volume == requireNotNull(initial) - 1) route?.requestUpdateVolume(1)
                context.quickNavigation = quick
                ModelSession.current = old
            }
            track.release()
            config.uiAutomationFlags = flags
            config.waitForIdleTimeout = delay
            context.flushControlOptions()
        }
    }
}

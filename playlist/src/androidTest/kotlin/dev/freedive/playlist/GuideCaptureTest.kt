package dev.freedive.playlist

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.view.ViewTreeObserver
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class GuideCaptureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.uiAutomation
    private val assistant = "dev.freedive.assistant"

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }

    private fun windows() = automation.windows.mapNotNull { it.root?.packageName?.toString() }

    @Test fun switchingDuringCaptureDiscardsThePlaylistSnapshot() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("playlist") == "true")
        check(shell("getprop ro.boot.qemu") == "1")
        check(shell("settings get secure voice_interaction_service").startsWith("$assistant/"))
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext,
            PlaylistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val app = activity.application
        val focused = CountDownLatch(1)
        val onFocus = ViewTreeObserver.OnWindowFocusChangeListener { if (it) focused.countDown() }
        val lifecycle = ActivityLifecycleMonitorRegistry.getInstance()
        val stopped = CountDownLatch(1)
        val onStop = ActivityLifecycleCallback { source, stage ->
            if (source === activity && stage == Stage.STOPPED) stopped.countDown()
        }
        val captured = CountDownLatch(1)
        val listener = Application.OnProvideAssistDataListener { source, _ ->
            if (source === activity && captured.count > 0) {
                // Queue onPause before Android can ask Playlists for direct actions.
                source.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                captured.countDown()
            }
        }
        val info = checkNotNull(automation.serviceInfo)
        val original = info.flags
        try {
            info.flags = original or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo = info
            instrumentation.runOnMainSync {
                activity.window.decorView.viewTreeObserver.addOnWindowFocusChangeListener(onFocus)
                if (activity.hasWindowFocus()) focused.countDown()
            }
            assertTrue("Playlists never received focus", focused.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                check(activity.hasWindowFocus()) { "Playlists lost focus before invoking Assist" }
                lifecycle.addLifecycleCallback(onStop)
                app.registerOnProvideAssistDataListener(listener)
                check(activity.showAssist(Bundle.EMPTY)) { "Android refused the focused Assist request" }
            }
            assertTrue("No Playlists assist capture", captured.await(5, TimeUnit.SECONDS))
            assertTrue("Playlists never stopped after launching Settings", stopped.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            automation.waitForIdle(1000, 6000)
            val visible = windows()
            assertFalse("The guide stayed over the new screen", assistant in visible)
            assertTrue("Settings never reached the foreground", "com.android.settings" in visible)
        } finally {
            instrumentation.runOnMainSync {
                activity.window.decorView.viewTreeObserver.removeOnWindowFocusChangeListener(onFocus)
                app.unregisterOnProvideAssistDataListener(listener)
                lifecycle.removeLifecycleCallback(onStop)
            }
            if (assistant in windows()) shell("input keyevent BACK")
            if ("com.android.settings" in windows()) shell("input keyevent BACK")
            info.flags = original
            automation.serviceInfo = info
            instrumentation.runOnMainSync { activity.finishAndRemoveTask() }
        }
    }
}

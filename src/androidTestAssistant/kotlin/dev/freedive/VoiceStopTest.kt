package dev.freedive

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.MonitoringInstrumentation
import androidx.test.runner.intercepting.SingleActivityFactory
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VoiceStopTest {
    private class Input : VoiceInput {
        lateinit var events: VoiceInput.Listener
        var language: String? = null
        var cancellations = 0
        var releases = 0

        override fun listen(listener: VoiceInput.Listener, languageTag: String?) {
            events = listener
            language = languageTag
        }

        override fun cancel() {
            cancellations++
            events.result("Open camera")
        }

        override fun destroy() {
            releases++
        }

        fun deliverLateResult() {
            assertEquals(1, cancellations)
            assertEquals(1, releases)
            events.partial("Open")
            events.result("Open camera")
            events.timeout()
        }
    }

    private val instrumentation = InstrumentationRegistry.getInstrumentation() as MonitoringInstrumentation
    private val context = instrumentation.targetContext
    private val previous = VoicePreference.language
    private lateinit var activity: MainActivity
    private lateinit var latest: Input
    private val command get() = activity.findViewById<EditText>(R.id.command)
    private val status get() = activity.findViewById<TextView>(R.id.status).text.toString()
    private val confirm get() = activity.findViewById<View>(R.id.confirm)

    @Before fun launch() {
        // The substitute lives only in the test process. Android grants no permission.
        val factory = object : SingleActivityFactory<MainActivity>(MainActivity::class.java) {
            override fun create(intent: Intent) = object : MainActivity() {
                override val voice by lazy { LocalVoice(this::getString) { Input().also { latest = it } } }

                override fun checkSelfPermission(permission: String): Int =
                    if (permission == Manifest.permission.RECORD_AUDIO) PackageManager.PERMISSION_GRANTED
                    else super.checkSelfPermission(permission)
            }
        }
        instrumentation.interceptActivityUsing(factory)
        try {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            activity = instrumentation.startActivitySync(intent) as MainActivity
        } finally {
            instrumentation.useDefaultInterceptingActivityFactory()
        }
        instrumentation.waitForIdleSync()
    }

    @After fun close() = instrumentation.runOnMainSync {
        VoicePreference.language = previous
        if (::activity.isInitialized) activity.finish()
    }

    private fun tap(id: Int) {
        assertTrue(activity.findViewById<View>(id).performClick())
    }

    @Test fun stopDiscardsAPartialAndBothQueuedAndLateResults() {
        instrumentation.runOnMainSync {
            command.setText("Open Tide")
            tap(R.id.preview)
            assertTrue(confirm.isEnabled)
            tap(R.id.speak)
            latest.events.partial("Open Reef")
            assertEquals("Open Reef", status)
            assertFalse(confirm.isEnabled)
        }
        val device = UiDevice.getInstance(instrumentation)
        checkNotNull(device.wait(Until.findObject(By.res(context.packageName, "stop")), 3000)).click()
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.stopped))), 3000))
        instrumentation.runOnMainSync {
            latest.deliverLateResult()
            assertEquals("Open Tide", command.text.toString())
            assertEquals(context.getString(R.string.stopped), status)
            assertFalse(confirm.isEnabled)
        }
    }

    @Test fun finalTranscriptAloneCanPreviewAndNeverConfirms() = instrumentation.runOnMainSync {
        VoicePreference.language = SpeechLanguage.MANDARIN
        tap(R.id.speak)
        assertEquals("zh-CN", latest.language)
        latest.events.result("珊瑚礁在哪里？")
        assertEquals(context.getString(R.string.found, "Reef"), status)
        assertFalse(confirm.isEnabled)
        val first = latest
        tap(R.id.speak)
        first.deliverLateResult()
        assertEquals(context.getString(R.string.voice_listening), status)
        latest.events.partial("打开它")
        assertFalse(confirm.isEnabled)
        latest.events.result("打开它")
        latest.deliverLateResult()
        assertEquals("打开它", command.text.toString())
        assertEquals(context.getString(R.string.open_question, "Reef"), status)
        assertTrue(confirm.isEnabled)
        assertFalse(activity.findViewById<View>(R.id.detail).isShown)
    }

    @Test fun typingAndStartingANewUtteranceBothRetireTheOldListener() = instrumentation.runOnMainSync {
        tap(R.id.speak)
        val first = latest
        tap(R.id.speak)
        first.deliverLateResult()
        assertEquals(context.getString(R.string.voice_listening), status)
        command.setText("Open Reef")
        latest.deliverLateResult()
        assertEquals("Open Reef", command.text.toString())
        assertEquals(context.getString(R.string.preview_first), status)
        assertFalse(confirm.isEnabled)
    }

    @Test fun timeoutClearsTheHintBeforeTheNextSpokenFollowUp() = instrumentation.runOnMainSync {
        tap(R.id.speak)
        latest.events.result("Where is Tide?")
        assertEquals(context.getString(R.string.found, "Tide"), status)
        tap(R.id.speak)
        latest.events.partial("Open it")
        latest.events.timeout()
        latest.deliverLateResult()
        assertEquals(context.getString(R.string.voice_error_timeout), status)
        tap(R.id.speak)
        latest.events.result("Open it")
        assertEquals(context.getString(R.string.find_first), status)
        assertFalse(confirm.isEnabled)
    }

    @Test fun goingHomeDiscardsTheUtterance() {
        instrumentation.runOnMainSync { tap(R.id.speak) }
        val device = UiDevice.getInstance(instrumentation)
        assertTrue(device.pressHome())
        assertTrue(device.wait(Until.gone(By.res(context.packageName, "command")), 5000))
        instrumentation.runOnMainSync {
            latest.deliverLateResult()
            assertEquals(context.getString(R.string.paused), status)
            assertFalse(confirm.isEnabled)
        }
    }
}

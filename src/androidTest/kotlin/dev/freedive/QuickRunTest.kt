package dev.freedive

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun Activity.awaitCommandFocus() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val deadline = SystemClock.uptimeMillis() + 5_000
    var focused = false
    while (SystemClock.uptimeMillis() < deadline) {
        instrumentation.runOnMainSync { focused = hasWindowFocus() }
        if (focused) return
        SystemClock.sleep(20)
    }
    throw AssertionError("Command screen did not get window focus")
}

internal fun Activity.usePreviewMode() {
    awaitCommandFocus()
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        findViewById<CheckBox>(R.id.quick_run).isChecked = false
    }
}

class QuickRunTest {
    @Test fun directTimerStillReviewsReplacementAndSharedData() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val host = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            host.awaitCommandFocus()
            instrumentation.runOnMainSync {
                val quick = host.findViewById<CheckBox>(R.id.quick_run)
                assertEquals(context.packageName == "dev.freedive.control", quick.isChecked)
                val input = host.findViewById<EditText>(R.id.command)
                val run = host.findViewById<TextView>(R.id.preview)
                val timer = host.findViewById<View>(R.id.timer_status)
                val confirm = host.findViewById<View>(R.id.confirm)
                val status = host.findViewById<TextView>(R.id.status)
                quick.isChecked = false
                input.setText("Timer 3 minutes")
                run.performClick()
                assertTrue(confirm.isEnabled)
                assertFalse(timer.isShown)
                quick.isChecked = true
                assertEquals(context.getString(R.string.run_request), run.text.toString())
                assertFalse(confirm.isEnabled)
                assertFalse(timer.isShown)
                run.performClick()
                assertEquals(context.getString(R.string.timer_started), status.text.toString())
                assertTrue(timer.isShown)
                assertFalse(confirm.isEnabled)
                input.setText("Timer 6 minutes")
                run.performClick()
                assertTrue(confirm.isEnabled)
                host.findViewById<View>(R.id.stop).performClick()
                assertFalse(timer.isShown)
                assertFalse(confirm.isEnabled)
                input.setText("Where is Reef?")
                assertEquals(context.getString(R.string.draft_match, "Reef", run.text), status.text.toString())
                assertFalse(confirm.isEnabled)
                input.setText("Open it")
                run.performClick()
                assertEquals(context.getString(R.string.find_first), status.text.toString())
                assertFalse(confirm.isEnabled)
                input.setText("Search maps for Tide Park")
                run.performClick()
                assertTrue(confirm.isEnabled)
                input.setText("Search maps for Tide Park forget it thank you")
                run.performClick()
                assertFalse(confirm.isEnabled)
            }
        } finally {
            instrumentation.runOnMainSync { host.finish() }
        }
    }
}

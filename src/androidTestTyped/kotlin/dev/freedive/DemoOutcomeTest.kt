package dev.freedive

import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DemoOutcomeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var activity: MainActivity

    @Before fun launch() {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity = instrumentation.startActivitySync(intent) as MainActivity
        instrumentation.waitForIdleSync()
    }

    @After fun close() {
        instrumentation.runOnMainSync { activity.finish() }
    }

    private fun verifyAfterChange(expected: Int, change: (TextView) -> Unit) {
        instrumentation.runOnMainSync {
            activity.findViewById<EditText>(R.id.command).setText("Open Tide")
            activity.findViewById<View>(R.id.preview).performClick()
            val confirm = activity.findViewById<View>(R.id.confirm)
            assertTrue(confirm.isEnabled)
            confirm.performClick()
            assertFalse(confirm.isEnabled)
            // Change what will actually be shown before the next frame.
            change(activity.findViewById(R.id.detail))
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val status = activity.findViewById<TextView>(R.id.status)
            assertEquals(activity.getString(expected), status.text.toString())
            assertFalse(activity.findViewById<View>(R.id.confirm).isEnabled)
        }
    }

    @Test fun sameLabelWithWrongDetailFails() = verifyAfterChange(R.string.detail_failed) {
        it.text = "Tide · Sheltered lagoon"
    }

    @Test fun invisibleTextFails() = verifyAfterChange(R.string.detail_failed) { it.alpha = 0f }

    @Test fun removedDetailFails() = verifyAfterChange(R.string.detail_failed) {
        it.visibility = View.GONE
    }

    @Test fun stoppingBeforeDrawDoesNotPublishASuccess() = verifyAfterChange(R.string.stopped) {
        activity.findViewById<View>(R.id.stop).performClick()
    }
}

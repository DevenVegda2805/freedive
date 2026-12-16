package dev.freedive

import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversionUiTest {
    @Test fun numericAnswersRevokeApprovalAndNeverOfferAnAction() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = instrumentation.startActivitySync(intent)
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val command = activity.findViewById<EditText>(R.id.command)
                val previewButton = activity.findViewById<View>(R.id.preview)
                val confirm = activity.findViewById<View>(R.id.confirm)
                val status = activity.findViewById<TextView>(R.id.status)

                fun preview(request: String) {
                    command.setText(request)
                    assertFalse(request, confirm.isEnabled)
                    assertTrue(previewButton.isShown && previewButton.isEnabled)
                    assertTrue(previewButton.performClick())
                }

                fun checkAnswer(request: String, expected: String) {
                    preview("Open Tide")
                    assertTrue(confirm.isShown && confirm.isEnabled)
                    preview(request)
                    assertTrue(status.isShown)
                    assertEquals(request, expected, status.text.toString())
                    assertTrue(confirm.isShown)
                    assertFalse(request, confirm.isEnabled)
                    assertFalse(activity.findViewById<View>(R.id.suggestion).isShown)
                    assertFalse(activity.findViewById<View>(R.id.detail).isShown)
                }

                checkAnswer("5 miles to km", "5 mi = 8.04672 km")
                checkAnswer("72华氏度转摄氏度", "72 °F ≈ 22.2222 °C")
                checkAnswer("What is 18 times 4?", "18 × 4 = 72")
                checkAnswer("80的15%是多少？", "15% × 80 = 12")
                checkAnswer("一除以三", "1 ÷ 3 ≈ 0.333333333333")
                checkAnswer("1 / 0", activity.getString(R.string.no_match))
                checkAnswer("1 + 1 then open camera", activity.getString(R.string.no_match))
                checkAnswer("5 miles to widgets", activity.getString(R.string.no_match))
                checkAnswer("5公斤转公里", activity.getString(R.string.no_match))
                checkAnswer("2026 / 12 / 16", activity.getString(R.string.no_match))
                checkAnswer("2026/12/16 / 2", activity.getString(R.string.no_match))
                checkAnswer("What is 1000 / 50 / 2?", "1000 ÷ 50 ÷ 2 = 10")
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}

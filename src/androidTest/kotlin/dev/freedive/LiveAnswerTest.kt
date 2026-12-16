package dev.freedive

import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.SuperscriptSpan
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveAnswerTest {
    @Test fun editingAnswersOnlyLocalMathAndRevokesPreviousInstructions() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val host = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val input = host.findViewById<EditText>(R.id.command)
                val preview = host.findViewById<View>(R.id.preview)
                val confirm = host.findViewById<View>(R.id.confirm)
                val status = host.findViewById<TextView>(R.id.status)
                val waiting = host.getString(R.string.preview_first)
                fun edit(question: CharSequence, expected: String) {
                    input.setText(question)
                    assertEquals(question.toString(), expected, status.text.toString())
                    assertFalse(confirm.isEnabled)
                    assertFalse(host.findViewById<View>(R.id.suggestion).isShown)
                }

                input.setText("Open camera")
                preview.performClick()
                assertTrue(confirm.isEnabled)
                edit("18 ×", waiting)
                input.append(" 4")
                assertEquals("18 × 4 = 72", status.text.toString())
                assertFalse(confirm.isEnabled)
                edit("18 × 4 then open Camera", waiting)
                edit("What is 15% of 80?", "15% × 80 = 12")
                edit("1 / 0", waiting)
                edit("Time in Tokyo", waiting)
                edit("Battery", waiting)
                edit("Open Tide", waiting)
                edit(SpannableString("10−2").apply {
                    setSpan(SuperscriptSpan(), 2, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }, waiting)
                edit(SpannableString("十八乘以四").apply {
                    setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }, "18 × 4 = 72")
                input.setText("Where is Tide?")
                preview.performClick()
                edit("１．５小时等于多少分钟？", "1.5 h = 90 min")
                edit("Open it", waiting)
                preview.performClick()
                assertEquals(host.getString(R.string.find_first), status.text.toString())
                assertFalse(confirm.isEnabled)
            }
        } finally {
            instrumentation.runOnMainSync { host.finishAndRemoveTask() }
        }
    }
}

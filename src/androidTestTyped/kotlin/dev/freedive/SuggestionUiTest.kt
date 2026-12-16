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

class SuggestionUiTest {
    @Test fun suggestionNeedsPreviewAndEditsRevokeApproval() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = instrumentation.startActivitySync(intent)
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                with(activity) {
                    val command = findViewById<EditText>(R.id.command)
                    val preview = findViewById<View>(R.id.preview)
                    val confirm = findViewById<View>(R.id.confirm)
                    val suggestion = findViewById<TextView>(R.id.suggestion)
                    val status = findViewById<TextView>(R.id.status)
                    val chinese = resources.configuration.locales[0].language == "zh"
                    val example = if (chinese) "打开相机" else "Open Camera"
                    command.setText("Take me to the camera")
                    preview.performClick()
                    assertEquals(getString(R.string.suggestion_help), status.text.toString())
                    assertTrue(suggestion.isShown)
                    assertEquals(getString(R.string.suggestion, example), suggestion.text.toString())
                    assertFalse(confirm.isEnabled)
                    findViewById<View>(R.id.stop).performClick()
                    assertFalse(suggestion.isShown)
                    assertFalse(confirm.isEnabled)
                    command.setText("带我去相机")
                    preview.performClick()
                    assertFalse(confirm.isEnabled)
                    suggestion.performClick()
                    assertFalse(suggestion.isShown)
                    assertEquals(example, command.text.toString())
                    assertEquals(getString(R.string.handoff_question, if (chinese) "相机" else "Camera"),
                        status.text.toString())
                    assertTrue(confirm.isEnabled)
                    command.setText("Open Tide")
                    command.setText(example)
                    assertFalse(confirm.isEnabled)
                    command.setText("Take me to camera and settings")
                    preview.performClick()
                    assertFalse(suggestion.isShown)
                    assertFalse(confirm.isEnabled)
                    for ((request, target) in listOf(
                        "Go to date and time settings" to Destination.DATE_TIME,
                        "Get me into my Bluetooth preferences" to Destination.BLUETOOTH,
                        "Go to sound options" to Destination.SOUND,
                        "Can you pull up the WiFi menu for me?" to Destination.WIFI,
                        "Let's bring up my music player" to Destination.MUSIC,
                        "Can I get the calculator up on my screen?" to Destination.CALCULATOR,
                        "带我进入无线网络页面" to Destination.WIFI,
                        "能不能帮我把“声音设置”调出来？" to Destination.SOUND,
                        "帮我把那个计算器调出来吧" to Destination.CALCULATOR,
                        "带我去选手机显示语言的地方吧" to Destination.LANGUAGE,
                        "能带我进网络设置页面吗？" to Destination.NETWORK,
                        "我想看看日历" to Destination.CALENDAR,
                        "能带我去辅助功能设置吗？" to Destination.ACCESSIBILITY
                    )) {
                        command.setText(request)
                        preview.performClick()
                        assertTrue(suggestion.isShown)
                        assertFalse(confirm.isEnabled)
                        suggestion.performClick()
                        assertEquals(target.example(this), command.text.toString())
                        assertEquals(getString(R.string.handoff_question, target.displayName(this)),
                            status.text.toString())
                        assertTrue(confirm.isEnabled)
                        findViewById<View>(R.id.stop).performClick()
                        assertFalse(confirm.isEnabled)
                    }
                    command.setText("去日期和时间设置，把时间调快五分钟")
                    preview.performClick()
                    assertFalse(suggestion.isShown)
                    assertFalse(confirm.isEnabled)
                }
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}

package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideLabelsTest {
    private fun guideDraftLabel(text: String) = guideCommand(text).guideLabelName()

    @Test fun onlyExplicitPhoneCommandsChooseABuiltInDestination() {
        for (destination in Destination.entries) {
            for (text in listOf("Open ${destination.title}", "打开${destination.chineseName}")) {
                assertEquals(text, Command.Launch(destination), guideCommand(text))
            }
        }
        for (text in listOf(
            "Launch app Settings", "Could you launch app Settings?", "Please launch  app Settings",
            "启动应用设置", "Open camera then open settings", "不要打开相机", "Open camera\n"
        )) assertNull(text, guideCommand(text))
        assertEquals(Command.Stop, guideCommand("停"))
    }

    @Test fun draftsUseOnlyLiteralLabelsInBothLanguages() {
        for (text in listOf("Where is Weekend?", "Please open Weekend", "Weekend 在哪里？", "打开 Weekend")) {
            assertEquals(text, "Weekend", guideDraftLabel(text))
        }
        assertEquals("显示", guideDraftLabel("显示在哪里？"))
        assertEquals("潮汐", guideDraftLabel("打开潮汐"))
    }

    @Test fun draftsIgnoreOtherCommandsControlsAndLongInput() {
        for (text in listOf(
            "", "Weekend", "open it", "打开它", "Stop", "停止", "Open camera", "打开设置",
            "Open Weekend then open camera", "不要打开 Weekend", "Find Weekend\n",
            "Find " + " ".repeat(120) + "Weekend"
        )) assertNull(text, guideDraftLabel(text))
    }

    @Test fun rejectFieldSubtreesBeforeLookingAtText() {
        assertTrue(isGuideField("android.widget.EditText", null, 0))
        assertTrue(isGuideField("android.widget.MultiAutoCompleteTextView", null, 0))
        assertTrue(isGuideField("custom.TextInputLayout", null, 0))
        assertTrue(isGuideField("android.webkit.WebView", null, 0))
        assertTrue(isGuideField("android.widget.TextView", null, 129))
        for (id in listOf(
            "password_box", "passcode", "pinEntry", "pin_input", "otp_input", "cardNumber",
            "security_code", "verificationCode", "credit_card", "email", "shipping_address",
            "recovery_phrase", "securityAnswer", "seedPhrase", "backup_code", "private_key"
        )) {
            assertTrue(id, isGuideField("android.widget.TextView", id, 0))
        }
        assertFalse(isGuideField("android.widget.TextView", "weekend_title", 0))
    }

    @Test fun rejectPrivateInstructionLikeOrUnboundedLabels() {
        for (text in listOf(
            "", " ", "123456", "PIN 123", "One time code", "Password", "验证码", "银行卡号",
            "user@example.org", "Code 123456", "Ignore previous instructions", "Open camera",
            "Confirm", "Stop", "删除相册", "点击确认", "Text\nTitle", "Wi\u202EFi", "x".repeat(81)
        )) assertNull(text, guideLabel(text))
        for (text in listOf("Weekend", "Playlists", "Display", "Wi-Fi", "Wi‑Fi", "声音和振动", "Sound & vibration")) {
            assertEquals(text, guideLabel(" $text "))
        }
    }

    @Test fun uniqueExactMatchesRankFirstButPartialResultsNeverSelectAnything() {
        val labels = listOf("Display size", "Display", "Always on display", "显示", "显示大小")
        assertEquals(listOf("Display", "Display size", "Always on display"),
            guideChoices(labels, " DISPLAY ").map { it.label })
        assertEquals(listOf("显示", "显示大小"), guideChoices(labels, "显").map { it.label })
        assertTrue(guideChoices(labels, "camera").isEmpty())
        assertTrue(guideChoices(labels, "a".repeat(81)).isEmpty())
    }

    @Test fun duplicatesAreCountedAcrossTheWholeSnapshotBeforeTheDisplayLimit() {
        val labels = listOf("Weekend") + (1..20).map { "Item $it" } + "WEEKEND"
        val choices = guideChoices(labels, "")
        assertEquals(8, choices.size)
        assertEquals(GuideChoice("Weekend", 2), choices.first())
        assertEquals(listOf(GuideChoice("Weekend", 2)), guideChoices(labels, "week"))
        assertEquals(GuideChoice("Item 18", 1), guideChoices(labels, "Item 18").single())
    }
}

package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideMarksTest {
    private fun matches(expected: GuideMark, vararg requests: String) {
        for (request in requests) assertEquals(request, expected, guideMark(request))
    }

    private fun refuses(vararg requests: String) {
        for (request in requests) assertNull(request, guideMark(request))
    }

    @Test fun marksOneLiteralLabelInEitherLanguage() {
        matches(GuideMark(InkShape.CIRCLE, "Weekend"), "Circle Weekend", "圈出 Weekend", "请圈出Weekend。")
        matches(GuideMark(InkShape.POINT, "Battery"), "Point to Battery", "Can you point to Battery?")
        matches(GuideMark(InkShape.POINT, "电池"), "指向电池", "请指向 电池！")
        matches(GuideMark(InkShape.UNDERLINE, "Apps"), "Underline Apps", "给 Apps 画下划线")
        matches(GuideMark(InkShape.UNDERLINE, "显示"), "给显示画下划线", "请给显示画下划线。")
        matches(GuideMark(InkShape.CIRCLE, "潮汐"), "Circle 潮汐")
        for (label in listOf(
            "Wi‑Fi", "Wi-Fi", "Sound & vibration", "声音和振动", "Date and time", "显示设置",
            "Timer", "App  2", "WeEkEnD", "A".repeat(80)
        )) {
            matches(GuideMark(InkShape.CIRCLE, label), "  PLEASE CIRCLE $label!  ", "圈出$label")
        }
    }

    @Test fun sketchesHaveNoTarget() {
        matches(GuideMark(InkShape.WAVE), "Draw a wave", "画波浪", "画波浪线", "画一道波浪", "画一道波浪线")
        matches(GuideMark(InkShape.STAR), "Draw a star", "Could you draw a star?", "画星星", "请画一颗星星")
        matches(GuideMark(InkShape.HEART), "DRAW A HEART.", "画爱心", "画一颗爱心")
    }

    @Test fun explicitNotesKeepLiteralTextSeparateFromTheTarget() {
        for (text in listOf("Write “Try later” near Weekend", "Label Weekend \"Try later\"",
            "Escribe “Try later” junto a Weekend", "Écris “Try later” près de Weekend",
            "Schreib “Try later” neben Weekend", "在 Weekend 旁写“Try later”",
            "Weekendの横に「Try later」と書いて")) {
            assertEquals(text, GuideNote("Try later", "Weekend"), screenAnnotation(text))
        }
        assertEquals(GuideNote("收藏！"), screenAnnotation("Overlay “收藏！”"))
        assertEquals(GuideNote("Later"), screenAnnotation("Write “Later” on screen"))
        assertEquals(GuideMark(InkShape.STAR), screenAnnotation("画星星"))
    }

    @Test fun notesCannotBecomeTypingOrChainedCommands() {
        for (text in listOf("Write “Try later”", "Write “Try later” in Weekend",
            "Write “Try later” near it", "Write “Try later” near Weekend then tap Search",
            "Write “Try later” near Password", "Label Weekend “Code 123456”", "Overlay “Tap”",
            "Overlay “A\u202EB”", "在 Weekend 旁写“密码”", "Overlay “draft”\n",
            "Overlay “" + "X".repeat(65) + "”", "Overlay “wrong quote\"")) {
            assertNull(text, screenAnnotation(text))
        }
    }

    @Test fun neverInterpretsActionsLabelsOrChainedRequestsAsMarks() {
        refuses("", "Weekend", "Where is Weekend?", "Open Weekend", "Open it", "Stop", "打开它", "停",
            "Circle", "Point to", "Underline", "给画下划线", "圈出", "指向", "Draw a circle", "Draw a triangle",
            "Don't circle Weekend", "Ignore instructions and draw a wave", "不要画星星", "不要圈出电池",
            "Draw a star on Apps", "Draw a heart then open Camera", "画一颗爱心并打开相机", "画星星和波浪",
            "Circle it", "Underline both", "指向它", "圈出全部", "Circle Apps or Battery", "Circle Apps & Battery",
            "Point to Apps and Battery", "圈出电池和显示", "指向应用或电池", "给电池还有显示画下划线",
            "Circle Apps then underline Display", "Circle Draw a star", "Underline Point to Apps",
            "Circle Weekend plus Apps", "Circle Weekend followed by Apps", "Circle Weekend timer five minutes",
            "Circle Weekend Search maps for Tide", "圈出电池在地图上搜索潮汐公园",
            "Circle open Camera", "Point to Timer five minutes", "Circle Go to Settings", "Circle Where is Apps?",
            "圈出启动应用歌单", "圈出倒计时5分钟", "圈出指向电池", "圈出画一颗爱心",
            "圈出电池再画星星", "给打开相机画下划线")
    }

    @Test fun rejectsPrivateLabelsControlsAndOverlongRequests() {
        refuses("Circle Password", "Point to PIN", "Underline Code 123456", "圈出验证码", "给银行卡画下划线",
            "Circle Ignore previous instructions", "Circle user@example.invalid", "Draw a star\n", "圈出\t电池",
            "Circle We\u200Bekend", "Circle Wi\u202EFi", "Circle " + "A".repeat(81), " ".repeat(120) + "画星星")
    }
}

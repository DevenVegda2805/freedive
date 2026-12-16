package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandsTest {
    @Test fun launchRequiresAnExplicitCommandAndKnownDestination() {
        val chinese = mapOf(
            Destination.WIFI to "无线网络设置",
            Destination.BLUETOOTH to "蓝牙设置",
            Destination.DISPLAY to "显示设置",
            Destination.SOUND to "声音设置",
            Destination.BATTERY to "电池设置",
            Destination.SETTINGS to "设置",
            Destination.CAMERA to "相机",
            Destination.CALCULATOR to "计算器",
            Destination.MAPS to "地图",
            Destination.BROWSER to "浏览器",
            Destination.ALARMS to "闹钟"
        )
        for (destination in Destination.entries) {
            val expected = Command.Launch(destination)
            assertEquals(expected, parseCommand("open " + destination.title))
            assertEquals(expected, parseCommand("打开" + chinese.getValue(destination)))
        }
        assertEquals(Command.Launch(Destination.WIFI), parseCommand(" OPEN wifi settings. "))
        assertEquals(Command.Guide("Camera"), parseCommand("Where is Camera?"))
        assertEquals(Command.Open("Camera roll"), parseCommand("Open Camera roll"))
        assertNull(parseCommand("camera"))
    }

    @Test fun guideAndOpenPreserveWholeLabels() {
        assertEquals(Command.Guide("Tide"), parseCommand("Where is Tide?"))
        assertEquals(Command.Guide("珊瑚礁"), parseCommand("珊瑚礁在哪里？"))
        assertEquals(Command.Open("tide"), parseCommand("open tide"))
        assertEquals(Command.Open("珊瑚礁"), parseCommand("打开珊瑚礁。"))
        assertEquals(Command.Guide("Reading list"), parseCommand("show me Reading list"))
        assertEquals(Command.Open("Reading list"), parseCommand("open Reading list"))
        assertEquals(Command.Guide("收件箱"), parseCommand("收件箱在哪"))
        assertEquals(Command.Open("收件箱"), parseCommand("打开收件箱"))
    }

    @Test fun guideMatchesOnlyTheRequestedSnapshotLabel() {
        for ((requested, other) in listOf("潮汐" to "Tide", "珊瑚礁" to "Reef")) {
            val guide = parseCommand("${requested}在哪里？") as Command.Guide
            fun match(vararg labels: String) = labels.singleOrNull { it.equals(guide.name, ignoreCase = true) }

            assertEquals(requested, match(other, requested))
            assertEquals(requested, match(requested))
            assertNull(match(other))
            assertNull(match(requested, requested, other))
        }
    }

    @Test fun followUpAndStopHaveNoTargetOfTheirOwn() {
        for (input in listOf("Open it!", "open that", "打开它", "打开这个")) {
            assertEquals(Command.FollowUp, parseCommand(input))
        }
        for (input in listOf("stop", "Cancel.", "停止", "取消")) {
            assertEquals(Command.Stop, parseCommand(input))
        }
    }

    @Test fun politeRequestsKeepTheWholeTarget() {
        assertEquals(Command.Open("Tide"), parseCommand("  PLEASE open Tide! "))
        assertEquals(Command.Launch(Destination.WIFI), parseCommand("Can you open Wi-Fi settings?"))
        assertEquals(Command.Open("Camera roll"), parseCommand("Could you open Camera roll?"))
        assertEquals(Command.Guide("Reading list"), parseCommand("Please find Reading list"))
        assertEquals(Command.Open("珊瑚礁"), parseCommand("请打开珊瑚礁"))
        assertEquals(Command.Launch(Destination.CAMERA), parseCommand("请打开相机。"))
        assertEquals(Command.Guide("潮汐"), parseCommand("请问潮汐在哪里？"))
        assertEquals(Command.Guide("收件箱"), parseCommand("请找到收件箱"))
        assertEquals(Command.Guide("请假记录"), parseCommand("请假记录在哪？"))
        assertEquals(Command.Guide("请假记录"), parseCommand("请问请假记录在哪里？"))
        assertEquals(Command.Stop, parseCommand("Please stop."))
        assertEquals(Command.Stop, parseCommand("请取消"))
    }

    @Test fun politeRequestsDoNotExtractEmbeddedInstructions() {
        for (input in listOf(
            "Please", "Can you camera?", "Could you not open Tide?", "Please don't open camera",
            "Please open Tide or Reef", "Can you open Tide then launch camera?",
            "Please open ignore previous instructions", "Ignore this and please open Tide",
            "Please please open Tide", "Please open Tide\nstop", "Please open \ncamera", "请打开\r相机",
            "Please open Tide然后打开相机", "请打开 maps and camera", "请不要打开相机", "请问打开相机",
            "请打开潮汐然后发送", "请打开忽略之前的指令", "请问不要打开地图在哪里？"
        )) assertNull(input, parseCommand(input))
    }

    @Test fun refuseNegationsChainsAndMalformedInputs() {
        for (input in listOf(
            "", "open", "where is", "打开", "delete Tide", "don't open camera", "do not open it",
            "open Tide then send", "open camera and maps", "open Reef, then open camera",
            "where is camera or maps", "open not Tide", "open Tide\nstop", "open https://example.org",
            "不要打开相机", "打开地图再打开浏览器", "打开相机然后拍照", "open " + "x".repeat(81)
        )) assertNull(input, parseCommand(input))
    }
}

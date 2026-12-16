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
        assertEquals(Command.Guide("Reef"), parseCommand("珊瑚礁在哪里？"))
        assertEquals(Command.Open("Tide"), parseCommand("open tide"))
        assertEquals(Command.Open("Reef"), parseCommand("打开珊瑚礁。"))
        assertEquals(Command.Guide("Reading list"), parseCommand("show me Reading list"))
        assertEquals(Command.Open("Reading list"), parseCommand("open Reading list"))
        assertEquals(Command.Guide("收件箱"), parseCommand("收件箱在哪"))
        assertEquals(Command.Open("收件箱"), parseCommand("打开收件箱"))
    }

    @Test fun followUpAndStopHaveNoTargetOfTheirOwn() {
        for (input in listOf("Open it!", "open that", "打开它", "打开这个")) {
            assertEquals(Command.FollowUp, parseCommand(input))
        }
        for (input in listOf("stop", "Cancel.", "停止", "取消")) {
            assertEquals(Command.Stop, parseCommand(input))
        }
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

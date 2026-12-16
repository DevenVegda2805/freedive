package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SuggestionNamesTest {
    // Replay all names that could pass the original ranker's term check.
    @Test fun preservesTheBilingualDestinationVocabulary() {
        fun accepts(destination: Destination, vararg names: String) {
            for (name in names) {
                val query = if (name.first() in 'a'..'z') "Go to $name" else "进入$name"
                assertEquals(query, "Open ${destination.title}", suggestCommand(query))
            }
        }

        for (wifi in listOf("wifi", "wi-fi")) {
            accepts(Destination.WIFI, wifi, "$wifi settings", "$wifi menu", "$wifi options")
        }
        accepts(Destination.WIFI, "无线网络", "无线网络设置")
        accepts(Destination.BLUETOOTH, "bluetooth", "bluetooth settings", "bluetooth options",
            "蓝牙", "蓝牙设置", "蓝牙选项")
        for (label in listOf("display", "screen")) {
            accepts(Destination.DISPLAY, "$label settings", "$label options")
        }
        accepts(Destination.DISPLAY, "显示设置", "屏幕设置", "显示选项")
        accepts(Destination.SOUND, "sound settings", "audio settings", "audio options",
            "声音设置", "声音选项", "音量设置")
        accepts(Destination.BATTERY, "battery saver", "battery saver settings", "battery saver page",
            "省电模式", "省电模式设置")
        accepts(Destination.SETTINGS, "settings", "system settings", "android settings", "phone settings",
            "设置", "系统设置", "手机设置")
        accepts(Destination.CAMERA, "camera", "camera app", "相机", "相机应用")
        accepts(Destination.CALCULATOR, "calculator", "calculator app", "计算器", "计算器应用")
        accepts(Destination.MAPS, "maps", "map app", "地图", "地图应用")
        accepts(Destination.BROWSER, "browser", "web browser", "browser app", "浏览器", "浏览器应用")
        for (label in listOf("alarm", "alarms")) {
            accepts(Destination.ALARMS, "$label clock", "$label app")
        }
        accepts(Destination.ALARMS, "alarms", "闹钟", "闹钟应用")

        assertNull(suggestCommand("Go to sound options"))
        assertNull(suggestCommand("Go to web app"))
    }

    @Test fun nearbyNamesRemainOutsideTheVocabulary() {
        for (query in listOf(
            "Go to display menu", "Go to alarm", "Go to browser browser", "Go to battery settings",
            "Go to wıfi options", "Go to WİFI", "Go to camera应用", "进入蓝牙应用", "进入闹钟设置"
        )) assertNull(query, suggestCommand(query))
    }
}

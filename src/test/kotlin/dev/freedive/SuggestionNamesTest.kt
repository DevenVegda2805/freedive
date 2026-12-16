package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SuggestionNamesTest {
    // Keep the original names and check each Android addition.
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
        accepts(Destination.CALENDAR, "calendar", "calendar app", "日历", "日历应用")
        accepts(Destination.CONTACTS, "contacts", "contacts app", "contact list", "address book",
            "联系人", "通讯录", "联系人应用")
        accepts(Destination.FILES, "files", "files app", "file manager", "文件", "文件管理", "文件管理器", "文件应用")
        accepts(Destination.GALLERY, "gallery", "photos", "photo gallery", "gallery app", "photos app",
            "相册", "图库", "照片")
        accepts(Destination.MUSIC, "music", "music app", "music player", "音乐", "音乐应用", "音乐播放器")
        accepts(Destination.APPS, "app settings", "apps settings", "application settings", "app management",
            "manage apps", "应用设置", "应用管理", "应用程序设置")
        accepts(Destination.NETWORK, "network settings", "wireless settings", "network options", "网络设置", "网络选项")
        accepts(Destination.STORAGE, "storage", "storage settings", "storage options", "存储设置", "存储空间", "存储")
        accepts(Destination.LANGUAGE, "languages", "language settings", "language options", "语言", "语言设置", "语言选项")
        accepts(Destination.DATE_TIME, "date and time", "date and time settings", "date time settings",
            "日期和时间", "日期和时间设置", "日期与时间", "日期与时间设置")
        accepts(Destination.ACCESSIBILITY, "accessibility", "accessibility settings", "accessibility options",
            "无障碍", "无障碍设置", "无障碍功能", "辅助功能", "辅助功能设置")

        assertNull(suggestCommand("Go to sound options"))
        assertNull(suggestCommand("Go to web app"))
    }

    @Test fun nearbyNamesRemainOutsideTheVocabulary() {
        for (query in listOf(
            "Go to display menu", "Go to alarm", "Go to browser browser", "Go to battery settings",
            "Go to wıfi options", "Go to WİFI", "Go to camera应用", "进入蓝牙应用", "进入闹钟设置",
            "Go to my files and upload", "Switch to language settings and change language",
            "Go to calendar or contacts", "Take me to contacts to call home", "Go to date and time and photos",
            "进入相册并分享", "切到音乐然后播放", "带我去日历和通讯录", "请进入辅助功能设置并授权"
        )) assertNull(query, suggestCommand(query))
    }
}

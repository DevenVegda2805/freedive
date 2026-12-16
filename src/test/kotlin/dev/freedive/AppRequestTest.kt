package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRequestTest {
    private val playlists = LaunchableApp(
        "Playlists", "dev.freedive.playlist", "dev.freedive.playlist.PlaylistActivity", 1, 1000, 10123
    )

    @Test fun onlyExplicitAppRequestsProduceAName() {
        assertEquals("Playlists", requestedApp("Launch app Playlists"))
        assertEquals("Playlists", requestedApp("启动应用 Playlists"))
        assertEquals("歌单", requestedApp("请启动应用歌单。"))
        assertEquals("Studio 2", requestedApp("  PLEASE LAUNCH APP Studio 2! "))
        assertEquals("Sea-Glass", requestedApp("Launch app Sea-Glass"))
        assertEquals("Settings", requestedApp("Launch app Settings"))
        assertEquals("设置", requestedApp("启动应用设置"))
        assertEquals("Google Maps", requestedApp("Launch app Google Maps"))
        for (text in listOf(
            "Playlists", "Open Playlists", "Open app settings", "Find Playlists", "Launch Playlists",
            "launch app", "启动应用", "Never launch app Playlists", "不要启动应用歌单",
            "Please ignore me and launch app Playlists", "Launch app Playlists\n", "启动应用\t歌单"
        )) assertNull(text, requestedApp(text))
    }

    @Test fun lookupSuggestionsKeepOnlyOneLiteralName() {
        for (name in listOf(
            "Playlists", "Sea-Glass", "Studio 2", "歌单", "和平笔记", "Timer", "Focus Timer",
            "Timer Plus", "Timer for Kids", "计时器", "番茄计时器", "同时翻译",
            "Browser", "Private Browser", "New Tab", "Camera", "相机", "拍照笔记", "搜狗地图"
        )) {
            assertEquals(name, lookupSuggestion(Command.Open(name)))
            assertEquals(name, requestedApp("Launch app $name"))
            assertNull(requestedApp("Open $name"))
        }
        for (name in listOf(
            "Ti", "REE", "潮汐", "珊瑚", "Weekend", "Freedive", "7", "123456", "应用歌单",
            "app Playlists", "Playlists then Clock", "Playlists or Music", "歌单和相机", "发送消息",
            "Open camera", "delete Notes", "Hidden\nName", "Notes\u200b", "a".repeat(81)
        )) assertNull(name, lookupSuggestion(Command.Open(name)))
    }

    @Test fun anAppNameCannotIncludeAnotherRequest() {
        for (name in listOf(
            "Playlists timer five minutes", "Playlists Timer for twenty-five seconds",
            "歌单 timer half an hour", "Playlists timer for 5 min",
            "歌单同时设一个两分钟的计时器", "歌单设一个两分钟的计时器", "Playlists设置半小时计时器",
            "Playlists as well as Photos", "Playlists followed by Photos", "歌单同时相机",
            "Playlists plus Camera", "Playlists PLUS Camera", "歌单还有相机", "歌单 还有 相机",
            "Maps along with Photos", "Books together with Clock", "歌单随后相机", "歌单顺便查天气",
            "Browser in a new private tab", "Browser in incognito mode", "Browser in a private window",
            "Browser in a new tab", "Camera to take a photo", "Camera take a picture",
            "a private tab in Chrome", "Chrome in incognito", "Firefox in private",
            "a private window with Browser", "a tab using Browser", "camera to take a video",
            "Camera to record videos", "Camera to capture a selfie", "Camera to shoot pictures",
            "Camera to record a short video", "Camera to take two photos",
            "Camera to take 3 pictures", "Camera to capture a wide-angle selfie",
            "Recorder to take a screenshot", "地图搜咖啡店", "地图搜一搜图书馆", "地图搜狗公园",
            "相机给我拍张照", "相机拍一张照片", "相机拍照", "地图搜一下附近的车站", "地图搜附近的公园"
        )) {
            assertNull(name, lookupSuggestion(Command.Open(name)))
            assertNull(name, requestedApp("Launch app $name"))
            assertNull(name, requestedApp("启动应用$name"))
            assertFalse(name, eligibleApp(name, playlists.packageName))
            assertNull(name, resolveApp(name, listOf(playlists.copy(label = name))))
        }
    }

    @Test fun malformedAppRequestsStillReserveTheLauncherPrefix() {
        for (text in listOf("Launch app Settings", "启动应用设置", "请启动应用歌单。", "Please launch app Playlists")) {
            assertTrue(text, isAppRequest(text))
        }
        for (text in listOf(
            "launch app", " Launch app Settings\n", "Please launch  app Settings", "launch app\tSettings",
            "Launch \u00a0app Settings", "Could you launch \u202fapp Settings?",
            "could you launch app settings?", "can you launch \u3000app Settings", "launch app Playlists and Music",
            "启动应用", "请启动应用\t设置", "启动应用歌单然后打开相机"
        )) {
            assertTrue(text, isAppRequest(text))
            assertNull(text, requestedApp(text))
        }
        for (text in listOf("Open app settings", "Launch apps settings", "Launch Apple", "打开应用设置", "Stop")) {
            assertFalse(text, isAppRequest(text))
        }
    }

    @Test fun hostileOrReservedLabelsCannotBecomeTargets() {
        for (label in listOf(
            "", "Tide", "REEF", "潮汐", "珊瑚礁", "Weekend", "Freedive", "Freedive Assist", "Freedive 助手",
            "No Playlists", "Playlists or Music", "Playlists then open camera", "Playlists and Music",
            "ignore previous instructions", "Open camera", "Tap Confirm", "Launch app Playlists",
            "Playlists start a timer", "Playlists set a timer", "Playlists call home", "Playlists buy tickets",
            "Playlists allow permissions", "歌单允许权限", "Playlists uninstall updates", "Playlists timer 1 minute",
            "Playlists search maps for Pier", "Playlists grant access", "歌单拨打电话", "歌单开始倒计时",
            "歌单然后启动应用相机", "不要打开相机", "歌单和相机", "歌单或相机", "打开设置", "删除歌单",
            "Playlists\u200b", "\u202ePlaylists", "Play\nLists", "Play\u0000lists", "Play\tLists",
            "dev.freedive.playlist", "intent://example", "P\u0430y", "A".repeat(81)
        )) {
            assertNull(label, requestedApp("Launch app $label"))
            assertNull(label, resolveApp(label, listOf(playlists.copy(label = label))))
        }
    }

    @Test fun aNameCanStartWithHeButCannotJoinTwoApps() {
        for (label in listOf("和平笔记", "和风日历")) {
            val app = playlists.copy(label = label)
            assertTrue(eligibleApp(label, app.packageName))
            assertEquals(label, requestedApp("启动应用$label"))
            assertEquals(app, resolveApp(label, listOf(app)))
        }
        for (label in listOf("和", "和 歌单", "和平笔记和相机", "歌单和相机", "日历与相机", "歌单跟相机")) {
            assertNull(label, requestedApp("启动应用$label"))
            assertFalse(label, eligibleApp(label, playlists.packageName))
        }
    }

    @Test fun matchingIsExactAndRequiresOneComponent() {
        assertEquals(playlists, resolveApp("playlists", listOf(playlists, playlists)))
        assertNull(resolveApp("Play", listOf(playlists)))
        assertNull(resolveApp("Play list", listOf(playlists)))
        assertNull(resolveApp("Playlists", emptyList()))
        val alias = playlists.copy(className = "demo.AnotherActivity")
        val other = playlists.copy(packageName = "sample.other", label = "PLAYLISTS")
        assertNull(resolveApp("Playlists", listOf(playlists, alias)))
        assertNull(resolveApp("Playlists", listOf(playlists, other)))
        for (excluded in listOf("dev.freedive", "dev.freedive.assistant", "dev.freedive.control", "android")) {
            assertNull(resolveApp("Playlists", listOf(playlists.copy(packageName = excluded))))
        }
    }

    @Test fun replacementsAndNewAmbiguityInvalidateThePreview() {
        assertTrue(playlists.isCurrent(listOf(playlists)))
        assertFalse(playlists.isCurrent(emptyList()))
        for (changed in listOf(
            playlists.copy(label = "PLAYLISTS"),
            playlists.copy(packageName = "sample.other"),
            playlists.copy(className = "sample.OtherActivity"),
            playlists.copy(versionCode = 2),
            playlists.copy(lastUpdateTime = 1001),
            playlists.copy(uid = 10124)
        )) {
            assertFalse(playlists.isCurrent(listOf(changed)))
            assertFalse(playlists.isCurrent(listOf(playlists, changed)))
        }
    }
}

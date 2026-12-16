package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChineseRequestsTest {
    private fun suggests(destination: Destination, vararg requests: String) {
        for (text in requests) {
            assertNull(text, parseCommand(text))
            assertNull(text, requestedApp(text))
            val suggestion = suggestCommand(text)
            assertEquals(text, "Open ${destination.title}", suggestion)
            assertEquals(text, Command.Launch(destination), parseCommand(requireNotNull(suggestion)))
        }
    }

    @Test fun aWholeRequestMatchesButAnEmbeddedOrEditedOneDoesNot() {
        for (destination in Destination.entries) {
            val text = "能不能帮我把“${destination.chineseName}”调出来"
            suggests(destination, "$text？", "我想把${destination.chineseName}调出来")
            for (other in listOf(
                "提示说“$text”", "${text}再拍照", "${text}并授权", "$text，我改主意了",
                "$text，我想看看密码", text.replace("把", "别把"), text.replace("把", "把\r")
            )) {
                assertNull(other, parseCommand(other))
                assertNull(other, requestedApp(other))
                assertNull(other, suggestCommand(other))
            }
        }
    }

    @Test fun deviceAndAppQualifiersStillNeedOneKnownName() {
        suggests(Destination.CAMERA, "能把手机上的照相机打开吗？", "请启动自带的相机应用")
        suggests(Destination.CALCULATOR, "帮我把那个计算器调出来吧", "能不能点开系统自带的计算器？")
        suggests(Destination.MAPS, "请把我常用的地图软件打开", "点开手机里的地图应用")
        suggests(Destination.BROWSER, "把默认的网页浏览器给我点开呗")
        suggests(Destination.ALARMS, "请点开时钟应用", "把时钟调出来，我想看看闹钟列表。")
        suggests(Destination.CALENDAR, "我想看看日历，帮我打开一下吧")
        suggests(Destination.CONTACTS, "帮我启动手机上的通讯录", "把联系人列表调出来")
        suggests(Destination.FILES, "点开手机上的“文件”软件")
        suggests(Destination.GALLERY, "调出看照片用的相册")
        suggests(Destination.MUSIC, "请把平时听音乐用的那个播放器打开")
    }

    @Test fun pageDescriptionsIdentifyASettingsTopic() {
        suggests(Destination.WIFI, "能不能带我去选择 Wi-Fi 的地方？", "帮我点开无线局域网设置")
        suggests(Destination.BLUETOOTH, "请进入管理蓝牙设备的页面")
        suggests(Destination.DISPLAY, "麻烦你把系统设置里的“显示与亮度”打开")
        suggests(Destination.SOUND, "声音与振动那一栏，帮我点进去")
        suggests(Destination.BATTERY, "帮我进一下设置节电模式的页面")
        suggests(Destination.SETTINGS, "带我回到手机设置首页吧")
        suggests(Destination.APPS, "带我进入设置里查看已安装应用的地方")
        suggests(Destination.NETWORK, "请点开手机设置里的网络与互联网")
        suggests(Destination.STORAGE, "帮我进入查看存储占用的页面，我自己看一下")
        suggests(Destination.LANGUAGE, "帮我调出系统语言选项", "请带我去选显示语言的那一页")
        suggests(Destination.DATE_TIME, "带我进入修改日期与时间的页面")
        suggests(Destination.ACCESSIBILITY, "系统设置里有个“辅助功能”，能帮我点进去吗？")
    }

    @Test fun refusesTogglesPrivateDataAndConflictingTargets() {
        for (text in listOf(
            "把蓝牙打开", "帮我打开 Wi-Fi", "请启动省电模式", "帮我切换到省电模式",
            "帮我把设置里的蓝牙打开", "帮我打开设置里的声音", "把闹钟打开", "帮我把音乐打开",
            "带我去改系统语言", "帮我设置省电模式", "请把系统语言切换为英文",
            "点开设置里的相机", "请启动蓝牙应用", "把相机设置调出来", "帮我打开音乐设置",
            "把默认播放器打开", "把听歌用的相册打开", "点开看照片的浏览器",
            "请把我的私人相册打开", "麻烦把联系人小海调出来", "请点开手机里的文件报告",
            "先别启动计算器", "能不能不点开时钟", "通知里说“把地图调出来”", "“请启动地图”",
            "手机设置里有个“声音和振动”", "系统设置里有个“打开相机”，帮我点进去",
            "我想看蓝牙设置，帮我调出日历", "把相册调出来，我想看看闹钟列表",
            "请把相机和相册调出来", "能帮我点开时钟，然后设个闹钟吗？",
            "请点开手机上的“文件”应用并分享", "请带我去设置里删除应用的那一页",
            "请启动应用设置", "启动应用管理", "帮我调出“日历", "帮我调出日”历“",
            "帮我点开计算\u0000器", "把相册\n打开", "请点开 Wİ-Fİ 设置", "请启动相\u202e机",
            "请把计\u200b算器打开", "请点开ＷｉＦｉ设置", "进入日历" + " ".repeat(80)
        )) assertNull(text, suggestCommand(text))
    }

    @Test fun aLabelStaysLiteralAndANewSuggestionNeedsApproval() {
        val item = Item(1, "显示与亮度")
        val screen = Screen(2, listOf(item))
        val session = Session { 0 }
        val guide = "请问显示与亮度在哪里？"
        assertNull(suggestCommand(guide))
        assertEquals(Action.Point(item), session.preview(guide, screen))

        val text = "设置里的“显示与亮度”，帮我点进去吧"
        assertNull(session.preview(text, screen))
        val suggestion = requireNotNull(suggestCommand(text))
        assertNull(session.confirm(suggestion, screen))
        val handoff = Action.Handoff(Destination.DISPLAY)
        assertEquals(handoff, session.preview(suggestion, screen))
        assertNull(session.confirm(suggestion, screen.copy(revision = 3)))
        assertEquals(handoff, session.preview(suggestion, screen))
        assertEquals(handoff, session.confirm(suggestion, screen))
        assertNull(session.confirm(suggestion, screen))
    }
}

package dev.freedive

private val chineseRequest = Regex(
    """(?:请|麻烦你|麻烦|能|可以)?(?:帮我)?(?:进入?|打开|带我(?:去|到|进入?)|调出|切到|切换到|切换至|""" +
        """前往|跳到|转到|去|我想(?:看看|查看|看|用|去|进入?|打开)|让我看看|给我看看|显示|查看|看看)""" +
        """(?:一下)?([\u4e00-\u9fff]{2,11}?)(?:吧|好吗|可以吗|吗)?[。！？]?"""
)

// Only a user request can reach this fallback. The result still needs Preview and Confirm.
internal fun suggestCommand(text: String): String? {
    if (text.length !in 2..80 || parseCommand(text) != null) return null
    val request = text.trim(' ')
    val destination = if (request.all { it.code < 128 }) {
        englishDestination(request.lowercase())
    } else {
        chineseRequest.matchEntire(request)?.groupValues?.get(1)?.let(::suggestedDestination)
    } ?: return null
    return "Open ${destination.title}"
}

private fun suggestedDestination(name: String): Destination? = when (name) {
    "无线网络", "无线网络页面" -> Destination.WIFI
    "蓝牙" -> Destination.BLUETOOTH
    "省电模式" -> Destination.BATTERY
    "设置", "设置页面", "系统设置", "手机设置" -> Destination.SETTINGS
    "相机", "相机应用" -> Destination.CAMERA
    "计算器", "计算器应用" -> Destination.CALCULATOR
    "地图", "地图应用" -> Destination.MAPS
    "浏览器", "浏览器应用" -> Destination.BROWSER
    "闹钟", "闹钟应用", "闹钟应用程序" -> Destination.ALARMS
    "日历", "日历应用" -> Destination.CALENDAR
    "联系人", "通讯录", "联系人应用" -> Destination.CONTACTS
    "文件", "文件管理", "文件管理器", "文件应用" -> Destination.FILES
    "相册", "图库", "照片" -> Destination.GALLERY
    "音乐", "音乐应用", "音乐播放器" -> Destination.MUSIC
    "应用设置", "应用设置页面", "应用管理", "应用程序设置" -> Destination.APPS
    "存储空间", "存储" -> Destination.STORAGE
    "语言" -> Destination.LANGUAGE
    "日期和时间", "日期与时间" -> Destination.DATE_TIME
    "无障碍", "无障碍功能", "辅助功能" -> Destination.ACCESSIBILITY
    else -> settingsDestination(name)
}

private val settingsPage = Regex("""(.+?)(?:偏好设置|设置|选项)(?:页面)?""")

private fun settingsDestination(name: String) = when (settingsPage.matchEntire(name)?.groupValues?.get(1)) {
    "无线网络" -> Destination.WIFI
    "蓝牙" -> Destination.BLUETOOTH
    "显示", "屏幕" -> Destination.DISPLAY
    "声音", "音量" -> Destination.SOUND
    "省电模式" -> Destination.BATTERY
    "网络" -> Destination.NETWORK
    "存储" -> Destination.STORAGE
    "语言" -> Destination.LANGUAGE
    "日期和时间", "日期与时间" -> Destination.DATE_TIME
    "无障碍", "辅助功能" -> Destination.ACCESSIBILITY
    else -> null
}

package dev.freedive

private val englishRequest = Regex(
    """(?:(?:can|could|would) (?:you|we) )?(?:please )?(?:(?:go|(?:take|bring|get) me) (?:to|into)|""" +
        """bring up|pull up|switch (?:over )?to|navigate to|jump to|head to|""" +
        """help me (?:find|open)|(?:i want to|i need to|i'd like to|let me|can i) (?:use|see|open|check|view)) """ +
        """(?:the |my )?([a-z]+(?:-[a-z]+)?(?: [a-z]+){0,4}?)(?: please)?[.!?]?"""
)
private val chineseRequest = Regex(
    """(?:请|麻烦你|麻烦|能|可以)?(?:帮我)?(?:进入?|打开|带我(?:去|到|进入?)|调出|切到|切换到|切换至|""" +
        """前往|跳到|转到|去|我想(?:看看|查看|看|用|去|进入?|打开)|让我看看|给我看看|显示|查看|看看)""" +
        """(?:一下)?([\u4e00-\u9fff]{2,11}?)(?:吧|好吗|可以吗|吗)?[。！？]?"""
)

internal fun suggestCommand(text: String): String? = ParsedRequest(text).suggestCommand()

// Only a user request can reach this fallback. The result still needs Preview and Confirm.
internal fun ParsedRequest.suggestCommand(): String? {
    if (text.length !in 2..80 || command != null) return null
    val request = text.trim(' ')
    val match = if (request.all { it.code < 128 }) {
        englishRequest.matchEntire(request.lowercase())
    } else {
        chineseRequest.matchEntire(request)
    } ?: return null
    val destination = suggestedDestination(match.groupValues[1]) ?: return null
    return "Open ${destination.title}"
}

// A fallback name must identify one destination with no remaining instruction.
private fun suggestedDestination(name: String): Destination? = when (name) {
    "wi-fi", "wifi", "wi-fi menu", "wifi menu", "wi-fi page", "wifi page",
    "wireless network page", "无线网络", "无线网络页面" -> Destination.WIFI
    "bluetooth", "蓝牙" -> Destination.BLUETOOTH
    "battery saver", "battery saver page", "省电模式" -> Destination.BATTERY
    "settings", "settings page", "system settings", "android settings", "phone settings",
    "设置", "设置页面", "系统设置", "手机设置" -> Destination.SETTINGS
    "camera", "camera app", "相机", "相机应用" -> Destination.CAMERA
    "calculator", "calculator app", "计算器", "计算器应用" -> Destination.CALCULATOR
    "maps", "map app", "地图", "地图应用" -> Destination.MAPS
    "browser", "web browser", "browser app", "浏览器", "浏览器应用" -> Destination.BROWSER
    "alarms", "alarm clock", "alarms clock", "alarm app", "alarms app", "alarm clock app",
    "闹钟", "闹钟应用", "闹钟应用程序" -> Destination.ALARMS
    "calendar", "calendar app", "日历", "日历应用" -> Destination.CALENDAR
    "contacts", "contacts app", "contact list", "address book", "联系人", "通讯录", "联系人应用" -> Destination.CONTACTS
    "files", "files app", "file manager", "文件", "文件管理", "文件管理器", "文件应用" -> Destination.FILES
    "gallery", "photos", "photo gallery", "gallery app", "photos app", "相册", "图库", "照片" -> Destination.GALLERY
    "music", "music app", "music player", "音乐", "音乐应用", "音乐播放器" -> Destination.MUSIC
    "app settings", "app settings page", "apps settings", "application settings", "app management", "manage apps",
    "应用设置", "应用设置页面", "应用管理", "应用程序设置" -> Destination.APPS
    "wireless settings" -> Destination.NETWORK
    "storage", "存储空间", "存储" -> Destination.STORAGE
    "languages", "语言" -> Destination.LANGUAGE
    "date and time", "日期和时间", "日期与时间" -> Destination.DATE_TIME
    "accessibility", "无障碍", "无障碍功能", "辅助功能" -> Destination.ACCESSIBILITY
    else -> settingsDestination(name)
}

// Require a settings topic so “camera settings” cannot suggest launching the camera.
private val settingsPage = Regex(
    """(.+?)(?: (?:settings|options|preferences)(?: page)?|(?:偏好设置|设置|选项)(?:页面)?)"""
)

private fun settingsDestination(name: String) = when (settingsPage.matchEntire(name)?.groupValues?.get(1)) {
    "wi-fi", "wifi", "wireless network", "无线网络" -> Destination.WIFI
    "bluetooth", "蓝牙" -> Destination.BLUETOOTH
    "display", "screen", "显示", "屏幕" -> Destination.DISPLAY
    "sound", "audio", "volume", "声音", "音量" -> Destination.SOUND
    "battery saver", "省电模式" -> Destination.BATTERY
    "network", "网络" -> Destination.NETWORK
    "storage", "存储" -> Destination.STORAGE
    "language", "语言" -> Destination.LANGUAGE
    "date and time", "date time", "日期和时间", "日期与时间" -> Destination.DATE_TIME
    "accessibility", "无障碍", "辅助功能" -> Destination.ACCESSIBILITY
    else -> null
}

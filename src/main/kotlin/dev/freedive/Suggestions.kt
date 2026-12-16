package dev.freedive

private val englishRequest = Regex(
    """(?:(?:can|could|would) (?:you|we) )?(?:please )?(?:go (?:to|into)|take me (?:to|into)|""" +
        """bring me to|get me to|bring up|pull up|switch (?:over )?to|navigate to|jump to|head to|""" +
        """help me (?:find|open)|(?:i want to|i need to|i'd like to|let me|can i) (?:use|see|open|check|view)) """ +
        """(?:the |my )?([a-z]+(?:-[a-z]+)?(?: [a-z]+){0,3}?)(?: please)?[.!?]?"""
)
private val chineseRequest = Regex(
    """(?:请|麻烦你|麻烦|能|可以)?(?:帮我)?(?:进入|进|打开|带我去|带我到|调出|切到|切换到|切换至|""" +
        """前往|跳到|转到|去|我想(?:看看|查看|看|用|去|进入|打开)|让我看看|给我看看|显示|查看|看看)""" +
        """(?:一下)?([\u4e00-\u9fff]{2,9}?)(?:吧|好吗|可以吗|吗)?[。！？]?"""
)

// Only a user request can reach this fallback. The result still needs Preview and Confirm.
internal fun suggestCommand(text: String): String? {
    if (text.length !in 2..80 || parseCommand(text) != null) return null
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
    "wi-fi", "wifi", "wi-fi settings", "wifi settings", "wi-fi options", "wifi options",
    "wi-fi menu", "wifi menu", "无线网络", "无线网络设置" -> Destination.WIFI
    "bluetooth", "bluetooth settings", "bluetooth options", "蓝牙", "蓝牙设置", "蓝牙选项" -> Destination.BLUETOOTH
    "display settings", "display options", "screen settings", "screen options",
    "显示设置", "屏幕设置", "显示选项" -> Destination.DISPLAY
    "sound settings", "audio settings", "audio options", "声音设置", "声音选项", "音量设置" -> Destination.SOUND
    "battery saver", "battery saver settings", "battery saver page", "省电模式", "省电模式设置" -> Destination.BATTERY
    "settings", "system settings", "android settings", "phone settings", "设置", "系统设置", "手机设置" -> Destination.SETTINGS
    "camera", "camera app", "相机", "相机应用" -> Destination.CAMERA
    "calculator", "calculator app", "计算器", "计算器应用" -> Destination.CALCULATOR
    "maps", "map app", "地图", "地图应用" -> Destination.MAPS
    "browser", "web browser", "browser app", "浏览器", "浏览器应用" -> Destination.BROWSER
    "alarms", "alarm clock", "alarms clock", "alarm app", "alarms app", "闹钟", "闹钟应用" -> Destination.ALARMS
    "calendar", "calendar app", "日历", "日历应用" -> Destination.CALENDAR
    "contacts", "contacts app", "contact list", "address book", "联系人", "通讯录", "联系人应用" -> Destination.CONTACTS
    "files", "files app", "file manager", "文件", "文件管理", "文件管理器", "文件应用" -> Destination.FILES
    "gallery", "photos", "photo gallery", "gallery app", "photos app", "相册", "图库", "照片" -> Destination.GALLERY
    "music", "music app", "music player", "音乐", "音乐应用", "音乐播放器" -> Destination.MUSIC
    "app settings", "apps settings", "application settings", "app management", "manage apps",
    "应用设置", "应用管理", "应用程序设置" -> Destination.APPS
    "network settings", "wireless settings", "network options", "网络设置", "网络选项" -> Destination.NETWORK
    "storage", "storage settings", "storage options", "存储设置", "存储空间", "存储" -> Destination.STORAGE
    "languages", "language settings", "language options", "语言", "语言设置", "语言选项" -> Destination.LANGUAGE
    "date and time", "date and time settings", "date time settings",
    "日期和时间", "日期和时间设置", "日期与时间", "日期与时间设置" -> Destination.DATE_TIME
    "accessibility", "accessibility settings", "accessibility options", "无障碍", "无障碍设置",
    "无障碍功能", "辅助功能", "辅助功能设置" -> Destination.ACCESSIBILITY
    else -> null
}

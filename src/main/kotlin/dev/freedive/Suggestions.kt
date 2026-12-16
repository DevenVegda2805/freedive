package dev.freedive

private val englishRequest = Regex(
    """(?:please |can you |could you )?(?:go to|take me to|bring up|pull up|switch to|""" +
        """navigate to|jump to|i want to (?:use|see)|let me (?:use|see)) (?:the |my )?""" +
        """([a-z]+(?:-[a-z]+)?(?: [a-z]+){0,3})[.!?]?"""
)
private val chineseRequest = Regex(
    """(?:请|帮我|请帮我)?(?:进入|带我去|调出|切到|切换到|前往|跳到|我想看|我想用)([\u4e00-\u9fff]{2,9})[。！？]?"""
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

// The original ranker accepted only these names. Keep fallback aliases separate from direct commands.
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
    else -> null
}

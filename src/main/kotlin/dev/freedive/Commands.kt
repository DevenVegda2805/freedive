package dev.freedive

enum class Destination(val title: String) {
    WIFI("Wi-Fi settings"),
    BLUETOOTH("Bluetooth settings"),
    DISPLAY("Display settings"),
    SOUND("Sound settings"),
    BATTERY("Battery saver settings"),
    SETTINGS("Settings"),
    CAMERA("Camera"),
    CALCULATOR("Calculator"),
    MAPS("Maps"),
    BROWSER("Browser"),
    ALARMS("Alarms")
}

sealed interface Command {
    data class Open(val name: String) : Command
    data class Guide(val name: String) : Command
    data class Launch(val destination: Destination) : Command
    data object FollowUp : Command
    data object Stop : Command
}

private fun destination(name: String): Destination? = when (name) {
    "wi-fi", "wifi", "wi-fi settings", "wifi settings", "wi-fi设置", "wifi设置", "无线网络设置" -> Destination.WIFI
    "bluetooth", "bluetooth settings", "蓝牙", "蓝牙设置" -> Destination.BLUETOOTH
    "display settings", "显示设置" -> Destination.DISPLAY
    "sound settings", "声音设置" -> Destination.SOUND
    "battery saver settings", "battery settings", "电池设置" -> Destination.BATTERY
    "settings", "android settings", "设置", "系统设置" -> Destination.SETTINGS
    "camera", "the camera", "相机" -> Destination.CAMERA
    "calculator", "the calculator", "计算器" -> Destination.CALCULATOR
    "maps", "地图" -> Destination.MAPS
    "browser", "the browser", "浏览器" -> Destination.BROWSER
    "alarms", "闹钟" -> Destination.ALARMS
    else -> null
}

// Only strip one request prefix. A label such as 请假记录 can start with 请.
private val politePrefix = Regex(
    """^(?:please +|can you +|could you +|请(?=打开|找到|停$|停止$|取消$))""",
    RegexOption.IGNORE_CASE
)
private val openPrefixes = listOf("open ", "launch ", "打开")
private val guidePrefixes = listOf("where is ", "where's ", "find ", "show me ", "找到")
private val guideSuffixes = listOf("在哪里", "在哪")

private val labelShape = Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N} ’'_-]{0,79}""")
private val extraInstruction = Regex(
    """\b(and|or|then|next|after|before|also|don't|don’t|not|no|never|except|without|""" +
        """ignore|open|launch|delete|send|cancel|stop)\b""" +
        """|然后|接着|再|以及|并|或者|不要|别|不|取消|停止|忽略|打开|删除|发送"""
)

// Keep the requested label literal across apps.
private fun requestedLabel(target: String): String? =
    target.takeIf { labelShape.matches(it) && !extraInstruction.containsMatchIn(it.lowercase()) }

fun parseCommand(text: String): Command? {
    val request = text.trim().trimEnd('.', '!', '?', '。', '！', '？').trimEnd()
    if ('\n' in request || '\r' in request) return null
    val phrase = request.replaceFirst(politePrefix, "")
    when (phrase.lowercase()) {
        "stop", "cancel", "never mind", "停止", "取消", "停" -> return Command.Stop
        "open it", "open that", "打开它", "打开这个" -> return Command.FollowUp
    }

    val prefix = openPrefixes.firstOrNull { phrase.startsWith(it, ignoreCase = true) }
    if (prefix != null) {
        val target = phrase.drop(prefix.length).trim()
        destination(target.lowercase())?.let { return Command.Launch(it) }
        return requestedLabel(target)?.let { Command.Open(it) }
    }

    val label = guidePrefixes.firstOrNull { phrase.startsWith(it, ignoreCase = true) }
        ?.let { phrase.drop(it.length) }
        ?: guideSuffixes.firstOrNull { phrase.endsWith(it) }
            ?.let { phrase.dropLast(it.length).removePrefix("请问") }
        ?: return null
    return requestedLabel(label.trim())?.let { Command.Guide(it) }
}

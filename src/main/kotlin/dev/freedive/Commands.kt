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

private val openPrefixes = listOf("open ", "launch ", "打开")
private val guidePrefixes = listOf("where is ", "where's ", "find ", "show me ", "找到")
private val guideSuffixes = listOf("在哪里", "在哪")

private val labelShape = Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N} ’'_-]{0,79}""")
private val extraInstruction = Regex(
    """\b(and|or|then|next|after|before|also|don't|don’t|not|no|never|except|without|open|launch|delete|send|cancel|stop)\b""" +
        """|然后|接着|再|以及|并|或者|不要|别|不|取消|停止|打开|删除|发送"""
)

// Pass the entire candidate to Session. Only a unique exact match on the current screen can act.
private fun localLabel(target: String): String? = when (val key = target.lowercase()) {
    "tide", "潮汐" -> "Tide"
    "reef", "珊瑚礁" -> "Reef"
    else -> target.takeIf { labelShape.matches(it) && !extraInstruction.containsMatchIn(key) }
}

fun parseCommand(text: String): Command? {
    val phrase = text.trim().trimEnd('.', '!', '?', '。', '！', '？').trimEnd()
    when (phrase.lowercase()) {
        "stop", "cancel", "never mind", "停止", "取消", "停" -> return Command.Stop
        "open it", "open that", "打开它", "打开这个" -> return Command.FollowUp
    }

    val prefix = openPrefixes.firstOrNull { phrase.startsWith(it, ignoreCase = true) }
    if (prefix != null) {
        val target = phrase.drop(prefix.length).trim()
        destination(target.lowercase())?.let { return Command.Launch(it) }
        return localLabel(target)?.let { Command.Open(it) }
    }

    val label = guidePrefixes.firstOrNull { phrase.startsWith(it, ignoreCase = true) }
        ?.let { phrase.drop(it.length) }
        ?: guideSuffixes.firstOrNull { phrase.endsWith(it) }?.let { phrase.dropLast(it.length) }
        ?: return null
    return localLabel(label.trim())?.let { Command.Guide(it) }
}

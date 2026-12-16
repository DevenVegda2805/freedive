package dev.freedive

import kotlin.math.ln
import kotlin.math.sqrt

private val englishRequest = Regex(
    """(?:please |can you |could you )?(?:go to|take me to|bring up|pull up|switch to|""" +
        """navigate to|jump to|i want to (?:use|see)|let me (?:use|see)) (?:the |my )?""" +
        """([a-z]+(?:-[a-z]+)?(?: [a-z]+){0,3})[.!?]?"""
)
private val chineseRequest = Regex(
    """(?:请|帮我|请帮我)?(?:进入|带我去|调出|切到|切换到|前往|跳到|我想看|我想用)([\u4e00-\u9fff]{2,9})[。！？]?"""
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
    val destination = SuggestionIndex.rank(match.groupValues[1]) ?: return null
    return "Open ${destination.title}"
}

private object SuggestionIndex {
    private const val MIN_SCORE = 0.60
    private const val MIN_MARGIN = 0.09

    private val examples = mapOf(
        Destination.WIFI to listOf("wi-fi", "wifi", "wi-fi settings", "wifi options", "wifi menu", "无线网络", "无线网络设置"),
        Destination.BLUETOOTH to listOf("bluetooth", "bluetooth settings", "bluetooth options", "蓝牙", "蓝牙设置", "蓝牙选项"),
        Destination.DISPLAY to listOf("display settings", "screen options", "显示设置", "屏幕设置", "显示选项"),
        Destination.SOUND to listOf("sound settings", "audio options", "声音设置", "声音选项", "音量设置"),
        Destination.BATTERY to listOf("battery saver", "battery saver settings", "battery saver page", "省电模式", "省电模式设置"),
        Destination.SETTINGS to listOf("settings", "system settings", "android settings", "phone settings", "设置", "系统设置", "手机设置"),
        Destination.CAMERA to listOf("camera", "camera app", "相机", "相机应用"),
        Destination.CALCULATOR to listOf("calculator", "calculator app", "计算器", "计算器应用"),
        Destination.MAPS to listOf("maps", "map app", "地图", "地图应用"),
        Destination.BROWSER to listOf("browser", "web browser", "browser app", "浏览器", "浏览器应用"),
        Destination.ALARMS to listOf("alarms", "alarm clock", "alarms app", "闹钟", "闹钟应用")
    )

    private fun grams(name: String): List<String> {
        val padded = "^$name$"
        return padded.windowed(2) + padded.windowed(3)
    }

    private val weights = examples.values.flatten().let { names ->
        names.flatMap { grams(it).distinct() }.groupingBy { it }.eachCount().mapValues { (_, count) ->
            1.0 + ln((1.0 + names.size) / (1.0 + count))
        }
    }

    private fun vector(name: String): Map<String, Double> {
        val counts = grams(name).groupingBy { it }.eachCount()
        val scores = counts.mapValues { (gram, count) -> count * (weights[gram] ?: 1.0) }
        val norm = sqrt(scores.values.sumOf { it * it })
        return scores.mapValues { it.value / norm }
    }

    private val documents = examples.mapValues { (_, names) -> names.map(::vector) }

    // Reject extra words, partial names and mixed targets even on a high cosine score.
    private fun terms(name: String) = if (name.first() in 'a'..'z') name.split(' ') else name.windowed(2)

    private fun supported(name: String, destination: Destination): Boolean {
        val query = terms(name)
        val known = examples.getValue(destination).map(::terms).filter { it.size == query.size }
        return query.distinct().size == query.size &&
            query.indices.all { i -> known.any { it[i] == query[i] } }
    }

    fun rank(name: String): Destination? {
        val query = vector(name)
        val scores = documents.mapValues { (_, vectors) ->
            vectors.maxOf { doc -> query.entries.sumOf { (gram, weight) -> weight * (doc[gram] ?: 0.0) } }
        }
        val (winner, best) = scores.maxBy { it.value }
        val runnerUp = scores.filterKeys { it != winner }.values.max()
        if (best < MIN_SCORE || best - runnerUp < MIN_MARGIN) return null
        return winner.takeIf { supported(name, it) }
    }
}

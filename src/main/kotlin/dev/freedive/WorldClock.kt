package dev.freedive

import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class ClockCity(val zone: String, val english: String, val chinese: String)

private val clockCities = buildMap {
    fun city(zone: String, english: String, chinese: String, vararg aliases: String) {
        val city = ClockCity(zone, english, chinese)
        // List the zone's namesake first. Other cities retain their own display names.
        putIfAbsent(zone.lowercase(), city)
        put(english.lowercase(), city)
        put(chinese, city)
        for (alias in aliases) put(alias.lowercase(), city)
    }

    city("UTC", "UTC", "UTC", "Coordinated Universal Time", "协调世界时")
    city("America/Vancouver", "Vancouver", "温哥华")
    city("America/Edmonton", "Edmonton", "埃德蒙顿")
    city("America/Edmonton", "Calgary", "卡尔加里")
    city("America/Winnipeg", "Winnipeg", "温尼伯")
    city("America/Toronto", "Toronto", "多伦多")
    city("America/Toronto", "Montreal", "蒙特利尔", "Montréal")
    city("America/Toronto", "Ottawa", "渥太华")
    city("America/Halifax", "Halifax", "哈利法克斯")
    city("America/Los_Angeles", "Los Angeles", "洛杉矶")
    city("America/Los_Angeles", "San Francisco", "旧金山", "三藩市")
    city("America/Los_Angeles", "Seattle", "西雅图")
    city("America/Denver", "Denver", "丹佛")
    city("America/Phoenix", "Phoenix", "菲尼克斯")
    city("America/Chicago", "Chicago", "芝加哥")
    city("America/New_York", "New York", "纽约", "New York City", "纽约市")
    city("America/New_York", "Boston", "波士顿")
    city("America/Mexico_City", "Mexico City", "墨西哥城")
    city("America/Sao_Paulo", "São Paulo", "圣保罗", "Sao Paulo")
    city("America/Argentina/Buenos_Aires", "Buenos Aires", "布宜诺斯艾利斯")

    city("Europe/London", "London", "伦敦")
    city("Europe/Dublin", "Dublin", "都柏林")
    city("Europe/Paris", "Paris", "巴黎")
    city("Europe/Berlin", "Berlin", "柏林")
    city("Europe/Madrid", "Madrid", "马德里")
    city("Europe/Rome", "Rome", "罗马")
    city("Europe/Amsterdam", "Amsterdam", "阿姆斯特丹")
    city("Europe/Zurich", "Zurich", "苏黎世", "Zürich")
    city("Europe/Istanbul", "Istanbul", "伊斯坦布尔")
    city("Europe/Moscow", "Moscow", "莫斯科")
    city("Africa/Cairo", "Cairo", "开罗")
    city("Africa/Johannesburg", "Johannesburg", "约翰内斯堡")
    city("Africa/Nairobi", "Nairobi", "内罗毕")
    city("Africa/Lagos", "Lagos", "拉各斯")

    city("Asia/Dubai", "Dubai", "迪拜")
    city("Asia/Kolkata", "Kolkata", "加尔各答")
    city("Asia/Kolkata", "Mumbai", "孟买")
    city("Asia/Kolkata", "New Delhi", "新德里")
    city("Asia/Kathmandu", "Kathmandu", "加德满都")
    city("Asia/Bangkok", "Bangkok", "曼谷")
    city("Asia/Singapore", "Singapore", "新加坡")
    city("Asia/Manila", "Manila", "马尼拉")
    city("Asia/Shanghai", "Shanghai", "上海")
    city("Asia/Shanghai", "Beijing", "北京")
    city("Asia/Shanghai", "Guangzhou", "广州")
    city("Asia/Shanghai", "Shenzhen", "深圳")
    city("Asia/Hong_Kong", "Hong Kong", "香港")
    city("Asia/Taipei", "Taipei", "台北")
    city("Asia/Seoul", "Seoul", "首尔")
    city("Asia/Tokyo", "Tokyo", "东京")
    city("Australia/Perth", "Perth", "珀斯")
    city("Australia/Adelaide", "Adelaide", "阿德莱德")
    city("Australia/Sydney", "Sydney", "悉尼")
    city("Australia/Melbourne", "Melbourne", "墨尔本")
    city("Australia/Brisbane", "Brisbane", "布里斯班")
    city("Pacific/Auckland", "Auckland", "奥克兰")
    city("Pacific/Honolulu", "Honolulu", "檀香山", "火奴鲁鲁")
}

private val spaces = Regex("""\p{Zs}+""")
private val ending = Regex("[?.。？]$")
private val clockQuestions = listOf(
    Regex("""what time is it(?: now)? in (.+?)(?: (?:right )?now)?"""),
    Regex("""(?:what(?:'s| is) (?:the )?)?(?:current |local )?time in (.+?)(?: (?:right )?now)?"""),
    Regex("""(.+?) (?:local )?time(?: now)?"""),
    Regex("""(?:请问 *)?(?:现在 *)?(.+?) *(?:现在 *)?(?:是 *)?几点了?"""),
    Regex("""(?:请问 *)?(?:现在 *)?(.+?) *(?:当地 *)?时间""")
)
private val englishClock = DateTimeFormatter.ofPattern("HH:mm 'UTC'xxxxx\nEEEE, MMMM d, uuuu", Locale.ENGLISH)
private val chineseClock = DateTimeFormatter.ofPattern("HH:mm 'UTC'xxxxx\nuuuu年M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)

internal fun worldClockAnswer(text: String, instant: Instant, locale: Locale): String? {
    if (text.length !in 1..96 || text.any { it.isISOControl() }) return null
    val question = text.replace(spaces, " ").trim(' ').replaceFirst(ending, "").trimEnd(' ')
        .replace('’', '\'').lowercase()
    val name = clockQuestions.firstNotNullOfOrNull { it.matchEntire(question)?.groupValues?.get(1) } ?: return null
    val city = clockCities[name] ?: return null
    val time = try {
        instant.atZone(ZoneId.of(city.zone))
    } catch (_: DateTimeException) {
        return null
    }
    return if (locale.language == "zh") "${city.chinese} · ${time.format(chineseClock)}"
        else "${city.english} · ${time.format(englishClock)}"
}

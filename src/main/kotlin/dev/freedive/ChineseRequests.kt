package dev.freedive

private const val POLITE = "(?:请问)?[你您]?(?:能不能|可不可以|能否|能|可以|方便)?" +
    "(?:(?:请|麻烦|劳驾)[你您]?)?(?:帮忙|帮我|给我|替我)?"
private const val OPEN = "(?:打开|点开|调出来?|启动|开)"
private const val GO = "(?:带我)?(?:进[入到]?|点进|回到|前往|跳到|转到|去|到)"
private const val SWITCH = "(?:切到|切换到|切换至)"
private const val VIEW = "(?:看看|看一看|看一眼|查看|看|瞧瞧)"
private const val AFTER = "(?:(?:给我|让我|去)?(?:看看|看一看|看一眼|看一?下))?"
private const val LABEL = """[\u4e00-\u9fff“”]+?"""
private const val APP = " *[Aa][Pp][Pp]"
private const val TARGET = "($LABEL(?:$APP)?)"
private val verbFirst = Regex(
    """$POLITE(?:我?想要?|让我)?($OPEN|$GO$VIEW?|$SWITCH|$VIEW|显示|用)(?:一?下)?$TARGET$AFTER"""
)
private val objectFirst = Regex(
    """$POLITE(?:我?想要?)?把$TARGET(?:给我?|帮我)?($OPEN)(?:一?下)?$AFTER"""
)
private val topicFirst = Regex(
    """(?:我?想要?(?:$VIEW|用)(?:一?下)?)?$TARGET[，,]?$POLITE($OPEN|点进去|进去)(?:一?下)?$AFTER"""
)
private val preface = Regex("""^(?:请问|劳驾|麻烦(?:[你您]|一下)?)[，,]""")
private val ending = Regex(
    """(?:[，,]?(?:吧|呗|呀|啊|好吗|好不好|行吗|行不行|可以吗|吗))?(?:[，,]?谢谢[你您]?)?[。！？.!?]?$"""
)
private val wifi = Regex(" *[Ww][Ii]-?[Ff][Ii] *")

internal fun chineseDestination(request: String): Destination? {
    if (isAppRequest(request)) return null
    val phrase = wifi.replace(request, "无线网络").replaceFirst(preface, "").replace(ending, "")
    navigation(phrase)?.let { return it }
    val clauses = phrase.split('，', ',')
    if (clauses.size != 2) return null
    val target = navigation(clauses.first()) ?: return null

    // A reason may repeat the same target, never introduce another request.
    val reason = clauses.last()
    if (reason == "我自己看看" || reason == "我自己看一下") return target
    return target.takeIf { reason.startsWith("我想看看") && app(reason.removePrefix("我想看看")) == target }
}

private fun navigation(phrase: String): Destination? {
    verbFirst.matchEntire(phrase)?.let {
        val (verb, target) = it.destructured
        destination(target, verb)?.let { result -> return result }
    }
    val match = objectFirst.matchEntire(phrase) ?: topicFirst.matchEntire(phrase) ?: return null
    val (target, verb) = match.destructured
    return destination(target, verb)
}

private fun destination(target: String, verb: String): Destination? {
    val name = target.removeSurrounding("“", "”")
    // Polite wording must not redirect 启动应用 to App settings.
    if (verb == "启动" && name.startsWith("应用")) return null
    return app(name, verb) ?: settings(name, verb)
}

private const val PHONE = "(?:我?手机(?:上|里面?)?的?)"
private const val WHICH = "(?:[这那]一?[个款])"
private val appName = Regex(
    """(?:$PHONE|系统)?(?:自带的|默认的)?(?:我?(?:平时|平常|经常|常)(?:用的)?)?""" +
        """(?:$WHICH?(?:用来)?(听歌|听音乐|看照片|看图|拍照)(?:用)?的)?$WHICH?($LABEL)""" +
        """(?:$WHICH?(应用(?:程序)?|软件|$APP))?"""
)

private fun app(name: String, verb: String = ""): Destination? {
    val (purpose, label, suffix) = appName.matchEntire(name)?.destructured ?: return null
    val key = label.removeSurrounding("“", "”")
    if ((verb == "打开" || verb == "开") && suffix.isEmpty() && (key == "闹钟" || key == "音乐")) return null
    val target = when (key) {
        "相机", "照相机" -> Destination.CAMERA
        "计算器" -> Destination.CALCULATOR
        "地图" -> Destination.MAPS
        "浏览器", "网页浏览器" -> Destination.BROWSER
        "时钟", "闹钟", "闹钟列表", "闹铃列表" -> Destination.ALARMS
        "日历" -> Destination.CALENDAR
        "联系人", "联系人列表", "通讯录" -> Destination.CONTACTS
        "文件", "文件管理", "文件管理器" -> Destination.FILES
        "相册", "图库", "照片" -> Destination.GALLERY
        "音乐", "音乐播放器" -> Destination.MUSIC
        "播放器" -> if (purpose.isEmpty()) null else Destination.MUSIC
        else -> null
    }
    return when (purpose) {
        "听歌", "听音乐" -> target.takeIf { it == Destination.MUSIC }
        "看图", "看照片" -> target.takeIf { it == Destination.GALLERY }
        "拍照" -> target.takeIf { it == Destination.CAMERA }
        else -> target
    }
}

private val settingsHome = Regex("""(?:$PHONE|系统)?设置(?:的?(?:首页|主页|主?页面|主?界面))?""")
private const val IN_SETTINGS = "(?:手机|系统)?设置(?:里面?|中|下面?)"
private const val PAGE = "(?:[这那]一?[页栏项]|(?:[这那]个)?(?:页面|界面|地方))"
private val pageName = Regex(
    """($IN_SETTINGS(?:的|有个|去?$VIEW(?:一?下)?)?)?$PHONE?(?:[这那]个)?($LABEL)""" +
        """(?:的?(偏好设置|设置|选项))?(?:的?($PAGE))?"""
)
private val pageDescription = Regex(
    """(?:$IN_SETTINGS|手机上|手机里面?)?(?:能|可以)?(?:选择?|管理?|设置|修改|更改|改|调[整节]?|查看|看)""" +
        """($LABEL)的$PAGE"""
)
private val toggle = Regex("""(?:打开|开|启动|用|$SWITCH)""")

private fun settings(name: String, verb: String): Destination? {
    if (settingsHome.matches(name)) return Destination.SETTINGS
    pageDescription.matchEntire(name)?.let { return topic(it.groupValues[1]) }

    val (context, label, suffix, page) = pageName.matchEntire(name)?.destructured ?: return null
    val key = label.removeSurrounding("“", "”")
    val namedPage = suffix.isNotEmpty() || page.isNotEmpty()
    val mayToggle = suffix.isEmpty() && (page.isEmpty() || page.endsWith("项")) && toggle.matches(verb)
    return topic(key, namedPage || context.isNotEmpty(), mayToggle)
}

private fun topic(name: String, page: Boolean = true, mayToggle: Boolean = false): Destination? {
    // These are menu titles even without a separate word for settings.
    when (name) {
        "显示与亮度", "显示和亮度" -> return Destination.DISPLAY
        "声音和振动", "声音与振动" -> return Destination.SOUND
        "应用管理" -> return Destination.APPS
        "网络和互联网", "网络与互联网" -> return Destination.NETWORK
    }

    // 打开蓝牙 can mean enabling Bluetooth, even with a path through Settings.
    if (mayToggle) return null
    return when (name) {
        "无线网络", "无线局域网" -> Destination.WIFI
        "蓝牙" -> Destination.BLUETOOTH
        "省电模式", "节电模式" -> Destination.BATTERY
        "存储", "存储空间" -> Destination.STORAGE
        "语言" -> Destination.LANGUAGE
        "日期和时间", "日期与时间" -> Destination.DATE_TIME
        "无障碍", "无障碍功能", "辅助功能" -> Destination.ACCESSIBILITY
        else -> if (page) pageTopic(name) else null
    }
}

private fun pageTopic(name: String): Destination? = when (name) {
    "蓝牙设备" -> Destination.BLUETOOTH
    "显示", "屏幕" -> Destination.DISPLAY
    "声音", "音量" -> Destination.SOUND
    "应用", "应用程序", "已安装应用", "已安装的应用", "所有已安装应用", "所有已安装的应用" -> Destination.APPS
    "网络" -> Destination.NETWORK
    "存储占用" -> Destination.STORAGE
    "系统语言", "显示语言", "手机语言", "手机显示语言" -> Destination.LANGUAGE
    else -> null
}

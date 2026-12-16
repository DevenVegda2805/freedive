package dev.freedive

private const val POLITE = "(?:请|麻烦你?|能不能|可不可以|能否|能|可以)?(?:帮我|给我)?"
private const val OPEN = "(?:打开|点开|调出来?|启动)"
private const val GO = "(?:进入?|带我(?:去|到|进入?|回到)|回到|切到|切换到|切换至|前往|跳到|转到|去)"
private const val VIEW = "(?:看看|查看|看|用)"
private const val NAME = """([\u4e00-\u9fff“”]+?)"""
private val verbFirst = Regex(
    """$POLITE($OPEN|$GO|我想(?:$VIEW|$GO|$OPEN)|让我看看|显示|查看|看看)(?:一下)?$NAME"""
)
private val objectFirst = Regex("""(?:$POLITE|我想)把$NAME(?:给我|帮我)?($OPEN)(?:一下)?""")
private val topicFirst = Regex("""(?:我想$VIEW)?$NAME[，,]$POLITE($OPEN|点进去|进去)(?:一下)?""")
private val ending = Regex("""(?:吧|呗|好吗|可以吗|吗)?[。！？.!?]?$""")
private val wifi = Regex(" *[Ww][Ii]-?[Ff][Ii] *")

internal fun chineseDestination(request: String): Destination? {
    if (isAppRequest(request)) return null
    val phrase = ending.replace(wifi.replace(request, "无线网络"), "")
    topicFirst.matchEntire(phrase)?.let {
        val (target, verb) = it.destructured
        return destination(target, verb)
    }
    val clauses = phrase.split('，', ',')
    val target = navigation(clauses.first()) ?: return null
    if (clauses.size == 1) return target
    if (clauses.size != 2) return null

    // A reason may repeat the same target, never introduce another request.
    val reason = clauses.last()
    if (reason == "我自己看看" || reason == "我自己看一下") return target
    return target.takeIf { reason.startsWith("我想看看") && app(reason.removePrefix("我想看看")) == target }
}

private fun navigation(phrase: String): Destination? {
    verbFirst.matchEntire(phrase)?.let {
        val (verb, target) = it.destructured
        return destination(target, verb)
    }
    val (target, verb) = objectFirst.matchEntire(phrase)?.destructured ?: return null
    return destination(target, verb)
}

private fun destination(target: String, verb: String): Destination? {
    val name = target.removeSurrounding("“", "”")
    return app(name, verb) ?: settings(name, verb)
}

private val appName = Regex(
    """(?:手机(?:上|里)?的?|系统)?(?:自带的|默认的)?(?:我?(?:平时|平常|经常|常)(?:用的)?)?""" +
        """(?:(听歌|听音乐|看照片|看图|拍照)(?:用)?的)?(?:那个)?$NAME(应用(?:程序)?|软件)?"""
)

private fun app(name: String, verb: String = ""): Destination? {
    val (purpose, label, suffix) = appName.matchEntire(name)?.destructured ?: return null
    val key = label.removeSurrounding("“", "”")
    if (verb.endsWith("打开") && suffix.isEmpty() && (key == "闹钟" || key == "音乐")) return null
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

private val settingsHome = Regex("""(?:手机|系统)?设置(?:的?(?:首页|主页|页面|界面))?""")
private const val IN_SETTINGS = "(?:手机|系统)?设置(?:里|中)"
private val pageName = Regex(
    """($IN_SETTINGS(?:的|有个)?)?(?:手机(?:上|里)?的?)?$NAME""" +
        """(偏好设置|设置|选项)?(页面|界面|那一页|那个页面|那一栏|这一栏)?"""
)
private val pageDescription = Regex(
    """(?:$IN_SETTINGS|手机上|手机里)?(?:能|可以)?(?:选择?|管理?|设置|修改|改|调整|查看|看)$NAME""" +
        """的(?:地方|页面|界面|那一页|那个页面|那一栏)"""
)
private val toggle = Regex("""(?:我想)?(?:打开|启动|用|切到|切换到|切换至)""")

private fun settings(name: String, verb: String): Destination? {
    if (settingsHome.matches(name)) return Destination.SETTINGS
    pageDescription.matchEntire(name)?.let { return topic(it.groupValues[1]) }

    val (context, label, suffix, page) = pageName.matchEntire(name)?.destructured ?: return null
    val key = label.removeSurrounding("“", "”")
    val namedPage = suffix.isNotEmpty() || page.isNotEmpty()
    return topic(key, namedPage || context.isNotEmpty(), !namedPage && toggle.matches(verb))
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
    "应用", "应用程序", "已安装应用", "所有已安装应用" -> Destination.APPS
    "网络" -> Destination.NETWORK
    "存储占用" -> Destination.STORAGE
    "系统语言", "显示语言", "手机语言", "手机显示语言" -> Destination.LANGUAGE
    else -> null
}

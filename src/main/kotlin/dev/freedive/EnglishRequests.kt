package dev.freedive

private const val GREETING = """(?:(?:(?:hey|hi|hello|ok|okay)(?: freedive)?|excuse me),? )?"""
private const val MODAL = """(?:(?:can|could|would|will) (?:you|we) |let['’]s |let us )"""
private const val WANT = """(?:i (?:just )?(?:want|need)|i(?:['’]d| would) (?:just )?like)"""
private const val POLITE = """(?:(?:$MODAL|$WANT you to )(?:please,? )?|please,? $MODAL?)?(?:just |quickly )?"""
private const val PERSONAL = """(?:(?:can|could|may) i (?:please |just )?|$WANT to |i['’]m trying to )"""
private const val REQUEST = """$GREETING(?:$POLITE|$PERSONAL)"""
private const val TARGET = """(?:the |my )?([a-z][a-z '’&-]*?)"""
private const val ENDING = """(?: (?:for me|real quick|for a (?:sec|second|moment)))?(?:,? (?:please|thanks|thank you))?[.!?]?"""
private const val ON_PHONE = """(?: on (?:here|(?:my|this) (?:phone|device|screen)))?"""
private const val TO = """(?:to|into|over to)"""
private const val NAVIGATE = """(?:(?:go|jump|head|hop) $TO|bring up|pull up|navigate to)"""
private const val VIEW = """(?:use|see|open|check|view|look at|take a look at)"""
private const val MIND = """(?:would|do) you mind """

private val navigation = Regex(
    """$GREETING(?:$POLITE(?:$NAVIGATE|open|(?:take|bring|get) me $TO|help me (?:find|open|get $TO)|let me $VIEW)|""" +
        """$PERSONAL(?:$NAVIGATE|$VIEW|get $TO)|""" +
        """$MIND(?:opening|pulling up|bringing up|taking me $TO|(?:going|heading) $TO)) $TARGET$ON_PHONE$ENDING"""
)
private val openOrSwitch = Regex(
    """(?:$REQUEST(?:open up|switch (?:over )?to)|""" +
        """$GREETING$MIND(?:opening up|switching (?:over )?to)) $TARGET$ON_PHONE$ENDING"""
)
private val bringUp = Regex("""$REQUEST(?:bring|pull|open) $TARGET up$ON_PHONE$ENDING""")
private val getOnScreen = Regex("""${REQUEST}get $TARGET (?:up )?on (?:my|the) screen$ENDING""")

private const val PAGE = """(?:page|section|menu|screen|panel)"""
private const val OWNER = """(?:phone|device)['’]s """
private const val SETTINGS = """(?:(?:main|android|system|phone|device) |$OWNER)?settings"""
private const val SETTINGS_PATH = """(?:in|inside|under|of) (?:(?:the|my|this) )?$SETTINGS"""
private const val PAGE_DESCRIPTION = """(?:$PAGE|$SETTINGS(?: $PAGE)?|(?:$PAGE|part) $SETTINGS_PATH)"""
private val mainSettings = Regex(SETTINGS)
private val inSettings = Regex("""(.+?)(?: part)? $SETTINGS_PATH""")
private val namedPage = Regex("""(.+) $PAGE""")
private val pageFor = Regex("""$PAGE_DESCRIPTION (?:for|called|named) (?:the |my )?(?:$OWNER)?(.+)""")
private val managementPage = Regex("""$PAGE_DESCRIPTION (?:where i (?:can )?|to )manage (?:my )?((?:installed )?apps)""")
private val settingsPage = Regex("""(?:$OWNER)?(.+) (?:settings|options|preferences)""")

private fun Regex.capture(text: String) = matchEntire(text)?.groupValues?.get(1)

internal fun englishDestination(request: String): Destination? {
    // "Switch to Wi-Fi" and "bring Wi-Fi up" can mean enabling it.
    if (" up" in request || "switch" in request) {
        val ambiguous = openOrSwitch.capture(request) ?: bringUp.capture(request)
        if (ambiguous != null) return when (ambiguous) {
            "wi-fi", "wifi", "bluetooth", "battery saver" -> null
            else -> resolveName(ambiguous)
        }
    }
    navigation.capture(request)?.let { return resolveName(it) }
    return if (" screen" in request) getOnScreen.capture(request)?.let(::resolveName) else null
}

private fun resolvePage(name: String): Destination? {
    val path = inSettings.capture(name)
    val target = path ?: name
    val topic = pageFor.capture(target) ?: managementPage.capture(target) ?: namedPage.capture(target)

    // A page like "camera in settings" must never fall through to an app.
    val section = topic ?: target
    if (mainSettings.matches(section)) return Destination.SETTINGS
    val setting = settingsPage.capture(section)
    if (setting == "app" || setting == "application") return Destination.APPS
    if (setting != null) return settingsDestination(setting)
    return if (topic != null || path != null) settingsDestination(section) else null
}

private fun resolveName(name: String): Destination? {
    return when (name) {
        "wi-fi", "wifi" -> Destination.WIFI
        "bluetooth" -> Destination.BLUETOOTH
        "battery saver" -> Destination.BATTERY
        "camera", "camera app" -> Destination.CAMERA
        "calculator", "calculator app" -> Destination.CALCULATOR
        "maps", "map app", "maps app" -> Destination.MAPS
        "browser", "web browser", "browser app" -> Destination.BROWSER
        "alarms", "clock", "clock app", "alarm clock", "alarms clock",
        "alarm app", "alarms app", "alarm clock app" -> Destination.ALARMS
        "calendar", "calendar app" -> Destination.CALENDAR
        "contacts", "contacts app", "contact list", "address book" -> Destination.CONTACTS
        "files", "files app", "file manager" -> Destination.FILES
        "gallery", "photos", "photo gallery", "gallery app", "photos app" -> Destination.GALLERY
        "music", "music app", "music player" -> Destination.MUSIC
        "app management", "manage apps" -> Destination.APPS
        "storage" -> Destination.STORAGE
        "languages" -> Destination.LANGUAGE
        "date and time", "date & time" -> Destination.DATE_TIME
        "accessibility" -> Destination.ACCESSIBILITY
        else -> resolvePage(name)
    }
}

private fun settingsDestination(topic: String) = when (topic) {
    "wi-fi", "wifi", "wireless network" -> Destination.WIFI
    "bluetooth" -> Destination.BLUETOOTH
    "display", "screen" -> Destination.DISPLAY
    "sound", "audio", "volume", "sound and vibration", "sound & vibration" -> Destination.SOUND
    "battery saver", "power saver", "power saving" -> Destination.BATTERY
    "apps", "applications", "installed apps", "app management",
    "manage apps", "manage installed apps" -> Destination.APPS
    "network", "wireless", "network and internet", "network & internet" -> Destination.NETWORK
    "storage" -> Destination.STORAGE
    "language", "languages", "system language", "system languages" -> Destination.LANGUAGE
    "date and time", "date & time", "date time" -> Destination.DATE_TIME
    "accessibility" -> Destination.ACCESSIBILITY
    else -> null
}

package dev.freedive

private const val GREETING = """(?:(?:(?:hey|hi|hello|ok|okay)(?: freedive)?|excuse me),? )?"""
private const val MODAL = """(?:(?:can|could|would|will) (?:you|we) |let['’]s |let us )"""
private const val POLITE = """(?:$MODAL(?:please,? )?|please,? $MODAL?)?(?:just |quickly )?"""
private const val PERSONAL = """(?:(?:can|could|may) i (?:please |just )?|i (?:just )?(?:want|need) to |""" +
    """i['’]d (?:just )?like to |i['’]m trying to )"""
private const val REQUEST = """$GREETING(?:$POLITE|$PERSONAL)"""
private const val TARGET = """(?:the |my )?([a-z][a-z '’&-]*?)"""
private const val ENDING = """(?: (?:for me|real quick))?(?:,? (?:please|thanks|thank you))?[.!?]?"""
private const val ON_PHONE = """(?: on (?:my|this) (?:phone|device|screen))?"""
private const val NAVIGATE = """(?:go (?:to|into)|bring up|pull up|switch (?:over )?to|navigate to|jump to|head to)"""
private const val VIEW = """(?:use|see|open|check|view|look at)"""

private val navigation = Regex(
    """$GREETING(?:$POLITE(?:$NAVIGATE|open|(?:take|bring|get) me (?:to|into)|help me (?:find|open|get to)|let me $VIEW)|""" +
        """$PERSONAL(?:$NAVIGATE|$VIEW|get (?:to|into))|""" +
        """would you mind (?:opening|pulling up|bringing up|taking me to)) $TARGET$ON_PHONE$ENDING"""
)
private val bringUp = Regex("""$REQUEST(?:bring|pull) $TARGET up$ON_PHONE$ENDING""")
private val getOnScreen = Regex("""${REQUEST}get $TARGET (?:up )?on (?:my|the) screen$ENDING""")

private const val PAGE = """(?:page|section|menu|screen)"""
private val inSettings = Regex("""(.+) in (?:android |system |phone )?settings""")
private val namedPage = Regex("""(.+) $PAGE""")
private val pageFor = Regex("""$PAGE for (?:the |my )?(?:phone['’]s )?(.+)""")
private val managementPage = Regex("""$PAGE (?:where i (?:can )?|to )(manage .+)""")

internal fun englishDestination(request: String): Destination? {
    val match = navigation.matchEntire(request) ?: getOnScreen.matchEntire(request)
    if (match != null) return resolveName(match.groupValues[1])

    // "Bring Wi-Fi up" can mean enabling it.
    val name = bringUp.matchEntire(request)?.groupValues?.get(1) ?: return null
    return when (name) {
        "wi-fi", "wifi", "bluetooth", "battery saver" -> null
        else -> resolveName(name)
    }
}

private fun resolveName(name: String): Destination? {
    val path = inSettings.matchEntire(name)?.groupValues?.get(1)
    val target = path ?: name
    val topic = namedPage.matchEntire(target)?.groupValues?.get(1)
        ?: pageFor.matchEntire(target)?.groupValues?.get(1)
        ?: managementPage.matchEntire(target)?.groupValues?.get(1)

    // Keep the page context so "camera in settings" cannot launch the camera.
    val normalized = when {
        path != null -> (topic ?: target).removeSuffix(" settings") + " settings"
        topic != null -> "$topic page"
        else -> name
    }
    return when (normalized) {
        "wi-fi", "wifi", "wi-fi page", "wifi page", "wireless network page" -> Destination.WIFI
        "bluetooth", "bluetooth page" -> Destination.BLUETOOTH
        "sound and vibration page", "sound & vibration page" -> Destination.SOUND
        "battery saver", "battery saver page", "power saving page", "power saver page" -> Destination.BATTERY
        "settings", "settings page", "main settings", "main settings page",
        "system settings", "android settings", "phone settings" -> Destination.SETTINGS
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
        "app settings", "app settings page", "apps settings", "application settings", "app management",
        "manage apps", "app management settings", "manage apps page", "manage installed apps page" -> Destination.APPS
        "wireless settings", "network and internet page", "network & internet page" -> Destination.NETWORK
        "storage", "storage page" -> Destination.STORAGE
        "languages", "language page", "languages page" -> Destination.LANGUAGE
        "date and time", "date & time", "date and time page", "date & time page" -> Destination.DATE_TIME
        "accessibility", "accessibility page" -> Destination.ACCESSIBILITY
        else -> settingsDestination(normalized)
    }
}

private val settingsPage = Regex("""(.+) (?:settings|options|preferences)(?: page)?""")

private fun settingsDestination(name: String) = when (settingsPage.matchEntire(name)?.groupValues?.get(1)) {
    "wi-fi", "wifi", "wireless network" -> Destination.WIFI
    "bluetooth" -> Destination.BLUETOOTH
    "display", "screen" -> Destination.DISPLAY
    "sound", "audio", "volume", "sound and vibration", "sound & vibration" -> Destination.SOUND
    "battery saver", "power saver", "power saving" -> Destination.BATTERY
    "network", "network and internet", "network & internet" -> Destination.NETWORK
    "storage" -> Destination.STORAGE
    "language", "system language" -> Destination.LANGUAGE
    "date and time", "date & time", "date time" -> Destination.DATE_TIME
    "accessibility" -> Destination.ACCESSIBILITY
    else -> null
}

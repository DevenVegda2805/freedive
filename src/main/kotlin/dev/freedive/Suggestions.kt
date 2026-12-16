package dev.freedive

// Only a user request can reach this fallback. The result still needs Preview and Confirm.
internal fun suggestCommand(text: String, hasLabel: (String) -> Boolean = { true }): String? {
    if (text.length !in 2..80) return null
    when (val command = parseCommand(text)) {
        null -> Unit
        is Command.Open -> if (hasLabel(command.name)) return null
        else -> return null
    }
    val request = text.trim(' ')
    val destination = if (request.all { it.code < 128 || it == '’' }) {
        englishDestination(request.lowercase())
    } else {
        chineseDestination(request)
    } ?: return null
    return "Open ${destination.title}"
}

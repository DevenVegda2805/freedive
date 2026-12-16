package dev.freedive

// Only a user request can reach this fallback. The result still needs Preview and Confirm.
internal fun suggestCommand(text: String): String? {
    if (text.length !in 2..80 || parseCommand(text) != null) return null
    val request = text.trim(' ')
    val destination = if (request.all { it.code < 128 || it == '’' }) {
        englishDestination(request.lowercase())
    } else {
        chineseDestination(request)
    } ?: return null
    return "Open ${destination.title}"
}

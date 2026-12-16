package dev.freedive

internal fun suggestCommand(text: String): String? = ParsedRequest(text).suggestCommand()

// Only a user request can reach this fallback. The result still needs Preview and Confirm.
internal fun ParsedRequest.suggestCommand(): String? {
    if (text.length !in 2..80 || command != null) return null
    val request = text.trim(' ')
    val destination = if (request.all { it.code < 128 || it == '’' }) {
        englishDestination(request.lowercase())
    } else {
        chineseDestination(request)
    } ?: return null
    return "Open ${destination.title}"
}

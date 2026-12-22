package dev.freedive

/** A single, explicitly started sequence, owned by the main thread. */
internal class FollowUpVoice(private val now: () -> Long) {
    companion object {
        const val LIMIT_MS = 120_000L
    }

    private enum class Stage { LISTENING, RUNNING, WAITING, STOPPED }

    private val deadline = now() + LIMIT_MS
    private var stage = Stage.LISTENING

    val listening get() = live && stage == Stage.LISTENING
    val running get() = live && stage == Stage.RUNNING
    val waiting get() = live && stage == Stage.WAITING
    val live get() = stage != Stage.STOPPED && now() < deadline

    fun submit() = move(Stage.LISTENING, Stage.RUNNING)

    fun interrupt() = move(Stage.RUNNING, Stage.LISTENING)

    fun complete() = move(Stage.RUNNING, Stage.WAITING)

    fun resume() = move(Stage.WAITING, Stage.LISTENING)

    fun stop() {
        stage = Stage.STOPPED
    }

    private fun move(from: Stage, to: Stage): Boolean {
        if (!live || stage != from) return false
        stage = to
        return true
    }
}

private val voiceAddress = Regex("""^(?:(?:hey +)?pip(?:[,，] *| +))?(?:(?:can|could) +you +)?(?:please +|请)?""")

private val sharingStops = setOf(
    "stop listening", "stop sharing", "stop screen sharing", "stop sharing my screen", "stop sharing the screen",
    "stop hands-free", "stop hands free", "停止共享", "停止共享屏幕", "停止聆听"
)
private val compactStops = sharingStops.map { it.replace(" ", "") }.toSet()
private val repeatedStop = Regex("""(?:no[ ,.!?]+)?stop(?:[ ,.!?]+stop)+""")

private fun String.stopWords() = trim().trimEnd('.', '!', '?', '。', '！', '？').trimEnd().lowercase()
    .replaceFirst(voiceAddress, "").removeSuffix(" please").trimEnd(',', ' ')

internal fun String.partialSharingStop(): Boolean {
    val prefix = stopWords().replace(" ", "")
    return prefix.length >= 2 && compactStops.any { it.startsWith(prefix) }
}

internal fun isVoiceFollowUpStop(text: String, fragmented: Boolean = false): Boolean {
    // Match a whole request so “Where is Stop?” stays a question.
    val words = text.stopWords()
    return words in sharingStops || words.length <= 96 && repeatedStop.matches(words) ||
        fragmented && words.replace(" ", "") in compactStops ||
        parseCommand(words) == Command.Stop
}

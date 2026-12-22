package dev.freedive

import android.util.JsonReader
import android.util.JsonToken

// The model can propose just one action against one observation.
internal sealed interface AgentAction {
    sealed interface Launch : AgentAction {
        val launchOnly: Boolean get() = false
    }
    data class Open(
        val app: String, val target: String? = null, val pointOnly: Boolean = false, override val launchOnly: Boolean = false
    ) : Launch
    data class DefaultApp(val handler: AndroidHandler, override val launchOnly: Boolean = false) : Launch
    data class Settings(val page: SettingsPage) : Launch {
        override val launchOnly get() = true
    }
    data class AppSearch(val app: String, val query: String, val resultsOnly: Boolean = false) : Launch
    data class LocateApp(val app: String) : AgentAction
    data object Apps : AgentAction
    data class Search(val request: WebSearch, val browser: Boolean = false, val resultsOnly: Boolean = false) : Launch
    data class Tap(val id: Int, val finishOnSelection: Boolean = false) : AgentAction
    data class Hold(val id: Int) : AgentAction
    data class Swipe(val direction: ScrollDirection, val id: Int? = null) : AgentAction
    data class Drag(val from: Int, val to: Int) : AgentAction
    data class Point(val id: Int) : AgentAction
    data class Type(val id: Int, val text: String, val submit: Boolean = false) : AgentAction
    data class Volume(val step: VolumeStep) : AgentAction
    // Only a complete user command can create this action.
    data class Timer(val request: Command.Timer) : AgentAction
    data object Submit : AgentAction
    data class Scroll(val direction: ScrollDirection, val id: Int?) : AgentAction
    data class Draw(val drawing: InkDrawing, val canvas: Int?, val append: Boolean = false) : AgentAction
    data class Answer(val text: String, val anchor: Int? = null) : AgentAction
    data class Draft(val subject: String, val body: String) : AgentAction
    data class Done(val evidence: String) : AgentAction
    data class Navigate(val key: SystemNavigation, val follow: Boolean = false) : AgentAction
    data object Wait : AgentAction
    data object Inspect : AgentAction
    data class Group(val id: Int) : AgentAction
    data class Blocked(val reason: BlockReason? = null) : AgentAction
}

// Model reports are hints. Only Android can establish a recovery condition.
internal enum class BlockReason(val message: Int) {
    MISSING_TARGET(R.string.agent_target_missing),
    KEYBOARD(R.string.agent_keyboard_blocking),
    LOADING(R.string.agent_loading_timeout),
    AMBIGUOUS(R.string.agent_ambiguous),
    UNAVAILABLE_APP(R.string.agent_missing),
    SENSITIVE(R.string.agent_restricted),
    UNCERTAIN(R.string.agent_unverified),
    UNSUPPORTED(R.string.agent_unsupported)
}

// Pip can use its own overlay and Android shortcuts without inspecting Settings.
internal fun AgentAction.availableFromSettings() = when (this) {
    is AgentAction.Answer, is AgentAction.Launch, is AgentAction.Draft,
    is AgentAction.LocateApp, AgentAction.Apps -> true
    is AgentAction.Draw -> canvas == null
    is AgentAction.Navigate -> when (key) {
        SystemNavigation.HIDE_KEYBOARD -> false
        SystemNavigation.HOME, SystemNavigation.BACK, SystemNavigation.ALL_APPS,
        SystemNavigation.RECENTS, SystemNavigation.NOTIFICATIONS, SystemNavigation.QUICK_SETTINGS -> true
    }
    else -> false
}

internal const val AGENT_REPLY_LIMIT = 16_384
internal const val AGENT_TURN_LIMIT = 20
internal const val AGENT_HISTORY_LIMIT = 10

private fun JsonReader.positiveId(): Int {
    require(peek() == JsonToken.NUMBER)
    return nextString().toInt().also { require(it in 1..AGENT_MAX_ITEMS) }
}

private fun JsonReader.agentText(limit: Int): String {
    require(peek() == JsonToken.STRING)
    return nextString().also { require(it == it.trim() && it.isVisibleValue(limit)) }
}

internal fun parseAgentAction(content: String): AgentAction = requireNotNull(parseAgentReply(content).action)

internal fun parseAgentReply(content: String, usage: PlannerUsage? = null): PlannerResult {
    require(content.length in 2..AGENT_REPLY_LIMIT)
    if ("\"tool\"" in content) {
        val objectValue = checkedObject(content)
        if (objectValue.has("tool")) return PlannerResult(usage = usage, pip = parsePipProposal(objectValue))
    }
    return strictReader(content).use { reader ->
        reader.beginObject()
        val first = reader.nextName()
        val result = when (first) {
            "objective", "requirements", "action" -> reader.proposal(first, usage) {
                reader.beginObject()
                readAction(reader, reader.nextName())
            }
            else -> PlannerResult(usage = usage, action = readAction(reader, first))
        }
        require(reader.peek() == JsonToken.END_DOCUMENT)
        result
    }
}

private fun readAction(reader: JsonReader, first: String): AgentAction {
    var primary: String? = null
    var value: String? = null
    var extra: String? = null
    var index: Int? = null
    var to: Int? = null
    var drawing: InkDrawing? = null
    val keys = mutableSetOf<String>()
    do {
        val key = if (keys.isEmpty()) first else reader.nextName()
        require(keys.size < 4 && keys.add(key))
        when (key) {
            "continue", "submit", "only", "browser" -> require(reader.peek() == JsonToken.BOOLEAN && reader.nextBoolean())
            "to" -> to = reader.positiveId()
            "id", "canvas", "anchor" -> index = reader.positiveId()
            "text", "query" -> extra = reader.agentText(MAX_ENTRY)
            "target", "pointAt" -> extra = reader.agentText(MAX_LABEL)
            "body" -> {
                require(reader.peek() == JsonToken.STRING)
                extra = reader.nextString().also { require(validDraftPart(it, subject = false)) }
            }
            else -> {
                require(primary == null)
                primary = key
                when (key) {
                    "tap", "select", "point", "type", "hold", "drag", "group" -> index = reader.positiveId()
                    "draw", "addInk" -> drawing = requireNotNull(InkDrawing.read(reader))
                    "answer" -> {
                        require(reader.peek() == JsonToken.STRING)
                        value = reader.nextString().also { require(validAnswerText(it)) }
                    }
                    "subject" -> {
                        require(reader.peek() == JsonToken.STRING)
                        value = reader.nextString().also { require(validDraftPart(it, subject = true)) }
                    }
                    "open", "locateApp", "defaultApp", "search", "appSearch", "settings", "scroll", "swipe", "volume", "done" ->
                        value = reader.agentText(MAX_LABEL)
                    "blocked" -> if (reader.peek() == JsonToken.STRING) value = reader.agentText(24)
                        else require(reader.peek() == JsonToken.BOOLEAN && reader.nextBoolean())
                    "wait", "inspect", "apps" -> require(reader.peek() == JsonToken.BOOLEAN && reader.nextBoolean())
                    else -> require(SystemNavigation.entries.any { it.tool == key } &&
                        reader.peek() == JsonToken.BOOLEAN && reader.nextBoolean())
                }
            }
        }
    } while (reader.hasNext())
    reader.endObject()
    if (keys == setOf("submit")) return AgentAction.Submit
    val action = requireNotNull(primary)
    val other = keys - action
    when (action) {
        "home", "back", "hideKeyboard" -> require(other.isEmpty() || other == setOf("continue"))
        "open" -> require(other.size <= 1 && other.all { it in setOf("target", "pointAt", "only") })
        "defaultApp" -> require(other.isEmpty() || other == setOf("only"))
        "type" -> require(other == setOf("text") || other == setOf("text", "submit"))
        "search" -> require("query" in other && other.all { it == "query" || it == "browser" || it == "only" })
        "appSearch" -> require(other == setOf("query") || other == setOf("query", "only"))
        "drag" -> require(other == setOf("to") && index != to)
        "scroll", "swipe" -> require(other.isEmpty() || other == setOf("id"))
        "draw" -> require(other.isEmpty() || other == setOf("canvas"))
        "answer" -> require(other.isEmpty() || other == setOf("anchor"))
        "subject" -> require(other == setOf("body"))
        else -> require(other.isEmpty())
    }
    return when (action) {
        "open" -> AgentAction.Open(requireNotNull(value), extra, "pointAt" in other, "only" in other)
        "locateApp" -> AgentAction.LocateApp(requireNotNull(value))
        "settings" -> AgentAction.Settings(SettingsPage.entries.single { it.tool == value })
        "volume" -> AgentAction.Volume(VolumeStep.entries.single { it.name.lowercase() == value })
        "defaultApp" -> AgentAction.DefaultApp(AndroidHandler.entries.single { it.tool == value }, "only" in other)
        "apps" -> AgentAction.Apps
        "appSearch" -> AgentAction.AppSearch(requireNotNull(value), requireNotNull(extra), "only" in other)
        "search" -> AgentAction.Search(WebSearch(SearchSite.valueOf(requireNotNull(value).uppercase()),
            requireNotNull(extra)), "browser" in other, "only" in other)
        "type" -> AgentAction.Type(requireNotNull(index), requireNotNull(extra), "submit" in other)
        "tap", "select" -> AgentAction.Tap(requireNotNull(index), finishOnSelection = action == "select")
        "hold" -> AgentAction.Hold(requireNotNull(index))
        "swipe" -> AgentAction.Swipe(ScrollDirection.valueOf(requireNotNull(value).uppercase()), index)
        "drag" -> AgentAction.Drag(requireNotNull(index), requireNotNull(to))
        "point" -> AgentAction.Point(requireNotNull(index))
        "scroll" -> AgentAction.Scroll(ScrollDirection.valueOf(requireNotNull(value).uppercase()), index)
        "draw" -> AgentAction.Draw(requireNotNull(drawing), index)
        "addInk" -> AgentAction.Draw(requireNotNull(drawing), null, append = true)
        "answer" -> AgentAction.Answer(requireNotNull(value), index)
        "subject" -> AgentAction.Draft(requireNotNull(value), requireNotNull(extra))
        "done" -> AgentAction.Done(requireNotNull(value))
        "wait" -> AgentAction.Wait
        "inspect" -> AgentAction.Inspect
        "group" -> AgentAction.Group(requireNotNull(index))
        "blocked" -> AgentAction.Blocked(value?.let { reason ->
            BlockReason.entries.single { it.name.lowercase() == reason }
        })
        else -> AgentAction.Navigate(SystemNavigation.entries.single { it.tool == action }, "continue" in other)
    }
}

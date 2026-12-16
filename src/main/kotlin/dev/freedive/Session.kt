package dev.freedive

data class Item(val id: Int, val label: String, val enabled: Boolean = true)
data class Screen(val revision: Long, val visible: List<Item>)

sealed interface Action {
    data class Open(val item: Item) : Action
    data class Point(val item: Item) : Action
    data class Handoff(val destination: Destination) : Action
}

internal fun demoLabel(name: String): String = when (name) {
    "潮汐" -> "Tide"
    "珊瑚礁" -> "Reef"
    else -> name
}

fun Screen.unique(name: String): Item? {
    val item = visible.singleOrNull { it.label.equals(name, ignoreCase = true) } ?: return null
    return item.takeIf { it.enabled && visible.count { row -> row.id == it.id } == 1 }
}

class Session {
    private data class Preview(val command: String, val screen: Screen, val action: Action)
    private var pending: Preview? = null
    private var hint: Pair<Screen, Item>? = null
    val hasPendingWork: Boolean get() = pending != null || hint != null

    fun edit() { pending = null }

    fun cancel() {
        edit()
        hint = null
    }

    fun preview(command: String, screen: Screen): Action? {
        val previous = hint
        cancel()
        val snapshot = screen.copy(visible = screen.visible.toList())
        val action = when (val parsed = parseCommand(command)) {
            is Command.Guide -> {
                val target = snapshot.unique(demoLabel(parsed.name)) ?: return null
                hint = snapshot to target
                return Action.Point(target)
            }
            Command.FollowUp -> {
                if (previous == null || previous.first != snapshot) return null
                Action.Open(previous.second)
            }
            is Command.Launch -> Action.Handoff(parsed.destination)
            is Command.Open -> Action.Open(snapshot.unique(demoLabel(parsed.name)) ?: return null)
            else -> return null
        }
        pending = Preview(command, snapshot, action)
        return action
    }

    fun confirm(command: String, screen: Screen): Action? {
        val approval = pending
        cancel()
        if (approval == null || approval.command != command || approval.screen != screen) return null
        val action = approval.action
        if (action is Action.Open && screen.unique(action.item.label) != action.item) return null
        return action
    }
}

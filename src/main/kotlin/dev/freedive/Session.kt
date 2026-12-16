package dev.freedive

data class Item(val id: Int, val label: String, val enabled: Boolean = true)
data class Screen(val revision: Long, val visible: List<Item>)

sealed interface Action {
    data class Open(val item: Item) : Action
    data object WifiSettings : Action
}

class Session {
    private data class Preview(val command: String, val screen: Screen, val action: Action)
    private var pending: Preview? = null

    fun cancel() {
        pending = null
    }

    fun preview(command: String, screen: Screen): Action? {
        cancel()
        val action = resolve(command, screen) ?: return null
        pending = Preview(command, screen.copy(visible = screen.visible.toList()), action)
        return action
    }

    fun confirm(command: String, screen: Screen): Action? {
        val approval = pending ?: return null
        cancel()
        if (approval.command != command || approval.screen != screen) return null
        return resolve(command, screen)?.takeIf { it == approval.action }
    }

    private fun resolve(command: String, screen: Screen): Action? {
        val text = command.trim().lowercase()
        if (text in setOf("open wi-fi settings", "open wifi settings")) return Action.WifiSettings
        if (!text.startsWith("open ")) return null
        val name = text.removePrefix("open ").trim()
        if (name.isEmpty()) return null
        val item = screen.visible.singleOrNull { it.label.lowercase() == name } ?: return null
        if (!item.enabled || screen.visible.count { it.id == item.id } != 1) return null
        return Action.Open(item)
    }
}

package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent

// Only named navigation actions can reach performGlobalAction.
internal enum class SystemNavigation(val tool: String, val action: Int, val label: Int) {
    HOME("home", AccessibilityService.GLOBAL_ACTION_HOME, R.string.agent_home),
    ALL_APPS("allApps", AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS, R.string.agent_all_apps),
    BACK("back", AccessibilityService.GLOBAL_ACTION_BACK, R.string.agent_back),
    HIDE_KEYBOARD("hideKeyboard", AccessibilityService.GLOBAL_ACTION_BACK, R.string.agent_hide_keyboard),
    RECENTS("recents", AccessibilityService.GLOBAL_ACTION_RECENTS, R.string.agent_recents),
    NOTIFICATIONS("notifications", AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, R.string.agent_notifications),
    QUICK_SETTINGS("quick_settings", AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, R.string.agent_quick_settings)
}

internal fun Context.homePackage(): String? =
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).resolveActivity(packageManager)?.packageName

internal data class NavigationRequest(
    val key: SystemNavigation, val destination: String? = null, val acceptsKeyboard: Boolean = false
)

private val polite = Regex("""^(?:(?:can|could|would) you )?(?:please |请)""", RegexOption.IGNORE_CASE)
private val asking = Regex("""^(?:can|could|would) you """, RegexOption.IGNORE_CASE)
private val backKey = Regex("""(?:press|tap|go) (?:the )?back(?: key| button)?""", RegexOption.IGNORE_CASE)
private val backTo = Regex("""(?:(?:go |take me )?back to |return to |返回到?)(.+)""", RegexOption.IGNORE_CASE)
private val keyboard = Regex(
    """(?:(?:hide|dismiss|close) (?:the )?keyboard|put (?:the )?keyboard away|收起键盘)""", RegexOption.IGNORE_CASE
)
private val home = Regex(
    """(?:take me home|(?:go|return|take me(?: out)?) to (?:the )?(?:home screen|launcher))""" +
        """(?: without (?:changing|editing|saving|closing) .+)?""", RegexOption.IGNORE_CASE
)
private val panel = Regex(
    """(?:(?:show(?: me)?|open|bring up|pull down) )?(?:my |the )?""" +
        """(recent apps|recents|app switcher|notifications|notification shade|quick settings|all apps|app drawer)""",
    RegexOption.IGNORE_CASE
)

// A system key must be the whole instruction. The last word of a search can be "Home".
internal fun String.requestedNavigation(): NavigationRequest? {
    val body = trimEnd('.', '!', '?', '。', '！', '？').replaceFirst(polite, "").replaceFirst(asking, "")
    val named = body.namedControlStep()
    if (named == ControlStep.Home || home.matches(body)) return NavigationRequest(SystemNavigation.HOME)
    if (named == ControlStep.Back || backKey.matches(body))
        return NavigationRequest(SystemNavigation.BACK, acceptsKeyboard = true)
    if (named == ControlStep.Recents) return NavigationRequest(SystemNavigation.RECENTS)
    if (body.equals("take me back", true) || body.equals("previous screen", true))
        return NavigationRequest(SystemNavigation.BACK)
    backTo.matchEntire(body)?.let { return NavigationRequest(SystemNavigation.BACK, it.groupValues[1]) }
    if (keyboard.matches(body)) return NavigationRequest(SystemNavigation.HIDE_KEYBOARD)
    return when (panel.matchEntire(body)?.groupValues?.get(1)?.lowercase() ?: body) {
        "recent apps", "recents", "app switcher", "打开最近应用" -> NavigationRequest(SystemNavigation.RECENTS)
        "notifications", "notification shade", "打开通知栏" -> NavigationRequest(SystemNavigation.NOTIFICATIONS)
        "quick settings", "打开快捷设置" -> NavigationRequest(SystemNavigation.QUICK_SETTINGS)
        "app drawer", "all apps", "打开应用抽屉" -> NavigationRequest(SystemNavigation.ALL_APPS)
        else -> null
    }
}

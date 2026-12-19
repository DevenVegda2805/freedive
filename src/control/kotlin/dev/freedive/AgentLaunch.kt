package dev.freedive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri

// The model supplies a label or a search site. Only Android resolves the actual application.
internal class AgentLaunch(
    val label: String,
    val packageName: String,
    val decision: Decision,
    private val intent: Intent,
    val app: LaunchableApp? = null,
    val systemPage: Boolean = false
) {
    // Recheck after preview on the read executor. Keep package scans off the Stop button's thread.
    fun checkedIntent(context: Context): Intent? = try {
        val current = if (app == null) intent else AppDirectory(context).checkedIntent(app)
        current?.takeIf { it.resolveActivity(context.packageManager)?.packageName == packageName }
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    } catch (_: RuntimeException) {
        null
    }
}

private val pageQuestion = Regex(
    """\b(?:show|where|open|find|locate|take me|bring up|go to)\b|打开|查看|显示|在哪|带我去""",
    RegexOption.IGNORE_CASE
)
private val differentTask = Regex(
    """\b(?:enable|disable|delete|turn|toggle|switch|change|set|grant|search|google|youtube|and then)\b|开启|关闭|修改|搜索|切换""",
    RegexOption.IGNORE_CASE
)

// Only a user-named Android page can end a run in protected system UI.
internal fun requestedSettingsPage(goal: String): Destination? {
    if (differentTask.containsMatchIn(goal)) return null
    val explicit = (parseCommand(goal) as? Command.Launch)?.destination as? Destination
    if (explicit != null) return explicit.takeIf { it.isSettingsPage }
    if (!pageQuestion.containsMatchIn(goal) || !goal.mentions("settings") && "设置" !in goal) return null
    return Destination.entries.singleOrNull { page ->
        page != Destination.SETTINGS && page.isSettingsPage && (
            goal.mentions(page.title.removeSuffix(" settings")) ||
                page.chineseName.removeSuffix("设置") in goal ||
                page.aliases.any { goal.mentions(it) }
            )
    }
}

private fun Context.systemLaunch(page: Destination): AgentLaunch? {
    val intent = page.intent(this)
    val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
    val info = packageManager.resolveActivity(intent, flags)?.activityInfo ?: return null
    if (!info.exported || !info.enabled || info.packageName == "android") return null
    intent.setClassName(info.packageName, info.name)
    return AgentLaunch(page.title, info.packageName, Decision.DIRECT, intent, systemPage = true)
}

internal fun Context.agentLaunch(
    goal: String, action: AgentAction, apps: List<LaunchableApp>, browser: Boolean, continuing: Boolean
): AgentLaunch? {
    val intent: Intent
    val decision: Decision
    val label: String
    var app: LaunchableApp? = null
    when (action) {
        is AgentAction.Open -> {
            val page = requestedSettingsPage(goal)
            if (page != null && (page.title.equals(action.app, true) || action.app == page.chineseName)) {
                return systemLaunch(page)
            }
            app = resolveApp(action.app, apps) ?: return null
            label = app.label
            intent = Intent.makeMainActivity(ComponentName(app.packageName, app.className))
            decision = if (firstLaunch(goal, "", listOf(label)) != null) Decision.DIRECT else Decision.REVIEW
        }
        is AgentAction.Search -> {
            decision = action.request.agentDecision(goal, continuing)
            if (decision == Decision.MANUAL) return null
            label = action.request.site.label
            intent = if (browser) {
                // Ask Android for the default browser without resolving the same app link again.
                val handler = Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
                    .resolveActivity(packageManager) ?: return null
                if (!controlApp(handler.packageName, packageName)) return null
                action.request.browserIntent().setPackage(handler.packageName)
            } else action.request.intent(this)
        }
        else -> return null
    }
    val component = intent.resolveActivity(packageManager) ?: return null
    if (!controlApp(component.packageName, packageName)) return null
    intent.component = component
    return AgentLaunch(label, component.packageName, decision, intent, app)
}

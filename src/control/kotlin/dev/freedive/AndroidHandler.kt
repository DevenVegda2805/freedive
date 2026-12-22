package dev.freedive

import android.app.DownloadManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import android.provider.Telephony
import androidx.core.net.toUri

internal enum class AndroidHandler(val destination: Destination? = null, val custom: (() -> Intent)? = null) {
    CAMERA(Destination.CAMERA),
    BROWSER(Destination.BROWSER),
    CALCULATOR(Destination.CALCULATOR),
    CALENDAR(Destination.CALENDAR),
    CONTACTS(Destination.CONTACTS),
    EMAIL(custom = { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL) }),
    FILES(Destination.FILES),
    DOWNLOADS(custom = { Intent(DownloadManager.ACTION_VIEW_DOWNLOADS) }),
    GALLERY(Destination.GALLERY),
    MAPS(Destination.MAPS),
    MESSAGING(custom = { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING) }),
    MUSIC(Destination.MUSIC)
}

internal val AndroidHandler.tool get() = name.lowercase()
internal fun AndroidHandler.intent() = destination?.intent() ?: requireNotNull(custom).invoke()

// Check the role the model chose. Never use these names to select a route.
private val AndroidHandler.names get() = destination?.let {
    listOf(tool, it.title, it.chineseName, *it.aliases)
} ?: listOf(tool)

internal fun AndroidHandler.isNamedIn(goal: String) = names.any(goal::supplies)

internal val androidHandlerTools = AndroidHandler.entries.joinToString(",") { it.tool }

private fun Context.resolvedActivity(intent: Intent): ActivityInfo? {
    // Launcher categories do not have to declare CATEGORY_DEFAULT.
    val flags = if (intent.component == null && intent.action != Intent.ACTION_MAIN) PackageManager.MATCH_DEFAULT_ONLY else 0
    val info = packageManager.resolveActivity(intent, flags)?.activityInfo ?: return null
    val owner = info.applicationInfo ?: return null
    if (!info.enabled || !info.exported || !info.permission.isNullOrEmpty() || !owner.enabled ||
        !controlApp(info.packageName, packageName) || owner.packageName != info.packageName ||
        UserHandle.getUserHandleForUid(owner.uid) != Process.myUserHandle()) return null

    // A chooser returned by Android is not one of the matching activities.
    if (intent.component == null) {
        val matches = packageManager.queryIntentActivities(intent, flags)
        if (matches.none { it.activityInfo?.packageName == info.packageName && it.activityInfo.name == info.name }) return null
    }
    return info
}

internal fun Context.defaultLaunch(
    handler: AndroidHandler, apps: List<LaunchableApp>, goal: String, verifyRoleName: Boolean = false,
    progress: AgentProgress? = null
): AgentLaunch? {
    val request = handler.intent()
    val category = request.selector ?: request
    val candidate = resolvedActivity(category)
    // The browser probe is only a query. No URL is ever opened.
    val preferred = when (handler) {
        AndroidHandler.BROWSER -> resolvedActivity(
            Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        )?.packageName
        AndroidHandler.MESSAGING -> Telephony.Sms.getDefaultSmsPackage(this)
        else -> null
    }
    val destination = preferred ?: candidate?.packageName ?: return null
    val app = apps.singleOrNull { it.packageName == destination } ?: return null
    if (apps.uniqueApp(app.label) != app) return null

    val intent = if (preferred != null) {
        val launch = Intent.makeMainActivity(ComponentName(app.packageName, app.className))
        if (resolvedActivity(launch)?.applicationInfo?.uid != app.uid) return null
        launch
    } else {
        if (candidate == null || candidate.applicationInfo?.uid != app.uid) return null
        category.setClassName(candidate.packageName, candidate.name)
    }
    val role = handler == AndroidHandler.BROWSER || handler == AndroidHandler.MESSAGING
    val conflicting = role && (preferred == null || candidate != null && candidate.packageName != preferred)
    val task = progress ?: if (goal.isBlank()) null else AgentProgress(goal)
    val roleNamed = task != null && handler.isNamedIn(goal) && !task.conflictingApp(app, apps) &&
        (verifyRoleName && handler.destination != null && handler.destination == goal.launchDestination() ||
            handler.names.any { goal.supplies(it) && task.openDecision(it, apps.map { a -> a.label }) == Decision.DIRECT })
    val named = goal.supplies(app.label) && task?.openDecision(app.label) == Decision.DIRECT
    val decision = if (!conflicting && (named || roleNamed)) Decision.DIRECT else Decision.REVIEW
    return AgentLaunch(app.label, app.packageName, decision, intent, app, handler = handler, resolvedRole = !conflicting)
}

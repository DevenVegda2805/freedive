package dev.freedive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import android.provider.Telephony
import androidx.core.net.toUri

internal enum class AndroidHandler(val tool: String, val intent: () -> Intent) {
    CAMERA("camera", Destination.CAMERA::intent),
    BROWSER("browser", Destination.BROWSER::intent),
    CALCULATOR("calculator", Destination.CALCULATOR::intent),
    CALENDAR("calendar", Destination.CALENDAR::intent),
    CONTACTS("contacts", Destination.CONTACTS::intent),
    EMAIL("email", { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL) }),
    FILES("files", Destination.FILES::intent),
    GALLERY("gallery", Destination.GALLERY::intent),
    MAPS("maps", Destination.MAPS::intent),
    MESSAGING("messaging", { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING) }),
    MUSIC("music", Destination.MUSIC::intent)
}

internal val androidHandlerTools = AndroidHandler.entries.joinToString(",") { it.tool }

private fun Context.resolvedActivity(intent: Intent): ActivityInfo? {
    val flags = if (intent.component == null) PackageManager.MATCH_DEFAULT_ONLY else 0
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

internal fun Context.defaultLaunch(handler: AndroidHandler, apps: List<LaunchableApp>, goal: String): AgentLaunch? {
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
    val decision = if (!conflicting && goal.supplies(app.label)) Decision.DIRECT else Decision.REVIEW
    return AgentLaunch(app.label, app.packageName, decision, intent, app, handler = handler)
}

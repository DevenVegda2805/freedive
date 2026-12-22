package dev.freedive

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ScrollView
import android.widget.Toast
import androidx.core.graphics.drawable.toDrawable

// The preference survives restart, permission to use a particular display does not.
internal data class PipMonitor(val id: Int, val title: String, val dimensions: String, val overlay: Boolean)

@Volatile private var chosen: PipMonitor? = null
private const val SIMULATED = "overlay_display_devices"

private fun Context.previewSetting() = Settings.Global.getString(contentResolver, SIMULATED)
    ?.takeUnless { it.isBlank() || it == "none" }

internal val Context.hasPipPreview: Boolean
    get() = try {
        previewSetting() != null
    } catch (_: RuntimeException) {
        false
    }

// The emulator host owns this separate window. No debug or display permission is requested.
private fun Context.emulatorScreen(display: Display): Boolean {
    if (!BuildConfig.DEBUG || Build.VERSION.SDK_INT < 36 || Build.HARDWARE != "ranchu" ||
        !Build.DEVICE.startsWith("emu") || !Build.PRODUCT.startsWith("sdk_") ||
        display.name != "Emulator 2D Display") return false
    return try {
        packageManager.getPackageUid("com.android.emulator.multidisplay", 0) == Process.SYSTEM_UID
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}

// Never guess from a display name or pick an HDMI or Cast route.
// Android 12 through 15 omit simulated displays from the accessibility window list.
private fun Context.simulator(): PipMonitor? = if (Build.VERSION.SDK_INT < 36) null else try {
    val displays = getSystemService(DisplayManager::class.java)
        .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
    displays.singleOrNull()?.let { display ->
        if (!display.isValid || display.displayId == Display.DEFAULT_DISPLAY ||
            display.state != Display.STATE_ON || display.deviceProductInfo != null ||
            display.flags and (Display.FLAG_PRIVATE or Display.FLAG_SECURE) != 0) return@let null
        val mode = display.mode
        val dpi = createDisplayContext(display).resources.displayMetrics.densityDpi
        val size = "${mode.physicalWidth}x${mode.physicalHeight}/$dpi"
        val overlay = previewSetting()
        if (overlay != null) {
            if (overlay != size) return@let null
            @Suppress("DiscouragedApi")
            val titleId = resources.getIdentifier("display_manager_overlay_display_name", "string", "android")
            if (titleId == 0 || display.name != getString(titleId, 1)) return@let null
        } else if (!emulatorScreen(display)) return@let null
        // Android rejects non-embeddable activities on untrusted app-created displays.
        val manager = getSystemService(ActivityManager::class.java)
        if (!manager.isActivityStartAllowedOnDisplay(this, display.displayId,
                Intent(this, ControlActivity::class.java))) return@let null
        PipMonitor(display.displayId, display.name, size, overlay != null)
    }
} catch (_: RuntimeException) {
    null
}

internal val Context.selectedMonitor: PipMonitor?
    get() = if (pipWorkspace != PipWorkspace.BACKGROUND) null else chosen?.takeIf { it == simulator() }

internal val Context.pipDisplayId get() = selectedMonitor?.id

internal val Context.pipDisplayLabel: String
    get() = getString(when {
        pipWorkspace == PipWorkspace.SCREEN -> R.string.pip_main_screen
        pipDisplayId != null -> R.string.pip_second_screen
        else -> R.string.pip_display_reconnect
    })

private fun Context.displayOptions(hint: Int) {
    val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        // AOSP highlights the preference. Other settings apps may simply open the page.
        .putExtra(":settings:fragment_args_key", SIMULATED)
    if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle())
        Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
    } catch (_: RuntimeException) {
        Toast.makeText(this, R.string.pip_display_settings_missing, Toast.LENGTH_LONG).show()
    }
}

internal fun Context.closePipDisplay() {
    if (!hasPipPreview) return
    ControlService.connected?.takeIf { it.background != null }?.collapse()
    chosen = null
    pipWorkspace = PipWorkspace.SCREEN
    ChatTasks.onConnectionChanged()
    displayOptions(R.string.pip_display_remove)
}

internal fun Activity.choosePipDisplay(changed: (PipWorkspace?) -> Unit) {
    val ui = ControlViews(this)
    val dialog = Dialog(this, if (pipDark) android.R.style.Theme_Material_Dialog_NoActionBar
        else android.R.style.Theme_Material_Light_Dialog_NoActionBar)
    val available = simulator()
    val preview = hasPipPreview
    fun choose(monitor: PipMonitor?) {
        if (monitor != null && simulator() != monitor) {
            dialog.dismiss()
            Toast.makeText(this, R.string.pip_display_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        if (monitor != selectedMonitor) ControlService.connected?.takeIf { it.background != null }?.collapse()
        chosen = monitor
        pipWorkspace = if (monitor == null) PipWorkspace.SCREEN else PipWorkspace.BACKGROUND
        dialog.dismiss()
        changed(pipWorkspace)
    }
    with(ui) {
        val page = column().apply {
            setPadding(dp(20), dp(22), dp(20), dp(14))
            line(title(R.string.pip_places, 22), 0)
            line(label(R.string.pip_display_here_detail, 14), 16)
            line(button(R.string.pip_main_screen, color = if (pipWorkspace == PipWorkspace.SCREEN) mint else surface)
                .apply { setOnClickListener { choose(null) } })
            line(title(R.string.pip_second_screen, 17), 22)
            line(label(when {
                Build.VERSION.SDK_INT < 36 -> R.string.pip_display_version
                available?.overlay == false -> R.string.pip_display_host
                preview && available == null -> R.string.pip_display_ambiguous
                else -> R.string.pip_display_detail
            }, 14))
            if (available != null) {
                line(button(R.string.pip_second_screen, R.id.pip_use_display, mint).apply {
                    text = getString(R.string.pip_display_use, available.title, available.dimensions.substringBefore('/'))
                    setOnClickListener { choose(available) }
                }, 14)
            }
            if (preview) {
                line(button(R.string.pip_display_close, R.id.pip_display_close, card).apply {
                    setTextColor(rose)
                    setOnClickListener {
                        dialog.dismiss()
                        closePipDisplay()
                        changed(null)
                    }
                }, 12)
                line(label(R.string.pip_display_remove, 13), 6)
            } else if (available == null && Build.VERSION.SDK_INT >= 36) {
                line(label(R.string.pip_display_setup, 14, primaryText), 14)
                line(button(R.string.pip_display_options).apply {
                    setOnClickListener {
                        dialog.dismiss()
                        displayOptions(R.string.pip_display_setup_hint)
                    }
                }, 12)
            }
            line(button(R.string.pip_display_cancel, color = ink).apply {
                setTextColor(muted)
                setOnClickListener { dialog.dismiss() }
            }, 6)
        }
        dialog.setContentView(ScrollView(context).apply {
            background = shape(ink, 26)
            clipToOutline = true
            addView(page, MATCH_PARENT, WRAP_CONTENT)
        })
        dialog.window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            if (available != null) {
                setGravity(Gravity.BOTTOM)
                attributes = attributes.apply { y = dp(16) }
            }
        }
        dialog.show()
        dialog.window?.setLayout(minOf(dp(410), windowManager.currentWindowMetrics.bounds.width() - dp(32)),
            WRAP_CONTENT)
    }
}

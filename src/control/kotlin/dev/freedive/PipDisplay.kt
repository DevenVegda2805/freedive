package dev.freedive

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast

// A task can use only the display selected at its start.
internal class PipDisplay(
    private val service: ControlService, private val stop: () -> Unit
) : DisplayManager.DisplayListener, AutoCloseable {
    private val monitor = service.selectedMonitor
    private val displays = service.getSystemService(DisplayManager::class.java)
    private val activities = service.getSystemService(ActivityManager::class.java)
    private val windows = service.getSystemService(WindowManager::class.java)
    private val secondary by lazy {
        monitor?.id?.let(displays::getDisplay)?.let { display ->
            service.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
                .getSystemService(WindowManager::class.java)
        }
    }
    private val lock = service.getSystemService(KeyguardManager::class.java)
    private val power = service.getSystemService(PowerManager::class.java)
    private var chip: LinearLayout? = null
    private var launched: String? = null
    private var turn: Long? = null
    private var finished = false
    var handoff: Long? = null
        private set
    @Volatile private var closed = false

    @Volatile var displayId: Int? = null
        private set
    var previous: SelectionSource? = null
        private set
    var failure = R.string.pip_display_unavailable
        private set

    init {
        displays.registerDisplayListener(this, Handler(Looper.getMainLooper()))
    }

    val active get() = !closed && monitor != null && service.selectedMonitor == monitor &&
        !lock.isKeyguardLocked && !lock.isDeviceLocked && power.isInteractive

    fun launch(intent: Intent): Boolean {
        if (!active || monitor == null) return false
        val app = intent.component?.packageName ?: return false
        if (!controlApp(app, service.packageName) || !service.pipAllows(app)) {
            failure = R.string.agent_restricted
            return false
        }
        failure = R.string.pip_display_declined
        return try {
            // Android can move an existing task when a target display is specified.
            if (visibleOnPhone(app)) {
                failure = R.string.pip_display_conflict
                return false
            }
            val intentForDisplay = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!activities.isActivityStartAllowedOnDisplay(service, monitor.id, intentForDisplay)) return false
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(monitor.id)
            if (!active) return false
            val first = displayId == null
            displayId = monitor.id
            // A previous task may remain visible during the first launch. Pin only its identity.
            previous = if (first) service.tree.sessionSource() else null
            if (!active) return false
            launched = app
            turn = ChatTasks.pending?.time
            service.startActivity(intentForDisplay, options.toBundle())
            // Subsequent checks must observe the package on this display before any other action.
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    fun update() {
        if (closed) return
        val app = launched
        if (!active) return interrupt(R.string.pip_display_unavailable)
        if (app != null && visibleOnPhone(app)) return interrupt(R.string.pip_display_conflict)
        val shown = app != null && visibleHere(app)
        if (!shown || service.chatVisible) removeChip() else if (chip == null) showHandoff()
        bindCard(if (shown && !closed) turn else null)
    }

    private fun bindCard(id: Long?) {
        if (handoff == id) return
        handoff = id
        service.mainExecutor.execute { ChatTasks.onConnectionChanged() }
    }

    @Suppress("DEPRECATION")
    private fun visibleOnPhone(app: String): Boolean {
        // getWindows is deliberately scoped to the default display. Only compare package identity.
        return try {
            val main = service.windows
            try {
                main.any { window ->
                    window.displayId == Display.DEFAULT_DISPLAY &&
                        window.type == AccessibilityWindowInfo.TYPE_APPLICATION && window.belongsTo(app)
                }
            } finally {
                if (Build.VERSION.SDK_INT < 33) main.forEach { it.recycle() }
            }
        } catch (_: RuntimeException) {
            true
        }
    }

    @Suppress("DEPRECATION")
    private fun AccessibilityWindowInfo.belongsTo(app: String): Boolean {
        val node = root ?: return false
        return try {
            node.packageName?.toString() == app
        } finally {
            if (Build.VERSION.SDK_INT < 33) node.recycle()
        }
    }

    // Touching the phone clears Android's focus flags on the other display.
    fun appWindow(current: List<AccessibilityWindowInfo>): Pair<AccessibilityWindowInfo, Rect>? {
        val id = displayId ?: return null
        val app = current.filter { it.displayId == id && it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .maxByOrNull { it.layer } ?: return null
        if (closed || app.isInPictureInPictureMode) return null
        val clip = Rect().also(app::getBoundsInScreen)
        val covering = current.filter {
            it.displayId == id && it.id != app.id && it.layer >= app.layer &&
                it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD
        }
        if (covering.isNotEmpty()) {
            // Only ignore passive system windows entirely inside Android's own bar insets.
            val metrics = secondary?.maximumWindowMetrics ?: return null
            val inner = Rect(metrics.bounds).apply {
                inset(metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()))
            }
            if (!clip.intersect(inner)) return null
            for (other in covering) {
                if (other.type != AccessibilityWindowInfo.TYPE_SYSTEM || other.isActive || other.isFocused) return null
                val bounds = Rect().also(other::getBoundsInScreen)
                if (!metrics.bounds.contains(bounds) || bounds.isEmpty || Rect.intersects(inner, bounds)) return null
            }
        }
        return app to clip
    }

    private fun visibleHere(app: String) = try {
        service.withWindows { appWindow(it)?.first?.belongsTo(app) == true }
    } catch (_: RuntimeException) {
        false
    }

    private fun showHandoff() {
        val ui = ControlViews(service)
        val label = if (finished) R.string.pip_display_open_here else R.string.pip_display_takeover
        val controls = LinearLayout(service).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = ui.shape(ui.ink, 26)
            elevation = ui.dp(6).toFloat()
            addView(ui.button(label, R.id.pip_take_over, ui.ink).apply {
                textSize = 14f
                setTextColor(ui.primaryText)
                setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8))
                background = ui.ripple(ui.ink, 26)
                contentDescription = service.getString(R.string.pip_display_handoff_detail)
                setOnClickListener { takeOver() }
            })
            if (monitor?.overlay == true) {
                addView(ui.iconButton(R.drawable.answer_close, R.string.pip_display_close, ui.ink).apply {
                    id = R.id.pip_display_close
                    setOnClickListener { if (!closed && service.background === this@PipDisplay) service.closePipDisplay() }
                })
            }
        }
        val params = service.layout().apply {
            gravity = Gravity.END or Gravity.BOTTOM
            x = ui.dp(14)
            y = windows.currentWindowMetrics.bounds.bottom - service.area.bottom + ui.dp(18)
        }
        try {
            windows.addView(controls, params)
            chip = controls
        } catch (_: RuntimeException) {
            interrupt(R.string.pip_display_unavailable)
        }
    }

    private fun removeChip() {
        val button = chip ?: return
        chip = null
        // A rapid return to chat can happen before the first frame attaches.
        try {
            windows.removeViewImmediate(button)
        } catch (_: IllegalArgumentException) {
            // Android already removed this window during teardown.
        }
    }

    // A user handoff opens the current app via its launcher, never a prior search, edit or command.
    fun takeOver() {
        if (closed || service.background !== this) return
        val app = launched?.takeIf { active && visibleHere(it) && !visibleOnPhone(it) }
        stop()
        if (app != null && power.isInteractive && !lock.isKeyguardLocked && !lock.isDeviceLocked) {
            try {
                val directory = service.agentDirectory()
                val target = directory.entries().singleOrNull { it.packageName == app }
                val intent = target?.let(directory::checkedIntent)
                if (intent != null) {
                    val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
                    service.startActivity(intent, options.toBundle())
                    return
                }
            } catch (_: RuntimeException) {
                // The app may have been disabled during the handoff.
            }
        }
        Toast.makeText(service, R.string.pip_display_handoff_failed, Toast.LENGTH_LONG).show()
    }

    fun done() {
        if (closed) return
        finished = true
        update()
        chip?.findViewById<Button>(R.id.pip_take_over)?.setText(R.string.pip_display_open_here)
    }

    private fun interrupt(reason: Int) {
        if (closed) return
        failure = reason
        stop()
        Toast.makeText(service, reason, Toast.LENGTH_LONG).show()
    }

    override fun onDisplayAdded(id: Int) = update()
    override fun onDisplayChanged(id: Int) {
        if (id == monitor?.id) update()
    }
    override fun onDisplayRemoved(id: Int) {
        if (id == monitor?.id) interrupt(R.string.pip_display_unavailable)
    }

    override fun close() {
        if (closed) return
        closed = true
        displays.unregisterDisplayListener(this)
        removeChip()
        bindCard(null)
        turn = null
        previous = null
        launched = null
        displayId = null
    }
}

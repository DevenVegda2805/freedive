package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageButton
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

class ControlService : AccessibilityService() {
    companion object {
        private var connection = WeakReference<ControlService>(null)
        internal val connected get() = connection.get()
    }

    private val manager by lazy { getSystemService(WindowManager::class.java) }
    private val ui by lazy { ControlViews(this) }
    private val tasks = Handler(Looper.getMainLooper())
    internal val reads = Executors.newSingleThreadExecutor()
    internal val requests = Executors.newSingleThreadExecutor()
    internal val tree by lazy { ControlTree(this) }
    private var handle: View? = null
    private var panel: ControlPanel? = null
    private var opposite = false
    internal val showing get() = handle != null || panel != null
    private val timeout = Runnable { hide() }
    private val lock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = hide()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (connected === this) return
        connection = WeakReference(this)
        registerReceiver(lock, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    internal fun layout(width: Int = LayoutParams.WRAP_CONTENT) = LayoutParams(
        width, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_SECURE,
        PixelFormat.TRANSLUCENT
    )

    private fun handlePosition() = layout().apply {
        gravity = if (opposite) Gravity.TOP or Gravity.START else Gravity.BOTTOM or Gravity.END
        width = ui.dp(60)
        height = ui.dp(60)
        x = ui.dp(12)
        y = ui.dp(62)
    }

    internal fun showHandle(): Boolean {
        hide()
        if (connected !== this || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        val button = ImageButton(this).apply {
            id = R.id.control_handle
            contentDescription = getString(R.string.control_open_panel)
            setImageResource(R.drawable.manta)
            background = ui.shape(ui.ink, 28).apply { setStroke(ui.dp(2), ui.mint) }
            val pad = ui.dp(6)
            setPadding(pad, pad, pad, pad)
            filterTouchesWhenObscured = true
            setOnLongClickListener {
                opposite = !opposite
                manager.updateViewLayout(this, handlePosition())
                true
            }
            setOnClickListener { open() }
        }
        return try {
            manager.addView(button, handlePosition())
            handle = button
            tasks.postDelayed(timeout, 10 * 60_000L)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun open() {
        if (handle == null) return
        hide()
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        try {
            val current = ControlPanel(this, manager)
            panel = current
            current.show()
        } catch (_: RuntimeException) {
            hide()
        }
    }

    internal fun hide() {
        tasks.removeCallbacks(timeout)
        val active = panel
        panel = null
        active?.close()
        handle?.let { if (it.isAttachedToWindow) manager.removeViewImmediate(it) }
        handle = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        panel?.checkWindow()
    }

    override fun onInterrupt() = hide()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (showing) showHandle()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    private fun disconnect() {
        hide()
        if (connected === this) {
            connection.clear()
            unregisterReceiver(lock)
        }
    }

    override fun onDestroy() {
        disconnect()
        reads.shutdownNow()
        requests.shutdownNow()
        super.onDestroy()
    }
}

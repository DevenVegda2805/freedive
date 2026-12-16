package dev.freedive

import android.Manifest
import android.app.KeyguardManager
import android.app.assist.AssistStructure
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*

class DiveService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
    }
}

class DiveSessions : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = ScreenGuide(this)
}

// A box has no execution capability. Never feed a screen label back into the command parser.
private data class Target(val label: String, val box: Rect)

private fun AssistStructure.targets(): List<Target> {
    if (windowNodeCount != 1) return emptyList()
    val window = getWindowNodeAt(0)
    val out = mutableListOf<Target>()
    var budget = 1500
    fun visit(node: AssistStructure.ViewNode, x: Int, y: Int, clip: Rect, depth: Int) {
        // Reject partial trees instead of resolving a target from a truncated list.
        require(--budget >= 0 && depth < 64)
        if (node.isAssistBlocked || node.visibility != View.VISIBLE || node.alpha <= 0f ||
            node.transformation?.isIdentity == false || node.inputType != 0 ||
            node.className?.endsWith("EditText") == true) return
        val left = x + node.left
        val top = y + node.top
        val bounds = Rect(left, top, left + node.width, top + node.height)
        if (!bounds.intersect(clip)) return
        val label = (node.text ?: node.contentDescription)?.toString()?.trim()
        if (node.isEnabled && !label.isNullOrBlank() && label.length <= 80)
            out.add(Target(label, bounds))
        for (i in 0 until node.childCount) {
            visit(node.getChildAt(i), left - node.scrollX, top - node.scrollY, bounds, depth + 1)
        }
    }
    visit(window.rootViewNode, window.left, window.top, Rect(window.left, window.top,
        window.left + window.width, window.top + window.height), 0)
    return out
}

/** One invocation, one snapshot. Only the assistant flavor declares the services. */
private class ScreenGuide(ctx: Context) : VoiceInteractionSession(ctx) {
    private val voice = LocalVoice(ctx)
    private val lock = ctx.getSystemService(KeyguardManager::class.java)
    private var active = false
    private var targets = emptyList<Target>()
    private lateinit var layer: FrameLayout
    private lateinit var box: View
    private lateinit var status: TextView
    private lateinit var field: EditText
    private lateinit var bar: LinearLayout
    private val timeout = Runnable { if (active) closeGuide() }
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    override fun onCreateContentView(): View {
        // Keep snapshot coordinates fixed when the keyboard opens.
        window?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        layer = FrameLayout(context)
        box = View(context).apply {
            background = GradientDrawable().apply {
                setStroke(dp(3), Color.rgb(23, 231, 186))
                setColor(0x3324efca)
                cornerRadius = dp(10).toFloat()
            }
            visibility = View.GONE
        }
        layer.addView(box)
        bar = LinearLayout(context).apply {
            setBackgroundColor(Color.rgb(6, 22, 32))
            orientation = LinearLayout.VERTICAL
        }
        status = TextView(context).apply {
            setTextColor(Color.WHITE)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        field = EditText(context).apply {
            setSingleLine()
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            hint = "Where is Search?"
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) {
                    findTarget()
                    true
                } else false
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (!active) return
                    voice.cancel()
                    box.visibility = View.GONE
                    status.text = "Tap Find to search this snapshot."
                }
            })
        }
        bar.addView(status)
        bar.addView(field)
        val controls = LinearLayout(context)
        fun control(title: String, run: () -> Unit) {
            controls.addView(Button(context).apply {
                text = title
                isAllCaps = false
                setOnClickListener { run() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        control("Speak") { listen() }
        control("Find") { findTarget() }
        control("Stop") { closeGuide() }
        bar.addView(controls)
        layer.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        layer.setOnApplyWindowInsetsListener { _, insets ->
            val edges = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val bottom = maxOf(edges.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom)
            bar.setPadding(dp(14) + edges.left, dp(12) + edges.top, dp(14) + edges.right, dp(14) + bottom)
            insets
        }
        layer.setOnClickListener { closeGuide() }
        return layer
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        clear()
        if (lock.isKeyguardLocked) return hide()
        active = true
        status.text = "Freedive · Ask about a visible label. Guide only."
        layer.postDelayed(timeout, 45_000)
    }

    override fun onHandleAssist(state: VoiceInteractionSession.AssistState) {
        if (!active || !state.isFocused || lock.isKeyguardLocked) return
        targets = try {
            if (state.count == 1) state.assistStructure?.targets().orEmpty() else emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
        box.visibility = View.GONE
        if (targets.isEmpty()) status.text = "No readable labels. Check screen context or try another app."
    }

    private fun listen() {
        if (!active || lock.isKeyguardLocked) return closeGuide()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Enable Speak in Freedive first, or type here."
            return
        }
        box.visibility = View.GONE
        status.text = "Listening on device…"
        voice.start({ status.text = it }, { field.setText(it); findTarget() }, { status.text = it })
    }

    private fun findTarget() {
        voice.cancel()
        if (!active || lock.isKeyguardLocked) return closeGuide()
        box.visibility = View.GONE
        val command = parseCommand(field.text.toString())
        if (command == Command.Stop) return closeGuide()
        if (command !is Command.Guide) {
            status.text = "Guide only. Try “Where is Search?”"
            return
        }
        val matches = targets.filter { it.label.equals(command.name, ignoreCase = true) }
        val target = matches.singleOrNull()
        if (target == null) {
            status.text = if (matches.isEmpty()) "No exact match in this snapshot." else "Multiple matches."
            return
        }
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        val origin = IntArray(2)
        layer.getLocationOnScreen(origin)
        val bounds = Rect(target.box)
        bounds.offset(-origin[0], -origin[1])
        if (!bounds.intersect(0, 0, layer.width, layer.height)) {
            status.text = "Outside the visible area."
            return
        }
        bar.layoutParams = FrameLayout.LayoutParams(-1, -2,
            if (bounds.centerY() > layer.height / 2) Gravity.TOP else Gravity.BOTTOM)
        box.layoutParams = FrameLayout.LayoutParams(bounds.width(), bounds.height()).apply {
            leftMargin = bounds.left
            topMargin = bounds.top
        }
        box.visibility = View.VISIBLE
        status.text = "Found in the snapshot. Stop to return to the app."
    }

    private fun clear() {
        active = false
        targets = emptyList()
        voice.cancel()
        if (::layer.isInitialized) {
            layer.removeCallbacks(timeout)
            field.setText("")
            status.text = ""
            box.visibility = View.GONE
        }
    }

    private fun closeGuide() { clear(); hide() }
    override fun onHide() { clear(); super.onHide() }
    override fun onDestroy() { clear(); super.onDestroy() }
}

package dev.freedive

import android.Manifest
import android.app.KeyguardManager
import android.app.assist.AssistStructure
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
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

private data class Target(val label: String, val box: Rect, val playlist: PlaylistTarget?)

private fun AssistStructure.targets(activity: VoiceInteractionSession.ActivityId): List<Target> {
    if (windowNodeCount != 1) return emptyList()
    val playlist = activityComponent == ComponentName(PLAYLIST_PACKAGE, "$PLAYLIST_PACKAGE.PlaylistActivity")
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
        if (node.isEnabled && !label.isNullOrBlank() && label.length <= 80) {
            val revision = if (playlist && label == "Weekend" && node.idEntry == "weekend_title" &&
                node.idPackage == PLAYLIST_PACKAGE && node.extras?.getString("item") == "weekend")
                node.extras?.getString("revision")?.takeIf { it.length == 36 } else null
            out.add(Target(label, bounds, revision?.let { PlaylistTarget(activity, it) }))
        }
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
    private var hint: Target? = null
    private var source: ActivityId? = null
    private var stopWatching: (() -> Unit)? = null
    private var barGravity = Gravity.BOTTOM
    private lateinit var layer: FrameLayout
    private lateinit var box: View
    private lateinit var status: TextView
    private lateinit var field: EditText
    private lateinit var bar: LinearLayout
    private lateinit var speak: Button
    private lateinit var approve: Button
    private lateinit var primary: Button
    private lateinit var edit: Button
    private lateinit var close: Button
    private lateinit var done: Button
    private val timeout = Runnable { if (active) closeGuide() }
    private val playlist = PlaylistAction(this, { target ->
        active && !lock.isKeyguardLocked && layer.isAttachedToWindow &&
            VoiceInteractionService.isActiveService(context, ComponentName(context, DiveService::class.java)) &&
            targets.singleOrNull { it.label.equals("Weekend", true) }?.playlist == target
    }, ::showProgress)

    private fun showProgress(message: Int, stage: PlaylistAction.Stage) {
        status.setText(message)
        when (stage) {
            PlaylistAction.Stage.PREVIEW -> {
                // A second tap on Open it must never hit Confirm.
                speak.visibility = View.GONE
                primary.visibility = View.GONE
                approve.visibility = View.VISIBLE
                edit.visibility = View.VISIBLE
            }
            PlaylistAction.Stage.WORKING -> {
                approve.visibility = View.GONE
                edit.visibility = View.GONE
                speak.visibility = View.VISIBLE
                speak.isEnabled = false
                primary.visibility = View.VISIBLE
                primary.isEnabled = false
                primary.setText(R.string.checking)
            }
            PlaylistAction.Stage.FINISHED -> {
                resetAction()
                targets = emptyList()
                hint = null
                field.visibility = View.GONE
                speak.visibility = View.GONE
                primary.visibility = View.GONE
                close.visibility = View.GONE
                done.visibility = View.VISIBLE
                positionBar(Gravity.BOTTOM)
            }
        }
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    private val mint = Color.rgb(119, 235, 208)
    private val ink = Color.rgb(6, 22, 32)

    private fun panel(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(16).toFloat()
    }

    override fun onCreateContentView(): View {
        // Preserve screen coordinates while the keyboard opens and closes.
        window?.window?.apply {
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        layer = FrameLayout(context).apply {
            isSaveFromParentEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
        box = View(context).apply {
            background = panel(0x2224efca).apply {
                cornerRadius = dp(8).toFloat()
                setStroke(dp(2), mint)
            }
            visibility = View.GONE
        }
        layer.addView(box)
        bar = LinearLayout(context).apply {
            setPadding(dp(16), dp(14), dp(16), dp(12))
            background = panel(ink).apply { setStroke(dp(1), Color.rgb(50, 81, 96)) }
            elevation = dp(8).toFloat()
            orientation = LinearLayout.VERTICAL
            isClickable = true
        }
        status = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        field = EditText(context).apply {
            setSingleLine()
            textSize = 17f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(171, 197, 209))
            setHint(R.string.guide_hint)
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) {
                    submit()
                    true
                } else false
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (!active) return
                    resetAction()
                    status.setText(R.string.guide_ready)
                }
            })
        }
        bar.addView(status)
        bar.addView(field)
        val controls = LinearLayout(context)
        fun control(title: Int, accent: Boolean = false, run: () -> Unit): Button {
            val button = Button(context).apply {
                setText(title)
                isAllCaps = false
                textSize = 15f
                minHeight = dp(48)
                setPadding(dp(4), dp(8), dp(4), dp(8))
                background = panel(when {
                    accent -> mint
                    title == R.string.stop -> Color.rgb(66, 38, 48)
                    else -> Color.rgb(20, 47, 60)
                })
                setTextColor(when {
                    accent -> ink
                    title == R.string.stop -> Color.rgb(255, 178, 179)
                    else -> Color.WHITE
                })
                setOnClickListener { run() }
            }
            controls.addView(button, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(2), dp(4), dp(2), 0)
            })
            return button
        }
        speak = control(R.string.speak) { listen() }
        approve = control(R.string.confirm, true) {
            if (active && approve.visibility == View.VISIBLE) playlist.confirm(field.text.toString())
        }
        primary = control(R.string.find, true) { submit() }
        edit = control(R.string.edit) {
            resetAction()
            status.setText(R.string.guide_ready)
            field.requestFocus()
            context.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0)
        }
        close = control(R.string.stop) { closeGuide() }
        done = control(R.string.done, true) { closeGuide() }
        bar.addView(controls)
        positionBar(Gravity.BOTTOM)
        layer.addView(bar)
        layer.setOnApplyWindowInsetsListener { _, insets ->
            positionBar(barGravity, insets)
            insets
        }
        layer.setOnClickListener { closeGuide() }
        return layer
    }

    private fun positionBar(gravity: Int, insets: WindowInsets? = layer.rootWindowInsets) {
        barGravity = gravity
        val edges = insets?.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val keyboard = insets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
        bar.layoutParams = FrameLayout.LayoutParams(-1, -2, gravity).apply {
            setMargins(dp(10) + (edges?.left ?: 0), dp(8) + (edges?.top ?: 0),
                dp(10) + (edges?.right ?: 0), dp(8) + maxOf(edges?.bottom ?: 0, keyboard))
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        clear()
        if (lock.isKeyguardLocked) return hide()
        active = true
        if (Build.VERSION.SDK_INT >= 32) {
            val watcher = object : VisibleActivityCallback {
                override fun onInvisible(activityId: ActivityId) {
                    if (active && source == activityId) closeGuide()
                }
            }
            registerVisibleActivityCallback(context.mainExecutor, watcher)
            stopWatching = { unregisterVisibleActivityCallback(watcher) }
        }
        positionBar(Gravity.BOTTOM)
        status.setText(R.string.guide_intro)
        layer.postDelayed(timeout, 45_000)
    }

    override fun onHandleAssist(state: AssistState) {
        if (!active) return
        if (lock.isKeyguardLocked) return closeGuide()
        targets = try {
            if (source == null && state.count == 1 && state.isFocused)
                state.assistStructure?.targets(state.activityId).orEmpty() else emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
        source = state.activityId
        if (targets.isEmpty()) {
            resetAction()
            status.setText(R.string.guide_empty)
        } else if (targets.any { it.playlist != null } && field.text.isEmpty()) {
            field.setHint(R.string.guide_weekend_hint)
            status.setText(R.string.guide_playlist)
        }
    }

    override fun onDirectActionsInvalidated(activityId: ActivityId) {
        if (!active || playlist.dispatched || targets.none { it.playlist?.activity == activityId }) return
        showProgress(R.string.playlist_changed, PlaylistAction.Stage.FINISHED)
    }

    private fun listen() {
        if (!active || lock.isKeyguardLocked) return closeGuide()
        resetAction()
        voice.language = VoicePreference.language
        if (!voice.isAvailable()) {
            status.setText(R.string.voice_absent)
            return
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.setText(R.string.voice_disabled)
            return
        }
        status.setText(R.string.voice_listening)
        voice.start({ status.text = it }, {
            field.setText(it)
            submit()
        }, { status.text = it })
    }

    private fun submit() {
        if (!active || lock.isKeyguardLocked) return closeGuide()
        resetAction()
        val previous = hint
        hint = null
        val input = field.text.toString()
        val command = parseCommand(input)
        if (command == null) offlineAnswer(context, input)?.let { return showAnswer(it) }
        val name = when (command) {
            Command.Stop -> return closeGuide()
            is Command.Guide -> command.name
            is Command.Open -> command.name
            Command.FollowUp -> previous?.label
            else -> null
        }
        if (name == null) {
            status.setText(R.string.guide_help)
            return
        }
        val matches = targets.filter { it.label.equals(name, ignoreCase = true) }
        val target = matches.singleOrNull()
        if (target == null || (command == Command.FollowUp && previous !== target)) {
            status.setText(if (matches.isEmpty()) R.string.guide_missing else R.string.guide_duplicate)
            return
        }
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        if (!mark(target)) return
        if (command is Command.Guide) {
            hint = target
            if (target.playlist != null) {
                status.setText(R.string.guide_weekend)
                primary.setText(R.string.open_it)
                primary.setOnClickListener {
                    field.setText(R.string.open_it)
                    submit()
                }
            } else {
                status.setText(R.string.guide_found)
            }
        } else if (target.playlist != null) {
            playlist.preview(input, target.playlist)
        } else {
            status.setText(R.string.guide_only)
        }
    }

    private fun showAnswer(answer: String) {
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        field.clearFocus()
        positionBar(Gravity.BOTTOM)
        status.text = SpannableString(answer).apply {
            val end = answer.substringBefore('\n').length
            setSpan(ForegroundColorSpan(mint), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (end <= 32) setSpan(RelativeSizeSpan(1.25f), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun mark(target: Target): Boolean {
        val origin = IntArray(2)
        layer.getLocationOnScreen(origin)
        val bounds = Rect(target.box)
        bounds.offset(-origin[0], -origin[1])
        bounds.inset(-dp(7), -dp(3))
        if (!bounds.intersect(0, 0, layer.width, layer.height)) {
            status.setText(R.string.guide_clipped)
            return false
        }
        positionBar(if (bounds.centerY() > layer.height / 2) Gravity.TOP else Gravity.BOTTOM)
        box.layoutParams = FrameLayout.LayoutParams(bounds.width(), bounds.height()).apply {
            leftMargin = bounds.left
            topMargin = bounds.top
        }
        box.visibility = View.VISIBLE
        return true
    }

    private fun resetAction() {
        voice.cancel()
        playlist.cancel()
        box.visibility = View.GONE
        speak.visibility = View.VISIBLE
        speak.isEnabled = true
        field.visibility = View.VISIBLE
        approve.visibility = View.GONE
        edit.visibility = View.GONE
        close.visibility = View.VISIBLE
        done.visibility = View.GONE
        primary.visibility = View.VISIBLE
        primary.isEnabled = true
        primary.setText(R.string.find)
        primary.setOnClickListener { submit() }
    }

    private fun clear() {
        active = false
        stopWatching?.invoke()
        stopWatching = null
        source = null
        targets = emptyList()
        hint = null
        if (::layer.isInitialized) {
            resetAction()
            layer.removeCallbacks(timeout)
            field.setText("")
            field.setHint(R.string.guide_hint)
            status.text = ""
        }
    }

    private fun closeGuide() {
        clear()
        finish()
    }

    override fun onLockscreenShown() = closeGuide()

    override fun onHide() {
        clear()
        super.onHide()
    }

    override fun onDestroy() {
        clear()
        super.onDestroy()
    }
}

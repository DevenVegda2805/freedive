package dev.freedive

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import dev.freedive.ControlStep.*

internal class ControlPanel(private val service: ControlService, private val manager: WindowManager) {
    private val ui = ControlViews(service)
    private val main = Handler(Looper.getMainLooper())
    private val model = ModelSession.current
    private val runner = ControlRunner(service, this)
    private val voice = LocalVoice(service)
    private val root = object : LinearLayout(service) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                // Android sends an outside-touch notice for our own accessibility clicks.
                val notice = clicking && event.deviceId == 0 && event.getToolType(0) == MotionEvent.TOOL_TYPE_UNKNOWN
                if (!notice) service.showHandle()
            }
            return super.dispatchTouchEvent(event)
        }
    }.apply {
        orientation = LinearLayout.VERTICAL
        isFocusableInTouchMode = true
        id = R.id.screen_panel
        background = ui.shape(ui.ink, 22).apply { setStroke(ui.dp(1), ui.surface) }
        setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12))
    }
    private val input = ui.field(R.string.screen_hint, R.id.screen_text)
    private val submit = ui.button(R.string.screen_run, R.id.screen_submit, ui.mint)
    private val speak = ui.button(R.string.speak, R.id.screen_voice)
    private val inspect = ui.button(R.string.screen_labels, R.id.screen_inspect)
    private val ask = ui.button(R.string.model_ask, R.id.screen_model)
    private val review = ui.button(R.string.screen_allow, R.id.screen_approve, ui.mint)
    private val quick = ui.check(R.string.screen_quick, R.id.screen_quick).apply { isChecked = true }
    private val share = ui.check(R.string.screen_include, R.id.screen_share)
    private val app = ui.label(R.string.screen_title, 14, ui.mint).apply { id = R.id.screen_info }
    private val status = ui.label(R.string.screen_checking, 16, Color.WHITE).apply {
        id = R.id.screen_progress
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val labels = ui.label(size = 15).apply { id = R.id.screen_readout }
    private val commands = ui.column()
    private val body = object : ScrollView(service) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val limit = ui.dp((ui.config.screenHeightDp * 0.55f).toInt())
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(
                minOf(MeasureSpec.getSize(heightMeasureSpec), limit), MeasureSpec.AT_MOST))
        }
    }
    private val position = service.layout(ui.dp(minOf(ui.config.screenWidthDp - 16, 510))).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        y = ui.dp(10)
        flags = flags or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        softInputMode = LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
    }
    private var highlight: View? = null
    private var writing = false
    private var active = false
    private var editing = false
    var inspection: ControlScreen? = null
        private set
    var clicking = false
    private var ready = false
    private val expire = Runnable { service.showHandle() }
    private val verifyWindow = Runnable {
        val id = runner.windowId ?: return@Runnable
        if (active && !sameWindow(id)) {
            service.showHandle()
            Toast.makeText(service, R.string.screen_changed, Toast.LENGTH_SHORT).show()
        }
    }

    fun show() {
        with(ui) {
            val move = button(R.string.screen_move, R.id.screen_move).apply {
                setOnClickListener { move() }
            }
            val hide = button(R.string.screen_hide, R.id.screen_hide).apply {
                setOnClickListener { service.hide() }
            }
            val stop = button(R.string.stop, R.id.screen_cancel, rose).apply {
                setOnClickListener { service.showHandle() }
            }
            root.row(move, hide, stop, gap = 0)
            root.line(app, 6)
            root.line(body, 4)
            val content = column()
            body.addView(content, MATCH_PARENT, WRAP_CONTENT)
            content.line(status, 0)
            content.line(review)
            content.line(commands, 0)
            commands.line(input)
            commands.row(submit, speak, inspect, stack = config.fontScale > 1.6f)
            commands.line(quick, 0)
            if (model != null) {
                val description = service.getString(R.string.control_model_ready, model.config.model, model.config.baseUrl)
                commands.line(label(size = 14).apply {
                    text = service.getString(R.string.screen_model_intro, description, model.quote(service))
                }, 4)
                commands.line(share, 2)
            }
            commands.line(labels, 2)
            if (model != null) commands.line(ask, 6)
        }
        review.visibility = View.GONE
        labels.visibility = View.GONE
        commands.visibility = View.GONE
        submit.setOnClickListener { run(false) }
        ask.setOnClickListener { run(true) }
        review.setOnClickListener { runner.confirm() }
        speak.setOnClickListener { listen() }
        inspect.setOnClickListener {
            voice.cancel()
            keyboard(false)
            if (labels.visibility == View.VISIBLE) {
                share.isChecked = false
                showList(false)
            } else runner.inspect()
        }
        share.setOnCheckedChangeListener { _, checked ->
            if (checked) runner.inspect() else showList(false)
        }
        input.imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI
        input.setOnFocusChangeListener { _, focused ->
            if (active && focused && commands.isShown) keyboard(true)
        }
        input.setOnClickListener { keyboard(true) }
        input.onEditorSubmit(EditorInfo.IME_ACTION_GO) { run(false) }
        input.setOnKeyListener { _, key, event ->
            if (key == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                keyboard(false)
                true
            } else false
        }
        input.onEdit {
            if (!writing) {
                voice.cancel()
                runner.cancel()
                clearMark()
                share.isChecked = false
                if (ready) done(service.getString(R.string.screen_help), false)
            }
        }
        manager.addView(root, position)
        active = true
        main.postDelayed(expire, 120_000)
        runner.start()
    }

    fun checkWindow() {
        if (!active || runner.windowId == null || main.hasCallbacks(verifyWindow)) return
        main.postDelayed(verifyWindow, 100)
    }

    private fun sameWindow(id: Int): Boolean = try {
        val windows = service.windows
        try {
            windows.any { it.id == id } && windows.none {
                it.id != id && (it.isActive || it.isFocused) &&
                    it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                    it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD
            }
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) windows.forEach { it.recycle() }
        }
    } catch (_: RuntimeException) {
        false
    }

    fun close() {
        active = false
        main.removeCallbacksAndMessages(null)
        runner.cancel()
        voice.cancel()
        clearMark()
        if (root.isAttachedToWindow) {
            keyboard(false)
            manager.removeViewImmediate(root)
        }
    }

    private fun move() {
        position.gravity = (if (position.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.BOTTOM)
            Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
        manager.updateViewLayout(root, position)
    }

    private fun keyboard(open: Boolean) {
        if (editing == open) return
        editing = open
        val ime = service.getSystemService(InputMethodManager::class.java)
        if (open) {
            voice.cancel()
            position.flags = position.flags and LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            manager.updateViewLayout(root, position)
            input.requestFocus()
            main.postDelayed({ if (editing) ime.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT) }, 80)
        } else {
            ime.hideSoftInputFromWindow(input.windowToken, 0)
            root.requestFocus()
            position.flags = position.flags or LayoutParams.FLAG_NOT_FOCUSABLE
            if (active) manager.updateViewLayout(root, position)
        }
    }

    private fun listen() {
        if (service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return done(service.getString(R.string.voice_disabled), false)
        }
        keyboard(false)
        clearMark()
        share.isChecked = false
        voice.language = VoicePreference.language
        status.setText(R.string.voice_listening)
        voice.start({ status.text = it }, { final ->
            writing = true
            input.setText(final)
            writing = false
            run(false)
        }, { done(it, false) })
    }

    private fun run(withModel: Boolean) {
        if (voice.isListening) {
            voice.cancel()
            return done(service.getString(R.string.stopped), false)
        }
        clearMark()
        keyboard(false)
        if (!ready || input.text.hasAmbiguousFormatting()) {
            done(service.getString(R.string.screen_no_match), !ready)
            return
        }
        val include = share.isChecked
        share.isChecked = false
        runner.run(input.text.toString(), quick.isChecked, if (withModel) model else null, include)
    }

    fun showScreen(screen: ControlScreen) {
        ready = true
        changed(screen)
        done(service.getString(R.string.screen_help), false)
    }

    fun changed(screen: ControlScreen, clearNumber: Boolean = false) {
        if (clearNumber) {
            writing = true
            input.text.clear()
            writing = false
        }
        app.text = service.getString(R.string.screen_header, screen.packageName,
            screen.numberedTargets.size)
        labels.text = ""
        showList(false)
    }

    private fun showList(show: Boolean) {
        if (!show) inspection = null
        labels.visibility = if (show) View.VISIBLE else View.GONE
        inspect.setText(if (show) R.string.screen_hide_labels else R.string.screen_labels)
    }

    fun showLabels(screen: ControlScreen) {
        inspection = screen.takeUnless { share.isChecked }
        labels.text = if (share.isChecked) {
            val names = screen.shareableLabels()
            if (names.isEmpty()) service.getString(R.string.screen_empty)
            else service.getString(R.string.screen_names, names.joinToString(" · "))
        } else {
            screen.numberedTargets.mapIndexed { index, target ->
                val role = when {
                    target.editor -> R.string.screen_role_field
                    target.draggable -> R.string.screen_role_drag
                    target.checked != null -> R.string.screen_role_toggle
                    target.clickable -> R.string.screen_role_button
                    target.longClickable -> R.string.screen_role_hold
                    target.scrollable -> R.string.screen_role_scroll
                    else -> R.string.screen_role_text
                }
                service.getString(R.string.screen_entry, (index + 1).toString(), service.getString(role), target.label)
            }.joinToString("\n").ifEmpty { service.getString(R.string.screen_no_labels) }
        }
        done(service.getString(if (share.isChecked) R.string.screen_help else R.string.screen_number_help), false)
        showList(true)
    }

    fun working(message: String) {
        commands.visibility = View.GONE
        review.visibility = View.GONE
        status.text = message
        body.scrollTo(0, 0)
    }

    fun review(message: String) {
        working(message)
        review.visibility = View.VISIBLE
    }

    fun done(message: String, clear: Boolean) {
        clicking = false
        if (clear) {
            ready = false
            clearMark()
            app.setText(R.string.screen_title)
        }
        status.text = message
        review.visibility = View.GONE
        commands.visibility = if (ready) View.VISIBLE else View.GONE
        body.scrollTo(0, 0)
    }

    fun mark(target: ControlTarget) {
        clearMark()
        val ring = View(service).apply {
            background = ui.shape(Color.TRANSPARENT, 10).apply { setStroke(ui.dp(3), ui.mint) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val location = service.layout().apply {
            flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN
            gravity = Gravity.TOP or Gravity.START
            width = target.right - target.left
            height = target.bottom - target.top
            x = target.left
            y = target.top
        }
        manager.addView(ring, location)
        highlight = ring
        val top = IntArray(2)
        root.getLocationOnScreen(top)
        if (target.top < top[1] + root.height && target.bottom > top[1]) move()
        main.postDelayed({ if (highlight === ring) clearMark() }, 5_000)
    }

    private fun clearMark() {
        highlight?.let { if (it.isAttachedToWindow) manager.removeViewImmediate(it) }
        highlight = null
    }

    fun describe(step: ControlStep, screen: ControlScreen): String = with(service) {
        when (step) {
            is Tap -> getString(if (step.hold) R.string.step_hold else R.string.step_tap, step.label)
            is Numbered -> {
                val label = screen.resolve(step)?.label.orEmpty()
                val action = getString(if (step.point) R.string.step_point else R.string.step_tap, label)
                getString(R.string.screen_target, action, "#${step.number}")
            }
            is TapAt -> {
                val description = getString(R.string.step_xy, step.x, step.y)
                val label = screen.resolve(step)?.label
                if (label == null) description else getString(R.string.screen_target, description, label)
            }
            is Drag -> getString(R.string.step_drag, step.source, step.destination)
            is Type -> getString(R.string.step_type, step.text, step.label ?: screen.resolve(step)?.label.orEmpty())
            is Point -> getString(R.string.step_point, step.label)
            is ReadRow -> getString(R.string.step_read_row, step.label)
            is ScrollUntil -> getString(R.string.step_seek, describe(Scroll(step.direction), screen), step.label)
            is Search -> getString(R.string.step_search_app, step.text)
            is WaitFor -> getString(R.string.step_wait, step.label)
            is Open -> getString(R.string.step_open, step.destination.displayName(service))
            is Scroll -> getString(when (step.direction) {
                ScrollDirection.UP -> R.string.step_up
                ScrollDirection.DOWN -> R.string.step_down
                ScrollDirection.LEFT -> R.string.step_left
                ScrollDirection.RIGHT -> R.string.step_right
            })
            Back -> getString(R.string.step_back)
            Home -> getString(R.string.step_home)
            Recents -> getString(R.string.step_recents)
            Inspect -> getString(R.string.screen_read)
            Stop -> getString(R.string.stop)
        }
    }
}

package dev.freedive

import android.graphics.Color
import android.graphics.Rect
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible

internal class AgentStrip(
    private val service: ControlService,
    private val manager: WindowManager
) : AutoCloseable {
    var outside: ((MotionEvent) -> Unit)? = null
    private val ui = ControlViews(service)
    private val bar get() = service.barFrame()
    private val gap get() = ui.dp(5)
    private val anchor get() = if (service.background == null) bar.bottom + gap
        else maxOf(service.area.top, service.area.bottom - ui.dp(168))
    private val params = service.layout(bar.width()).apply {
        flags = flags or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        x = bar.left
        y = anchor
    }
    private val root = object : LinearLayout(service) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                if (!service.typing && !service.onHandle(event)) outside?.invoke(event)
                return true
            }
            return super.dispatchTouchEvent(event)
        }
    }.apply {
        id = R.id.agent_panel
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.TOP
        clipChildren = false
        background = ui.shape(ui.ink, 30).apply {
            setStroke(ui.dp(1), ui.stroke)
        }
        elevation = ui.dp(6).toFloat()
        setPadding(ui.dp(6), ui.dp(6), ui.dp(8), ui.dp(6))
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
    }
    private val controls = LinearLayout(service).apply { gravity = Gravity.CENTER_VERTICAL }
    private val words = ui.column()
    private var withInput = false
    private var sharing = false
    private var stopping = true
    private val cancel = ui.iconButton(R.drawable.pip_stop, R.string.stop, ui.surface, ui.rose).apply {
        id = R.id.screen_cancel
        filterTouchesWhenObscured = true
        contentDescription = service.getString(R.string.stop)
        setOnClickListener {
            if (stopping) PipTiming.mark("stop_requested")
            service.showHandle()
        }
    }
    private val subtitle = line(12, ui.mint).apply {
        id = R.id.agent_state
        maxLines = 1
    }
    private val title = line(15, ui.primaryText).apply {
        id = R.id.screen_progress
        typeface = ui.strong
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val editInk by lazy {
        line(14, ui.primaryText).apply {
            id = R.id.agent_edit_ink
            setText(R.string.agent_edit)
            gravity = Gravity.CENTER
            typeface = ui.strong
            filterTouchesWhenObscured = true
            minWidth = ui.dp(48)
            minHeight = ui.dp(48)
            background = ui.ripple(ui.surface, 24)
            controls.addView(this, controls.indexOfChild(action), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginEnd = ui.dp(6)
            })
        }
    }
    private var interruptOnDown = false
    private var revision = 0L
    private val action = line(14, ui.primaryText).apply {
        // A held Pause must never release on Resume or a new approval.
        var consumed = false
        var pressedRevision = 0L
        setOnTouchListener { view, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                pressedRevision = revision
                consumed = interruptOnDown || !view.isEnabled
                if (interruptOnDown && view.isEnabled) view.performClick()
            }
            consumed || revision != pressedRevision
        }
        gravity = Gravity.CENTER
        typeface = ui.strong
        maxLines = 2
        filterTouchesWhenObscured = true
        minWidth = ui.dp(52)
        maxWidth = params.width / 3
        minHeight = ui.dp(48)
        setPadding(ui.dp(10), 0, ui.dp(10), 0)
    }
    var onBoundsChange: ((Rect) -> Unit)? = null
    private var thinking = false
    private var currentHeading = ""
    private var targets = emptyList<Rect>()

    fun refreshVoice() {
        val caption = service.voiceStatus?.let {
            service.getString(R.string.pip_voice_working, service.getString(it), currentHeading)
        } ?: currentHeading
        if (subtitle.text != caption) subtitle.text = caption
        val compact = thinking && service.voiceStatus == null && !LiveCallService.active
        words.visibility = if (compact) View.GONE else View.VISIBLE
        val width = if (sharing) minOf(bar.width(), ui.dp(if (ui.compact) 344 else 292))
        else if (compact) {
            action.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            val extra = if (action.isVisible) action.measuredWidth else 0
            (root.paddingLeft + service.size + extra + root.paddingRight).coerceAtMost(bar.width())
        } else bar.width()
        if (params.width != width) {
            params.width = width
            if (sharing) params.x = bar.right - width
            if (root.parent != null) manager.updateViewLayout(root, params)
        }
    }

    init {
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            // A review can wrap to more lines than the preceding status.
            if (service.background != null) {
                val top = maxOf(service.area.top, service.area.bottom - ui.dp(94) - root.height)
                if (params.y != top && root.isAttachedToWindow) {
                    params.y = top
                    manager.updateViewLayout(root, params)
                }
            } else if (targets.isNotEmpty()) place()
            syncPosition()
            onBoundsChange?.invoke(bounds)
        }
        root.orientation = LinearLayout.VERTICAL
        root.addView(controls, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, WRAP_CONTENT))
        controls.addView(cancel, service.size, service.size)
        words.gravity = Gravity.CENTER_VERTICAL
        words.minimumHeight = service.size
        words.setPadding(ui.dp(8), ui.dp(3), ui.dp(5), ui.dp(3))
        words.addView(subtitle)
        words.addView(title)
    }

    private fun syncInput() {
        if (!withInput || root.parent == null || params.alpha == 0f) return
        val input = bar
        if (service.background == null) input.offsetTo(input.left, params.y - gap - input.height())
        service.positionInput(input)
    }

    private fun line(size: Int, color: Int) = TextView(service).apply {
        textSize = size.toFloat()
        typeface = ui.font
        setTextColor(color)
        includeFontPadding = false
        ellipsize = TextUtils.TruncateAt.END
    }

    val visible get() = root.isAttachedToWindow && cancel.isShown && cancel.width > 0 && !root.hasWindowFocus()
    val bounds get() = Rect().also { root.getGlobalVisibleRect(it) }.apply {
        val origin = IntArray(2)
        root.getLocationOnScreen(origin)
        offsetTo(origin[0], origin[1])
        if (withInput && service.background == null) service.composerBounds?.let { union(it) }
    }

    private fun syncPosition() {
        syncInput()
        if (root.isAttachedToWindow && service.background == null) service.leaveVisible(targets + listOf(
            Rect(params.x, params.y, params.x + root.width, params.y + root.height)
        ))
    }

    // Leave the document title and Android's chooser visible together.
    fun leaveTitleVisible() {
        targets = emptyList()
        params.y = anchor + (service.area.height() / 3).coerceAtMost(ui.dp(230))
        if (root.isAttachedToWindow) manager.updateViewLayout(root, params)
    }

    fun show(sharing: Boolean = false) {
        this.sharing = sharing
        withInput = sharing || service.taskInput
        if (sharing) {
            root.background = ui.shape(0xed19191d.toInt(), 28)
            root.setPadding(ui.dp(4), ui.dp(3), ui.dp(4), ui.dp(3))
            cancel.background = ui.ripple(Color.TRANSPARENT, 24)
            subtitle.setTextColor(0xffcfcafc.toInt())
            title.setTextColor(Color.WHITE)
            words.setPadding(0, ui.dp(2), ui.dp(4), ui.dp(2))
        }
        controls.addView(words, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        controls.addView(action, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        manager.addView(root, params)
        syncInput()
        root.doOnPreDraw {
            PipTiming.mark("first_frame")
            if (BuildConfig.DEBUG && root.isHardwareAccelerated) {
                root.viewTreeObserver.registerFrameCommitCallback { PipTiming.mark("frame_commit") }
            }
        }
    }

    // A visible in-app task card already owns progress, Stop and transfer to the user.
    fun inline(showInChat: Boolean) {
        val alpha = if (showInChat) 0f else 1f
        if (params.alpha == alpha) return
        params.alpha = alpha
        params.flags = if (showInChat) params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
            else params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        root.importantForAccessibility = if (showInChat) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (root.isAttachedToWindow) manager.updateViewLayout(root, params)
        if (withInput) {
            if (showInChat) service.dismissComposer() else syncInput()
        }
    }

    fun afterPreview(run: () -> Unit) {
        root.doOnPreDraw { root.post(run) }
        root.invalidate()
    }

    fun resizeForLaunch() {
        revision++
        targets = emptyList()
        params.width = bar.width()
        require(params.width >= ui.dp(180))
        params.x = bar.left
        params.y = anchor
        action.maxWidth = params.width / 3
        manager.updateViewLayout(root, params)
    }

    fun reveal(target: ControlTarget? = null, destination: ControlTarget? = null) =
        reveal(listOfNotNull(target, destination))

    fun reveal(controls: List<ControlTarget>) {
        if (service.background != null) return
        targets = controls
            .map { Rect(it.left, it.top, it.right, it.bottom) }.sortedBy { it.top }
        place()
    }

    fun reveal(bounds: Rect) {
        if (service.background != null) return
        targets = listOf(bounds)
        place()
    }

    // A drag needs both ends visible. Keep Stop in place whenever the strip still fits.
    private fun place() {
        if (!root.isAttachedToWindow) return
        val height = root.height
        val above = if (withInput) bar.height() + gap else 0
        val margin = ui.dp(10)
        val bottom = service.area.bottom
        fun available(top: Int, space: Int) = top - above >= service.area.top && top + height <= bottom &&
            targets.none { it.bottom + space > top - above && it.top < top + height + space }
        if (targets.isNotEmpty() && available(params.y, margin)) return syncPosition()
        fun room(space: Int): Int? {
            if (available(anchor, space)) return anchor
            for (target in targets) {
                val top = target.bottom + space + above
                if (available(top, space)) return top
            }
            return null
        }
        val candidate = room(margin) ?: room(0) ?: anchor
        val y = if (candidate != anchor && candidate + height > service.area.centerY() && service.keyboardVisible())
            anchor else candidate
        if (params.y != y) {
            params.y = y
            manager.updateViewLayout(root, params)
        }
        syncPosition()
    }

    private fun setTitle(text: String, lines: Int, caption: Boolean) {
        if (title.maxLines != lines) title.maxLines = lines
        // TextView aligns overflowing lines during its own pre-draw pass.
        title.gravity = Gravity.START or if (caption) Gravity.BOTTOM else Gravity.TOP
        title.ellipsize = if (caption) null else TextUtils.TruncateAt.END
        if (title.text != text) title.text = text
        if (!caption) title.scrollTo(0, 0)
    }

    fun finishingVoice(heading: String) {
        update(PipMood.THINKING, heading, service.getString(R.string.pill_finishing))
        title.traceSpeechFeedback("finishing_commit")
    }

    fun update(
        mood: PipMood, heading: String, text: String, button: Int = 0, approve: Boolean = false,
        finished: Boolean = false, keepStop: Boolean = false, truncated: (() -> Unit)? = null,
        edit: (() -> Unit)? = null, clicked: (() -> Unit)? = null
    ) {
        // A touch or queued click belongs to exactly one presentation of this button.
        val shown = ++revision
        action.cancelPendingInputEvents()
        action.isPressed = false
        service.express(mood)
        stopping = !finished || keepStop
        cancel.visibility = if (!stopping && button == R.string.close) View.GONE else View.VISIBLE
        cancel.setImageDrawable(when {
            sharing -> ui.icon(R.drawable.pip_sharing, Color.WHITE)
            stopping -> ui.icon(R.drawable.pip_stop, ui.rose)
            else -> ui.icon(R.drawable.answer_close, ui.muted)
        })
        cancel.contentDescription = service.getString(if (stopping) R.string.stop else R.string.close)
        // Pip conveys thinking through motion. Keep the words for captions, previews and results.
        thinking = mood == PipMood.THINKING && (withInput || LiveCallService.active)
        title.visibility = if (thinking) View.GONE else View.VISIBLE
        words.minimumHeight = if (thinking) 0 else service.size
        if (finished && !keepStop && edit == null && service.background == null) {
            targets = emptyList()
            params.y = anchor
            if (root.isAttachedToWindow) manager.updateViewLayout(root, params)
            syncInput()
        }
        currentHeading = heading
        val caption = !approve && !finished && (mood == PipMood.LISTENING || mood == PipMood.SPEAKING)
        setTitle(text, if (approve) 12 else if (finished) 4 else 2, caption)
        if (edit != null) {
            editInk.visibility = View.VISIBLE
            editInk.setOnClickListener { edit() }
        } else root.findViewById<View>(R.id.agent_edit_ink)?.visibility = View.GONE
        interruptOnDown = !approve && (button == R.string.stop || button == R.string.pause)
        val actionId = if (approve) R.id.screen_approve else R.id.agent_action
        if (action.id != actionId) {
            action.id = actionId
            if (sharing) {
                action.setTextColor(Color.WHITE)
                action.background = ui.ripple(0x28ffffff, 24)
            } else {
                action.setTextColor(if (approve) Color.WHITE else ui.mint)
                action.background = ui.ripple(if (approve) service.getColor(R.color.pip_iris) else ui.surface, 24)
            }
        }
        action.visibility = if (button == 0) View.GONE else View.VISIBLE
        action.isEnabled = !approve && clicked != null
        if (button != 0) {
            val label = service.getString(button)
            if (action.text != label) action.text = label
        }
        refreshVoice()
        if (approve) root.doOnPreDraw {
            if (revision != shown) return@doOnPreDraw
            if (title.fullyReadable() && action.fullyReadable()) action.isEnabled = clicked != null
            else root.post { if (revision == shown && visible) truncated?.invoke() }
        }
        action.setOnClickListener {
            if (!action.isEnabled || approve && !title.fullyReadable()) return@setOnClickListener
            action.isEnabled = false
            if (service.typing) service.cancelDraft()
            if (button == R.string.stop) PipTiming.mark("stop_requested")
            if (button == R.string.pause) PipTiming.mark("pause_requested")
            clicked?.invoke()
        }
    }

    override fun close() {
        if (root.parent != null) manager.removeViewImmediate(root)
        if (withInput && service.taskInput && !service.chatVisible) service.positionInput(null)
    }
}

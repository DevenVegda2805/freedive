package dev.freedive

import android.graphics.Rect
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged

// Keep the app in focus until a person actually starts writing.
internal class PipComposer(
    private val service: ControlService,
    private val manager: WindowManager,
    val model: ModelSession?,
    private val begin: () -> Unit,
    private val replace: (String) -> Boolean
) : AutoCloseable {
    private val params = service.layout().apply {
        softInputMode = LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    }
    var editing = false
        private set
    private val root = ControlViews(service).pipBar { service.openConversation() }.apply {
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        filterTouchesWhenObscured = true
        options = { service.barOptions() }
        speak.setOnClickListener { service.barMicrophone() }
    }
    private val input = root.input.apply {
        isCursorVisible = false
        imeOptions = (imeOptions and EditorInfo.IME_MASK_ACTION.inv()) or EditorInfo.IME_ACTION_SEND
        onEditorSubmit(EditorInfo.IME_ACTION_SEND) { submit() }
        setOnFocusChangeListener { _, focused ->
            if (focused && !editing && isInTouchMode) edit()
        }
        setOnClickListener { edit() }
        setOnKeyListener { _, key, event ->
            if (key == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                service.cancelDraft()
                true
            } else false
        }
    }
    private val send = root.submit.apply { setOnClickListener { submit() } }
    var followUp: ((String) -> Boolean)? = null
        set(value) {
            field = value
            val reply = value != null
            input.id = if (reply) R.id.pip_follow_up else R.id.pip_redirect_input
            send.id = if (reply) R.id.pip_follow_up_send else R.id.pip_redirect_send
            send.contentDescription = service.getString(if (reply) R.string.pip_follow_up_send else R.string.pip_redirect)
        }

    init {
        followUp = null
        root.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
            if (focused && editing) input.windowInsetsController?.show(WindowInsets.Type.ime())
            update()
        }
        input.doAfterTextChanged {
            if (!editing && !it.isNullOrEmpty()) edit()
            update()
        }
        update()
    }

    val bounds get() = Rect(params.x, params.y, params.x + params.width, params.y + params.height)

    fun place(box: Rect) {
        if (root.parent != null && box == bounds) return
        params.width = box.width()
        params.height = box.height()
        params.x = box.left
        params.y = box.top
        if (root.parent == null) manager.addView(root, params) else manager.updateViewLayout(root, params)
    }

    fun edit() {
        if (root.parent == null) return
        if (!editing) {
            editing = true
            begin()
            if (root.parent == null) return
            params.flags = params.flags and LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            manager.updateViewLayout(root, params)
        }
        input.isCursorVisible = true
        input.requestFocus()
        if (input.hasWindowFocus()) input.windowInsetsController?.show(WindowInsets.Type.ime())
    }

    fun reset() {
        if (!editing) return
        hideKeyboard()
        input.isCursorVisible = false
        input.text.clear()
        input.clearFocus()
        editing = false
        params.flags = params.flags or LayoutParams.FLAG_NOT_FOCUSABLE
        if (root.parent != null) manager.updateViewLayout(root, params)
    }

    private fun update() {
        root.refresh()
        val empty = input.text.isNullOrEmpty()
        root.speak.isEnabled = empty
        root.more.isEnabled = empty
        send.isEnabled = editing && root.hasWindowFocus() && input.text.toString().trim().isVisibleValue(MAX_GOAL) &&
            !input.text.hasAmbiguousFormatting()
        send.alpha = if (send.isEnabled) 1f else 0.45f
    }

    private fun submit() {
        if (!root.isAttachedToWindow || !root.hasWindowFocus() || !send.isEnabled ||
            model !== ModelSession.current) return
        val message = input.text.toString().trim()
        if (parseCommand(message) == Command.Stop) {
            service.showHandle()
            return
        }
        val reply = followUp
        if (reply != null && !validAgentGoal(message)) {
            Toast.makeText(service, R.string.model_refused, Toast.LENGTH_SHORT).show()
            return
        }
        // Relinquish keyboard focus without removing the resting bar between turns.
        reset()
        if (!(reply ?: replace)(message)) {
            service.showHandle()
            Toast.makeText(service, R.string.pip_follow_up_expired, Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideKeyboard() {
        if (editing) service.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
    }

    override fun close() {
        if (root.parent == null) return
        hideKeyboard()
        manager.removeViewImmediate(root)
    }
}

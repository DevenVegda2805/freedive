package dev.freedive

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.SurroundingText
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

// Lives in the test APK, separate from the accessibility service.
class EditorInputActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            isFocusableInTouchMode = true
            requestFocus()
        }
        val result = TextView(this).apply { text = "Idle" }
        val linked = Build.VERSION.SDK_INT >= 36 && intent.hasExtra("linkedSearch")
        val first = if (linked) TextView(this).apply { text = "Search books" } else null
        val second = if (linked) TextView(this).apply { text = "Search books" } else null
        val query = object : EditText(this) {
            override fun onCreateInputConnection(outAttrs: EditorInfo?): InputConnection? {
                val actual = super.onCreateInputConnection(outAttrs) ?: return null
                if (!intent.hasExtra("staleInput")) return actual
                return object : InputConnectionWrapper(actual, false) {
                    override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText =
                        SurroundingText("oak", 3, 3, 0)
                }
            }

            override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo?) {
                super.onInitializeAccessibilityNodeInfo(info)
                if (Build.VERSION.SDK_INT >= 36 && info != null && first != null && second != null) {
                    info.addLabeledBy(first)
                    info.addLabeledBy(second)
                }
            }

            override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
                if (action == AccessibilityNodeInfo.ACTION_SELECT && intent.hasExtra("autoKeyboard")) {
                    if (!requestFocus()) return false
                    post { getSystemService(InputMethodManager::class.java)?.showSoftInput(this, 0) }
                    return true
                }
                if (action != AccessibilityNodeInfo.ACTION_SET_TEXT) return super.performAccessibilityAction(action, arguments)
                // The usual field accepts only keyboard input.
                return linked && super.performAccessibilityAction(action, arguments)
            }
        }.apply {
            id = android.R.id.input
            if (!linked) hint = "Discover a title"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            if (intent.hasExtra("staleInput")) setText("elm")
            setOnEditorActionListener { _, action, _ ->
                result.text = if (action == EditorInfo.IME_ACTION_SEARCH) "Searching" else "Unexpected action"
                true
            }
        }
        val message = object : EditText(this) {
            override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo?) {
                super.onInitializeAccessibilityNodeInfo(info)
                info?.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_FOCUS)
            }
        }.apply {
            id = android.R.id.message
            hint = "Another title"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ ->
                result.text = "Unexpected action"
                true
            }
        }
        // Android 12 can report a taller status bar after a display size override.
        val layout = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        layout.topMargin = (56 * resources.displayMetrics.density).toInt()
        root.addView(query, layout)
        if (first != null && second != null) {
            root.addView(first, MATCH_PARENT, WRAP_CONTENT)
            root.addView(second, MATCH_PARENT, WRAP_CONTENT)
            root.addView(TextView(this).apply {
                text = "Change search labels"
                setOnClickListener {
                    first.text = "Search maps"
                    second.text = "Search maps"
                }
            }, MATCH_PARENT, WRAP_CONTENT)
        }
        root.addView(message, MATCH_PARENT, WRAP_CONTENT)
        root.addView(result, MATCH_PARENT, WRAP_CONTENT)
        root.addView(TextView(this).apply {
            text = "Change keyboard action"
            setOnClickListener {
                query.imeOptions = EditorInfo.IME_ACTION_SEND
                getSystemService(InputMethodManager::class.java)?.restartInput(query)
            }
        }, MATCH_PARENT, WRAP_CONTENT)
        setContentView(root)
    }
}

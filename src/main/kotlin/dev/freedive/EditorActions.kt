package dev.freedive

import android.view.KeyEvent
import android.widget.EditText

internal fun EditText.onEditorSubmit(expectedAction: Int, submit: () -> Unit) {
    setOnEditorActionListener { _, action, key ->
        if (key == null) {
            if (action != expectedAction) return@setOnEditorActionListener false
            submit()
        } else {
            // Older phones send IME_NULL for Enter. Commit once on release.
            if (key.keyCode != KeyEvent.KEYCODE_ENTER && key.keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return@setOnEditorActionListener false
            }
            if (key.action == KeyEvent.ACTION_UP && !key.isCanceled) submit()
        }
        true
    }
}

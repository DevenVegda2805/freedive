package dev.freedive

import android.view.KeyEvent
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

internal fun UiDevice.openGuideTools(fromPlaylist: Boolean = false) {
    if (fromPlaylist) {
        val ask = By.pkg("dev.freedive.playlist").text("Ask assistant")
        checkNotNull(wait(Until.findObject(ask), 5000)).click()
    } else {
        pressKeyCode(KeyEvent.KEYCODE_ASSIST)
    }
    val mic = By.res("dev.freedive.assistant", "screen_voice")
    checkNotNull(wait(Until.findObject(mic), 6000)) { "Missing the assistant prompt" }.longClick()
    check(wait(Until.gone(mic), 3000)) { "Assistant tools did not open" }
}

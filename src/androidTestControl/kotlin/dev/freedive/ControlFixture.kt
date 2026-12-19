package dev.freedive

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assume.assumeTrue

// The typed variant provides a real editor in a different Android window.
internal fun UiDevice.openTypedApp() {
    executeShellCommand("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
        "-f 0x10200000 --activity-single-top -n dev.freedive/.MainActivity")
}

internal fun UiDevice.awaitFixtureSource(tree: ControlTree): SelectionSource {
    val fixture = InstrumentationRegistry.getInstrumentation().context.packageName
    waitForIdle()
    return checkNotNull(wait({ tree.selectionSource()?.takeIf { it.packageName == fixture } }, 5_000)) {
        "Control could not read the active window for $fixture"
    }
}

internal fun ControlService.awaitKeyboard(showing: Boolean) {
    val until = SystemClock.uptimeMillis() + 4_000
    while (keyboardVisible(onFailure = !showing) != showing) {
        check(SystemClock.uptimeMillis() < until) { "The keyboard never reached visible=$showing" }
        SystemClock.sleep(40)
    }
}

internal fun UiDevice.withTypedEditor(service: ControlService, run: (UiObject2) -> Unit) {
    assumeTrue(executeShellCommand("pm path dev.freedive").startsWith("package:"))
    openTypedApp()
    val field = By.res("dev.freedive", "command")
    val editor = checkNotNull(wait(Until.findObject(field), 5_000))
    editor.click()
    try {
        editor.text = "cat"
        waitForIdle()
        if (service.keyboardVisible()) pressBack()
        service.awaitKeyboard(false)
        waitForIdle()
        check(editor.text == "cat")
        run(editor)
    } finally {
        findObject(field)?.takeIf { it.text == "cat" || it.text == "dog" }?.text = ""
    }
}

// Instrumentation can detach the service. Never replace another accessibility service.
internal fun UiDevice.awaitControl(): ControlService {
    // Android 12 shares cached nodes between UiAutomation and the service. Use the same view tree.
    if (android.os.Build.VERSION.SDK_INT < 33) setCompressedLayoutHierarchy(true)
    val key = "secure enabled_accessibility_services"
    val component = "dev.freedive.control/dev.freedive.ControlService"
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    fun current(): ControlService? {
        var value: ControlService? = null
        instrumentation.runOnMainSync { value = ControlService.connected }
        return value
    }
    check(executeShellCommand("settings get $key").trim() == component) {
        "Use a dedicated device with only Freedive Control enabled."
    }
    current()?.let { return it }
    try {
        executeShellCommand("settings delete $key")
        val removed = SystemClock.uptimeMillis() + 3000
        while (SystemClock.uptimeMillis() < removed && executeShellCommand("dumpsys accessibility").contains(component)) {
            SystemClock.sleep(100)
        }
    } finally {
        executeShellCommand("settings put $key $component")
    }
    val end = SystemClock.uptimeMillis() + 8000
    while (SystemClock.uptimeMillis() < end) {
        current()?.let { return it }
        SystemClock.sleep(100)
    }
    error("Control did not reconnect")
}

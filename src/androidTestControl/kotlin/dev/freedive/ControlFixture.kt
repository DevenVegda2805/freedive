package dev.freedive

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice

// Instrumentation can detach the service. Never replace another accessibility service.
internal fun UiDevice.awaitControl(): ControlService {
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

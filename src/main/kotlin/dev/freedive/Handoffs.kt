package dev.freedive

import android.content.Intent
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings

/** Never pass user or screen text to the receiving app. */
fun Destination.intent(): Intent = when (this) {
    Destination.WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
    Destination.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    Destination.DISPLAY -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
    Destination.SOUND -> Intent(Settings.ACTION_SOUND_SETTINGS)
    Destination.BATTERY -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
    Destination.SETTINGS -> Intent(Settings.ACTION_SETTINGS)
    Destination.CAMERA -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    Destination.ALARMS -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
    Destination.CALCULATOR -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
    Destination.MAPS -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS)
    Destination.BROWSER -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
}

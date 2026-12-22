package dev.freedive

import android.os.Build
import android.os.SystemClock
import android.util.Log

// Enable only for a dedicated debug session. Never include user or provider data.
internal object PipTiming {
    private const val TAG = "PipPerf"

    // Instrumentation can stall a specific boundary without relying on device speed.
    @Volatile internal var onStage: ((String) -> Unit)? = null

    fun roundTrip(seconds: Double) {
        if (BuildConfig.DEBUG && Build.VERSION.SDK_INT != 0 && Log.isLoggable(TAG, Log.DEBUG) &&
            seconds.isFinite() && seconds >= 0) {
            Log.d(TAG, "rtcRoundTripUs=${(seconds * 1_000_000).toLong()}")
        }
    }

    fun mark(stage: String) {
        if (!BuildConfig.DEBUG || Build.VERSION.SDK_INT == 0) return
        onStage?.invoke(stage)
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "$stage atMs=${SystemClock.elapsedRealtime()}")
        }
    }
}

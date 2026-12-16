package dev.freedive

import android.content.Context
import android.content.Intent
import android.os.Bundle

// Only the assistant can open this screen. A command never carries approval.
class DestinationReview : MainActivity() {
    companion object {
        fun intent(context: Context, destination: Destination) =
            Intent(context, DestinationReview::class.java).putExtra("destination", destination.name)

        fun intent(context: Context, timer: Command.Timer) =
            Intent(context, DestinationReview::class.java).putExtra("seconds", timer.seconds)

        internal fun appIntent(context: Context, command: String): Intent? =
            requestedApp(command)?.let { name ->
                Intent(context, DestinationReview::class.java).putExtra("appName", name)
            }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (intent.hasExtra("appName")) {
            if (intent.hasExtra("destination") || intent.hasExtra("seconds")) return finish()
            val name = intent.getStringExtra("appName") ?: return finish()
            return previewInstalledApp(name)
        }
        if (intent.hasExtra("seconds")) {
            if (intent.hasExtra("destination")) return finish()
            val timer = try {
                Command.Timer(intent.getIntExtra("seconds", 0))
            } catch (_: IllegalArgumentException) {
                return finish()
            }
            return previewTimer(timer)
        }
        val name = intent.getStringExtra("destination")
        val destination = Destination.entries.firstOrNull { it.name == name } ?: return finish()
        previewDestination(destination)
    }
}

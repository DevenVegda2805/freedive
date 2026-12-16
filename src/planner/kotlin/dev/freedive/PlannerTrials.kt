package dev.freedive

import java.util.concurrent.atomic.AtomicBoolean

// Compare planners on synthetic text only. A destination is never an approval.
internal fun interface DestinationPlanner {
    fun suggest(request: String, isCancelled: () -> Boolean): Destination?
}

// Keep the experiment vocabulary fixed as Android adds more handoffs.
internal val benchmarkDestinations = listOf(
    Destination.WIFI, Destination.BLUETOOTH, Destination.DISPLAY, Destination.SOUND,
    Destination.BATTERY, Destination.SETTINGS, Destination.CAMERA, Destination.CALCULATOR,
    Destination.MAPS, Destination.BROWSER, Destination.ALARMS
)

private fun Command.fixedDestination(): Destination? =
    if (this is Command.Launch) benchmarkDestinations.singleOrNull { it == destination } else null

private fun ParsedRequest.offlineDestination(): Destination? =
    (command ?: suggestCommand()?.let(::parseCommand))?.fixedDestination()

private val hidden = Regex("""[\p{C}\p{Zl}\p{Zp}]""")

private fun validInput(request: String) =
    request.length in 1..80 && request.isNotBlank() && !hidden.containsMatchIn(request)

internal object OfflinePlanner : DestinationPlanner {
    override fun suggest(request: String, isCancelled: () -> Boolean): Destination? {
        if (isCancelled() || !validInput(request)) return null
        return ParsedRequest(request).offlineDestination()?.takeUnless { isCancelled() }
    }
}

// Run a guarded trial off-thread. Cancel on edits, Stop, loss of focus or a new screen.
internal class PlannerTrials {
    @Volatile private var active: Trial? = null
    private var result: Destination? = null

    @Synchronized fun start(request: String): Trial? {
        cancel()
        if (!validInput(request)) return null
        val parsed = ParsedRequest(request)
        val command = parsed.command
        if (command != null && command.fixedDestination() == null) return null
        return Trial(parsed).also { active = it }
    }

    @Synchronized fun cancel() {
        active = null
        result = null
    }

    // Consume once on the owner thread after run finishes. Early reads discard pending work.
    @Synchronized fun take(trial: Trial): Destination? {
        if (active !== trial) return null
        return result.also { cancel() }
    }

    inner class Trial internal constructor(private val request: ParsedRequest) {
        private val started = AtomicBoolean()

        private fun isCancelled() = active !== this

        fun run(planner: DestinationPlanner = OfflinePlanner) {
            if (isCancelled() || !started.compareAndSet(false, true)) return
            val destination = request.offlineDestination() ?: return
            // Only a supported paraphrase can opt into a second opinion.
            if (request.command == null && planner !== OfflinePlanner) {
                if (isCancelled() || planner.suggest(request.text, ::isCancelled) != destination) return
            }
            synchronized(this@PlannerTrials) {
                if (!isCancelled()) result = destination
            }
        }
    }
}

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

private val hidden = Regex("""[\p{C}\p{Zl}\p{Zp}]""")

private fun validInput(request: String) =
    request.length in 1..80 && request.isNotBlank() && !hidden.containsMatchIn(request)

internal object OfflinePlanner : DestinationPlanner {
    override fun suggest(request: String, isCancelled: () -> Boolean): Destination? {
        if (isCancelled() || !validInput(request)) return null
        val command = parseCommand(request) ?: suggestCommand(request)?.let(::parseCommand)
        return command?.fixedDestination()?.takeUnless { isCancelled() }
    }
}

// Run a guarded trial off-thread. Cancel on edits, Stop, loss of focus or a new screen.
internal class PlannerTrials {
    @Volatile private var active: Trial? = null
    private var result: Destination? = null

    @Synchronized fun start(request: String): Trial? {
        cancel()
        if (!validInput(request)) return null
        val command = parseCommand(request)
        val exact = if (command == null) null else command.fixedDestination() ?: return null
        return Trial(request, exact).also { active = it }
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

    inner class Trial internal constructor(private val request: String, private val exact: Destination?) {
        private val started = AtomicBoolean()

        private fun isCancelled() = active !== this

        fun run(planner: DestinationPlanner = OfflinePlanner) {
            if (isCancelled() || !started.compareAndSet(false, true)) return
            val destination = exact ?: OfflinePlanner.suggest(request, ::isCancelled) ?: return
            // Only a supported paraphrase can opt into a second opinion.
            if (exact == null && planner !== OfflinePlanner) {
                if (isCancelled() || planner.suggest(request, ::isCancelled) != destination) return
            }
            synchronized(this@PlannerTrials) {
                if (!isCancelled()) result = destination
            }
        }
    }
}

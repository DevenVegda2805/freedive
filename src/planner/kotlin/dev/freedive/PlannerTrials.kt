package dev.freedive

import java.util.concurrent.atomic.AtomicBoolean

// Compare planners on synthetic text only. A destination is never an approval.
internal fun interface DestinationPlanner {
    fun suggest(request: String, isCancelled: () -> Boolean): Destination?
}

private val hidden = Regex("""[\p{C}\p{Zl}\p{Zp}]""")

private fun validInput(request: String) =
    request.length in 1..80 && request.isNotBlank() && !hidden.containsMatchIn(request)

internal object OfflinePlanner : DestinationPlanner {
    override fun suggest(request: String, isCancelled: () -> Boolean): Destination? {
        if (isCancelled() || !validInput(request)) return null
        val command = parseCommand(request) ?: suggestCommand(request)?.let(::parseCommand)
        return (command as? Command.Launch)?.destination?.takeUnless { isCancelled() }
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
        if (command != null && command !is Command.Launch) return null
        return Trial(request, command as? Command.Launch).also { active = it }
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

    inner class Trial internal constructor(private val request: String, private val exact: Command.Launch?) {
        private val started = AtomicBoolean()

        private fun isCancelled() = active !== this

        fun run(planner: DestinationPlanner = OfflinePlanner) {
            if (isCancelled() || !started.compareAndSet(false, true)) return
            val destination = exact?.destination ?: OfflinePlanner.suggest(request, ::isCancelled) ?: return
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

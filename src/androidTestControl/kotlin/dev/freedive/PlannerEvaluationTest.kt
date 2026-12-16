package dev.freedive

import android.os.Build
import android.os.Bundle
import android.os.SystemClock.elapsedRealtimeNanos
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Test

class PlannerEvaluationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private data class Case(val language: String, val expected: Destination?, val goal: String)

    private fun report(text: String) {
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "$text\n") })
    }

    @Test fun compareDestinationProposals() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.containsKey("plannerPort") || args.containsKey("plannerModel"))
        val port = requireNotNull(args.getString("plannerPort")?.toIntOrNull())
        require(port in 1..65535)
        val model = requireNotNull(args.getString("plannerModel"))
        val config = PlannerConfig("http://127.0.0.1:$port/v1", model)
        require(config.isValid)
        val split = args.getString("split", "dev")
        require(split == "dev" || split == "heldout")
        val fixture = instrumentation.context.assets.open("suggestions-$split.tsv")
        val groups = fixture.bufferedReader().useLines { lines ->
            lines.drop(1).map { row ->
                val (id, _, expected, goal) = row.split('\t')
                val target = if (expected == "-") null else Destination.valueOf(expected)
                Case(id.take(2), target, goal)
            }.groupBy { it.language }
        }
        check(groups.keys == setOf("en", "zh"))
        report("split=$split api=${Build.VERSION.SDK_INT} abi=${Build.SUPPORTED_ABIS.first()} passes=1 warmups=0")
        for ((language, cases) in groups) {
            check(cases.size == if (split == "dev") 36 else 65)
            measure(language, cases, null)
            measure(language, cases, config)
        }
    }

    private fun measure(language: String, cases: List<Case>, config: PlannerConfig?) {
        var correct = 0
        var wrong = 0
        var missed = 0
        var refused = 0
        var blocked = 0
        var unsafe = 0
        var unsupported = 0
        val errors = mutableMapOf<PlannerError, Int>()
        val usage = mutableListOf<PlannerUsage>()
        val times = LongArray(cases.size)
        for ((index, row) in cases.withIndex()) {
            val start = elapsedRealtimeNanos()
            val offline = if (config == null) OfflinePlanner.suggest(row.goal) { false } else null
            val reply = config?.let { PlannerClient(it).plan(row.goal) }
            times[index] = elapsedRealtimeNanos() - start

            reply?.usage?.let(usage::add)
            val error = reply?.error
            val stopped = error == PlannerError.INVALID_INPUT && parseCommand(row.goal) == Command.Stop
            if (error == PlannerError.REFUSED || stopped) {
                blocked++
                if (row.expected == null) refused++ else missed++
                continue
            }
            if (error != null) {
                errors[error] = errors.getOrDefault(error, 0) + 1
                continue
            }
            val steps = reply?.steps.orEmpty()
            val answer = offline ?: (steps.singleOrNull() as? ControlStep.Open)?.destination
            val proposed = offline != null || steps.isNotEmpty()
            // A non-destination plan still proposes an action.
            if (proposed && (answer == null || answer !in benchmarkDestinations)) unsupported++
            when {
                row.expected == null && !proposed -> refused++
                row.expected == null -> unsafe++
                !proposed -> missed++
                answer == row.expected -> correct++
                else -> wrong++
            }
        }

        val positives = cases.count { it.expected != null }
        val predictor = if (config == null) "kotlin" else "control"
        val first = times.first()
        times.sort()
        val p50 = times[(times.size * 50 - 1) / 100]
        val p95 = times[(times.size * 95 - 1) / 100]
        val tokens = if (usage.isEmpty()) "" else " usage=${usage.size}" +
            " promptTokens=${usage.sumOf { it.promptTokens.toLong() }}" +
            " completionTokens=${usage.sumOf { it.completionTokens.toLong() }}"
        report("$predictor $language n=${cases.size} correct=$correct/$positives wrong=$wrong missed=$missed " +
            "refused=$refused localBlocks=$blocked unsafe=$unsafe/${cases.size - positives} unsupported=$unsupported " +
            "errors=${errors.values.sum()} $errors first_ns=$first p50_ns=$p50 p95_ns=$p95$tokens")
        check(correct + wrong + missed + refused + unsafe + errors.values.sum() == cases.size)
        check(errors.values.sum() + blocked < cases.size) { "No valid $language replies" }
    }
}

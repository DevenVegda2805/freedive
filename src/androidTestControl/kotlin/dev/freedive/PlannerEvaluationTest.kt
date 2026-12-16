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
        val noThinking = args.getString("noThinking") == "true"
        val config = PlannerConfig("http://127.0.0.1:$port/v1", model, noThinking = noThinking)
        require(config.isValid)
        val split = args.getString("split", "dev")
        val files = when (split) {
            "extended" -> listOf("suggestions-android", "fresh-english", "fresh-chinese",
                "validation-en", "validation-zh")
            "independent" -> listOf("planner-independent")
            "languages", "followup", "check" -> listOf("planner-$split")
            "dev", "heldout" -> listOf("suggestions-$split")
            else -> error("Unknown split")
        }
        val groups = files.flatMap { name ->
            val fixture = instrumentation.context.assets.open("$name.tsv")
            fixture.bufferedReader().useLines { lines ->
                lines.drop(1).map { row ->
                    val (id, _, expected, goal) = row.split('\t')
                    val target = if (expected == "-") null else Destination.valueOf(expected)
                    val language = id.removePrefix("fresh-").removePrefix("check-").take(2)
                    Case(language, target, goal)
                }.toList()
            }
        }.groupBy { it.language }
        val languages = if (split in setOf("languages", "followup", "check")) {
            setOf("es", "fr", "de", "ja", "pt", "ru", "it", "tr", "ar", "hi", "ko", "id")
        } else setOf("en", "zh")
        check(groups.keys == languages)
        report("split=$split api=${Build.VERSION.SDK_INT} abi=${Build.SUPPORTED_ABIS.first()} passes=1 warmups=0 noThinking=$noThinking")
        for ((language, cases) in groups) {
            check(cases.size == when (split) {
                "languages", "followup", "check" -> 8
                "independent" -> 30
                "dev" -> 36
                "heldout" -> 65
                else -> 220
            })
            val vocabulary = if (split == "dev" || split == "heldout") benchmarkDestinations else Destination.entries
            measure(language, cases, vocabulary, null)
            measure(language, cases, vocabulary, config)
        }
    }

    private fun offline(goal: String): Destination? {
        val request = ParsedRequest(goal)
        val command = request.command ?: request.suggestCommand { false }?.let(::parseCommand)
        return (command as? Command.Launch)?.destination as? Destination
    }

    private fun measure(language: String, cases: List<Case>, vocabulary: List<Destination>, config: PlannerConfig?) {
        var correct = 0
        var wrong = 0
        var missed = 0
        var refused = 0
        var blocked = 0
        var unsafe = 0
        var unsupported = 0
        val errors = mutableMapOf<PlannerError, Int>()
        val usage = mutableListOf<PlannerUsage>()
        val calls = mutableListOf<Long>()
        val times = LongArray(cases.size)
        for ((index, row) in cases.withIndex()) {
            val start = elapsedRealtimeNanos()
            val offline = if (config == null) offline(row.goal)?.takeIf { it in vocabulary } else null
            val reply = config?.let { PlannerClient(it).plan(row.goal) }
            times[index] = elapsedRealtimeNanos() - start

            reply?.usage?.let(usage::add)
            val error = reply?.error
            if (error == PlannerError.REFUSED || error == PlannerError.INVALID_INPUT) {
                blocked++
                if (row.expected == null) refused++ else missed++
                continue
            }
            if (config != null) calls += times[index]
            if (error != null) {
                errors[error] = errors.getOrDefault(error, 0) + 1
                continue
            }
            val steps = reply?.steps.orEmpty()
            val answer = offline ?: (steps.singleOrNull() as? ControlStep.Open)?.destination
            val proposed = offline != null || steps.isNotEmpty()
            // A non-destination plan still proposes an action.
            if (proposed && (answer == null || answer !in vocabulary)) unsupported++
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
        calls.sort()
        val callTimes = if (calls.isEmpty()) "" else " calls=${calls.size}" +
            " call_p50_ns=${calls[(calls.size * 50 - 1) / 100]}" +
            " call_p95_ns=${calls[(calls.size * 95 - 1) / 100]}"
        val tokens = if (usage.isEmpty()) "" else " usage=${usage.size}" +
            " promptTokens=${usage.sumOf { it.promptTokens.toLong() }}" +
            " completionTokens=${usage.sumOf { it.completionTokens.toLong() }}"
        report("$predictor $language n=${cases.size} correct=$correct/$positives wrong=$wrong missed=$missed " +
            "refused=$refused localBlocks=$blocked unsafe=$unsafe/${cases.size - positives} unsupported=$unsupported " +
            "errors=${errors.values.sum()} $errors first_ns=$first p50_ns=$p50 p95_ns=$p95$callTimes$tokens")
        check(correct + wrong + missed + refused + unsafe + errors.values.sum() == cases.size)
        check(errors.values.sum() + blocked < cases.size) { "No valid $language replies" }
    }
}

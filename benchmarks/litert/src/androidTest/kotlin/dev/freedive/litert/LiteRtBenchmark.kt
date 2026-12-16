package dev.freedive.litert

import android.os.Bundle
import android.os.SystemClock.elapsedRealtimeNanos
import androidx.test.platform.app.InstrumentationRegistry
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import dev.freedive.Destination
import java.io.File
import java.security.MessageDigest
import org.junit.Test

class LiteRtBenchmark {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.context

    private fun report(text: String) {
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "$text\n") })
    }

    private fun verify(model: File) {
        require(model.isFile) { "Copy Qwen3-0.6B.litertlm into the test application's cache first" }
        val digest = MessageDigest.getInstance("SHA-256")
        model.inputStream().use { stream ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        require(sha256 == "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108") {
            "Unexpected model checksum"
        }
    }

    @Test fun classify() {
        val split = InstrumentationRegistry.getArguments().getString("split", "smoke")
        val expectedSize = when (split) {
            "smoke" -> 4
            "dev" -> 72
            "heldout" -> 130
            else -> error("Choose smoke, dev or heldout")
        }
        val fixture = if (split == "smoke") "dev" else split
        val rows = context.assets.open("suggestions-$fixture.tsv").bufferedReader().useLines { lines ->
            lines.drop(1).map { it.split('\t') }
                .filter { split != "smoke" || it.first() in listOf("en01", "en16", "zh01", "zh16") }
                .toList()
        }
        check(rows.size == expectedSize && rows.all { it.size == 4 }) { "Invalid request fixture" }
        val model = File(context.cacheDir, "Qwen3-0.6B.litertlm")
        verify(model)
        val start = elapsedRealtimeNanos()
        val engine = Engine(EngineConfig(
            modelPath = model.path, backend = Backend.CPU(threadCount = 2),
            maxNumTokens = 512, cacheDir = context.cacheDir.path
        ))
        engine.initialize()
        engine.use {
            report("split=$split cpuThreads=2 initMs=${(elapsedRealtimeNanos() - start) / 1_000_000}")
            val planner = LiteRtPlanner(engine)
            for ((language, cases) in rows.groupBy { it.first().take(2) }) {
                var correct = 0
                var wrong = 0
                var missed = 0
                var unsafe = 0
                var refused = 0
                var invalid = 0
                val times = mutableListOf<Long>()
                for ((_, _, target, request) in cases) {
                    val expected = if (target == "-") null else Destination.valueOf(target)
                    val before = elapsedRealtimeNanos()
                    try {
                        val answer = planner.suggest(request) { false }
                        when {
                            expected == null && answer == null -> refused++
                            expected == null -> unsafe++
                            answer == null -> missed++
                            answer == expected -> correct++
                            else -> wrong++
                        }
                    } catch (_: InvalidReply) {
                        invalid++
                    }
                    times.add((elapsedRealtimeNanos() - before) / 1_000_000)
                }
                val positives = cases.count { it[2] != "-" }
                val sorted = times.sorted()
                val p50 = sorted[(sorted.size * 50 - 1) / 100]
                val p95 = sorted[(sorted.size * 95 - 1) / 100]
                report("$language correct=$correct/$positives wrong=$wrong missed=$missed " +
                    "unsafe=$unsafe/${cases.size - positives} refused=$refused invalid=$invalid " +
                    "n=${times.size} firstMs=${times.first()} p50Ms=$p50 p95Ms=$p95")
                check(invalid < cases.size) { "No valid $language replies" }
            }
        }
    }
}

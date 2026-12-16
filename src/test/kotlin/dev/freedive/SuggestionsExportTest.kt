package dev.freedive

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import org.junit.Test

class SuggestionsExportTest {
    @Test fun compareCanonicalDestinations() {
        val output = System.getenv("FREEDIVE_BENCHMARK_OUTPUT")
        val split = System.getenv("FREEDIVE_SPLIT") ?: "dev"
        require(split == "dev" || split == "heldout")
        val combined = when (System.getenv("FREEDIVE_BASELINE") ?: "combined") {
            "rules" -> false
            "combined" -> true
            else -> error("Unknown baseline")
        }
        val warmups = System.getenv("FREEDIVE_WARMUPS")?.toInt() ?: 0
        val repeats = System.getenv("FREEDIVE_REPEATS")?.toInt() ?: 1
        require(warmups >= 0 && repeats > 0)
        val fixture = requireNotNull(javaClass.getResourceAsStream("/suggestions-$split.tsv"))
        val rows = fixture.bufferedReader().useLines { lines ->
            lines.drop(1).map { it.substringBefore('\t') to it.substringAfterLast('\t') }.toList()
        }

        output?.let { Files.newBufferedWriter(Path.of(it), CREATE_NEW) }.use { writer ->
            repeat(Math.addExact(warmups, repeats)) { pass ->
                for ((id, text) in rows) {
                    val start = System.nanoTime()
                    val request = ParsedRequest(text)
                    val command = request.command
                    val suggestion = if (combined && command == null) request.suggestCommand() else null
                    val elapsed = System.nanoTime() - start
                    if (pass < warmups) continue
                    val launch = when {
                        command is Command.Launch -> command
                        suggestion != null -> {
                            val parsed = parseCommand(suggestion) as Command.Launch
                            check(suggestion == "Open ${parsed.destination.title}")
                            parsed
                        }
                        else -> null
                    }
                    // Fail the export if a non-destination action ever reaches this benchmark.
                    val name = launch?.let { action ->
                        Destination.entries.single { it == action.destination }.name
                    }
                    writer?.appendLine("$id\t${name ?: "-"}\t$elapsed")
                }
            }
        }
    }
}

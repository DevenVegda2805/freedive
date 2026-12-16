package dev.freedive

import java.io.File

private fun resolve(request: String, suggestions: Boolean): Any? {
    val parsed = ParsedRequest(request)
    return if (parsed.command == null && suggestions) parsed.suggestCommand() else parsed.command
}

fun main(args: Array<String>) {
    if (args.isNotEmpty()) {
        require(args.single() in listOf("rules", "combined"))
        val combined = args.single() == "combined"
        val start = System.nanoTime()
        val result = resolve("Take me to the camera", combined)
        val elapsed = System.nanoTime() - start
        check(result == if (combined) "Open Camera" else null)
        println(elapsed)
        return
    }

    val rows = File("src/test/resources/suggestions-heldout.tsv").readLines().drop(1)
    val groups = rows.groupBy({ it.take(2) }, { it.substringAfterLast('\t') })
    for (combined in listOf(false, true)) {
        for ((language, inputs) in groups) {
            repeat(30) { inputs.forEach { resolve(it, combined) } }
            var responses = 0
            val samples = LongArray(inputs.size * 30) { i ->
                val input = inputs[i % inputs.size]
                val start = System.nanoTime()
                val result = resolve(input, combined)
                val elapsed = System.nanoTime() - start
                if (result != null) responses++
                elapsed
            }
            samples.sort()
            val p50 = samples[(samples.size - 1) / 2]
            val p95 = samples[(samples.size * 95 - 1) / 100]
            println("$language combined=$combined responses=$responses/${samples.size} p50=${p50}ns p95=${p95}ns")
        }
    }
}

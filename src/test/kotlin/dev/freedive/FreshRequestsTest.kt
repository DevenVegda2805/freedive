package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreshRequestsTest {
    private data class Request(val id: String, val family: String, val expected: Destination?, val text: String)

    @Test fun english() = checkRequests("english", 21, 20)
    @Test fun chinese() = checkRequests("chinese", 22, 21)

    private fun checkRequests(language: String, directMinimum: Int, everydayMinimum: Int) {
        val file = requireNotNull(javaClass.getResourceAsStream("/fresh-$language.tsv"))
        val rows = file.bufferedReader().useLines { lines ->
            lines.drop(1).map { line ->
                val (id, family, expected, text) = line.split('\t')
                Request(id, family, expected.takeUnless { it == "-" }?.let(Destination::valueOf), text)
            }.toList()
        }
        assertEquals(88, rows.distinctBy { it.id }.size)
        assertEquals(88, rows.distinctBy { it.text }.size)
        val families = rows.groupBy { it.family }
        assertEquals(setOf("direct", "everyday", "no-intent", "unsupported"), families.keys)
        for ((family, sample) in families) {
            val minimum = when (family) {
                "direct" -> directMinimum
                "everyday" -> everydayMinimum
                else -> null
            }
            assertEquals(22, sample.size)
            if (minimum == null) assertTrue(sample.all { it.expected == null })
            else assertEquals(Destination.entries.toSet(), sample.map { it.expected }.toSet())
            var exact = 0
            var suggestions = 0
            val misses = mutableListOf<String>()
            for ((id, _, expected, text) in sample) {
                val parsed = parseCommand(text)
                val suggestion = suggestCommand(text)
                if (parsed != null || expected == null) assertNull(id, suggestion)
                when {
                    parsed is Command.Launch -> {
                        assertEquals(id, expected, parsed.destination)
                        exact++
                    }
                    suggestion != null -> {
                        assertEquals(id, "Open ${requireNotNull(expected).title}", suggestion)
                        assertEquals(id, Command.Launch(expected), parseCommand(suggestion))
                        suggestions++
                    }
                    expected != null -> misses.add(id)
                    else -> {
                        assertNull(id, parsed)
                        assertNull(id, requestedApp(text))
                    }
                }
            }
            println("$language $family exact $exact suggestions $suggestions misses $misses")
            if (minimum != null) assertTrue("$language $family $misses", exact + suggestions >= minimum)
        }
    }
}

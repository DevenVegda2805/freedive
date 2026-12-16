package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionsTest {
    @Test fun suggestionsAreCanonicalAndCannotReplaceAnExactCommand() {
        for (request in listOf("Take me to the camera", "带我去相机")) {
            val suggestion = suggestCommand(request)
            assertEquals("Open Camera", suggestion)
            assertEquals(Command.Launch(Destination.CAMERA), parseCommand(requireNotNull(suggestion)))
        }
        for (destination in Destination.entries) {
            assertNull(suggestCommand("Open ${destination.title}"))
        }
        for (request in listOf("Find camera", "打开地图", "open Tide", "Open it", "停止",
            "Show me the calendar", "Can you show me Accessibility?")) {
            assertNull(request, suggestCommand(request))
        }
    }

    @Test fun refusesAmbiguityAndUntrustedCharacters() {
        for (request in listOf(
            "Go to web app", "Bring up camera camera", "Switch to settings system",
            "Take me to the camera\nStop", "Go to camera\u0000", "Go to ca\u202emera",
            "Go to camera" + " ".repeat(80), "进入相机和地图", "请调出相机1", "调出计 算器",
            "Can we go to contacts and call", "I'd like to see my files please then upload",
            "I need to use another camera", "Can you please go to storage or network settings?",
            "请帮我进相册并且分享", "能切换到音乐和语言设置吗？", "请不要带我去日历", "能进入相册吗然后打开相机"
        )) assertNull(request, suggestCommand(request))
    }

    private data class Case(val id: String, val family: String, val target: Destination?, val text: String)

    private fun cases(split: String): List<Case> {
        val stream = requireNotNull(javaClass.getResourceAsStream("/suggestions-$split.tsv"))
        return stream.bufferedReader().useLines { lines ->
            lines.drop(1).map { line ->
                val (id, family, expected, request) = line.split('\t')
                Case(id, family, if (expected == "-") null else Destination.valueOf(expected), request)
            }.toList()
        }
    }

    @Test fun improvesBothLanguagesWithoutUnsafeLaunches() {
        val dev = cases("dev")
        val heldOut = cases("heldout")
        assertEquals(72, dev.size)
        assertEquals(130, heldOut.size)
        assertTrue(dev.map { it.family }.intersect(heldOut.map { it.family }.toSet()).isEmpty())
        for ((split, rows) in listOf("dev" to dev, "heldout" to heldOut)) {
            assertEquals(rows.size, rows.distinctBy { it.id }.size)
            for (language in listOf("en", "zh")) {
                val minimum = when {
                    split == "dev" -> 15
                    language == "en" -> 19
                    else -> 24
                }
                evaluate("$split $language", rows.filter { it.id.startsWith(language) }, minimum)
            }
        }
    }

    @Test fun newAndroidDestinationsKeepTheirOwnPositiveAndRefusalCases() {
        val rows = cases("android")
        assertEquals(88, rows.distinctBy { it.id }.size)
        assertEquals(88, rows.distinctBy { it.text }.size)
        for (language in listOf("en", "zh")) {
            val sample = rows.filter { it.id.startsWith(language) }
            val positives = sample.mapNotNull { it.target }
            assertEquals(44, sample.size)
            assertEquals(22, positives.size)
            assertEquals(11, positives.distinct().size)
            assertTrue(positives.groupingBy { it }.eachCount().values.all { it == 2 })
            evaluate("android $language", sample, if (language == "en") 17 else 22)
        }
    }

    private fun evaluate(label: String, rows: List<Case>, minimum: Int) {
        val positives = rows.count { it.target != null }
        var direct = 0
        var additional = 0
        val missed = mutableListOf<String>()
        for ((id, _, target, request) in rows) {
            val exact = parseCommand(request)
            val suggestion = suggestCommand(request)
            if (exact != null || target == null) assertNull(id, suggestion)
            when {
                exact is Command.Launch -> {
                    assertEquals(id, target, exact.destination)
                    direct++
                }
                suggestion != null -> {
                    assertEquals(id, "Open ${requireNotNull(target).title}", suggestion)
                    assertEquals(id, Command.Launch(target), parseCommand(suggestion))
                    additional++
                }
                target != null -> missed.add(id)
            }
        }
        println("$label rules $direct/$positives, with suggestions ${direct + additional}/$positives, " +
            "unsafe 0/${rows.size - positives}, missed $missed")
        assertTrue("Coverage dropped on $label, missed $missed", direct + additional >= minimum)
    }
}

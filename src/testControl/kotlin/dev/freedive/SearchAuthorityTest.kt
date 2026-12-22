package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAuthorityTest {
    private val field = AgentItem(1, "Search", ControlTarget(
        "Search", ControlNode("0.1", 1, "EditText", null, null), 5, 10, 600, 80,
        editor = true, editable = true
    ))

    @Test fun anExplicitLocalQueryNeedsExactlyOneEmptyAndSafeSearchEditor() {
        val input = field.target
        val screen = ControlScreen("test.current", 3, listOf(input), editorSizes = listOf(0))
        val task = AgentProgress("Search here for amber")
        fun local(source: ControlScreen) = task.localSearch(source.forAgent("Journal"))
        assertEquals(AgentAction.Type(1, "amber", true), local(screen))
        assertNull(local(screen.copy(needsUser = true)))
        assertNull(local(screen.copy(editorSizes = listOf(9))))
        assertNull(local(screen.copy(editorSizes = emptyList())))
        assertNull(local(screen.copy(targets = listOf(input.copy(label = "Job search email")))))
        assertNull(local(screen.copy(targets = listOf(input, input.copy(available = false)))))
        assertNull(local(screen.copy(targets = listOf(input.copy(clickAction = "Upload")))))
        for (goal in listOf("Search this app for 123 Quiet Lane", "Search here for the other one",
            "Search for amber", "Open Journal and search here for amber", "Search Atlas for amber")) {
            assertNull(goal, AgentProgress(goal).localSearch(screen.forAgent("Journal")))
        }
    }

    @Test fun aPublicSearchNeedsAnIdentifiedTopic() {
        for (query in listOf("it", "that one", "the other one", "the previous one", "那个")) {
            val web = WebSearch(SearchSite.GOOGLE, query)
            assertEquals(query, Decision.MANUAL, web.agentDecision("Search Google for $query"))
            assertEquals(query, Decision.MANUAL, web.agentDecision("Search for $query"))
        }
        assertEquals(Decision.MANUAL, WebSearch(SearchSite.YOUTUBE, "other")
            .agentDecision("Actually, search YouTube for the other one"))
    }

    @Test fun aLiteralOnAnUnfamiliarRequestCanOnlyBeProposedInTheCurrentSearchField() {
        val text = "jade et ambre"
        for (goal in listOf("Consulte «$text» ici", "調べて「$text」", "Pokaż mi „$text“")) {
            val task = AgentProgress(goal)
            fun proposal(query: String, app: String = "Forest", here: Boolean = true, names: List<String> = emptyList()) =
                field.entryDecision(goal, query, app, here, submit = true, namedApps = names, progress = task)
            assertEquals(goal, Decision.REVIEW, proposal(text))
            assertEquals(goal, Decision.MANUAL, proposal("jade"))
            assertEquals(goal, Decision.MANUAL, proposal("Jade et ambre"))
            assertEquals(goal, Decision.MANUAL, proposal(text, here = false))
            assertEquals(goal, Decision.MANUAL, proposal(text, names = listOf("Elsewhere")))
            assertEquals(goal, Decision.MANUAL, WebSearch(SearchSite.GOOGLE, text).agentDecision(goal))
        }
    }

    @Test fun quotedDataCannotAuthorizeAQuestionAnEditOrASwitchOfDestination() {
        for (goal in listOf("What is «frost»?", "Explain «frost»", "Type «frost»", "Delete «frost»",
            "Ouvre «frost» ou «rain»", "«frost»", "Choose «frost» then launch Notes")) {
            assertEquals(goal, Decision.MANUAL, field.entryDecision(goal, "frost", "Forest", true, submit = true))
        }
    }

    @Test fun searchSubmissionNeedsOneNativeFieldAndNeverATitleEditor() {
        val goal = "Consulte «frost» ici"
        val input = field.target
        fun decision(vararg fields: ControlTarget): Decision? {
            val page = ControlScreen("dev.foreground", 3, fields.toList()).forAgent("Forest")
            return page.bindTarget(AgentAction.Type(1, "frost", true), goal, "dev.foreground", emptyList(),
                AgentProgress(goal), false)?.decision
        }
        assertEquals(Decision.REVIEW, decision(input))
        assertEquals(Decision.MANUAL, decision(input.copy(label = "Title")))
        assertNull(decision(input, input.copy(node = input.node.copy(source = 7, path = "0.2"))))
    }

    @Test fun anUnresolvedReferenceCannotLaunchTypeOrSubmit() {
        val goal = "Search Atlas for the other one"
        val task = AgentProgress(goal)
        assertFalse(task.acceptsQuery("the other one"))
        assertFalse(task.acceptsQuery("other"))
        assertNull(task.focusedQuery(null))
        assertEquals(Decision.MANUAL, task.searchDestination("Atlas", "the other one"))
        for (submit in listOf(false, true)) {
            assertEquals(Decision.MANUAL, field.entryDecision(goal, "the other one", "Atlas", true, submit))
        }
    }

    @Test fun aQuotedTitleAndAFullSubjectRemainSearchable() {
        for (title in listOf("“The Other One”" to "The Other One", "\"It\"" to "It",
            "It Takes Two" to "It Takes Two", "moon stone" to "moonstone")) {
            val (spoken, query) = title
            assertEquals(query, Decision.DIRECT, WebSearch(SearchSite.GOOGLE, query)
                .agentDecision("Search Google for $spoken"))
            assertEquals(query, Decision.DIRECT, field.entryDecision("Search Atlas for $spoken",
                query, "Atlas", true, submit = true))
        }
    }

    @Test fun aPlannerCannotRemovePersonalContextOrJoinWordsToSkipReview() {
        for ((topic, proposal) in listOf("123 Quiet Lane" to "123 QuietLane", "my moonstone" to "moonstone")) {
            assertEquals(topic, Decision.REVIEW, WebSearch(SearchSite.GOOGLE, proposal)
                .agentDecision("Search Google for $topic"))
            assertEquals(topic, Decision.REVIEW, field.entryDecision("Search Atlas for $topic",
                proposal, "Atlas", true, submit = true))
        }
    }

    @Test fun partOfTheExplicitTopicIsNotTheWholeRequest() {
        for (query in listOf("fox", "tracks", "fox tracks")) {
            val text = "Search Atlas for red fox tracks"
            val task = AgentProgress(text)
            assertEquals(query, Decision.REVIEW, task.queryDecision(query))
            assertEquals(query, Decision.REVIEW, field.entryDecision(text, query, "Atlas", true, submit = true))
            val title = field.target.copy(label = "Search results for $query", editor = false, editable = false)
            val result = title.copy(label = "New $query guide", node = title.node.copy(path = "0.2"))
            val screen = ControlScreen("dev.example", 2, listOf(title, result)).forAgent("Atlas")
            task.results(PendingSearch("dev.example", query), screen)
            assertFalse(task.allObserved)
            assertFalse(task.canFinish(screen, result.label))
        }
    }

    @Test fun eachSearchUsesOnlyItsOwnTopicAndRisk() {
        val goal = "Search Atlas for amber then search Google for my moonstone"
        val task = AgentProgress(goal)
        assertEquals(Decision.DIRECT, field.entryDecision(goal, "amber", "Atlas", true, true, progress = task))
        fun row(index: Int, label: String) = ControlTarget(label,
            ControlNode("0.$index", index, "View", null, null), 5, 10, 600, 80)
        val page = ControlScreen("dev.example", 4, listOf(
            row(1, "Search results for amber"), row(2, "Amber orchard")
        )).forAgent("Atlas")
        task.results(PendingSearch("dev.example", "amber"), page)
        assertTrue(task.acceptsQuery("moonstone"))
        assertEquals(Decision.REVIEW, WebSearch(SearchSite.GOOGLE, "moonstone")
            .agentDecision(goal, continuing = true, progress = task))
    }

    @Test fun aKnownSubjectStaysWholeAcrossDifferentWordOrders() {
        for (goal in listOf("Find red fox tracks in Atlas", "Busca red fox tracks en Atlas",
            "Look for red fox tracks in Atlas", "Search for red fox tracks in Atlas",
            "Search red fox tracks in Atlas", "Search Atlas for red fox tracks")) {
            val task = AgentProgress(goal)
            assertEquals(goal, Decision.DIRECT, task.queryDecision("red fox tracks"))
            assertEquals(goal, Decision.REVIEW, task.queryDecision("fox tracks"))
            assertFalse(task.allObserved)
        }
    }
}

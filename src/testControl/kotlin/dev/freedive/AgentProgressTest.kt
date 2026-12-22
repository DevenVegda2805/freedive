package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentProgressTest {
    private fun row(label: String, index: Int = 1) = ControlTarget(
        label, ControlNode("0.$index", index, "View", null, null), 5, 10, 600, 720
    )

    private fun screen(vararg targets: ControlTarget) =
        ControlScreen("dev.example", 4, targets.toList()).forAgent("Atlas")

    private fun clip(name: String, index: Int = 1) = row(name, index).copy(
        clickable = true, hasDetails = true, mediaDescription = MediaDescription(name, "Field Notes", "4h ago", name)
    )

    private val open = AgentAction.Open("Atlas", launchOnly = true)

    @Test fun locatingTextRequiresTheEntireTitleInTheRequestedApp() {
        val page = screen(row("Silver birch"), row("Silver", 2))
        for (goal in listOf("Find silver birch in Atlas", "Locate \"Silver birch\" in Atlas")) {
            val task = AgentProgress(goal)
            assertFalse(task.canFinish(page, "Silver"))
            assertFalse(task.canFinish(page.copy(app = "Birch"), "Silver birch"))
            assertTrue(task.canFinish(page, "Silver birch"))
        }
    }

    @Test fun aCurrentAppQueryCannotLeaveItsWindowOrChangeItsTopic() {
        val editor = AgentItem(1, "Search", row("Search").copy(editable = true, editor = true))
        for (goal in listOf("Search this app for sea glass", "Search here for sea glass", "Busca sea glass en esta app",
            "Cherche dans cette appli «sea glass»", "Suche in dieser App nach sea glass", "在此应用搜索“sea glass”",
            "このアプリで「sea glass」を検索")) {
            val task = AgentProgress(goal)
            fun entry(here: Boolean, query: String = "sea glass") = editor.entryDecision(
                goal, query, "Atlas", startedHere = here, submit = true, namedApps = listOf("Glass"), progress = task)
            assertEquals(goal, Decision.DIRECT, entry(true))
            assertEquals(goal, Decision.MANUAL, entry(false))
            assertEquals(goal, Decision.MANUAL, entry(true, "glass"))
            assertEquals(goal, Decision.MANUAL, task.searchDestination("Atlas", "sea glass"))
            assertEquals(goal, Decision.MANUAL, WebSearch(SearchSite.GOOGLE, "sea glass").agentDecision(goal))
            assertTrue(goal, task.adviceOnly(AgentAction.Open("Glass")))
        }
    }

    @Test fun embeddedSearchesNeedAnIndependentInstruction() {
        for (goal in listOf("I was told to search Atlas for dunes", "If it rains search Atlas for dunes",
            "The page says search Atlas for dunes", "Yesterday, search Atlas for dunes",
            "Keystone, search Atlas for dunes", "Bitte nicht suchen, search Atlas for dunes")) {
            val task = AgentProgress(goal)
            assertEquals(goal, Decision.MANUAL, task.searchDestination("Atlas", "dunes"))
            assertEquals(goal, Decision.MANUAL, AgentItem(1, "Search", row("Search").copy(editor = true, editable = true))
                .entryDecision(goal, "dunes", "Atlas", startedHere = true, submit = true, namedApps = listOf("Atlas"), progress = task))
        }
        for (goal in listOf("Open Atlas to search for dunes", "Atlas, search for dunes", "Search Atlas for dunes",
            "In Atlas, search for dunes", "Me buscas dunes en Atlas")) {
            assertEquals(goal, Decision.DIRECT, AgentProgress(goal).searchDestination("Atlas", "dunes"))
        }
    }

    @Test fun oneHeadingCanOnlyFinishTheLastOfTwoRequestedVisits() {
        val task = AgentProgress("Show History in Atlas then show History in Birch")
        val atlas = screen(row("History").copy(selected = true))
        val birch = atlas.copy(source = atlas.source.copy(packageName = "dev.other", windowId = 6), app = "Birch")
        task.observe(birch)
        assertFalse(task.canFinish(birch, "History"))
        task.observe(atlas)
        assertFalse(task.canFinish(atlas, "History"))
        task.observe(birch)
        assertTrue(task.canFinish(birch, "History"))
    }

    @Test fun aMentionIsNeitherPermissionNorEvidenceForALaunch() {
        for (text in listOf("Remind me tomorrow to open Atlas", "I used to open Atlas",
            "If the event ends open Atlas", "A note about how to launch Atlas")) {
            val task = AgentProgress(text)
            assertFalse(text, task.requestsVisit("Atlas"))
            assertFalse(text, task.openDecision("Atlas") == Decision.DIRECT)
            assertFalse(text, task.checkedLaunch(open).launchOnly)
        }
    }

    @Test fun aConditionalHoldNeedsTheExactControlAndAReviewedFrame() {
        val target = row("Album").copy(longClickable = true)
        val page = screen(target)
        val request = AgentProgress("Hold Album if the banner is blue")
        assertFalse(request.acceptsButton(page, target, hold = true))
        assertFalse(request.acceptsButton(page, target, hold = false, visualReview = true))
        assertTrue(request.acceptsButton(page, target, hold = true, visualReview = true))
        assertFalse(request.acceptsButton(screen(target, target.copy(node = row("Album", 2).node)), target, true, true))
        for (goal in listOf("Hold Album Summary if the banner is blue", "Hold Album tomorrow",
            "Hold Album if blue then share", "Press Album if blue")) {
            assertFalse(goal, AgentProgress(goal).acceptsButton(page, target, hold = true, visualReview = true))
        }
    }

    @Test fun aReadCanStartInTheRequestedAppButNotAnotherAppWithTheSameName() {
        val task = AgentProgress("In Atlas, what is the wind speed?")
        task.bindReading(LaunchableApp("Atlas", "dev.example", "Main", 1L, 2L, 10111))
        val page = screen(row("12 mph"))
        task.observe(page.copy(source = page.source.copy(packageName = "other.app")))
        assertFalse(task.canAnswer("12 mph", false))
        task.observe(page)
        assertTrue(task.canAnswer("12 mph", false))
    }

    @Test fun aRequestForInformationNeedsAnAnswerBeyondAnUnrelatedLabel() {
        val task = AgentProgress("Open Atlas then tell me which month is shown")
        val page = screen(row("Ready"), row("Menu", 2))
        task.arrived(open.copy(launchOnly = false), "Atlas", page)
        assertFalse(task.canPointAt(page, page.source.targets.last()))
        assertFalse(task.canFinish(page, "Ready"))
        assertTrue(task.canAnswer("The month is not visible.", true))
    }

    @Test fun aQuestionCanRequireAnExactNamedSourceWithoutApprovingItsControls() {
        for (goal in listOf("What is the temperature in Atlas?", "What is visible in the Atlas app?",
            "Using Atlas, what is today's forecast?", "In Atlas, what is the wind speed?")) {
            val task = AgentProgress(goal)
            val source = checkNotNull(task.requestedSource) { goal }
            assertTrue(goal, source.matches("Atlas"))
            assertFalse(goal, source.matches("Maps"))
            assertEquals(goal, Decision.DIRECT, task.openDecision("Atlas"))
            assertEquals(goal, Decision.MANUAL, task.openDecision("Maps"))
            assertFalse(goal, task.checkedLaunch(open).launchOnly)
            assertFalse(goal, task.adviceOnly(open))
            task.arrived(open.copy(launchOnly = false), "Atlas", screen(row("Light rain")))
            assertTrue(goal, task.adviceOnly(AgentAction.Tap(1)))
            assertTrue(goal, task.canAnswer("Light rain.", true))
        }
        for (goal in listOf("How do I find a location in Atlas?", "Is the forecast in Atlas?",
            "Translate hello in French", "Tell me what “in Atlas” means", "Describe the current screen",
            "What is on the home screen?", "Write a short story in Atlas", "Open Atlas and then play it")) {
            assertNull(goal, AgentProgress(goal).requestedSource)
        }
    }

    @Test fun aCompleteSpokenLaunchCanUseTheArrivalWithoutReadingInside() {
        val named = AgentAction.Open("Calendar", launchOnly = true)
        for (request in listOf("I need to get into Calendar", "Could you pull up Calendar for me?",
            "Öffne den Kalender", "Actually show me Calendar instead")) {
            val task = AgentProgress(request)
            assertEquals(request, named, task.checkedLaunch(named))
            assertFalse(request, task.checkedLaunch(open).launchOnly)
        }
        for (request in listOf("I need to get into Calendar and find the picnic",
            "Could you pull up Calendar for me tomorrow?", "Show me Calendar settings instead",
            "Öffne den Kalender und suche Berlin")) {
            assertFalse(request, AgentProgress(request).checkedLaunch(named).launchOnly)
        }
        assertEquals(Decision.REVIEW, AgentProgress("Öffne den Kalender").openDecision("Calendar"))
    }

    @Test fun aSpokenPlaceInsideAnAppNeedsMoreThanAHandler() {
        val task = AgentProgress("Take me to Outdoors in Atlas")
        val handler = AgentAction.DefaultApp(AndroidHandler.GALLERY, launchOnly = true)
        assertFalse(task.checkedLaunch(handler).launchOnly)
        val page = screen(row("Outdoors"), row("Categories", 2))
        task.arrived(handler.copy(launchOnly = false), "Atlas", page)
        assertTrue(task.canFinish(page, "Outdoors"))
        assertFalse(task.canFinish(page.copy(app = "Beacon"), "Outdoors"))
        assertFalse(task.canFinish(page, "Atlas"))
        assertFalse(task.canFinish(page, "Categories"))
    }

    @Test fun aTopicCorrectionCanMoveAPointerBetweenMatchingRowsWithoutListMetadata() {
        val old = row("Trip plan.pdf").copy(clickable = true)
        val next = row("Acorn colors.txt", 2).copy(clickable = true)
        val other = row("River map.txt", 3).copy(clickable = true)
        val page = screen(old, next, other)
        val prior = PreviousExchange("Point to Trip plan.pdf", "OK", reference = PointedControl(page, old, null))
        val request = "Actually find the one about acorn"
        val task = AgentProgress(request, prior)
        assertTrue(task.canPointAt(page, next))
        assertFalse(task.canTap(page, next))
        assertFalse(task.canPointAt(page, other))
        assertFalse(task.canPointAt(screen(old, next, other.copy(label = "Acorn garden.txt")), next))
        assertFalse(task.canPointAt(screen(next, old, other), next))
        assertFalse(AgentProgress(request, prior.copy(status = ExchangeStatus.BLOCKED)).canPointAt(page, next))
        assertFalse(AgentProgress(request).canPointAt(page, next))
    }

    @Test fun anUnindexedGridCanCorrectAPointerWithoutActivatingRowsWithMetadata() {
        fun entry(title: String, index: Int) = row(title, index).copy(
            clickable = true, hasDetails = true, caption = ControlNode("0.$index.0", 9 + index, "Text", null, null)
        )
        val old = entry("Autumn hike.txt", 1)
        val next = entry("Apricot jelly.txt", 2)
        val size = row("27 B", 3)
        val page = screen(old, size, next)
        val reference = PointedControl(page, old, null)
        val prior = PreviousExchange("Point to Autumn hike.txt", "OK", reference = reference)
        val task = AgentProgress("Actually find the one about apricot", prior)
        assertTrue(task.canPointAt(page, next))
        assertFalse(task.canTap(page, next))
        assertNull(reference.resolve(page))
        assertFalse(task.canPointAt(screen(old, size.copy(label = "42 B"), next), next))
        val single = next.copy(hasDetails = false)
        assertFalse(task.canPointAt(screen(old, size, single), single))
        assertTrue(reference.resolve(page, pointing = true)?.target == old)
    }

    @Test fun repeatSearchNeedsLocalEvidenceAndOneNewDestination() {
        val goal = "Search Google for amber"
        val initial = WebSearch(SearchSite.GOOGLE, "amber")
        val pending = PendingSearch("dev.example", "amber", initial)
        val fresh = screen(row("Search results for amber"), row("Amber season", 2).copy(clickable = true))
        val search = checkNotNull(PublicSearchResult.verified(goal, pending, fresh))
        val origin = SelectionSource(4, "dev.example")
        assertTrue(search.stillVisible(origin, fresh))
        assertFalse(search.stillVisible(origin.copy(windowId = 9), fresh))
        assertFalse(search.stillVisible(origin, screen(row("No results for amber"))))
        assertFalse(search.stillVisible(origin, fresh.source.copy(needsUser = true).forAgent("Atlas")))
        assertNull(PublicSearchResult.verified(goal, pending.copy(web = null), fresh))
        assertNull(PublicSearchResult.verified(goal, pending.copy(query = "someone else"), fresh))
        assertNull(PublicSearchResult.verified("Search Google for silver", pending, fresh))
        assertNull(PublicSearchResult.verified("Search my files for amber", pending, fresh))
        assertNull(PublicSearchResult.verified("Open Notes", pending, fresh))
        val topic = initial.copy(site = SearchSite.YOUTUBE)
        val previous = PreviousExchange(goal, "Suggested search for copper", publicSearch = search)
        val instruction = "Do the same thing on YouTube"
        val progress = AgentProgress(instruction, previous)
        assertEquals(topic, progress.repeatedSearch)
        assertEquals(Decision.REVIEW, topic.agentDecision(instruction, progress = progress))
        assertEquals(Decision.MANUAL, topic.copy(query = "copper").agentDecision(instruction, progress = progress))
        assertEquals(Decision.MANUAL, initial.agentDecision(instruction, progress = progress))
        assertEquals(Decision.MANUAL, topic.agentDecision(instruction, continuing = true, progress = progress))
        assertNull(AgentProgress("YouTube", previous).repeatedSearch)
        assertNull(AgentProgress(instruction, previous.followedBy("Unrelated", "reply")).repeatedSearch)
        assertNull(AgentProgress("Repeat that in Google", previous).repeatedSearch)
        assertNull(AgentProgress("Repeat that in YouTube and play it", previous).repeatedSearch)
        assertFalse(progress.allObserved)
        progress.results(pending.copy(web = topic), fresh)
        assertFalse("The earlier browser tab still matches the query", progress.allObserved)
        val other = fresh.source.copy(packageName = "elsewhere").forAgent("Second")
        val repeated = pending.copy(web = topic, packageName = "elsewhere")
        progress.results(repeated, other)
        assertTrue(progress.allObserved)
        val second = checkNotNull(progress.verifiedPublicSearch(repeated, other))
        val follow = "Repeat that on Google"
        val continuation = AgentProgress(follow,
            previous.followedBy(instruction, "Unrelated words").copy(publicSearch = second))
        assertEquals(initial, continuation.repeatedSearch)
        assertEquals(Decision.REVIEW, initial.agentDecision(follow, progress = continuation))
        assertNull(progress.verifiedPublicSearch(pending.copy(web = topic), fresh))
        assertNull(progress.verifiedPublicSearch(repeated.copy(web = topic.copy(query = "copper")), other))
        assertNull(AgentProgress(instruction).verifiedPublicSearch(repeated, other))
        assertNull(AgentProgress(instruction, previous.copy(status = ExchangeStatus.UNVERIFIED))
            .verifiedPublicSearch(repeated, other))
        assertNull(continuation.verifiedPublicSearch(repeated, other))
        assertFalse(second.stillVisible(SelectionSource(fresh.source.windowId, fresh.source.packageName), fresh))
        assertNull(AgentProgress(instruction, previous.copy(status = ExchangeStatus.UNVERIFIED)).repeatedSearch)
        assertEquals(AgentAction.Search(initial, resultsOnly = true), AgentProgress(goal).checkedLaunch(AgentAction.Search(initial)))
        val newest = WebSearch(SearchSite.GOOGLE, "latest amber")
        assertEquals(AgentAction.Search(newest), AgentProgress(newest.command).checkedLaunch(AgentAction.Search(newest)))
    }

    @Test fun aResumeCannotChangeTheSiteOrTakeAQueryFromAnExplanation() {
        val first = PreviousExchange("Search YouTube for amber", "", status = ExchangeStatus.INTERRUPTED)
        val question = first.followedBy("Why did you stop?", "Search Google for copper.")
        val goal = "Continue what you were doing"
        val request = WebSearch(SearchSite.YOUTUBE, "amber")
        fun check(previous: PreviousExchange, proposal: WebSearch = request) =
            proposal.agentDecision(goal, progress = AgentProgress(goal, previous))
        assertEquals(Decision.REVIEW, check(question))
        assertEquals(Decision.MANUAL, check(question, request.copy(site = SearchSite.GOOGLE)))
        assertEquals(Decision.MANUAL, check(question, request.copy(query = "copper")))
        assertEquals(Decision.MANUAL, check(first.copy(status = ExchangeStatus.UNVERIFIED)))
        assertEquals(Decision.MANUAL, check(first.copy(goal = "Find amber in my contacts")))
        assertEquals(Decision.MANUAL, check(question.followedBy("New request", "OK")))
    }

    @Test fun identifyingOneMatchingResultRequiresCheckingItsTitle() {
        val search = PendingSearch("dev.example", "harbor", resultsOnly = true)
        val item = clip("Quiet harbor", 2)
        val heading = row("Search results for harbor")
        val other = clip("Strawberries", 3)
        val page = screen(heading, item, other)
        val request = "Actually, find the one about the harbor."
        val task = AgentProgress(request, PreviousExchange("Find ships", "OK"))
        val launch = AgentAction.AppSearch("Atlas", "harbor", resultsOnly = true)
        assertEquals(launch.copy(resultsOnly = false), task.checkedLaunch(launch))
        task.results(search, page)
        assertFalse(task.allObserved)
        assertFalse(task.canFinish(page, heading.label))
        assertTrue(task.canPointAt(page, item))
        assertFalse(task.canPointAt(page, other))
        assertFalse(task.canPointAt(page, heading))
        assertFalse(task.canTap(page, item))
        assertFalse(task.canPointAt(screen(heading, item, clip("Busy harbor", 4)), item))
        assertTrue(task.adviceOnly(AgentAction.Open("Atlas")))
        assertTrue(task.adviceOnly(AgentAction.Search(WebSearch(SearchSite.YOUTUBE, "harbor"))))
        assertFalse(task.acceptsQuery("one"))
        assertTrue(task.acceptsQuery("harbor"))
        val title = AgentItem(1, "Title", row("Title").copy(editor = true, editable = true))
        assertEquals(Decision.MANUAL, title.entryDecision(request, "harbor", "Atlas", true, progress = task))
        assertFalse(task.canTap(page, row("Search for harbor").copy(clickable = true)))
        val searchControl = row("Search").copy(clickable = true)
        assertTrue(task.canTap(screen(searchControl), searchControl))
        val description = AgentProgress("Locate the item about orchards")
        assertEquals("orchards", description.resultTopic)
        assertNull(AgentProgress("Find the one about lakes and play it").resultTopic)
        assertNull(AgentProgress("Find the one about lakes in Maps").resultTopic)
        val ordinary = AgentProgress("Search for harbor")
        ordinary.results(search, page)
        assertTrue(ordinary.allObserved)
    }

    @Test fun aQuestionAboutAvailabilityDoesNotAuthorizeOpeningOrSearching() {
        val question = AgentProgress("Is Atlas on my phone?")
        assertTrue(question.adviceOnly(open))
        assertTrue(question.canAnswer("Atlas is installed.", false))
        assertTrue(AgentProgress("Is Paris in France?").canAnswer("Yes.", false))
        for (goal in listOf("Find Google Drive files named amber", "Draft a Google Keep note about amber",
            "Can I search Google for amber without signing in?")) {
            assertEquals(goal, Decision.MANUAL, WebSearch(SearchSite.GOOGLE, "amber").agentDecision(goal))
        }
    }

    @Test fun anUnfamiliarChangeCannotBecomeAPlainLaunchOrAnUnrelatedResult() {
        val task = AgentProgress("Add lunch to Calendar")
        val calendar = AgentAction.DefaultApp(AndroidHandler.CALENDAR, launchOnly = true)
        assertFalse(task.checkedLaunch(calendar).launchOnly)
        assertFalse(task.checkedLaunch(AgentAction.Open("Calendar", launchOnly = true)).launchOnly)
        val page = screen(row("Lunch").copy(selected = true))
        task.arrived(calendar.copy(launchOnly = false), "Calendar", page)
        assertFalse(task.canAnswer("Lunch added.", true))
        assertFalse(task.canFinish(page, "Lunch"))
        val journal = AgentJournal("Organize my drawings by date")
        journal.observed("Tap menu", "menu visible")
        assertFalse(journal.progress.canFinish(page, "Lunch"))
        assertFalse(journal.progress.canAnswer("All sorted.", journal.progressed))
    }

    @Test fun aFragmentWithAPrepositionCanGetAnAnswerBeforeAnyAction() {
        for (goal in listOf("Twelve hours in minutes", "4 miles in kilometres", "Current season in Peru")) {
            val task = AgentProgress(goal)
            assertTrue(goal, task.canAnswer("Here is an estimate.", false))
            assertFalse(goal, task.canAnswer("Here is an estimate.", true))
            assertFalse(goal, task.canAnswer("I saved the estimate.", false))
            assertFalse(goal, task.canAnswer("Done!", false))
        }
        for (goal in listOf("Send the estimate in Notes", "Organize two albums in Gallery then open one",
            "Edit the alarm in Clock", "Set a reminder in Atlas", "Find notes on the phone")) {
            assertFalse(goal, AgentProgress(goal).canAnswer("All ready.", false))
        }
    }

    @Test fun aWritingRequestCanReceiveProseButCannotPretendAnActionSucceeded() {
        val prompt = AgentProgress("Suggest a running exercise in one sentence")
        assertTrue(prompt.canAnswer("Start by running slowly.", false))
        assertFalse(prompt.canAnswer("Done!", false))
        assertFalse(prompt.canAnswer("I saved the note.", false))
        assertFalse(prompt.canAnswer("Start by running slowly.", true))
        assertFalse(AgentProgress("Set a reminder in Atlas").canAnswer("The reminder is set.", false))
    }

    @Test fun paperCannotReplaceUnfinishedNavigationOrSearch() {
        for (goal in listOf("Search for sketches", "Find a drawing of a flower", "Open Atlas", "Go back",
            "What does this label say?", "Start playback", "Continue what you were doing")) {
            assertFalse(goal, AgentProgress(goal).canOfferPaper(edit = false))
            assertFalse(goal, AgentProgress(goal).canOfferPaper(edit = true))
        }
        for (goal in listOf("Sketch a search bar", "Draw a start button", "Dibuja una flor", "画一只小猫")) {
            assertTrue(goal, AgentProgress(goal).canOfferPaper(edit = false))
        }
        assertTrue(AgentProgress("Add a stripe").canOfferPaper(edit = true))
    }

    @Test fun aPrepositionCannotTurnAnOperationIntoAnAnswer() {
        for ((goal, answer) in listOf(
            "Schedule a rehearsal in Calendar" to "Rehearsal scheduled.",
            "Archive a note in Atlas" to "The note was archived.",
            "Book a campsite in Hills" to "You're booked.",
            "Organize photos in Maps" to "All done."
        )) assertFalse(goal, AgentProgress(goal).canAnswer(answer, false))
    }

    @Test fun pointingAtAVerbIsNotAnInstructionToPerformIt() {
        for (name in listOf("Play", "Pause", "Stop", "Start", "Search", "Find")) {
            assertTrue(name, AgentProgress("Point to $name").canPoint())
        }
        assertFalse(AgentProgress("Point to Play and start it").canPoint())
        assertFalse(AgentProgress("Open Atlas to play cedar").checkedLaunch(open).launchOnly)
    }

    @Test fun anExplanationOrRecommendationCannotBecomeAnAction() {
        for (goal in listOf("What does Play do?", "Should I tap Play?", "How do I open Atlas?",
            "What time is it in London?", "How many lines in a poem?", "Who won the match on Sunday?",
            "Please explain how to use Search", "Which one should I press?", "How can we start it?",
            "Can you recommend which app to open?", "What happens if I press “Play”?", "我该怎么打开地图？")) {
            val task = AgentProgress(goal)
            assertTrue(goal, task.adviceOnly(AgentAction.Tap(1)))
            assertTrue(goal, task.adviceOnly(open))
            assertTrue(goal, task.adviceOnly(AgentAction.DefaultApp(AndroidHandler.CAMERA)))
            assertTrue(goal, task.adviceOnly(AgentAction.Type(1, "Atlas", submit = true)))
            assertFalse(goal, task.adviceOnly(AgentAction.Inspect))
            assertFalse(goal, task.adviceOnly(AgentAction.Point(1)))
            assertFalse(goal, task.adviceOnly(AgentAction.Answer("Try the first button.")))
            assertTrue(goal, task.canAnswer("Try the first button.", false))
        }
        for (goal in listOf("Can you open Atlas?", "Could you please press Play?", "打开Atlas然后播放",
            "Me buscas aves en Atlas", "Open Atlas then explain how to use Search", "Find amber in Atlas",
            "Where do I change my display brightness?", "Search Atlas for how to open a cabinet")) {
            assertFalse(goal, AgentProgress(goal).adviceOnly(open))
        }
    }

    @Test fun aNamedPointAndAnIconNeedEvidenceForTheRightObject() {
        val play = row("Play").copy(clickable = true)
        val add = row("Add", 2).copy(clickable = true)
        val task = AgentProgress("Point to Play")
        assertTrue(task.canPointAt(screen(play, add), play))
        assertFalse(task.canPointAt(screen(play, add), add))
        assertFalse(task.canPointAt(screen(play, play), play))
        assertTrue(AgentProgress("Point at the green button").canPointAt(screen(play, add), play))
        assertTrue(AgentProgress("Find the Atlas icon").canLocateApp("Atlas"))
        assertTrue(AgentProgress("Find Atlas").canLocateApp("Atlas"))
        assertFalse(AgentProgress("Find Atlas in Downloads").canLocateApp("Atlas"))
        assertFalse(AgentProgress("Find rain in Atlas").canLocateApp("Atlas"))
        assertFalse(AgentProgress("Search Atlas for birds").canLocateApp("Atlas"))
    }

    @Test fun aPointCanRequireBrowsingWithoutActivatingTheRequestedItem() {
        val play = row("Play").copy(clickable = true)
        val browse = row("Browse", 2).copy(clickable = true)
        val page = screen(play, browse)
        val task = AgentProgress("Point to Play in Atlas")
        assertFalse(task.adviceOnly(AgentAction.Open("Atlas", "Play", pointOnly = true)))
        assertFalse(task.adviceOnly(AgentAction.Tap(2)))
        assertTrue(task.canTap(page, browse))
        assertFalse(task.canTap(page, play))
        assertTrue(task.adviceOnly(AgentAction.Open("Atlas", "Play")))
        val compound = AgentProgress("Open Atlas and point to Play")
        assertFalse(compound.adviceOnly(open))
        compound.arrived(open, "Atlas", page)
        assertTrue(compound.adviceOnly(AgentAction.Tap(1)))
        assertFalse(compound.adviceOnly(AgentAction.Point(1)))
        assertTrue(AgentProgress("Point to Atlas").adviceOnly(open))
        assertFalse(AgentProgress("Where is Atlas?").adviceOnly(AgentAction.LocateApp("Atlas")))
    }

    @Test fun anAppOnlyProposalForALocationQuestionCanPointButNeverSelect() {
        for (words in listOf("Where is the Library in Atlas?", "Point to Library within the Atlas app",
            "Please highlight Library inside my Atlas")) {
            val task = AgentProgress(words)
            assertEquals(words, AgentAction.Open("Atlas", "Library", pointOnly = true), task.checkedLaunch(open))
            assertTrue(task.adviceOnly(AgentAction.Open("Atlas", "Library")))
        }
        for (other in listOf("Where is Atlas?", "Where is Library in Atlas Pro?",
            "Where is Library on this screen?", "Point to Library in Atlas then go back",
            "What is Library in Atlas?", "Point at it inside Atlas")) {
            assertFalse(other, (AgentProgress(other).checkedLaunch(open) as AgentAction.Open).pointOnly)
        }
    }

    @Test fun anAppIconIsNotAControlInsideThatApp() {
        for (goal in listOf("Where is the archive in Atlas?", "Point to the library within Atlas",
            "Highlight the shelf inside Atlas")) {
            assertFalse(goal, AgentProgress(goal).canLocateApp("Atlas"))
        }
        assertTrue(AgentProgress("Where is Atlas?").canLocateApp("Atlas"))
        assertTrue(AgentProgress("Point to Atlas on this screen").canLocateApp("Atlas"))
    }

    @Test fun aQuestionInsideAnExplicitSearchIsPartOfTheTopic() {
        val query = "why bees dance"
        val web = WebSearch(SearchSite.YOUTUBE, query)
        for (goal in listOf("Find $query on YouTube", "Look up $query on YouTube",
            "Could you find $query on YouTube?", "Search YouTube for $query")) {
            val task = AgentProgress(goal)
            assertTrue(goal, task.requestedSearch)
            assertNull(goal, task.requestedSource)
            assertEquals(goal, query, task.focusedQuery(null))
            assertEquals(goal, Decision.DIRECT, web.agentDecision(goal))
            assertEquals(goal, Decision.MANUAL, web.copy(site = SearchSite.GOOGLE).agentDecision(goal))
        }
        for (goal in listOf("Why do bees dance on YouTube?", "How do I find $query on YouTube?",
            "Can I search YouTube for $query?")) {
            assertFalse(goal, AgentProgress(goal).requestedSearch)
            assertEquals(goal, Decision.MANUAL, web.agentDecision(goal))
        }
    }

    @Test fun aDictatedSearchCanContainCommasAndConjunctions() {
        for (topic in listOf("Wind, rain and snow", "Cedar, birch, and alder", "How and why bees dance",
            "Light, shadow and how they mix", "Arts and crafts", "how to start a garden")) {
            val task = AgentProgress("Search Atlas for $topic")
            val request = AgentAction.AppSearch("Atlas", topic)
            assertEquals(topic, topic, task.focusedQuery(null))
            assertTrue(topic, task.acceptsQuery(topic))
            assertEquals(topic, Decision.DIRECT, task.searchDestination("Atlas", topic))
            assertEquals(topic, request.copy(resultsOnly = true), task.checkedLaunch(request))
        }
    }

    @Test fun aDictatedTitleCannotAbsorbAnotherInstruction() {
        val topic = "Wind, rain and snow"
        val request = AgentAction.AppSearch("Atlas", topic, resultsOnly = true)
        for (more in listOf("and play it", ", open Birch", ", then search Birch for moss",
            "and summarize the results", ", compare them", "and organize them", "then rotate the artwork",
            ", what is the price", "and tell me why", ", archive all", ", delete the oldest")) {
            val task = AgentProgress("Search Atlas for $topic $more")
            assertEquals(more, topic, task.focusedQuery(null))
            assertFalse(more, task.acceptsQuery("Birch"))
            assertFalse(more, task.acceptsQuery("moss"))
            assertEquals(more, request.copy(resultsOnly = false), task.checkedLaunch(request))
        }
    }

    @Test fun aTitleFragmentCannotCompleteAnExplicitJoinedSearch() {
        val topic = "Wind, rain and snow"
        for (request in listOf("Search Atlas for $topic", "Find $topic in Atlas")) {
            val task = AgentProgress(request)
            assertTrue(task.acceptsQuery(topic))
            assertFalse(task.acceptsQuery("rain"))
            assertFalse(task.canFinish(screen(row("rain")), "rain"))
            task.results(PendingSearch("dev.example", "rain"), screen(row("Search results for rain"), row("Rainstorm", 2)))
            assertFalse(task.allObserved)
        }
    }

    @Test fun searchUnderstandsAnAppQualifierButCannotUseAPartialName() {
        val labels = listOf("Forest Journal", "Journal", "Forest")
        for (goal in listOf("Search for cedar in the Forest Journal app", "Busca cedar en la app Forest Journal")) {
            val task = AgentProgress(goal)
            assertEquals(goal, Decision.DIRECT, task.searchDestination("Forest Journal", "cedar", labels))
            assertEquals(goal, Decision.MANUAL, task.searchDestination("Forest", "cedar", labels))
            assertEquals(goal, Decision.MANUAL, task.searchDestination("Journal", "cedar", labels))
            assertEquals(goal, Decision.MANUAL, task.searchDestination("Forest Journal", "cedar"))
            assertEquals(goal, Decision.MANUAL, task.searchDestination("Forest Journal", "cedar", labels + "Forest Journal"))
        }
        assertEquals(Decision.MANUAL, AgentProgress("Search for cedar in Forest Manager")
            .searchDestination("Forest", "cedar"))
        assertEquals(Decision.MANUAL, AgentProgress("Search for cedar in the Forest Journal app")
            .searchDestination("Forest Journal", "cedar", labels + "Forest Journal App"))
        assertEquals(Decision.MANUAL, WebSearch(SearchSite.GOOGLE, "cedar")
            .agentDecision("Search for cedar in the Google app"))
    }

    @Test fun aNamedSiteInAQuestionIsNotADestination() {
        val query = WebSearch(SearchSite.GOOGLE, "amber")
        val field = AgentItem(1, "Search", row("Search").copy(editor = true, editable = true))
        val question = "Why does Google call this project amber?"
        assertEquals(Decision.MANUAL, query.agentDecision(question))
        assertEquals(Decision.MANUAL, field.entryDecision(question, "amber", "Google", true, submit = true))
        assertEquals(Decision.MANUAL, field.entryDecision("How do I spell amber?", "amber", "Atlas", true, submit = true))
        assertEquals(Decision.MANUAL, field.entryDecision("Why is amber orange?", "amber", "Atlas", true, submit = true))
        assertEquals(Decision.REVIEW, query.agentDecision("Why is amber orange?"))
        assertEquals(Decision.DIRECT, query.agentDecision("Can you search Google for amber?"))
        assertEquals(Decision.DIRECT, query.copy(query = "why amber glows")
            .agentDecision("Search Google for why amber glows"))
    }

    @Test fun anAppNameOrAnAnswerCannotDischargeAnOutstandingOperation() {
        val journal = AgentJournal("Open Atlas, go to the Audio tab and play it")
        val progress = journal.progress
        assertTrue(journal.history.isEmpty())
        assertFalse(progress.checkedLaunch(open).launchOnly)
        val page = screen(row("Audio").copy(selected = true), row("Ready", 2))
        journal.observed("open Atlas", "opened Atlas")
        progress.arrived(open, "Atlas", page)
        assertFalse(progress.canFinish(page, "Ready"))
        assertFalse(progress.canFinish(page, "Audio"))
        assertFalse(progress.canAnswer("Playback has started.", progressed = true))
        assertFalse(progress.canAnswer("The music is audible.", progressed = true))
        assertFalse(progress.canPoint())
        assertTrue(progress.canAnswer("Which album did you mean?", progressed = true))
        repeat(AGENT_HISTORY_LIMIT + 1) { journal.observed("Scroll", "page $it") }
        assertEquals(AGENT_HISTORY_LIMIT, journal.history.size)
        val summary = journal.history.last()
        assertTrue(summary.contains("opened Atlas"))
        assertTrue(summary.contains("selected Audio"))
        assertTrue(summary.contains("Pending: play it"))
    }

    @Test fun aLocationInsideAnAppIsStillPendingAfterLaunch() {
        val task = AgentProgress("Open the Library in Atlas")
        assertEquals(Decision.REVIEW, task.openDecision("Atlas"))
        val other = screen(row("Map").copy(selected = true), row("Library", 2).copy(clickable = true))
        val checked = task.checkedLaunch(open)
        assertEquals(AgentAction.Open("Atlas", "Library"), checked)
        task.arrived(checked, "Atlas", other)
        assertFalse(task.allObserved)
        assertFalse(task.canFinish(other, "Map"))
        assertFalse(task.canFinish(other, "Library"))
        val selected = screen(row("Library").copy(selected = true))
        task.observe(selected)
        assertTrue(task.canFinish(selected, "Library"))
        assertFalse(task.canFinish(other, "Library"))
        assertFalse(task.canFinish(selected.copy(app = "Other"), "Library"))
        val document = AgentProgress("Open Alpine.txt in Files")
        val files = AgentAction.Open("Files", launchOnly = true)
        assertFalse(document.checkedLaunch(files).launchOnly)
        val list = screen(row("Files"), row("Alpine.txt", 2).copy(clickable = true)).copy(app = "Files")
        document.arrived(files, "Files", list)
        assertFalse(document.canFinish(list, "Files"))
        assertFalse(document.canFinish(list, "Alpine.txt"))
        assertFalse(AgentProgress("Open Atlas to organize my notes").canFinish(other, "Map"))
    }

    @Test fun launchHintsAreLimitedToACompleteRequest() {
        assertEquals(open, AgentProgress("Open Atlas").checkedLaunch(open))
        val task = AgentProgress("Open Atlas then show me the Audio tab")
        assertEquals(AgentAction.Open("Atlas", "Audio"), task.checkedLaunch(open))
        val other = screen(row("Audio").copy(clickable = true), row("Map", 2).copy(selected = true))
        task.arrived(open, "Atlas", other)
        assertFalse(task.canFinish(other, "Map"))
        val selected = screen(row("Audio").copy(selected = true))
        task.observe(selected)
        assertTrue(task.canFinish(selected, "Audio"))
        assertFalse(task.canFinish(other, "Audio"))
        for (goal in listOf("Open Atlas and search for moss", "Open Atlas and rotate the artwork",
            "Open Atlas to start recording", "Open Atlas then tell me what is visible", "打开Atlas然后开始播放")) {
            assertFalse(goal, AgentProgress(goal).checkedLaunch(open).launchOnly)
        }
    }

    @Test fun aResumedVisitStillNeedsTheOriginalWindowAndRemainingWork() {
        val place = ReturnPlace(SelectionSource(4, "dev.example"), LaunchableApp("Atlas", "dev.example", "Open", 1, 1, 1))
        val prior = PreviousExchange("Open Atlas then describe the screen", "",
            status = ExchangeStatus.INTERRUPTED, arrival = place)
        val task = "Continue what you were doing"
        val journal = AgentJournal(task, prior)
        val page = screen(row("Library"))
        journal.rememberSelection(page.copy(source = page.source.copy(windowId = 7)), task)
        assertFalse(journal.history.last().contains("Observed:"))
        journal.rememberSelection(page, task)
        assertTrue(journal.history.last().contains("Observed: already in Atlas"))
        assertTrue(journal.history.last().contains("Pending: describe the screen"))
        assertTrue(journal.progress.canAnswer("Library", false))
        assertFalse(journal.progress.canFinish(page, "Library"))
        assertEquals(Decision.REVIEW, journal.progress.openDecision("Atlas"))
        assertFalse(journal.progress.checkedLaunch(open, prior).launchOnly)
        journal.observed("Open Atlas", "Verified", place)
        assertEquals(place, journal.arrival)
        journal.observed("Tap", "The page changed")
        assertNull(journal.arrival)
    }

    @Test fun continuingAnInterruptedOpenCannotFinishACompoundOrUncertainTask() {
        val resume = AgentProgress("Continue what you were doing")
        val prior = PreviousExchange("Open my time app", "", status = ExchangeStatus.INTERRUPTED)
        val explanation = prior.followedBy("Can you explain why?", "You interrupted me.")
        assertTrue(resume.checkedLaunch(open, explanation).launchOnly)
        val question = prior.followedBy("Can you explain why that happened?", "The request was interrupted.")
        assertTrue(resume.checkedLaunch(open, question).launchOnly)
        val replaced = prior.followedBy("Actually, write a poem instead", "One short verse.")
        assertFalse(resume.checkedLaunch(open, replaced).launchOnly)
        assertFalse(resume.checkedLaunch(open).launchOnly)
        assertTrue(resume.checkedLaunch(open, prior.copy(goal = "Open Atlas")).launchOnly)
        assertFalse(resume.checkedLaunch(open, prior.copy(goal = "Open Puzzles")).launchOnly)
        assertFalse(resume.checkedLaunch(open, prior.copy(goal = "Open Atlas and play it")).launchOnly)
        assertFalse(resume.checkedLaunch(open, prior.copy(status = ExchangeStatus.UNVERIFIED)).launchOnly)
        assertFalse(resume.checkedLaunch(open, prior.copy(status = ExchangeStatus.BLOCKED)).launchOnly)
        assertFalse(resume.canFinish(screen(row("Ready")), "Ready"))
        assertFalse(resume.canAnswer("Done.", progressed = true))
        assertTrue(resume.canAnswer("Which task?", progressed = false))
    }

    @Test fun aMatchingTabIsNotEvidenceOfAnUnrecognizedTask() {
        val task = AgentProgress("Set a reminder for seven in Atlas")
        val page = screen(row("Reminder").copy(selected = true))
        assertFalse(task.checkedLaunch(open).launchOnly)
        task.arrived(open, "Atlas", page)
        assertFalse(task.canFinish(page, "Reminder"))
        assertTrue(requireNotNull(task.summary()).contains("Set a reminder for seven"))
        val other = AgentProgress("Open Atlas then organize documents by date")
        val documents = screen(row("Documents").copy(selected = true))
        other.arrived(open, "Atlas", documents)
        assertFalse(other.canFinish(documents, "Documents"))
    }

    @Test fun anEarlierSelectionCannotSatisfyALaterInstruction() {
        val task = AgentProgress("Go to Latest then switch to Favorites")
        val favorites = screen(row("Favorites").copy(selected = true))
        task.observe(favorites)
        assertFalse(task.canFinish(favorites, "Favorites"))
        val latest = screen(row("Latest").copy(selected = true))
        task.observe(latest)
        assertFalse(task.canFinish(latest, "Latest"))
        task.observe(favorites)
        assertTrue(task.canFinish(favorites, "Favorites"))
        assertEquals("Favorites", favorites.result("Go to Latest then switch to Favorites", "Favorites"))
        val moved = screen(row("Favorites").copy(selected = true, top = 46))
        assertTrue(task.canFinish(moved, "Favorites"))
        task.observe(latest)
        assertFalse(task.canFinish(latest, "Latest"))
        assertFalse(task.canFinish(screen(row("Ready")), "Ready"))
    }

    @Test fun changingTheSelectedTabInvalidatesItsDependentAction() {
        val task = AgentProgress("Open Atlas then go to Studio and start recording")
        val start = row("Start", 2).copy(clickable = true)
        val studio = row("Studio").copy(selected = true)
        val ready = screen(studio, start)
        task.arrived(open, "Atlas", ready)
        assertTrue(task.canTap(ready, start))
        val moved = screen(studio.copy(selected = false, clickable = true), start, row("Radio", 3).copy(selected = true))
        task.observe(moved)
        assertFalse(task.canTap(moved, start))
        task.observe(ready)
        assertTrue(task.canTap(ready, start))
    }

    @Test fun aButtonChangeCannotProveAnUnresolvedTimeOrCondition() {
        val start = row("Start", 2).copy(clickable = true)
        val session = screen(row("20 minutes"), start)
        for (request in listOf("Start it tomorrow", "Start a five minute session", "Start it after lunch",
            "Start at 7 pm", "Start it when I arrive", "Start if ready", "Start it in two hours")) {
            val task = AgentProgress(request)
            assertFalse(request, task.canTap(session, start))
            task.transitioned(start, "Pause")
            assertFalse(request, task.allObserved)
        }
    }

    @Test fun quotedTextAndTabNamesAreData() {
        val type = AgentProgress("Type “play and stop”")
        assertNull(type.summary())
        assertFalse(type.canFinish(screen(row("Ready")), "Ready"))
        type.changed(AgentAction.Type(1, "play"), screen(row("Title")), "Type")
        assertFalse(type.canFinish(screen(row("Ready")), "Ready"))
        val tap = AgentProgress("Tap Play")
        tap.changed(AgentAction.Type(1, "Play"), screen(row("Title")), "Type")
        assertFalse(tap.canFinish(screen(row("Ready")), "Ready"))
        type.changed(AgentAction.Type(1, "play and stop"), screen(row("Title")), "Type")
        assertTrue(type.canFinish(screen(row("Ready")), "Ready"))
        for (name in listOf("Home", "Search")) {
            val goal = "Show me the $name tab in Atlas"
            val item = row(name).copy(clickable = true)
            val selected = screen(item.copy(selected = true))
            assertTrue(selected.confirmsSelection(screen(item), item, goal))
            assertEquals(name, selected.result(goal, name))
        }
    }

    @Test fun readingAndClarificationCanStillBeAnswers() {
        val task = AgentProgress("Open Atlas and tell me what is visible")
        assertFalse(task.canAnswer("Atlas is open.", progressed = false))
        val page = screen(row("No entries"))
        task.arrived(open, "Atlas", page)
        assertTrue(task.canAnswer("There are no entries.", progressed = true))
        assertTrue(task.canFinish(page, "No entries"))
        assertTrue(AgentProgress("What is five times five?").canFinish(page, "25", privateCheck = true))
        assertTrue(AgentProgress("Show me a haiku about rain").canAnswer("A raindrop falls.", false))
        assertTrue(AgentProgress("Actually, suggest a paper craft").canAnswer("A paper airplane.", false))
        assertTrue(AgentProgress("Actually, something with wings").canAnswer("A butterfly.", false))
        val back = AgentProgress("Go back")
        back.navigated(SystemNavigation.HOME)
        assertFalse(back.allObserved)
        back.navigated(SystemNavigation.BACK)
        assertTrue(back.allObserved)
    }

    @Test fun anInverseMustReplaceTheApprovedControlInTheSameWindow() {
        val target = row("Play").copy(clickable = true)
        val before = screen(target)
        val pause = target.copy(label = "Pause")
        val after = screen(pause)
        assertEquals(pause, after.controlTransition(before, target))
        val invalid = listOf(before, screen(pause.copy(available = false)), screen(pause.copy(editor = true)),
            screen(pause.copy(label = "Pause ad")), screen(pause.copy(label = "Do not pause")),
            screen(pause.copy(node = row("Other", 3).node)), screen(pause, row("Pause", 3).copy(clickable = true)),
            after.copy(source = after.source.copy(windowId = 5)), after.copy(source = after.source.copy(needsUser = true)))
        for (screen in invalid) assertNull(screen.controlTransition(before, target))
        val task = AgentProgress("Play music")
        assertTrue(task.needsTransition(target))
        assertFalse(task.canFinish(before, "Play"))
        task.transitioned(target, pause.label)
        assertTrue(task.allObserved)
        assertFalse(task.needsTransition(target))
    }

    @Test fun onlyVerifiedSideAnswersCanBridgeAnInterruptionAndFreshApproval() {
        val task = PreviousExchange("Open Atlas", "", status = ExchangeStatus.INTERRUPTED)
        val reply = task.followedBy("How long would that take?", "A moment.")
        assertNull(reply.interruptedTask())
        val aside = reply.copy(answeredAside = true)
        assertEquals(task, aside.interruptedTask())
        val another = aside.followedBy("Is that likely?", "Yes.").copy(answeredAside = true)
        assertEquals(task, another.interruptedTask())
        assertNull(another.followedBy("Anything else?", "No.").copy(answeredAside = true).interruptedTask())
        assertNull(aside.copy(status = ExchangeStatus.UNVERIFIED).interruptedTask())
        assertNull(aside.copy(earlier = emptyList()).interruptedTask())
        assertNull(aside.followedBy("Show music", "Music").interruptedTask())
    }

    @Test fun countingRequiresAnAnswerAfterOpeningTheApp() {
        val page = screen(row("Ready"))
        for (goal in listOf("Open Atlas, then tell me how many drafts are visible", "Count the visible entries",
            "Tell me how long it ran", "有多少个项目")) {
            val task = AgentProgress(goal)
            if (goal.startsWith("Open")) task.arrived(open, "Atlas", page)
            assertFalse(goal, task.canFinish(page, "Ready"))
            assertFalse(goal, task.canPoint())
            assertTrue(goal, task.canAnswer("There are four.", progressed = true))
            assertTrue(goal, task.adviceOnly(AgentAction.Tap(1), page))
            assertTrue(goal, task.adviceOnly(AgentAction.Swipe(ScrollDirection.DOWN), page))
            assertFalse(goal, task.adviceOnly(AgentAction.Inspect))
        }
    }

    @Test fun navigationAppliesToTheCommandAndNeverItsArguments() {
        for (topic in listOf("Home", "Back", "Go back", "Where is home", "Hide the keyboard",
            "take me home", "Stop", "Tap the Back button", "open a file")) {
            val task = AgentProgress("Search for $topic")
            assertTrue(topic, task.seekingResult)
            assertFalse(topic, task.navigated(SystemNavigation.HOME))
            assertFalse(topic, task.navigated(SystemNavigation.BACK))
            assertFalse(topic, task.navigated(SystemNavigation.HIDE_KEYBOARD))
        }
        for (goal in listOf("Find Back", "Look up go home", "Search Google for go back", "Type Go home",
            "Open Home", "Do not go home", "Select Home", "搜索返回", "Don't go back", "Go home twice")) {
            val task = AgentProgress(goal)
            assertFalse(goal, task.requestsNavigation(SystemNavigation.HOME))
            assertFalse(goal, task.requestsNavigation(SystemNavigation.BACK))
        }
        for (goal in listOf("Home", "Please go home", "Could you take me home?", "回到桌面",
            "Take me out to the launcher without changing the draft")) {
            assertTrue(goal, AgentProgress(goal).requestsNavigation(SystemNavigation.HOME))
        }
    }

    @Test fun hidingTheKeyboardCannotProveAPreviousScreenOrApp() {
        for (goal in listOf("Go back to where I was", "Return to the previous screen", "Go back to the previous app")) {
            val task = AgentProgress(goal)
            assertFalse(goal, task.navigated(SystemNavigation.BACK, keyboardOnly = true))
            assertFalse(goal, task.allObserved)
        }
        for (goal in listOf("Back", "Press Back", "Tap the Back button", "Hide the keyboard")) {
            val task = AgentProgress(goal)
            assertTrue(goal, task.navigated(SystemNavigation.BACK, keyboardOnly = true))
            assertTrue(goal, task.allObserved)
        }
    }

    @Test fun safeSearchEntryAndSubmitHaveTheSameBoundary() {
        val editor = AgentItem(1, "Search", row("Search").copy(editor = true, editable = true))
        for (submit in listOf(false, true)) {
            fun entry(topic: String) = editor.entryDecision("Search Atlas for $topic", topic, "Atlas", true, submit)
            assertEquals(Decision.DIRECT, entry("orchard"))
            assertEquals(Decision.REVIEW, entry("42 Orchard Lane"))
            assertEquals(Decision.REVIEW, entry("my lab results"))
            assertEquals(Decision.MANUAL, entry("my bank account number"))
            assertEquals(Decision.MANUAL, entry("jo@example.com"))
        }
        val ordinary = WebSearch(SearchSite.GOOGLE, "orchard")
        assertEquals(Decision.DIRECT, ordinary.agentDecision("Search for orchard"))
        assertEquals(Decision.REVIEW, ordinary.copy(site = SearchSite.YOUTUBE).agentDecision("Search for orchard"))
        assertEquals(Decision.REVIEW, ordinary.copy(query = "42 Orchard Lane")
            .agentDecision("Search Google for 42 Orchard Lane"))
        assertEquals(Decision.MANUAL, ordinary.agentDecision("Find orchard in my files"))
    }

    @Test fun aFocusedSearchUsesOnlyTheReviewedFieldAndUserSuppliedTopic() {
        val input = row("Search").copy(editor = true)
        val page = screen(input).let { it.copy(source = it.source.copy(searchField = SearchField(input.node, "amber"))) }
        fun allowed(goal: String, here: Boolean = true, entered: String? = null): Boolean {
            val task = AgentProgress(goal)
            return page.permitsSubmit(goal, task.focusedQuery(entered), task, here, emptyList())
        }
        assertTrue(allowed("Search for amber"))
        assertTrue(allowed("Search Atlas for “amber”", here = false))
        assertTrue(allowed("Find amber in Atlas", here = false))
        assertTrue(allowed("Press the Search key"))
        assertTrue(allowed("Submit the existing search"))
        assertFalse(allowed("Submit the existing search", here = false))
        assertFalse(allowed("Search Birch for amber then open Atlas"))
        assertFalse(allowed("Find amber", here = false))
        assertFalse(allowed("Search for cedar"))
        assertFalse(allowed("Search for cedar", entered = "amber"))
        assertFalse(allowed("Search for amber then search Atlas for cedar", entered = "cedar"))
        assertFalse(allowed("What is a moonstone?"))
    }

    @Test fun searchEvidenceMustBeForTheSubmittedQueryAndDestination() {
        val search = PendingSearch("dev.example", "alder")
        val heading = row("Search results for alder")
        assertFalse(search.verifiedOn(screen(heading)))
        val results = screen(heading, row("Alder grove", 2))
        assertTrue(search.verifiedOn(results))
        assertFalse(search.copy(input = PendingSearch.Input.MISSING).verifiedOn(results))
        assertFalse(search.copy(packageName = "other.app").verifiedOn(results))
        assertFalse(search.verifiedOn(screen(row("Search results for stone"), row("alder", 2))))
        assertFalse(search.verifiedOn(screen(row("alder").copy(editor = true, editable = true))))
        assertFalse(search.verifiedOn(results.copy(source = results.source.copy(needsUser = true))))
    }

    @Test fun searchCompletionHintsCannotSkipReadingRankingOrFurtherActions() {
        val app = AgentAction.AppSearch("Atlas", "alder", resultsOnly = true)
        val web = AgentAction.Search(WebSearch(SearchSite.GOOGLE, "alder"), resultsOnly = true)
        for (goal in listOf("Search for alder", "Open Atlas and search for alder", "Find alder", "搜索alder")) {
            val task = AgentProgress(goal)
            assertEquals(goal, app, task.checkedLaunch(app))
            assertEquals(goal, web, task.checkedLaunch(web))
        }
        for (goal in listOf("Find the latest alder video", "Search for alder and play it",
            "Open Atlas, find alder and read it", "Find alder then find maple",
            "Find alder and tell me what month it covers", "搜索alder然后播放第二个")) {
            val task = AgentProgress(goal)
            assertEquals(goal, app.copy(resultsOnly = false), task.checkedLaunch(app))
            assertEquals(goal, web.copy(resultsOnly = false), task.checkedLaunch(web))
        }
    }

    @Test fun aDifferentCollectionNeedsAnObservedMissAndIndependentTitleEvidence() {
        val original = PendingSearch("dev.example", "cedar", input = PendingSearch.Input.SUBMITTED)
        val empty = screen(row("No matches in Books"))
        val miss = original.assessScope(empty)
        assertTrue(miss.scopedMiss(empty))
        assertTrue(miss.constrainedBy("Search Books for cedar in Atlas"))
        assertFalse(miss.constrainedBy("Search for cedar in Atlas"))
        assertFalse(miss.verifiedOn(screen(row("cedar guide"))))
        assertFalse(original.copy(input = PendingSearch.Input.TYPED).assessScope(empty).scopedMiss(empty))
        val collection = row("Library", 2).copy(clickable = true)
        val options = screen(row("Books"), collection)
        val destination = screen(row("Library"), row("Items in Library", 2), row("Search", 3).copy(clickable = true))
        val alternate = miss.afterTap(options, collection, destination)
        val other = destination.copy(source = destination.source.copy(windowId = 6))
        assertEquals(miss, miss.afterTap(options, collection, other))
        assertEquals(miss, miss.afterTap(options, collection, screen(row("Library"))))
        assertEquals(miss, miss.afterTap(screen(collection), collection, destination))
        assertEquals(miss, miss.afterTap(options, collection, screen(row("Books"), row("Items in Library", 2))))
        assertEquals(miss, miss.afterTap(options, collection, destination.copy(source = destination.source.copy(needsUser = true))))
        assertFalse(alternate.scopedMiss(destination))
        val result = screen(row("cedar guide").copy(clickable = true))
        assertFalse(alternate.verifiedOn(result))
        val journal = AgentJournal("Search for cedar in Atlas")
        val type = AgentAction.Type(1, "cedar", submit = true)
        val editor = screen(row("Search").copy(editor = true, editable = true))
        assertTrue(journal.begin(editor, type))
        assertFalse(journal.begin(editor, type, miss))
        assertTrue(journal.begin(editor, type, alternate))
        assertFalse(journal.begin(editor, type, alternate))
        val entered = alternate.copy(input = PendingSearch.Input.TYPED)
        assertTrue(journal.begin(editor, AgentAction.Submit))
        assertTrue(journal.begin(editor, AgentAction.Submit, entered))
        assertFalse(journal.begin(editor, AgentAction.Submit, entered))
        val searched = entered.copy(input = PendingSearch.Input.SUBMITTED)
        assertFalse(searched.verifiedOn(screen(row("cedar guide"))))
        assertTrue(searched.verifiedOn(result))
        assertTrue(searched.assessScope(empty).constrainedBy("Search for cedar in Atlas"))
    }

    @Test fun onlyAnUnsubmittedExactAppQueryCanUseOneSearchControlAtATime() {
        val route = PendingSearch("dev.example", "cedar", input = PendingSearch.Input.MISSING)
        val labels = listOf("Atlas")
        val task = AgentProgress("Search for cedar in the Atlas app")
        val button = row("Search").copy(clickable = true)
        val page = screen(button)
        val field = button.copy(clickable = false, editor = true, editable = true)
        val input = page.source.copy(targets = listOf(field), editorSizes = listOf(0))
        fun step(view: AgentScreen, request: PendingSearch = route, progress: AgentProgress = task, first: Boolean = true) =
            request.nextControl(view, progress, labels, justOpened = first)
        assertEquals(AgentAction.Tap(1), step(page))
        assertEquals(AgentAction.Type(1, "cedar", submit = true), step(input.forAgent("Atlas"), first = false))
        assertNull(step(page, first = false))
        assertNull(step(screen(button, row("Find", 2).copy(clickable = true))))
        assertNull(step(screen(button.copy(checked = false))))
        assertNull(step(input.copy(editorSizes = listOf(0, 0)).forAgent("Atlas")))
        assertNull(step(input.copy(editorSizes = listOf(4)).forAgent("Atlas")))
        assertNull(step(input.copy(needsUser = true).forAgent("Atlas")))
        assertNull(step(input.copy(targets = listOf(field.copy(label = "Name"))).forAgent("Atlas")))
        assertNull(step(page, route.copy(packageName = "other.app")))
        assertNull(step(page, route.copy(input = PendingSearch.Input.INTENT)))
        assertNull(step(page, route.copy(input = PendingSearch.Input.TYPED)))
        assertNull(step(page, progress = AgentProgress("Search for cedar in Maps")))
        assertNull(step(page, progress = AgentProgress("Search for cedar wood in Atlas")))
        val proposal = AgentAction.AppSearch("Atlas", "cedar")
        assertEquals(proposal.copy(resultsOnly = true), task.checkedLaunch(proposal))
        assertEquals(proposal, AgentProgress("Search for cedar in Atlas and open the second result")
            .checkedLaunch(proposal))
    }

    @Test fun aSearchCanOnlyFinishAfterItsRequestedFollowUp() {
        val action = AgentAction.AppSearch("Atlas", "amber", resultsOnly = true)
        val heading = row("Search results for amber")
        val page = screen(heading, row("Amber grove", 2))
        for (goal in listOf("Search Atlas for amber and summarize the results", "Find amber then summarise it",
            "Search for amber, then compare the results", "Search for amber then organize them")) {
            val task = AgentProgress(goal)
            assertEquals(goal, action.copy(resultsOnly = false), task.checkedLaunch(action))
            task.results(PendingSearch("dev.example", "amber"), page)
            assertFalse(goal, task.allObserved)
            assertFalse(goal, task.canFinish(page, heading.label))
        }
        val task = AgentProgress("Search for amber and summarize the results")
        task.results(PendingSearch("dev.example", "amber"), page)
        assertTrue(task.canAnswer("One matching grove is visible.", true))
        assertFalse(task.canPoint())
        for (topic in listOf("alder", "cedar and birch", "arts and crafts", "rock and roll")) {
            val search = AgentProgress("Search Atlas for $topic")
            assertTrue(topic, search.acceptsQuery(topic))
            assertEquals(topic, action.copy(query = topic), search.checkedLaunch(action.copy(query = topic)))
        }
    }

    @Test fun directPlaybackRequestsStillNeedEvidenceForTheRequestedOrder() {
        val play = row("Play", 2).copy(clickable = true)
        val wrong = screen(row("Cedar"), play)
        val recent = row("Amber orchard", 3).copy(clickable = true, top = 200)
        val old = row("Amber estuary", 4).copy(clickable = true, top = 350)
        val heading = row("Search results for amber")
        val sorted = screen(heading, row("Newest first", 2), recent, old)
        val player = screen(row(recent.label), play)
        for (goal in listOf("Play the latest amber clip", "Can you play the most recent amber video?",
            "Play the newest amber recording")) {
            val task = AgentProgress(goal)
            assertFalse(goal, task.canTap(wrong, play))
            task.results(PendingSearch("dev.example", "amber"), sorted)
            assertFalse(goal, task.canTap(screen(heading, old, recent), recent))
            assertFalse(goal, task.canTap(sorted, old))
            assertTrue(goal, task.playbackChoice(sorted, recent))
            assertTrue(goal, task.selectedResult(sorted, player, recent))
            assertFalse(goal, task.canTap(wrong, play))
            assertTrue(goal, task.canTap(player, play))
            task.transitioned(play, "Pause")
            assertTrue(goal, task.allObserved)
        }
        assertTrue(AgentProgress("Play the current track").canTap(wrong, play))
        assertTrue(AgentProgress("Play “Newest first”").canTap(screen(row("Newest first"), play), play))
    }

    @Test fun aPublicSearchCannotBorrowADestinationFromAnotherClause() {
        val query = WebSearch(SearchSite.GOOGLE, "project amber")
        for (goal in listOf(
            "Search Atlas for project amber then open Google",
            "Search Atlas for project amber then search Google for moss",
            "Open Google, open Atlas and search for project amber",
            "Find project amber in Atlas and then go to Google"
        )) assertEquals(goal, Decision.MANUAL, query.agentDecision(goal))
        assertEquals(Decision.DIRECT, query.agentDecision("Search Google for project amber then open Atlas"))
        assertEquals(Decision.DIRECT, query.agentDecision("Open Google, then search for project amber"))
        assertEquals(Decision.REVIEW, query.agentDecision("Search for project amber and explain the results"))
    }

    @Test fun anEditorCannotBorrowADestinationFromAnotherClause() {
        val editor = AgentItem(1, "Search", row("Search").copy(editor = true, editable = true))
        fun entry(goal: String, app: String) = editor.entryDecision(
            goal, "amber", app, startedHere = true, submit = true, namedApps = listOf("Atlas", "Birch")
        )
        for (goal in listOf("Search Atlas for amber then open Birch", "Open Atlas and search for amber then open Birch",
            "Find amber in Atlas then search Birch for moss")) {
            assertEquals(goal, Decision.MANUAL, entry(goal, "Birch"))
            assertEquals(goal, Decision.DIRECT, entry(goal, "Atlas"))
        }
    }

    @Test fun aSearchCannotBypassOrLoseTheRequiredTab() {
        fun tab(name: String, index: Int) = row(name, index).copy(
            node = ControlNode("0.1.$index", index, "android.widget.FrameLayout", "sample:id/tab_$name".lowercase(), null),
            clickable = true)
        val online = tab("Online", 1)
        val local = tab("Local", 2)
        val field = row("Search", 3).copy(editor = true, editable = true)
        val editor = AgentItem(3, "Search", field)
        val first = screen(online.copy(selected = true), local, field)
        val selected = screen(online, local.copy(selected = true), field)
        for (request in listOf("Select the Local tab in Atlas then search for amber",
            "Open Atlas then go to Local then search for amber")) {
            val task = AgentProgress(request)
            fun entry(page: AgentScreen): Decision {
                task.observe(page)
                return editor.entryDecision(request, "amber", "Atlas", startedHere = true, submit = true,
                    namedApps = listOf("Atlas"), progress = task)
            }
            task.arrived(open, "Atlas", first)
            assertEquals(request, Decision.MANUAL, entry(first))
            assertEquals(request, Decision.DIRECT, entry(selected))
            assertEquals(request, Decision.MANUAL, entry(first))
        }
    }

    @Test fun anUnlabeledEditorNeedsTheSameSearchScopeAndTopic() {
        val editor = AgentItem(1, "Title", row("Title").copy(editor = true, editable = true))
        val goal = "Search Atlas for amber then search Birch for cedar"
        fun enter(app: String, text: String, submit: Boolean) = editor.entryDecision(
            goal, text, app, startedHere = true, submit = submit
        )
        for (submit in listOf(true, false)) {
            assertEquals(Decision.MANUAL, enter("Birch", "amber", submit))
            assertEquals(Decision.MANUAL, enter("Atlas", "cedar", submit))
            assertEquals(Decision.REVIEW, enter("Atlas", "amber", submit))
        }
        assertEquals(Decision.REVIEW, editor.entryDecision("Type amber", "amber", "Birch", startedHere = true))
    }

    @Test fun anUnrecognizedRequestCannotEndAfterAnInferredLaunch() {
        for (goal in listOf("Set a reminder for seven", "In Atlas, set a reminder for seven")) {
            val task = AgentProgress(goal)
            val ready = screen(row("Ready"))
            val launch = task.checkedLaunch(open)
            assertFalse(goal, launch.launchOnly)
            task.arrived(launch, "Atlas", ready)
            assertFalse(goal, task.canAnswer("Your reminder is set.", progressed = true))
            assertFalse(goal, task.canFinish(ready, "Ready"))
        }
    }

    @Test fun onlyTheCurrentOperationCanUseTheRequestedText() {
        val goal = "Type amber in the title then search Google for cedar"
        val task = AgentProgress(goal)
        val web = WebSearch(SearchSite.GOOGLE, "cedar")
        val title = row("Title").copy(editor = true, editable = true)
        val editor = AgentItem(1, "Title", title)
        fun enter(text: String) = editor.entryDecision(goal, text, "Atlas", startedHere = true,
            namedApps = listOf("Google"), progress = task)
        assertEquals(Decision.MANUAL, web.agentDecision(goal, progress = task))
        assertEquals(Decision.REVIEW, enter("amber"))
        assertEquals(Decision.MANUAL, enter("cedar"))
        task.changed(AgentAction.Type(1, "amber"), screen(title), "typed")
        assertEquals(Decision.DIRECT, web.agentDecision(goal, continuing = true, progress = task))
        assertEquals(Decision.DIRECT, AgentProgress("In Atlas, set a reminder").openDecision("Atlas"))
        val multi = AgentProgress("In Google Drive, find amber")
        assertEquals(Decision.DIRECT, multi.openDecision("Google Drive"))
        assertEquals(Decision.MANUAL, web.copy(query = "amber").agentDecision("In Google Drive, find amber"))
        val scoped = "Type amber in Birch"
        assertEquals(Decision.MANUAL, editor.entryDecision(scoped, "amber", "Atlas", startedHere = true,
            namedApps = listOf("Birch")))
        assertEquals(Decision.REVIEW, editor.entryDecision(scoped, "amber", "Birch", startedHere = false,
            namedApps = listOf("Birch")))
    }

    @Test fun appScopeOnlyPermitsAnInitialVisit() {
        val installed = listOf("Atlas", "Atlas Notes", "Ember")
        for (goal in listOf("In Atlas show the quiet hours", "Add an entry into Atlas: read a chapter",
            "Browse items in the Atlas app that changed today", "Using Atlas create a workspace",
            "List entries in Atlas which remain visible", "Review tags in Atlas: winter and spring")) {
            val task = AgentProgress(goal)
            assertEquals(goal, Decision.DIRECT, task.openDecision("Atlas", installed))
            assertFalse(goal, task.checkedLaunch(open.copy(launchOnly = true)).launchOnly)
            assertFalse(goal, task.openDecision("Ember", installed) == Decision.DIRECT)
        }
        for (goal in listOf("Type 'in Atlas: welcome'", "Read the explanation of Atlas",
            "Search Ember for items in Atlas that changed", "Translate 'in Atlas: new project'",
            "In Atlas Notes show the list", "Open Ember then browse items in Atlas that changed",
            "Review the entries in Atlas Notes that changed", "In Atlas Prime create a board",
            "I was told to add an entry into Atlas: draft", "If needed add tasks into Atlas: later",
            "What would happen in Atlas if I select a folder?", "Delete entries in Atlas that are old")) {
            assertFalse(goal, AgentProgress(goal).openDecision("Atlas", installed) == Decision.DIRECT)
        }
    }

    @Test fun aTitleDoesNotSupplyAnotherDestinationOrAuthorizeAnEdit() {
        val installed = listOf("Harbor", "Valley")
        val task = AgentProgress("Create a note in Harbor: read in Valley")
        assertEquals(Decision.DIRECT, task.openDecision("Harbor", installed))
        assertFalse(task.openDecision("Valley", installed) == Decision.DIRECT)
        assertFalse(task.checkedLaunch(AgentAction.Open("Harbor", launchOnly = true)).launchOnly)
        val titled = AgentProgress("Add a reminder in Harbor: read the transfer report")
        assertFalse(titled.adviceOnly(AgentAction.Open("Harbor")))
        assertEquals(Decision.DIRECT, titled.openDecision("Harbor", installed))
        assertFalse(titled.checkedLaunch(AgentAction.Open("Harbor", launchOnly = true)).launchOnly)
        val report = AgentProgress("List trails in Valley which are accessible")
        assertTrue(report.reading)
        assertTrue(report.adviceOnly(AgentAction.Tap(1)))
        assertEquals(Decision.DIRECT, report.openDecision("Valley", installed))
        assertEquals(Decision.MANUAL, report.openDecision("Harbor", installed))
    }

    @Test fun aFollowingAppAndAFileExtensionCannotChangeTheRequestedFirstVisit() {
        val apps = listOf("Atlas", "Ember", "Rain Tracker")
        for (goal in listOf(
            "Open the note north.md in my archive in Atlas. Then open Ember",
            "Open my garden log.txt in Field Notes in Atlas\u003b later look in Ember",
            "Open my ticket in personal records in the Atlas app. Show Ember when finished")) {
            val task = AgentProgress(goal)
            assertEquals(goal, Decision.DIRECT, task.openDecision("Atlas", apps))
            assertFalse(goal, task.openDecision("Ember", apps) == Decision.DIRECT)
            assertFalse(task.checkedLaunch(open.copy(launchOnly = true)).launchOnly)
        }
    }

    @Test fun aReadingRequestDoesNotLoseItsAppWhenItIncludesMovement() {
        for (goal in listOf("Read the titles in the Atlas app after you scroll down",
            "In Atlas, tell me the heading after a scroll")) {
            val progress = AgentProgress(goal)
            assertTrue(goal, progress.requestedSource?.matches("Atlas") == true)
            assertEquals(Decision.MANUAL, progress.openDecision("Ember"))
            assertFalse(progress.canAnswer("A heading", false))
        }
    }

    @Test fun payloadsCannotAuthorizeAppLaunch() {
        for (goal in listOf("Type \"Atlas\"", "Enter Atlas", "Type «Atlas» in Birch", "Input “Atlas” in Birch")) {
            assertEquals(goal, Decision.MANUAL, AgentProgress(goal).openDecision("Atlas"))
        }
        for (goal in listOf("Open Atlas", "Type «Birch» in Atlas", "In Atlas, enter Birch")) {
            assertEquals(goal, Decision.DIRECT, AgentProgress(goal).openDecision("Atlas"))
        }
    }

    @Test fun aSingleSearchCannotSatisfyTwoRequestsInDifferentApps() {
        val task = AgentProgress("Search Atlas for amber then search Compass for amber")
        val page = screen(row("Search results for amber"), row("Amber grove", 2))
        val first = PendingSearch(page.source.packageName, "amber")
        task.results(first, page)
        assertFalse(task.allObserved)
        task.results(first.copy(), page)
        assertFalse(task.allObserved)
        assertEquals(Decision.DIRECT, task.searchDestination("Compass", "amber"))
        val other = page.copy(source = page.source.copy(packageName = "another.app"), app = "Compass")
        task.results(PendingSearch(other.source.packageName, "amber"), other)
        assertTrue(task.allObserved)
    }

    @Test fun anUnperformedActionIsNotAnAnswer() {
        val task = AgentProgress("Is Atlas installed?")
        assertFalse(task.canAnswer("I opened Atlas.", progressed = false))
        assertTrue(task.canAnswer("It is already running.", progressed = false))
    }

    @Test fun aVerifiedSearchCanAdvanceToTheNextExplicitDestination() {
        val goal = "Search Atlas for amber then search Google for cedar"
        val task = AgentProgress(goal)
        val web = WebSearch(SearchSite.GOOGLE, "cedar")
        val editor = AgentItem(1, "Search", row("Search").copy(editor = true, editable = true))
        fun entry(app: String, text: String) = editor.entryDecision(
            goal, text, app, startedHere = false, submit = true, namedApps = listOf("Atlas", "Google"), progress = task
        )
        assertEquals(Decision.DIRECT, task.searchDestination("Atlas", "amber"))
        assertEquals(Decision.DIRECT, entry("Atlas", "amber"))
        assertEquals(Decision.MANUAL, web.agentDecision(goal, progress = task))
        val results = screen(row("Search results for amber"), row("Amber grove", 2))
        task.results(PendingSearch("dev.example", "amber"), results)
        assertFalse(task.acceptsQuery("amber"))
        assertTrue(task.acceptsQuery("cedar"))
        assertEquals(Decision.MANUAL, entry("Atlas", "cedar"))
        assertEquals(Decision.DIRECT, entry("Google", "cedar"))
        assertEquals(Decision.DIRECT, web.agentDecision(goal, continuing = true, progress = task))
        assertEquals(Decision.MANUAL, web.copy(query = "amber").agentDecision(goal, continuing = true, progress = task))
    }

    @Test fun aVisitCanBeFollowedByANamedSearchInAnotherApp() {
        val goal = "Open Atlas then search Google for amber"
        val task = AgentProgress(goal)
        task.arrived(open, "Atlas", screen(row("Ready")))
        val web = WebSearch(SearchSite.GOOGLE, "amber")
        assertEquals(Decision.DIRECT, web.agentDecision(goal, continuing = true, progress = task))
        assertEquals(Decision.MANUAL, task.searchDestination("Atlas", "amber"))
        val scoped = AgentProgress("Open Atlas then search for amber")
        scoped.arrived(open, "Atlas", screen(row("Ready")))
        assertEquals(Decision.DIRECT, scoped.searchDestination("Atlas", "amber"))
        assertEquals(Decision.MANUAL, web.agentDecision("Search Google Maps for amber then open Google"))
        assertEquals(Decision.MANUAL, web.agentDecision("Open Google Maps and search for amber"))
        assertEquals(Decision.MANUAL, web.agentDecision("Open Atlas and search for amber"))
        assertEquals(Decision.DIRECT, AgentProgress("Open Google Maps and search for amber")
            .searchDestination("Google Maps", "amber"))
        assertEquals(Decision.DIRECT, AgentProgress("Search My Atlas for amber").searchDestination("Atlas", "amber"))
        assertEquals(Decision.DIRECT, AgentProgress("Search The Atlas for amber").searchDestination("The Atlas", "amber"))
    }

    @Test fun aPlainLaunchBindsToTheCurrentStepAndKeepsInferredAppReview() {
        val search = AgentProgress("Search Atlas for amber then open Birch")
        assertEquals(Decision.DIRECT, search.openDecision("Atlas"))
        assertEquals(Decision.MANUAL, search.openDecision("Birch"))
        assertEquals(Decision.REVIEW, search.openDecision("Other"))
        search.results(PendingSearch("dev.example", "amber"), screen(row("Search results for amber"), row("Amber grove", 2)))
        assertEquals(Decision.DIRECT, search.openDecision("Birch"))
        val visits = AgentProgress("Open Atlas and then open Birch")
        assertEquals(Decision.DIRECT, visits.openDecision("Atlas"))
        assertEquals(Decision.MANUAL, visits.openDecision("Birch"))
        visits.arrived(open, "Atlas", screen(row("Ready")))
        assertEquals(Decision.DIRECT, visits.openDecision("Birch"))
        assertEquals(Decision.REVIEW, AgentProgress("Open my calendar app").openDecision("Calendar"))
        assertEquals(Decision.REVIEW, AgentProgress("Open Google Maps").openDecision("Google"))
        assertEquals(Decision.DIRECT, AgentProgress("Open Google Maps").openDecision("Google Maps"))
    }

    @Test fun anAppLaunchCannotDischargeAQualifiedTabBeforeStart() {
        verifyTabBeforeStart("Open the Studio tab in Atlas and start it")
        verifyTabBeforeStart("Open Atlas, go to the Studio and start it")
        verifyTabBeforeStart("Open Atlas, select the Studio tab and start it")
        for (request in listOf("Open Atlas then open Birch then start it", "Open Atlas then start Studio",
            "Open Atlas then show me the payment tab and start it", "Open Birch then select Studio and start it")) {
            assertNull(request, (AgentProgress(request).checkedLaunch(open) as AgentAction.Open).target)
        }
    }

    private fun verifyTabBeforeStart(request: String) {
        val task = AgentProgress(request)
        assertEquals(open.copy(launchOnly = false, target = "Studio"), task.checkedLaunch(open))
        fun tab(label: String, index: Int) = row(label, index).copy(clickable = true,
            node = ControlNode("0.1.$index", index, "android.widget.FrameLayout", "demo:id/tab_$label".lowercase(), null))
        val studio = tab("Studio", 1)
        val track = tab("Track", 2).copy(selected = true)
        val start = row("Start", 3).copy(clickable = true)
        val wrong = screen(studio, track, start, row("Studio", 4).copy(selected = true))
        task.arrived(open, "Atlas", wrong)
        assertFalse(task.canTap(wrong, start))
        val ready = screen(studio.copy(selected = true), track.copy(selected = false), start)
        val unrelated = ready.copy(app = "Birch", source = ready.source.copy(packageName = "dev.other"))
        task.observe(unrelated)
        assertFalse(task.canTap(unrelated, start))
        task.observe(ready)
        assertTrue(task.canTap(ready, start))
        val plan = AgentAction.Open("Atlas", target = "Studio")
        val review = AgentAction.Tap(ready.items.single { it.target == start }.id)
        assertEquals(review, task.operationPreview(ready, plan))
        assertNull(task.operationPreview(ready, open))
        assertNull(task.operationPreview(ready, plan.copy(target = "Track")))
        assertNull(task.operationPreview(ready, plan.copy(pointOnly = true)))
        assertNull(task.operationPreview(unrelated, plan))
        assertNull(task.operationPreview(wrong, plan))
        fun page(vararg extra: ControlTarget) = screen(studio.copy(selected = true), track.copy(selected = false), *extra)
        assertNull(task.operationPreview(page(start, row("Start", 4).copy(clickable = true)), plan))
        assertNull(task.operationPreview(page(start, row("Title", 4).copy(editor = true)), plan))
        assertNull(task.operationPreview(page(start.copy(available = false)), plan))
        assertNull(task.operationPreview(page(start.copy(label = "Start payment")), plan))
        assertNull(task.operationPreview(page(start.copy(clickAction = "Publish")), plan))
        assertNull(task.operationPreview(page(start.copy(node = start.node.copy(viewId = "demo:id/delete"))), plan))
        for (suffix in listOf("start it tomorrow", "start a five minute session", "start it then stop it")) {
            val specific = AgentProgress(request.replace("start it", suffix))
            specific.arrived(plan, "Atlas", ready)
            assertNull(suffix, specific.operationPreview(ready, plan))
        }
        task.observe(wrong)
        assertFalse(task.canTap(wrong, start))
        assertNull(task.operationPreview(ready, plan))
        task.observe(ready)
        task.observe(screen(start))
        assertFalse(task.canTap(screen(start), start))
        task.observe(unrelated)
        assertFalse(task.canTap(unrelated, start))
    }

    @Test fun anOrdinaryTapMustStillMatchTheExplicitFinalTab() {
        fun tab(name: String, index: Int) = row(name, index).copy(
            node = ControlNode("0.2.$index", index, "android.widget.FrameLayout", "demo:id/tab_$name".lowercase(), null),
            clickable = true
        )
        val selected = tab("Explore", 1).copy(selected = true)
        val audio = tab("Audio", 2)
        val page = screen(selected, audio)
        val goal = "Open Atlas and show me the Audio tab"
        val tap = AgentAction.Tap(2)
        assertTrue(page.requestedTab(goal, tap))
        assertFalse(page.requestedTab(goal, AgentAction.Tap(1)))
        assertFalse(page.requestedTab("$goal and play it", tap))
        assertFalse(screen(selected, audio, tab("Audio", 3)).requestedTab(goal, tap))
        assertFalse(screen(selected, row("Audio", 2).copy(clickable = true)).requestedTab(goal, tap))
    }

    @Test fun aMenuRowIsScopedToTheObservedSearchAndTheCurrentWindow() {
        val task = AgentProgress("Find the latest amber clip and play the second one")
        val options = row("More options", 3).copy(clickable = true)
        val page = screen(row("Search results for amber"), row("Amber sky", 2), options)
        val filters = row("Search filters").copy(clickable = true, listRow = ListRow(0, 2), bottom = 100)
        val help = row("Help", 2).copy(clickable = true, listRow = ListRow(1, 2), top = 110)
        val menu = ControlScreen("dev.example", 9, listOf(filters, help)).forAgent("Atlas")
        assertFalse(task.canTap(page, options))
        task.results(PendingSearch("dev.example", "amber"), page)
        assertTrue(task.canTap(page, options))
        assertFalse(task.canTap(menu, filters))
        assertFalse(task.selectedResult(page, menu, options))
        assertTrue(task.canTap(menu, filters))
        assertFalse(task.canTap(menu, help))
        assertFalse(task.canTap(menu.source.copy(windowId = 10).forAgent("Atlas"), filters))
        assertFalse(task.canTap(menu.source.copy(packageName = "dev.other").forAgent("Atlas"), filters))
        assertFalse(task.canTap(menu.source.copy(targets = listOf(filters)).forAgent("Atlas"), filters))
        val duplicate = menu.source.copy(targets = listOf(filters, help.copy(label = filters.label))).forAgent("Atlas")
        assertFalse(task.canTap(duplicate, filters))
        val choices = listOf("Cedar crossing", "Filter by popularity", "Sort by oldest", "Subscribe", "Today", "All")
        for (choice in choices) {
            val value = filters.copy(label = choice)
            val changed = menu.source.copy(targets = listOf(value, help)).forAgent("Atlas")
            assertFalse(choice, task.canTap(changed, value))
        }
        assertFalse(task.allObserved)
    }

    @Test fun onlyTheLabeledOrderSpinnerCanExposeAChronologicalChoice() {
        val task = AgentProgress("Find the newest amber clip")
        val filters = row("Filters", 3).copy(clickable = true)
        val page = screen(row("Search results for amber"), row("Amber sky", 2), filters)
        task.results(PendingSearch("dev.example", "amber"), page)
        val label = row("Order by").copy(right = 170, node = ControlNode("0.1.0", 1, "android.widget.TextView", null, null))
        val spinner = row("Relevance", 2).copy(
            left = 180, node = ControlNode("0.1.1", 2, "android.widget.Spinner", null, null),
            caption = ControlNode("0.1.1.0", 3, "android.widget.CheckedTextView", null, null),
            hasDetails = true, clickable = true
        )
        val apply = row("Apply", 4).copy(clickable = true)
        val filtersPage = screen(label, spinner, apply)
        assertFalse(task.canTap(filtersPage, spinner))
        assertTrue(task.canTap(page, filters))
        task.selectedResult(page, filtersPage, filters)
        assertTrue(task.canTap(filtersPage, spinner))
        assertEquals(Decision.REVIEW, filtersPage.items[1].tapDecision("Find the newest amber clip"))
        assertFalse(task.canTap(filtersPage, apply))
        for (other in listOf("Upload date", "Duration", "Type", "Features")) {
            assertFalse(other, task.canTap(screen(label.copy(label = other), spinner, apply), spinner))
        }
        assertFalse(task.canTap(screen(label.copy(top = 730, bottom = 850), spinner, apply), spinner))
        val privateTitle = label.copy(label = "", editor = true)
        val privateRow = screen(privateTitle, spinner, apply)
        assertEquals(ResultControl.OPTIONS, privateRow.resultControl(spinner, ResultControl.FILTERS, false))
        assertNull(privateRow.resultControl(spinner, null, true))
        assertTrue(task.canTap(privateRow, spinner))
        assertEquals(Decision.REVIEW, privateRow.items.first().tapDecision("Find the newest amber clip"))
        for (bad in listOf(privateTitle.copy(editorFocused = true), privateTitle.copy(available = false),
                privateTitle.copy(label = "Duration"), privateTitle.copy(clickable = true))) {
            assertFalse(task.canTap(screen(bad, spinner, apply), spinner))
        }
        val duplicate = spinner.copy(node = spinner.node.copy(path = "0.1.4", source = 5),
            caption = spinner.caption?.copy(path = "0.1.4.0", source = 6), label = "Popularity", top = 800, bottom = 900)
        assertFalse(task.canTap(screen(privateTitle, spinner, duplicate, apply), spinner))
        val active = row("Relevance").copy(checked = true)
        val other = row("Popularity", 2).copy(checked = false, clickable = true)
        val picker = ControlScreen("dev.example", 12, listOf(active, other)).forAgent("Atlas")
        assertNull(task.orderChoices(picker))
        task.selectedResult(filtersPage, picker, spinner)
        assertEquals(OrderChoices.UNAVAILABLE, task.orderChoices(picker))
        assertNull(task.orderChoices(null))
        assertNull(task.orderChoices(picker.source.copy(windowId = 13).forAgent("Atlas")))
        assertFalse(task.canTap(picker, other))
        val unknown = other.copy(label = "Ultima modifica")
        val incomplete = picker.source.copy(targets = listOf(active, unknown)).forAgent("Atlas")
        assertEquals(OrderChoices.UNRECOGNIZED, task.orderChoices(incomplete))
        assertFalse(task.canTap(incomplete, unknown))
        val newest = other.copy(label = "Newest first")
        val available = picker.source.copy(targets = listOf(active, newest)).forAgent("Atlas")
        assertNull(task.orderChoices(available))
        assertTrue(task.canTap(available, newest))
        assertEquals(Decision.REVIEW, available.items[1].tapDecision("Newest first"))
        val chosen = filtersPage.source.copy(targets = listOf(label, spinner.copy(label = newest.label), apply))
            .forAgent("Atlas")
        task.selectedResult(available, chosen, newest)
        assertTrue(task.canTap(chosen, apply))
        assertFalse(task.canTap(filtersPage, apply))
        assertEquals(Decision.REVIEW, chosen.items.last().tapDecision("Apply"))
        assertFalse(task.allObserved)
        assertFalse(task.canFinish(chosen, newest.label))
    }

    @Test fun onlyRepeatedRejectedRankingProposalsOnTheSamePageStopEarly() {
        val task = AgentProgress("Find the latest amber clip")
        val item = row("Cedar crossing", 2).copy(clickable = true)
        val page = screen(row("Search results for amber"), item)
        assertFalse(task.repeatedOrderRejection(page, item))
        assertTrue(task.repeatedOrderRejection(page, item))
        assertFalse(task.repeatedOrderRejection(screen(row("Updated"), item), item))
        assertFalse(task.repeatedOrderRejection(screen(item), item))
        assertFalse(task.repeatedOrderRejection(page.source.copy(windowId = 12).forAgent("Atlas"), item))
        val plain = AgentProgress("Find amber")
        repeat(2) { assertFalse(plain.repeatedOrderRejection(page, item)) }
    }

    @Test fun aNamedClipNeedsAUniqueTitleAndSeparatePlaybackEvidence() {
        val title = "The Start of the Alpine Season"
        val item = clip(title)
        val before = screen(item)
        val play = row("Play", 2).copy(clickable = true)
        val player = screen(row(title), play)
        val wrong = screen(row("Other episode"), play)
        val named = AgentProgress("Play “$title”")
        assertFalse(named.canTap(screen(item, play), play))
        assertFalse(named.canTap(wrong, play))
        assertTrue(named.canTap(player, play))
        for (goal in listOf("Play “$title”", "Play $title")) {
            val task = AgentProgress(goal)
            assertEquals(Decision.REVIEW, before.items.single().tapDecision(goal))
            assertFalse(task.canTap(screen(item, clip(title, 2)), item))
            for (shorter in listOf("Start", "Alpine Season")) {
                val other = clip(shorter)
                assertFalse(task.canTap(screen(other), other))
            }
            assertTrue(task.canTap(before, item))
            assertTrue(task.playbackChoice(before, item))
            assertFalse(task.needsTransition(item))
            assertFalse(task.selectedResult(before, wrong, item))
            assertTrue(task.selectedResult(before, player, item))
            assertFalse(task.allObserved)
            assertFalse(task.canFinish(player, title))
            assertFalse(task.canTap(before, item))
            assertFalse(task.canTap(wrong, play))
            assertTrue(task.canTap(player, play))
            task.transitioned(play, "Pause")
            assertTrue(task.allObserved)
        }
    }

    @Test fun aClipTitleIsNeverAPlayerControlOrSearchMenu() {
        val start = clip("Start")
        val pause = clip("Pause")
        val button = row("Pause").copy(clickable = true)
        val task = AgentProgress("Start it")
        assertFalse(task.canTap(screen(start), start))
        assertFalse(task.needsTransition(start))
        task.transitioned(start, "Pause")
        assertFalse(task.allObserved)
        assertNull(screen(button).controlTransition(screen(start), start))
        val real = button.copy(label = "Start")
        assertNull(screen(pause).controlTransition(screen(real), real))
        val title = row("Alpine", 2)
        assertNull(screen(title, pause).playbackStarted(screen(start), title.label))
        assertEquals(button, screen(title, button).playbackStarted(screen(pause), title.label))
        val filters = clip("Search filters")
        assertFalse(filters.isSearchControl())
        assertNull(screen(filters).resultControl(filters, null, true))
    }

    @Test fun theLatestResultNeedsOrderAndTheMatchingTitleBeforePlayback() {
        val task = AgentProgress("Open Atlas, find the latest alder video and play it")
        val search = PendingSearch("dev.example", "alder")
        val heading = row("Search results for alder")
        val one = row("Alder forest", 2).copy(clickable = true, top = 200)
        val two = row("Alder meadow", 3).copy(clickable = true, top = 400)
        val unordered = screen(heading, one, two)
        task.arrived(open, "Atlas", unordered)
        task.results(search, unordered)
        assertFalse(task.canTap(unordered, one))
        val other = row("Cedar crossing", 5).copy(clickable = true, top = 600)
        val sort = row("Sort by newest", 6).copy(clickable = true)
        val mixed = screen(heading, sort, one, two, other)
        assertFalse(task.canTap(mixed, other))
        assertTrue(task.canTap(mixed, sort))
        assertFalse(task.canFinish(unordered, heading.label))
        assertFalse(task.canTap(unordered, row("Play", 4).copy(clickable = true)))
        val sorted = screen(heading, one, two, row("Newest first", 4).copy(selected = true))
        task.results(search.copy(input = PendingSearch.Input.MISSING), sorted)
        assertFalse(task.canTap(sorted, one))
        task.results(search, sorted)
        assertTrue(task.canTap(sorted, one))
        assertFalse(task.canTap(sorted.copy(source = sorted.source.copy(packageName = "other")), one))
        assertFalse(task.canTap(sorted, two))
        val pause = row("Pause", 5).copy(clickable = true)
        val player = screen(one.copy(clickable = false), pause)
        assertNull(player.playbackStarted(sorted, two.label))
        assertNull(player.playbackStarted(screen(pause), one.label))
        assertFalse(task.selectedResult(sorted, player, two))
        assertTrue(task.selectedResult(sorted, player, one))
        assertFalse(task.allObserved)
        val play = pause.copy(label = "Play")
        assertFalse(task.canTap(screen(play, two.copy(clickable = false)), play))
        assertTrue(task.canTap(screen(play, one.copy(clickable = false)), play))
        assertFalse(task.canTap(player, pause))
        assertEquals(pause, player.playbackStarted(sorted, one.label))
        task.transitioned(one, pause.label, playback = true)
        assertTrue(task.allObserved)
    }

    @Test fun theSortLabelOrSearchHeadingCannotProveWhichResultIsLatest() {
        val goal = "Find the latest alder article"
        val task = AgentProgress(goal)
        val search = PendingSearch("dev.example", "alder")
        val heading = row("Search results for alder")
        val newest = row("Alder trees", 2).copy(top = 200)
        val older = row("Alder groves", 3).copy(top = 400)
        val sort = row("Newest first", 4)
        val sorted = screen(heading, sort, newest, older)
        task.results(search, sorted)
        assertFalse(task.allObserved)
        assertFalse(task.canFinish(sorted, heading.label))
        assertFalse(task.canFinish(sorted, sort.label))
        assertFalse(task.canFinish(sorted, older.label))
        assertTrue(task.canFinish(sorted, newest.label))
        for (bad in listOf(
            screen(heading, sort, newest, older.copy(top = newest.top)),
            screen(heading, sort, newest, older.copy(label = newest.label)),
            screen(heading, sort, newest, older.copy(scrollActions = mapOf(ScrollDirection.UP to 1))),
            screen(heading, sort.copy(top = 450), newest, older),
            screen(heading, sort.copy(label = "Latest"), newest, older)
        )) assertFalse(task.canFinish(bad, newest.label))
    }

    @Test fun aSearchHeadingCannotStandInForTheRequestedDocument() {
        val task = AgentProgress("Find my alpine schedule and tell me which month it covers")
        val search = PendingSearch("dev.example", "alpine schedule")
        val heading = row("Search results for alpine schedule")
        val file = row("Alpine schedule.pdf", 2).copy(clickable = true)
        val results = screen(heading, file)
        task.results(search, results)
        assertFalse(task.canAnswer("October", progressed = true))
        assertFalse(task.canFinish(results, heading.label))
        val document = screen(file.copy(clickable = false), row("October", 3))
        task.selectedResult(results, document, file)
        assertTrue(task.canAnswer("October", progressed = true))
        assertTrue(task.canFinish(document, "October"))
    }

    @Test fun aSubmittedSearchStillRequiresAUniqueRequestedFile() {
        val task = AgentProgress("Find the alpine schedule and tell me which month it covers")
        val search = PendingSearch("dev.example", "alpine", input = PendingSearch.Input.TYPED)
        val heading = row("Search results for alpine")
        val file = row("Alpine schedule.pdf", 2).copy(clickable = true)
        val other = row("Alpine schedule.txt", 3).copy(clickable = true)
        val ambiguous = screen(heading, file, other)
        task.results(search, ambiguous)
        assertFalse(task.canTap(ambiguous, file))
        assertFalse(task.canTap(ambiguous, other))
        assertNull(task.documentToRead(ambiguous, file))
        task.selectedResult(ambiguous, screen(row(file.label), row("March", 2)), file)
        assertFalse(task.canAnswer("March", progressed = true))
        val wrong = file.copy(label = "Alpine report.pdf")
        assertFalse(task.canTap(screen(heading, wrong), wrong))
        val unique = screen(heading, file)
        assertTrue(task.canTap(unique, file))
        assertEquals(file.label, task.documentToRead(unique, file))
        val named = AgentProgress("Find the alpine schedule.pdf and tell me which month it covers")
        named.results(search, ambiguous)
        assertTrue(named.canTap(ambiguous, file))
        assertFalse(named.canTap(ambiguous, other))
    }

    @Test fun aShortQueryDoesNotEraseTheRequestedAuthorOrSubject() {
        val sort = row("Newest first", 6)
        val wrongTopic = row("Larch hiking", 1).copy(clickable = true, top = 100, bottom = 200, listRow = ListRow(0, 3))
        val wrongAuthor = row("Cedar sailing", 2).copy(clickable = true, top = 200, bottom = 300, listRow = ListRow(1, 3))
        val right = row("Larch sailing", 3).copy(clickable = true, top = 300, bottom = 400, listRow = ListRow(2, 3))
        for (query in listOf("sailing", "Larch")) {
            val task = AgentProgress("Find Larch’s most recent sailing video and play it")
            val results = screen(row("Search results for $query", 5), sort, wrongTopic, wrongAuthor, right)
            task.results(PendingSearch("dev.example", query), results)
            assertFalse(task.canTap(results, wrongTopic))
            assertFalse(task.canTap(results, wrongAuthor))
            assertTrue(task.canTap(results, right))
        }
        assertTrue(screen(sort, wrongAuthor, right).matchingResults("sailing", true).isEmpty())
        val topic = right.copy(label = "Sailing at dawn", listRow = ListRow(0, 1))
        val owner = row("Larch", 7).copy(node = right.node.copy(path = right.node.path + ".1", source = 7))
        val direct = screen(sort, topic, owner)
        assertEquals(listOf(topic), direct.matchingResults("sailing", true, listOf("Larch")))
        val unrelated = screen(sort, topic, owner.copy(node = owner.node.copy(path = "0.2.1")))
        assertTrue(unrelated.matchingResults("sailing", true, listOf("Larch")).isEmpty())
    }

    @Test fun onlyCompleteNativeListsCanProveRecencyFromAttachedPublicationAges() {
        val heading = row("Search results for cedar", 3)
        val old = row("Cedar grove").copy(clickable = true, top = 20, bottom = 80, listRow = ListRow(0, 2))
        val recent = row("Cedar walk", 2).copy(clickable = true, top = 80, bottom = 140, listRow = ListRow(1, 2))
        fun age(item: ControlTarget, value: String) = row(value).copy(
            node = item.node.copy(path = item.node.path + ".0", source = item.node.source + 10),
            top = item.top, bottom = item.bottom
        )
        val a = age(old, "Published 6 hours ago")
        val b = age(recent, "Published 2 hours ago")
        val valid = screen(heading, old, a, recent, b)
        assertEquals(listOf(recent), valid.matchingResults("cedar", ranked = true))
        val translated = screen(heading, old, age(old, "发布于 6 小时前"), recent, age(recent, "发布于 2 小时前"))
        assertEquals(listOf(recent), translated.matchingResults("cedar", ranked = true))
        val task = AgentProgress("Find the latest cedar clip and play it")
        task.results(PendingSearch("dev.example", "cedar"), valid)
        assertFalse(task.canTap(valid, old))
        assertTrue(task.canTap(valid, recent))
        val wrong = old.copy(label = "Oak grove")
        assertFalse(task.canTap(screen(heading, wrong, a, recent, b), wrong))
        for (bad in listOf(
            screen(heading, old, a, recent),
            screen(heading, old, a, recent, b.copy(label = a.label)),
            screen(heading, old, a, recent, b.copy(label = "Published 1 day ago")),
            screen(heading, old, a, recent, b.copy(label = "2 hours ago")),
            screen(heading, old, a, recent, b.copy(clickable = true)),
            screen(heading, old, a, recent, b.copy(node = b.node.copy(path = "0.4"))),
            screen(heading, old, a, recent, b, row("Newest first", 6)),
            screen(heading, old, a, recent, b, row("More", 6).copy(scrollActions = mapOf(ScrollDirection.DOWN to 1))),
            screen(heading, old.copy(listRow = ListRow(0, 3)), a, recent.copy(listRow = ListRow(1, 3)), b)
        )) assertTrue(bad.matchingResults("cedar", ranked = true).isEmpty())
    }

    @Test fun aViewerReadRequiresTheRequestedUniqueDocumentAndAnExactFreshHeading() {
        val request = "Find my climbing schedule in Downloads and tell me what month it is for"
        val task = AgentProgress(request)
        val file = row("Climbing schedule.txt").copy(clickable = true, caption = row("Title", 3).node)
        val before = screen(file, row("Downloads", 2))
        assertEquals(file.label, task.documentToRead(before, file))
        assertFalse(task.canAnswer("March", progressed = true))
        val heading = row(file.label)
        val fresh = screen(heading, row("March", 2), row("Climbing schedule", 3))
        val viewer = fresh.copy(source = fresh.source.copy(packageName = "dev.viewer", windowId = 8))
        val reading = AgentProgress(request)
        assertTrue(reading.openedDocument(file.label, viewer))
        assertFalse(reading.allObserved)
        assertTrue(reading.canAnswer("March", progressed = true))
        assertTrue(reading.canFinish(viewer, "March"))
        val summary = reading.summary()
        assertTrue(reading.openedDocument(file.label, viewer))
        assertEquals(summary, reading.summary())
        assertFalse(reading.openedDocument(file.label, fresh))
        assertFalse(reading.openedDocument(file.label, viewer.copy(source = viewer.source.copy(windowId = 9))))
        assertFalse(reading.openedDocument(file.label, viewer.copy(source = viewer.source.copy(packageName = "other"))))
        fun refresh(vararg rows: ControlTarget) = viewer.source.copy(targets = rows.toList()).forAgent(viewer.app)
        assertTrue(reading.openedDocument(file.label, refresh(heading, row("More text", 2))))
        assertFalse(reading.openedDocument(file.label, refresh(row("Different.txt"))))
        assertFalse(reading.openedDocument(file.label, refresh(heading.copy(clickable = true))))
        assertFalse(reading.openedDocument(file.label, refresh(heading, row(file.label, 2))))
        assertFalse(reading.openedDocument("Climbing schedule.pdf", refresh(row("Climbing schedule.pdf"))))
        assertNull(reading.documentToRead(before, file))
        val duplicate = row("Climbing schedule.pdf", 4).copy(clickable = true)
        val ambiguous = screen(file, duplicate)
        assertFalse(task.canTap(ambiguous, file))
        assertNull(task.documentToRead(ambiguous, file))
        assertFalse(task.openedDocument(file.label, screen(heading, duplicate)))
        for (bad in listOf(before, screen(heading.copy(label = "Climbing schedule")), screen(row("Other.txt")),
            screen(heading.copy(label = "Climbing Schedule.txt")), screen(heading.copy(editor = true, editable = true)),
            screen(heading.copy(available = false)), viewer.copy(source = viewer.source.copy(needsUser = true)))) {
            assertFalse(task.openedDocument(file.label, bad))
        }
        for (name in listOf("Climbing schedule", "Climbing schedule.apk", "../Climbing schedule.txt",
            "Other.txt", "password.txt", "schedule.pdf.exe", "schedule.txt", "Downloads.pdf", "Climbing.pdf")) {
            val invalid = file.copy(label = name)
            assertNull(task.documentToRead(screen(invalid), invalid))
            assertFalse(task.openedDocument(name, screen(row(name))))
        }
        for (goal in listOf("Find my climbing schedule", "$request and start recording",
            "Find my climbing schedule.pdf and read it", "Find the latest climbing schedule and read it")) {
            val different = AgentProgress(goal)
            assertNull(goal, different.documentToRead(before, file))
            assertFalse(goal, different.openedDocument(file.label, viewer))
        }
    }

    @Test fun returningToAnUnproductiveLayoutNeedsNewControlsOrAnExplicitRequest() {
        val goal = "Find my climbing schedule and tell me what month it is for"
        val journal = AgentJournal(goal)
        val file = row("Climbing schedule.txt", 2)
        val compact = row("Compact view").copy(clickable = true)
        val expanded = compact.copy(label = "Expanded view")
        val before = screen(compact, file, row("2:47", 3))
        val after = screen(expanded, file, row("2:48", 3))
        journal.checkLayout(before, after, compact)
        assertTrue(journal.reversesLayout(after, expanded))
        assertFalse(journal.reversesLayout(after, file))
        val available = screen(expanded, file.copy(clickable = true))
        assertFalse(journal.reversesLayout(available, expanded))
        journal.checkLayout(before, available, compact)
        assertFalse(journal.reversesLayout(available, expanded))
        val requested = AgentJournal("$goal then switch to Expanded view")
        requested.checkLayout(before, after, compact)
        assertFalse(requested.reversesLayout(after, expanded))
    }

    @Test fun searchTopicsCannotDriftIntoAnotherClauseOrAnIncompleteRequest() {
        val task = AgentProgress("Open Atlas, search for, “cedar grove”, then find maple")
        assertTrue(task.acceptsQuery("cedar grove"))
        for (wrong in listOf("Atlas", "maple", "cedar", "grove", "for", "search")) {
            assertFalse(wrong, task.acceptsQuery(wrong))
        }
        val page = screen(row("Search results for cedar grove"), row("Cedar grove park", 2))
        task.arrived(open, "Atlas", page)
        task.results(PendingSearch("dev.example", "cedar grove"), page)
        assertTrue(task.acceptsQuery("maple"))
        assertFalse(task.acceptsQuery("cedar grove"))
        val incomplete = AgentProgress("Open Atlas, search for, then play it")
        assertFalse(incomplete.acceptsQuery("Atlas"))
        assertFalse(incomplete.acceptsQuery("for"))
        assertFalse(incomplete.canAnswer("Playing.", progressed = true))
        assertTrue(incomplete.canAnswer("Which title?", progressed = true))
        val explicit = AgentProgress("Search Atlas for cedar")
        assertTrue(explicit.acceptsQuery("cedar"))
        assertFalse(explicit.acceptsQuery("Atlas"))
        val partial = AgentProgress("Atlas, Studio, start")
        assertFalse(partial.checkedLaunch(open).launchOnly)
        val start = row("Start", 2).copy(clickable = true)
        val studio = row("Studio").copy(selected = true)
        partial.observe(screen(start))
        assertFalse(partial.canTap(screen(start), start))
        partial.observe(screen(studio, start))
        assertTrue(partial.canTap(screen(studio, start), start))
    }

    @Test fun anExactTranslationCannotVerifyAnotherRoleOrFurtherWork() {
        val calculator = AgentAction.DefaultApp(AndroidHandler.CALCULATOR, launchOnly = true)
        fun launchOnly(goal: String) = AgentProgress(goal).checkedLaunch(calculator).launchOnly
        assertTrue(launchOnly("Abre la calculadora"))
        assertTrue(launchOnly("Ouvre la calculatrice"))
        assertFalse(launchOnly("Abre los archivos"))
        assertFalse(launchOnly("Abre la calculadora y calcula dos más dos"))
        assertFalse(launchOnly("¿Abre la calculadora?"))
        assertFalse(launchOnly("Comment ouvrir la calculatrice ?"))
    }

    @Test fun aNamedTrackAcrossLanguagesRequiresATitleAndPlayback() {
        val play = row("Play").copy(clickable = true)
        val item = row("Aurora", 2)
        val paused = screen(item, play)
        for (goal in listOf("Reproduce Aurora", "Joue Aurora", "Spiele Aurora", "播放Aurora", "Play Aurora")) {
            val task = AgentProgress(goal)
            assertFalse(goal, task.canFinish(paused, "Aurora"))
            assertFalse(goal, task.canTap(screen(row("Other", 2), play), play))
            assertTrue(goal, task.canTap(paused, play))
            task.transitioned(play, "Pause")
            assertTrue(goal, task.allObserved)
        }
    }

    @Test fun anOrdinalCannotOverrideATitleOrARequestedApp() {
        val first = row("Pines").copy(clickable = true, top = 15, bottom = 65, listRow = ListRow(0, 2))
        val second = row("First Light", 2).copy(clickable = true, top = 65, bottom = 120, listRow = ListRow(1, 2))
        val page = screen(first, second)
        val named = AgentProgress("Play First Light")
        assertNull(named.visiblePosition)
        assertFalse(named.canTap(page, first))
        assertTrue(named.playbackChoice(page, second))
        val scoped = AgentProgress("Play the second one in Atlas")
        assertTrue(scoped.canTap(page, second))
        assertFalse(scoped.canTap(page.copy(app = "Elsewhere"), second))
        assertFalse(scoped.playbackChoice(page.copy(app = "Elsewhere"), second))
    }

    @Test fun aPlaybackOrdinalBindsToAndroidCollectionMetadataAcrossLanguages() {
        val first = row("Sequoia").copy(clickable = true, top = 20, bottom = 80, listRow = ListRow(0, 3))
        val second = row("Fir", 2).copy(clickable = true, top = 80, bottom = 140, listRow = ListRow(1, 3))
        val third = row("Hazel", 3).copy(clickable = true, top = 140, bottom = 200, listRow = ListRow(2, 3))
        val page = screen(row("Discover", 4), first, second, third)
        val pause = row("Pause", 5).copy(clickable = true)
        val detail = screen(row(second.label), pause)
        for (goal in listOf("Play the second one", "Play the 2nd track", "Reproduce el segundo",
            "Joue le deuxième", "Spiel das zweite ab", "播放第二个", "第2曲を再生")) {
            val task = AgentProgress(goal)
            assertFalse(goal, task.canTap(page, first))
            assertFalse(goal, task.canTap(page, third))
            assertTrue(goal, task.canTap(page, second))
            assertTrue(goal, task.playbackChoice(page, second))
            assertFalse(goal, task.selectedResult(page, screen(row(first.label), pause), second))
            assertTrue(goal, task.selectedResult(page, detail, second))
            assertFalse(goal, task.allObserved)
            assertFalse(goal, task.canTap(page, second))
            assertTrue(goal, task.hasRequestedTitle(detail))
            assertFalse(goal, task.hasRequestedTitle(screen(row(first.label), pause)))
            task.transitioned(second, pause.label, playback = true)
            assertTrue(goal, task.allObserved)
        }
        val noOrder = second.copy(listRow = null)
        for (bad in listOf(screen(noOrder), screen(second, third), screen(first, noOrder, third),
            screen(first, second.copy(top = 25)), screen(first.copy(label = "Fir"), second),
            screen(first, second.copy(node = second.node.copy(path = "1.2"))),
            screen(first, second, third.copy(listRow = ListRow(1, 3))),
            screen(first, second.copy(listRow = ListRow(1, 4))))) {
            assertNull(bad.orderedItem(2))
        }
        assertEquals(2, AgentProgress("Play the second one").visiblePosition)
        assertNull(AgentProgress("Play the second song in Orchard").visiblePosition)
        assertNull(AgentProgress("Search for cedar and play the second result").visiblePosition)
        assertNull(AgentProgress("Play the song").visiblePosition)
        assertNull("Play the song".playbackPosition())
        assertFalse(AgentProgress("Play the fourth entry").canTap(page, third))
        val ambiguous = AgentProgress("Play the first or second item")
        assertFalse(ambiguous.canTap(page, first))
        assertFalse(ambiguous.canTap(page, second))
    }

    @Test fun anOrderedRowStillRequiresAUniqueSafeTarget() {
        val first = row("Hawthorn").copy(clickable = true, top = 10, bottom = 80, listRow = ListRow(0, 2))
        val second = row("Sage", 2).copy(clickable = true, top = 80, bottom = 140, listRow = ListRow(1, 2),
            caption = ControlNode("0.2.0", 3, "Text", "example:id/title", null))
        val goal = "Abre el segundo resultado"
        fun decision(candidate: ControlTarget): Decision? {
            val page = screen(first, candidate)
            val task = AgentProgress(goal)
            val tap = task.localItem(page) ?: return null
            return page.bindTarget(tap, goal, null, emptyList(), task, false)?.decision
        }
        assertEquals(Decision.DIRECT, decision(second))
        assertNull(decision(second.copy(label = first.label)))
        assertNull(decision(second.copy(listRow = ListRow(0, 2))))
        assertEquals(Decision.MANUAL, decision(second.copy(label = "Enviar")))
        assertEquals(Decision.REVIEW, decision(second.copy(hasDetails = true)))
        assertEquals(Decision.MANUAL, decision(second.copy(clickAction = "Archive")))
    }

    @Test fun aListReferenceCannotUseModelIdsOrBorrowTheNameOfAnApp() {
        val first = row("Sequoia").copy(clickable = true, top = 20, bottom = 80, listRow = ListRow(0, 2))
        val second = row("Fir", 2).copy(clickable = true, top = 80, bottom = 140, listRow = ListRow(1, 2))
        val list = screen(row("Discover", 4), first, second)
        val detail = screen(row("Fir"))
        val selected = screen(row("Discover", 4), first, second.copy(selected = true))
        val openRow = AgentProgress("Open the second result")
        openRow.selectedResult(list, selected, second)
        assertFalse(openRow.allObserved)
        assertFalse(openRow.canFinish(selected, second.label))
        for (request in listOf("Open the second result", "Tap the 2nd one", "打开第二个结果",
            "Abre el segundo resultado", "Ouvre le deuxième élément")) {
            val task = AgentProgress(request)
            assertEquals(request, 2, task.visiblePosition)
            assertEquals(request, AgentAction.Tap(3), task.localItem(list))
            assertFalse(request, task.canTap(list, first))
            assertTrue(request, task.canTap(list, second))
            assertFalse(task.canFinish(list, second.label))
            task.selectedResult(list, screen(row("Unrelated")), second)
            assertFalse(task.allObserved)
            task.selectedResult(list, detail, second)
            assertTrue(task.canFinish(detail, second.label))
            assertFalse(task.canFinish(detail, first.label))
        }
        for (goal in listOf("Open First Bank", "What is the second result?", "Don't open the first one",
            "Open the first file in Atlas", "Find the second result and open it", "Open another one"))
            assertNull(goal, AgentProgress(goal).localItem(list))
        val point = AgentProgress("Point to the second row")
        assertFalse(point.canTap(list, second))
        assertTrue(point.canPointAt(list, second))
        assertFalse(point.canPointAt(list, first))
        assertFalse(point.canLocateApp("Second"))
        assertNull(point.localItem(screen(second, row("Middle"))))
    }

    @Test fun anOrdinalCanReferToTheResultOfARequestedSearch() {
        val goal = "Search for cedar and play the second result"
        val first = row("Cedar grove").copy(clickable = true, top = 20, bottom = 80, listRow = ListRow(0, 2))
        val second = row("Cedar walk", 2).copy(clickable = true, top = 80, bottom = 140, listRow = ListRow(1, 2))
        val results = screen(row("Search results for cedar", 3), first, second)
        val task = AgentProgress(goal)
        task.results(PendingSearch("dev.example", "cedar"), results)
        assertFalse(task.canTap(results, first))
        assertTrue(task.canTap(results, second))
        assertTrue(task.playbackChoice(results, second))
        val play = row("Play", 5).copy(clickable = true)
        val detail = screen(row(second.label), play)
        assertFalse(task.selectedResult(results, screen(row(first.label), play), first))
        assertTrue(task.selectedResult(results, detail, second))
        assertTrue(task.canTap(detail, play))
        assertFalse(task.canTap(screen(row(first.label), play), play))
        task.transitioned(play, "Pause")
        assertTrue(task.allObserved)
    }

    @Test fun aDescriptionAfterMovementNeedsTheRequestedScrollBeforeTheAnswer() {
        val list = row("Inbox").copy(scrollActions = mapOf(ScrollDirection.DOWN to 1, ScrollDirection.UP to 2))
        val page = screen(list)
        val move = AgentAction.Scroll(ScrollDirection.DOWN, 1)
        for (goal in listOf("Describe the labels after you scroll down", "Tell me the next heading after a scroll down")) {
            val task = AgentProgress(goal)
            assertFalse(goal, task.adviceOnly(move, page))
            assertFalse(task.acceptsButton(page, list, hold = false))
            assertFalse(task.acceptsGesture(page, move.copy(direction = ScrollDirection.UP)))
            assertFalse(task.canAnswer("The heading is blue.", false))
            task.changed(move, page, "Changed")
            assertTrue(task.canAnswer("The heading is blue.", true))
            assertTrue(task.adviceOnly(move, page))
        }
        for (goal in listOf("Explain what happens after you scroll", "Read 'after a scroll'", "Tell me how to scroll down",
            "Describe the list without a scroll", "Read the text after I scroll", "Describe the scroll indicator")) {
            assertTrue(goal, AgentProgress(goal).adviceOnly(move, page))
        }
    }

    @Test fun aScrollUntilNeedsTheUniqueNamedRowOnTheFreshScreen() {
        val list = row("Inbox").copy(scrollActions = mapOf(ScrollDirection.DOWN to 1))
        val initial = screen(list, row("Beginning", 2))
        val next = screen(list, row("Inbox down", 2))
        val found = screen(list, row("Birch", 2))
        val scroll = AgentAction.Scroll(ScrollDirection.DOWN, 1)
        for (goal in listOf("Scroll down until Birch", "Scroll until Birch", "Scroll down to Birch",
            "Scroll down until you see Birch",
            "向下滚动直到“Birch”", "Desplázate hacia abajo hasta “Birch”", "「Birch」まで下にスクロール")) {
            val task = AgentProgress(goal)
            assertTrue(goal, task.acceptsGesture(initial, scroll))
            task.changed(scroll, initial, "Moved")
            task.observe(next)
            assertFalse(goal, task.canFinish(next, "Inbox down"))
            assertFalse(goal, task.acceptsGesture(next, scroll.copy(direction = ScrollDirection.UP)))
            task.changed(scroll, next, "Moved")
            task.observe(found)
            assertTrue(goal, task.canFinish(found, "Birch"))
            assertFalse(goal, task.canFinish(found, "Inbox"))
            assertFalse(goal, task.canFinish(next, "Birch"))
            assertFalse(goal, task.canFinish(screen(list, row("Birch", 2), row("Birch", 3)), "Birch"))
        }
    }

    @Test fun aScrollLabelCanNameAnOperationWithoutRequestingIt() {
        val task = AgentProgress("Scroll to Play")
        val play = row("Play").copy(clickable = true)
        val page = screen(play)
        task.observe(page)
        assertFalse(task.acceptsButton(page, play, hold = false))
        assertTrue(task.scrollEvidence(page, "Play"))
        assertTrue(task.canFinish(page, "Play"))
        val down = AgentAction.Scroll(ScrollDirection.DOWN, 1)
        assertFalse(AgentProgress("Scroll down until").acceptsGesture(page, down))
    }

    @Test fun anUntilLabelCanBeAButtonButCannotAuthorizeAClickOrSurviveAWindowChange() {
        val goal = "Scroll down until Birch"
        val task = AgentProgress(goal)
        val target = row("Birch").copy(clickable = true)
        val page = screen(target)
        task.observe(page)
        assertTrue(task.scrollEvidence(page, target.label))
        assertFalse(task.acceptsGesture(page, AgentAction.Scroll(ScrollDirection.DOWN, null)))
        assertFalse(task.acceptsButton(page, target, hold = false))
        assertFalse(task.scrollEvidence(page.source.copy(windowId = 8).forAgent("Atlas"), target.label))
        assertFalse(task.scrollEvidence(page.source.copy(needsUser = true).forAgent("Atlas"), target.label))
        assertFalse(task.scrollEvidence(screen(target.copy(available = false)), target.label))
        assertFalse(task.scrollEvidence(screen(target.copy(editor = true)), target.label))
        val more = AgentProgress("$goal then tap Birch")
        assertFalse(more.acceptsButton(page, target, hold = false))
        more.observe(page)
        assertFalse(more.scrollEvidence(page, target.label))
        assertTrue(more.acceptsButton(page, target, hold = false))
    }

    @Test fun supportedScrollDirectionsAreBoundAcrossLanguages() {
        val page = screen(row("List").copy(scrollActions = mapOf(ScrollDirection.DOWN to 1, ScrollDirection.UP to 2)))
        val down = AgentAction.Scroll(ScrollDirection.DOWN, 1)
        for (goal in listOf("向下滑动", "Desplázate hacia abajo", "Défile vers le bas",
            "Scrolle nach unten", "下にスクロール", "Scroll down")) {
            val task = AgentProgress(goal)
            assertTrue(goal, task.requestedMovement)
            assertFalse(goal, task.acceptsGesture(page, down.copy(direction = ScrollDirection.UP)))
            assertFalse(goal, task.acceptsGesture(page, AgentAction.Swipe(ScrollDirection.DOWN)))
            assertTrue(goal, task.acceptsGesture(page, down))
            task.changed(down, page, "Moved")
            assertTrue(goal, task.allObserved)
        }
    }

    @Test fun aCountedScrollNeedsEveryMovement() {
        val page = screen(row("List").copy(scrollActions = mapOf(ScrollDirection.DOWN to 1)))
        val down = AgentAction.Scroll(ScrollDirection.DOWN, 1)
        val task = AgentProgress("Scroll down twice")
        task.changed(down, page, "Moved")
        assertFalse(task.allObserved)
        task.changed(down, page, "Moved")
        assertTrue(task.allObserved)
    }

    @Test fun scopeAndGestureMustBothMatchTheCurrentClause() {
        val list = row("History").copy(scrollActions = mapOf(ScrollDirection.DOWN to 1))
        val orders = row("Order history", 2).copy(scrollActions = list.scrollActions)
        val page = screen(list, orders)
        val scope = AgentProgress("Scroll down in Order history then swipe left on History")
        val right = AgentAction.Scroll(ScrollDirection.DOWN, 2)
        assertFalse(scope.acceptsGesture(page, right.copy(id = 1)))
        assertFalse(scope.acceptsGesture(page, right.copy(id = null)))
        assertFalse(scope.acceptsGesture(page, right.copy(direction = ScrollDirection.UP)))
        assertFalse(scope.acceptsGesture(screen(list, orders, orders), right))
        assertTrue(scope.acceptsGesture(page, right))
        scope.changed(right.copy(id = 1), page, "Moved")
        assertFalse(scope.acceptsGesture(page, AgentAction.Swipe(ScrollDirection.LEFT, 1)))
        scope.changed(right, page, "Moved")
        assertTrue(scope.acceptsGesture(page, AgentAction.Swipe(ScrollDirection.LEFT, 1)))
        assertFalse(scope.acceptsGesture(page, AgentAction.Swipe(ScrollDirection.RIGHT, 1)))
        assertFalse(scope.acceptsGesture(page, AgentAction.Swipe(ScrollDirection.LEFT)))
        assertTrue(AgentProgress("Find a hidden receipt").acceptsGesture(page, right))
    }

    @Test fun fullLabelsDistinguishTwoControlsUsingTheSameVerb() {
        val short = row("Mark").copy(clickable = true, longClickable = true)
        val full = row("Mark all", 2).copy(clickable = true, longClickable = true)
        val page = screen(short, full)
        val goal = AgentProgress("Long press “Mark all”")
        assertFalse(goal.acceptsButton(page, short, hold = true))
        assertFalse(goal.acceptsButton(page, full, hold = false))
        assertTrue(goal.acceptsButton(page, full, hold = true))
        assertFalse(goal.acceptsButton(screen(short, full, full), full, hold = true))
        val start = AgentProgress("Start the countdown")
        val timer = row("Start countdown").copy(clickable = true)
        val alarm = row("Start alarm", 2).copy(clickable = true)
        assertTrue(start.acceptsButton(screen(timer, alarm), timer, hold = false))
        assertFalse(start.acceptsButton(screen(timer, alarm), alarm, hold = false))
        assertFalse(start.acceptsButton(screen(alarm), alarm, hold = false))
        val generic = row("Start").copy(clickable = true)
        assertFalse(start.acceptsButton(screen(generic), generic, hold = false))
        assertTrue(start.acceptsButton(screen(generic, row("Countdown", 2)), generic, hold = false))
        assertTrue(AgentProgress("Start it").acceptsButton(screen(generic), generic, hold = false))
    }

    @Test fun missingLabelsAndNamedSurfacesCannotSilentlyShrink() {
        val folder = row("Folder").copy(clickable = true, scrollActions = mapOf(ScrollDirection.DOWN to 1))
        val tab = row("Labels", 2).copy(clickable = true, scrollActions = folder.scrollActions)
        val page = screen(folder, tab)
        for (goal in listOf("Tap Folder notes", "Tap \"Folder notes\"", "Tap an absent control")) {
            assertFalse(goal, AgentProgress(goal).acceptsButton(page, folder, hold = false))
        }
        val scroll = AgentAction.Scroll(ScrollDirection.DOWN, 1)
        for (goal in listOf("Scroll down in Folder notes", "Scroll Labels down", "Scroll down in Labels")) {
            assertFalse(goal, AgentProgress(goal).acceptsGesture(page, scroll))
        }
        for (goal in listOf("Scroll the Folder down", "Scroll down in Folder", "Scroll down in \"Folder\"")) {
            assertTrue(goal, AgentProgress(goal).acceptsGesture(page, scroll))
        }
    }

    @Test fun heldAndTappedButtonsUseTheSameLabelForValidationAndCredit() {
        val item = row("Archive").copy(clickable = true, longClickable = true)
        val page = screen(item)
        for (goal in listOf("Long-press Archive", "Press and hold Archive", "Hold the Archive button", "长按“Archive”")) {
            val task = AgentProgress(goal)
            assertFalse(goal, task.acceptsButton(page, item, hold = false))
            assertTrue(goal, task.acceptsButton(page, item, hold = true))
            task.changed(AgentAction.Tap(1), page, "tap")
            assertFalse(goal, task.allObserved)
            task.changed(AgentAction.Hold(1), page, "hold")
            assertTrue(goal, task.allObserved)
        }
        val press = AgentProgress("Tap on the Archive button.")
        assertTrue(press.acceptsButton(page, item, hold = false))
        assertFalse(press.acceptsButton(page, item, hold = true))
    }

    @Test fun gesturesOnlyDischargeTheRequestedControlAndDirection() {
        val task = AgentProgress("Swipe up, move Draft to Folder, then hold Folder")
        val page = screen(row("Draft"), row("Folder", 2).copy(longClickable = true))
        fun attempt(action: AgentAction) = task.changed(action, page, "gesture")
        attempt(AgentAction.Swipe(ScrollDirection.DOWN))
        assertTrue(checkNotNull(task.summary()).startsWith("Pending: Swipe up"))
        attempt(AgentAction.Swipe(ScrollDirection.UP))
        attempt(AgentAction.Tap(1))
        attempt(AgentAction.Drag(2, 1))
        assertTrue(checkNotNull(task.summary()).contains("Pending: move Draft"))
        attempt(AgentAction.Drag(1, 2))
        attempt(AgentAction.Hold(1))
        assertFalse(task.allObserved)
        attempt(AgentAction.Hold(2))
        assertTrue(task.allObserved)
    }

    @Test fun aVisibleWordCannotStandInForAnUnperformedSearch() {
        val page = screen(row("Utah"))
        assertFalse(AgentProgress("Search Atlas for Utah").canFinish(page, "Utah"))
        assertFalse(AgentProgress("Search for Utah then search for Utah").canFinish(page, "Utah"))
        assertFalse(AgentProgress("Please search for Utah").canFinish(page, "Utah"))
        assertTrue(AgentProgress("Locate Utah").canFinish(page, "Utah"))
    }

    @Test fun aZeroResultSearchRemainsUnverifiedAndCanRecover() {
        val task = AgentProgress("Search Atlas for alder")
        val search = PendingSearch("dev.example", "alder")
        val empty = screen(row("No results for alder"))
        task.results(search, empty)
        assertTrue(checkNotNull(task.summary()).contains("no matching results"))
        assertFalse(task.canFinish(empty, "No results for alder"))
        val found = screen(row("Search results for alder"), row("Alder forest", 2))
        task.results(search, found)
        assertTrue(task.canFinish(found, "Alder forest"))
    }

    @Test fun aChangingCounterCannotAuthorizeTheSameOperationAgain() {
        val journal = AgentJournal()
        val play = row("Play").copy(clickable = true)
        val before = screen(play, row("A", 2))
        val after = screen(row("B", 2), play.copy(node = play.node.copy(path = "0.2")))
        assertTrue(journal.begin(before, AgentAction.Tap(1)))
        assertFalse(journal.begin(after, AgentAction.Tap(2)))
        journal.notDispatched(before, AgentAction.Tap(1))
        assertTrue(journal.begin(after, AgentAction.Tap(2)))
        val type = AgentAction.Type(1, "alder", submit = true)
        val input = row("Search").copy(editor = true, editable = true)
        assertTrue(journal.begin(screen(input), type))
        assertFalse(journal.begin(screen(input, row("Loading", 2)), type.copy(submit = false)))
        val search = AgentAction.AppSearch("Atlas", "alder")
        assertTrue(journal.begin(null, search))
        assertFalse(journal.begin(after, search))
        assertFalse(journal.begin(after, search.copy(resultsOnly = true)))
        assertTrue(journal.begin(after, search.copy(query = "maple")))
        val web = AgentAction.Search(WebSearch(SearchSite.GOOGLE, "alder"))
        assertTrue(journal.begin(null, web))
        assertFalse(journal.begin(after, web.copy(resultsOnly = true)))
        assertTrue(journal.begin(after, web.copy(browser = true)))
    }

    @Test fun aRebuiltControlRequiresUniqueNativeIdentityAndPosition() {
        val node = ControlNode("0.1", 12, "Button", "player:id/main", null)
        val play = row("Play").copy(node = node, clickable = true, left = 50, right = 200)
        val pause = play.copy(label = "Pause", node = node.copy(path = "0.2", source = 15), left = 30, right = 220)
        val tab = row("Clips", 3).copy(selected = true)
        val extra = row("Next", 4).copy(clickable = true)
        val before = screen(tab, play)
        val after = screen(tab, extra, pause)
        assertEquals(pause, after.controlTransition(before, play))
        assertEquals(play, before.controlTransition(after, pause))
        val journal = AgentJournal()
        assertTrue(journal.begin(before, AgentAction.Tap(2)))
        assertFalse(journal.begin(screen(tab, extra, pause.copy(label = "Play")), AgentAction.Tap(3)))
        assertTrue(journal.begin(after, AgentAction.Tap(3)))
        val duplicate = extra.copy(node = extra.node.copy(viewId = node.viewId))
        assertNull(after.controlTransition(screen(tab, play, duplicate), play))
        assertNull(after.controlTransition(screen(tab, play, extra.copy(label = "Pause")), play))
        val wrongControl = listOf(
            pause.copy(node = pause.node.copy(viewId = "other")),
            pause.copy(node = pause.node.copy(className = "View")),
            pause.copy(node = pause.node.copy(uniqueId = "other")),
            pause.copy(left = 250, right = 450)
        )
        for (wrong in wrongControl) assertNull(screen(tab, wrong).controlTransition(before, play))
        for (wrong in listOf(screen(tab, duplicate, pause), screen(tab, play, pause),
            screen(tab.copy(label = "Other"), pause), after.copy(source = after.source.copy(packageName = "other")))) {
            assertNull(wrong.controlTransition(before, play))
        }
    }

    @Test fun aTickerAloneIsNotProgressButAKeypadOutputOrNewControlIs() {
        val initial = screen(row("01:22"), row("Clips", 2))
        assertFalse(screen(row("01:23"), row("Clips", 2)).hasUpdate(initial))
        for (timer in listOf(row("Time 01:22").copy(draggable = true), row("Time 01:22").copy(clickable = true))) {
            assertFalse(screen(timer.copy(label = "Time 01:23")).hasUpdate(screen(timer)))
        }
        assertTrue(screen(row("01:23"), row("Clips", 2).copy(clickable = true)).hasUpdate(initial))
        assertTrue(screen(row("01:23"), row("Tracks", 2)).hasUpdate(initial))
        assertTrue(screen(row("12")).hasUpdate(screen(row("2")), key = true))
    }

    @Test fun searchEditsCanKeepTheSameLength() {
        val input = row("Search").copy(editor = true)
        val before = screen(input).source.copy(editorSizes = listOf(4), searchField = SearchField(input.node, "blue"))
        assertFalse(before.copy(searchField = SearchField(input.node, "blue")).editedSince(before))
        assertTrue(before.copy(searchField = SearchField(input.node, "gold")).editedSince(before))
        assertTrue(before.copy(editorSizes = listOf(6)).editedSince(before))
        assertFalse(screen(row("Result")).source.editedSince(before))
    }
}

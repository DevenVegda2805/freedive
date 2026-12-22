package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NamedTargetTest {
    private fun tab(name: String, i: Int, selected: Boolean = false) = ControlTarget(
        name, ControlNode("0.2.$i", i, "android.widget.FrameLayout", "demo:id/tab_menu_$name".lowercase().replace(' ', '_'), null),
        i * 100, 500, (i + 1) * 100, 600, clickable = !selected, selected = selected
    )

    private fun screen(vararg rows: ControlTarget) = ControlScreen("demo.app", 4, rows.toList()).forAgent("Clock")

    private val timer = tab("Timer", 1, selected = true)
    private val alarm = tab("Alarm", 2)
    private val stopwatch = tab("Stopwatch", 3)

    @Test fun onlyAnExactSafeTapOnOneUnselectedNativeTabCanSkipInference() {
        fun choose(goal: String, candidate: ControlTarget = alarm, extra: ControlTarget? = null): AgentAction? {
            val tabs = listOf(timer, candidate, stopwatch)
            val source = ControlScreen("demo.app", 4, tabs + listOfNotNull(extra),
                tabRows = listOf(tabs.map { it.node }))
            return AgentProgress(goal).localTab(source.forAgent("Clock"))
        }
        assertEquals(AgentAction.Tap(2, finishOnSelection = true), choose("Tap Alarm"))
        assertNull(AgentProgress("Tap Alarm").localTab(screen(timer, alarm, stopwatch)))
        assertNull(choose("Tap Alarm", extra = alarm.copy(node = alarm.node.copy(path = "0.4.1"))))
        assertNull(choose("Tap Alarm", extra = tab("Notes", 5).copy(editor = true)))
        assertNull(choose("Tap Alarm", alarm.copy(available = false)))
        assertNull(choose("Tap Alarm", alarm.copy(clickAction = "Pay")))
        assertNull(choose("Tap Alarm", alarm.copy(node = alarm.node.copy(viewId = "demo:id/tab_purchase"))))
        assertNull(choose("Tap Send", tab("Send", 2)))
        for (goal in listOf("Tap Alarm then start it", "Tap Alarm in Music", "Hold Alarm", "Tap Timer",
            "Is it safe to tap Alarm?", "Find Alarm", "Tap it")) assertNull(goal, choose(goal))
    }

    @Test fun aKeyboardResizeCannotConcealAnEditOrFocusChange() {
        val field = timer.copy(editor = true, editorFocused = true, selected = false)
        val before = screen(field).source.copy(editorSizes = listOf(3), searchField = SearchField(field.node, "oak"))
        val moved = before.copy(targets = listOf(field.copy(top = 200, bottom = 300)))
        assertTrue(before.sameEditors(moved))
        assertFalse(before.sameEditors(moved.copy(searchField = SearchField(field.node, "elm"))))
        assertFalse(before.sameEditors(moved.copy(targets = listOf(field.copy(editorFocused = false)))))
        assertFalse(before.sameEditors(moved.copy(editorSizes = listOf(4))))
        assertFalse(before.sameEditors(moved.copy(windowId = 5)))
        assertFalse(before.sameEditors(moved.copy(needsUser = true)))
    }

    @Test fun selectedContainersCanRepeatTheirNameOnAnInertTextChildOnly() {
        val button = stopwatch.copy(node = stopwatch.node.copy(viewId = null))
        val selected = button.copy(selected = true, clickable = false)
        val caption = selected.copy(
            node = ControlNode("${button.node.path}.0", 31, "android.widget.TextView", "android:id/text1", null),
            left = selected.left + 5, right = selected.right - 5
        )
        val before = screen(button, caption.copy(selected = false))
        fun confirms(vararg targets: ControlTarget) =
            screen(*targets).confirmsSelection(before, button, "Select Stopwatch")
        assertTrue(confirms(selected, caption))
        assertFalse(confirms(selected, caption.copy(clickable = true)))
        assertFalse(confirms(selected, caption.copy(checked = true)))
        assertFalse(confirms(selected, caption.copy(left = selected.left - 1)))
        assertFalse(confirms(selected, caption.copy(node = caption.node.copy(path = "0.2.4"))))
        assertFalse(confirms(selected, caption, alarm.copy(label = button.label)))
        assertFalse(confirms(selected.copy(available = false), caption))
        assertFalse(confirms(selected.copy(node = selected.node.copy(source = 459)), caption))
    }

    @Test fun aReferenceUsesFreshNativeTabIdentityAndASeparateSelectionCheck() {
        val before = screen(timer, alarm, stopwatch)
        val reference = PointedControl(before, alarm, null)
        val goal = "Now open it"
        val progress = AgentProgress(goal)
        assertTrue(progress.bindReference(before, reference))
        assertTrue(progress.acceptsButton(before, alarm, false))
        assertFalse(progress.acceptsButton(before, stopwatch, false))
        assertFalse(progress.acceptsButton(before, alarm, true))
        val target = before.bindTarget(AgentAction.Tap(2), goal, null, emptyList(), progress, true)
        assertEquals(Decision.DIRECT, target?.decision)
        assertTrue(target?.exactLayout == true)
        val selected = screen(tab("Timer", 1), tab("Alarm", 2, true), stopwatch)
        assertTrue(selected.confirmsReferencedTab(before, alarm))
        assertFalse(before.confirmsReferencedTab(before, alarm))
        assertFalse(screen(timer, tab("Alarm", 2, true), stopwatch).confirmsReferencedTab(before, alarm))
        assertFalse(progress.refersTo(selected, alarm))
        assertFalse(AgentProgress("Which one?").bindReference(before, reference))
    }

    @Test fun aLocationRequestNeedsTheNamedTabInTheRightApp() {
        val directory = "Blue Sky"
        val forecast = "Daily Forecast"
        val other = screen(timer, tab(forecast, 2)).source.forAgent(directory)
        val selected = screen(timer.copy(selected = false, clickable = true), tab(forecast, 2, true)).source.forAgent(directory)
        for (goal in listOf("I want to see Daily Forecast in Blue Sky", "Switch Blue Sky to Daily Forecast",
            "Bring up Blue Sky and display Daily Forecast", "Start Blue Sky on the Daily Forecast tab")) {
            val task = AgentProgress(goal)
            val launch = task.checkedLaunch(AgentAction.Open(directory, launchOnly = true))
            assertEquals(goal, AgentAction.Open(directory, forecast), launch)
            task.arrived(launch, directory, other)
            assertFalse(goal, task.canFinish(other, forecast))
            assertFalse(goal, task.canFinish(other, timer.label))
            task.observe(selected)
            assertTrue(goal, task.canFinish(selected, forecast))
            assertFalse(goal, task.canFinish(other, forecast))
            assertFalse(goal, task.canFinish(selected.copy(app = "Another app"), forecast))
        }
    }

    @Test fun navigationCannotSatisfyAnOperationOrAnUnrelatedSetting() {
        val selected = screen(timer, stopwatch)
        assertTrue(AgentProgress("Can I switch Clock to Timer?").adviceOnly(AgentAction.Open("Clock")))
        for (goal in listOf("Start playback on the Timer tab", "Switch the alarm to Timer mode",
            "Start Clock on the Timer tab and start it", "Display Timer in Clock and set it to five")) {
            val task = AgentProgress(goal)
            task.arrived(AgentAction.Open("Clock"), "Clock", selected)
            assertFalse(goal, task.canFinish(selected, "Timer"))
        }
    }

    @Test fun appResolutionAcceptsActualLauncherLabelsAndRefusesAmbiguity() {
        val app = LaunchableApp("Été+", "example.reader", "Start", 2, 8, 45)
        assertEquals(app, listOf(app).uniqueApp("été+"))
        assertNull(listOf(app).uniqueApp("Été"))
        assertNull(listOf(app, app.copy(packageName = "another.reader")).uniqueApp("Été+"))
    }

    @Test fun pointingUsesTheWholeDrawerAndRejectsAmbiguousOrUnavailableIcons() {
        val icon = tab("Marigold", 68).copy(longClickable = true)
        val rows = (0..67).map { tab("Orchid $it", it).copy(longClickable = true) }
        val labels = setOf("Orchid 66", "Marigold")
        val page = ControlScreen("launcher", 4, rows + icon)
        assertEquals(icon, page.launcherIcon("marigold", labels))
        assertNull(page.launcherIcon("Mary", labels))
        assertNull(page.copy(targets = listOf(icon)).launcherIcon("Marigold", labels))
        assertNull(page.copy(targets = page.targets + tab("Marigold", 69)).launcherIcon("Marigold", labels))
        assertNull(page.copy(targets = rows + icon.copy(available = false)).launcherIcon("Marigold", labels))
        assertNull(page.copy(needsUser = true).launcherIcon("Marigold", labels))
    }

    @Test fun aDrawerListMustContainSeveralKnownIconsAndNoQuery() {
        val list = ControlTarget("", ControlNode("0.2", 10, "List", null, null), 0, 0, 500, 900,
            scrollActions = mapOf(ScrollDirection.DOWN to 1))
        val page = ControlScreen("launcher", 1, listOf(list, tab("Lily", 0).copy(longClickable = true),
            tab("Rose", 1).copy(longClickable = true)))
        val apps = setOf("Lily", "Rose")
        assertEquals(list, page.launcherList(apps))
        assertNull(page.launcherList(setOf("Lily")))
        assertNull(page.copy(editorSizes = listOf(1)).launcherList(apps))
        val outer = list.copy(node = list.node.copy(path = "0"))
        assertNull(page.copy(targets = page.targets + outer).launcherList(apps))
    }

    @Test fun minimalRealtimeReasoningDependsOnlyOnProviderAndModel() {
        val provider = ModelProvider.OPENAI
        assertTrue(minimalRealtimeReasoning(provider, "gpt-realtime-2"))
        assertTrue(minimalRealtimeReasoning(provider, "gpt-realtime-2.1"))
        assertTrue(minimalRealtimeReasoning(provider, "gpt-realtime-2-2026-01-09"))
        assertFalse(minimalRealtimeReasoning(provider, "gpt-realtime"))
        assertFalse(minimalRealtimeReasoning(ModelProvider.CUSTOM, "gpt-realtime-2"))
    }

    @Test fun preparedRepliesAreOnlyForTheOriginalGoalWithoutScreenContext() {
        val step = PreparedStep("Blue Sky then the forecast")
        val turn = AgentTurn("Blue Sky then the forecast", null, emptyList(), emptyList())
        assertEquals(turn, step.turn)
        val modelReply = PlannerResult(action = AgentAction.Open("Blue Sky", "Forecast"))
        step.result = modelReply
        for (other in listOf(
            turn.copy(goal = "Blue Sky then the forecast tomorrow"),
            turn.copy(goal = turn.goal.lowercase()),
            turn.copy(screen = screen(timer)),
            turn.copy(frame = ScreenFrame(screen(timer).source, "an image", 0)),
            turn.copy(applications = listOf("Blue Sky")),
            turn.copy(history = listOf("Opened Blue Sky")),
            turn.copy(feedback = "Retry"),
            turn.copy(checkNumber = true),
            turn.copy(progressed = true),
            turn.copy(standalone = true)
        )) assertNull(step.take(other))
        assertEquals(modelReply, step.take(turn))
        assertNull(step.take(turn))
    }

    @Test fun aPreparedTurnCanReturnAnyModelDecisionWithoutLocallyPredictingAnAction() {
        for ((goal, action) in listOf(
            "an analogy for gravity" to AgentAction.Answer("Imagine a curved path."),
            "那是什么" to AgentAction.Inspect,
            "Open Clock then show me the timer" to AgentAction.Blocked()
        )) {
            val step = PreparedStep(goal)
            assertNull(step.result)
            step.result = PlannerResult(action = action)
            assertEquals(action, step.take(AgentTurn(goal, null, emptyList(), emptyList()))?.action)
        }
    }

    @Test fun cancellingSpeechDiscardsEvenALateReply() {
        val step = PreparedStep("Open Clock then show me the timer")
        val state = ListeningState(null, prepared = step)
        state.cancel()
        step.result = PlannerResult(action = AgentAction.Open("Clock", "timer"))
        assertNull(step.take(step.turn))
    }

    @Test fun theModelSuppliesTheOperationAndBothLabelsMustMatch() {
        val other = screen(timer, tab("Daily Forecast", 2)).source.forAgent("Blue Sky")
        val goal = "En Blue Sky, Daily Forecast por favor"
        assertEquals(AgentAction.Tap(2, true), other.namedTarget(goal, "Daily Forecast"))
        assertEquals(AgentAction.Point(2), other.namedTarget(goal, "Daily Forecast", point = true))
        assertNull(other.namedTarget(goal, "Timer"))
        assertNull(other.namedTarget("Open Daily Forecast", "Daily Forecast"))
    }

    @Test fun aHintNeedsOneAvailableTabInTheNamedAppAndNoOtherOperation() {
        val forecast = tab("Forecast", 2)
        fun page(vararg extra: ControlTarget) = screen(timer, forecast, *extra).source.forAgent("Blue Sky")
        val goal = "I need the local forecast in the Blue Sky app"
        assertTrue(AgentProgress(goal).canSuggestTab())
        assertEquals(2, page().possibleTab(goal))
        assertNull(page(tab("Forecast", 4)).possibleTab(goal))
        assertNull(page(tab("Local", 3)).possibleTab(goal))
        assertNull(page().possibleTab("Forecast in another app"))
        assertNull(page().possibleTab("Timer in Blue Sky"))
        assertNull(screen(timer).possibleTab("Timer in Clock"))
        for (other in listOf("What is the forecast in Blue Sky?", "Start a timer in Blue Sky",
            "Search for forecast in Blue Sky", "I need forecast in Blue Sky then open Clock")) {
            assertFalse(other, AgentProgress(other).canSuggestTab())
        }
    }

    @Test fun pointingPrefersAControlOverItsCaptionAndNeverTaps() {
        val caption = timer.copy(node = timer.node.copy(className = "android.widget.TextView", viewId = null))
        val ui = screen(caption, timer, alarm)
        val goal = "Where is the timer in Clock"
        assertEquals(AgentAction.Point(2), ui.namedTarget(goal, "Timer", point = true))
        assertNull(screen(caption).namedTarget(goal, "Timer", point = true))
        assertNull(ui.namedTarget(goal, "Alarm", point = true))
    }

    @Test fun launchCanVerifyAnAlreadySelectedTabBesideAHeadingWithTheSameText() {
        val title = timer.copy(node = ControlNode("0.1", 90, "android.widget.TextView", null, null),
            selected = false, top = 0, bottom = 40)
        val current = screen(title, timer, alarm)
        val goal = "Open Clock then show me the Timer tab"
        val open = AgentAction.Open("Clock", "Timer")
        val step = checkNotNull(current.namedTarget(goal, "Timer"))
        assertTrue(current.settledLaunchTarget(current.source, goal, open, step))
        assertFalse(current.settledLaunchTarget(null, goal, open, step))
        for (other in listOf(
            screen(title, timer.copy(node = timer.node.copy(source = 77)), alarm).source,
            screen(title, timer.copy(top = 501), alarm).source,
            screen(title.copy(clickable = true), timer, alarm).source,
            screen(title, timer.copy(selected = false), alarm.copy(selected = true)).source,
            current.source.copy(editorSizes = listOf(1)),
            current.source.copy(windowId = 5),
            current.source.copy(needsUser = true)
        )) assertFalse(current.settledLaunchTarget(other, goal, open, step))
    }

    @Test fun aNamedTabCanSurviveABlinkButStillNeedsTheSameControlAndWindow() {
        val goal = "Open Clock then show me the Alarm tab"
        val clock = ControlTarget("05", ControlNode("0.0", 8, "Text", null, null), 0, 0, 100, 50)
        val tabs = listOf(timer, alarm, stopwatch)
        val shown = ControlScreen("demo.app", 4, listOf(clock) + tabs, tabRows = listOf(tabs.map { it.node }))
        val hidden = shown.copy(targets = tabs)
        fun resolve(page: ControlScreen, fresh: ControlScreen, request: String = goal) =
            page.forAgent("Clock").let { it.tabAfterBlink(fresh, it.items.single { row -> row.target == alarm }, request) }
        assertEquals(hidden.forAgent("Clock"), resolve(shown, hidden))
        assertEquals(shown.forAgent("Clock"), resolve(hidden, shown))
        val ticking = shown.copy(targets = listOf(clock.copy(label = "06")) + tabs)
        assertEquals(ticking.forAgent("Clock"), resolve(shown, ticking))
        assertNull(resolve(shown, shown.copy(targets = listOf(clock.copy(label = " alarm ")) + tabs)))
        assertNull(resolve(shown, ticking.copy(targets = ticking.targets + alarm)))
        assertNull(resolve(shown, ticking.copy(targets = ticking.targets.map {
            if (it == alarm) it.copy(available = false) else it
        })))
        val near = clock.copy(left = alarm.left, right = alarm.right, top = alarm.top, bottom = alarm.bottom)
        assertNull(resolve(shown.copy(targets = listOf(near) + tabs),
            shown.copy(targets = listOf(near.copy(label = "06")) + tabs)))
        assertNull(resolve(shown, hidden, "Open Clock then show me the Timer tab"))
        assertNull(resolve(shown.copy(tabRows = emptyList()), hidden.copy(tabRows = emptyList())))
        assertNull(resolve(shown, hidden.copy(windowId = 5)))
        assertNull(resolve(shown, hidden.copy(editorSizes = listOf(1))))
        assertNull(resolve(shown, hidden.copy(targets = tabs + alarm)))
        for (other in listOf(alarm.copy(left = 33), alarm.copy(label = "Other"), alarm.copy(available = false))) {
            assertNull(resolve(shown, hidden.copy(targets = listOf(timer, other, stopwatch))))
        }
    }

    @Test fun aBlinkAndLayoutShiftMustKeepTheEntireTabCollection() {
        val time = ControlTarget("05", ControlNode("0.0", 8, "Text", null, null), 0, 0, 100, 50)
        val tabs = listOf(timer, alarm, stopwatch)
        val shown = ControlScreen("demo.app", 4, listOf(time) + tabs, tabRows = listOf(tabs.map { it.node }))
        val blank = time.copy(label = "", bottom = 52)
        val moved = tabs.map { it.copy(top = 508, bottom = 608) }
        val hidden = shown.copy(targets = listOf(blank) + moved)
        fun resolve(page: ControlScreen, fresh: ControlScreen) = page.forAgent("Clock").let {
            it.tabAfterBlink(fresh, it.items.single { row -> row.target.node == alarm.node }, "Show the Alarm tab in Clock")
        }
        assertEquals(hidden.forAgent("Clock"), resolve(shown, hidden))
        assertEquals(shown.forAgent("Clock"), resolve(hidden, shown))
        assertFalse(shown.hiddenReadout(hidden))
        assertFalse(shown.tabBlink(hidden, allowLayout = false))
        for (other in listOf(
            listOf(blank, moved[0], moved[1], moved[2].copy(checked = false)),
            listOf(blank, moved[0], moved[2], moved[1]),
            listOf(blank, moved[0], moved[1].copy(node = alarm.node.copy(source = 7)), moved[2]),
            listOf(blank.copy(label = "06")) + moved,
            listOf(blank.copy(clickable = true)) + moved,
            listOf(blank.copy(label = "Confirm")) + moved
        )) assertNull(resolve(shown, hidden.copy(targets = other)))
    }

    @Test fun aNamedPointerCanTrackAClippingSiblingButNoTapOrChangedTarget() {
        val goal = "Where is Stopwatch in Clock?"
        val page = screen(timer, alarm, stopwatch)
        val row = checkNotNull(page.item(3))
        val moved = stopwatch.copy(top = 552, bottom = 652)
        val clipped = alarm.copy(available = false)
        val fresh = screen(timer, clipped, moved).source
        val next = checkNotNull(page.repositionPoint(fresh, row, goal))
        assertEquals(moved, next.items.single { it.label == "Stopwatch" }.target)
        assertNull(page.afterLayout(fresh, row))
        assertNull(next.namedTarget(goal, "Stopwatch"))
        assertNull(page.repositionPoint(fresh.copy(windowId = 5), row, goal))
        assertNull(page.repositionPoint(fresh.copy(editorSizes = listOf(1)), row, goal))
        assertNull(page.repositionPoint(fresh, row, "Where is Stopwatch in Atlas?"))
        for (changed in listOf(moved.copy(available = false), moved.copy(selected = true),
            moved.copy(node = moved.node.copy(source = 49)), moved.copy(label = "Start"))) {
            assertNull(page.repositionPoint(screen(timer, clipped, changed).source, row, goal))
        }
        assertNull(page.repositionPoint(screen(timer, clipped.copy(label = "Stopwatch"), moved).source, row, goal))
        assertNull(page.repositionPoint(screen(alarm.copy(selected = true), timer, moved).source, row, goal))
    }

    @Test fun anUnfinishedTabBarCannotAuthorizeATap() {
        val goal = "Show me the Alarm tab in Clock"
        val loading = screen(timer, alarm, stopwatch.copy(available = false))
        assertTrue(loading.hasLoadingTabs("Alarm"))
        assertFalse(loading.hasLoadingTabs("Weather"))
        assertNull(loading.namedTarget(goal, "Alarm"))
        val ready = screen(timer, alarm, stopwatch)
        assertFalse(ready.hasLoadingTabs("Alarm"))
        assertTrue(loading.hasLoadingTabs())
        val row = checkNotNull(ready.item(2))
        assertTrue(ready.awaitingTabLayout(loading.source, row))
        val reported = ready.copy(source = ready.source.copy(tabRows = listOf(ready.source.targets.map { it.node })))
        assertTrue(reported.awaitingTabLayout(loading.source, row))
        val obscured = screen(timer, alarm.copy(available = false), stopwatch).source
        assertFalse(reported.awaitingTabLayout(obscured, row))
        assertFalse(ready.awaitingTabLayout(obscured, row, fromLaunch = true))
        assertTrue(reported.awaitingTabLayout(obscured, row, fromLaunch = true))
        assertNull(reported.afterLayout(obscured, row))
        assertFalse(reported.awaitingTabLayout(obscured.copy(editorSizes = listOf(1)), row, fromLaunch = true))
        assertFalse(reported.awaitingTabLayout(obscured.copy(windowId = 6), row, fromLaunch = true))
        val replaced = alarm.copy(node = alarm.node.copy(source = 33), available = false)
        assertFalse(reported.awaitingTabLayout(screen(timer, replaced, stopwatch).source, row, fromLaunch = true))
        assertNull(reported.afterLayout(ready.source, row))
        assertNull(ready.afterLayout(loading.source, row))
        assertFalse(ready.awaitingTabLayout(loading.source.copy(windowId = 2), row))
        assertFalse(ready.awaitingTabLayout(screen(timer, alarm.copy(available = false), stopwatch).source, row))
        assertFalse(ready.awaitingTabLayout(screen(timer, tab("Other", 2), stopwatch.copy(available = false)).source, row))
        assertEquals(AgentAction.Tap(2, true), ready.namedTarget(goal, "Alarm"))
    }

    @Test fun onlyACompleteSelectionRowCanDisambiguateAnActivityNoun() {
        val goal = "Show me my past activity"
        val first = tab("Home", 1, selected = true)
        val next = tab("Previous", 2)
        fun decision(id: String, title: String = next.label, complete: Boolean = true): Decision {
            val destination = next.copy(label = title, node = next.node.copy(viewId = "demo:id/$id"))
            val group = if (complete) listOf(first.node, destination.node) else listOf(destination.node)
            val ui = screen(first, destination).source.copy(tabRows = listOf(group))
            val item = checkNotNull(ui.forAgent("Library").item(2))
            return item.tapDecision(goal, screen = ui)
        }
        assertEquals(Decision.DIRECT, decision("tab_call_history"))
        assertEquals(Decision.DIRECT, decision("nav_purchase_overview"))
        assertEquals(Decision.MANUAL, decision("tab_call_history", complete = false))
        assertEquals(Decision.MANUAL, decision("tab_call_history", "Call"))
        for (id in listOf("tab_call", "tab_call_now", "tab_send", "tab_place_order", "tab_delete_history",
            "tab_delete_call_history", "button_call_history")) {
            assertEquals(id, Decision.MANUAL, decision(id))
        }
    }

    @Test fun aVerifiedTabCanMoveWithAnIdleSearchFieldDuringLaunch() {
        val field = ControlTarget("Search", ControlNode("0.1", 9, "EditText", null, null),
            0, 10, 480, 70, editor = true, editable = true)
        val tabs = listOf(tab("Library", 1, selected = true), tab("Albums", 2))
        val source = ControlScreen("example.gallery", 3, tabs + field,
            editorSizes = listOf(0), tabRows = listOf(tabs.map { it.node }))
        fun shifted(screen: ControlScreen) = screen.copy(targets = screen.targets.map {
            it.copy(top = it.top + 20, bottom = it.bottom + 20)
        })
        fun follow(start: ControlScreen, end: ControlScreen): AgentScreen? {
            val page = start.forAgent("Gallery")
            return page.afterLayout(end, page.items.single { it.target.node == tabs.last().node })
        }
        assertEquals(shifted(source).forAgent("Gallery"), follow(source, shifted(source)))
        val caption = ControlTarget("Albums", ControlNode("0.2.2.0", 7, "TextView", null, null), 104, 508, 192, 590)
        val repeated = source.copy(targets = source.targets + caption)
        assertEquals(shifted(repeated).forAgent("Gallery"), follow(repeated, shifted(repeated)))
        val relabeled = source.copy(targets = listOf(tabs.first(), tabs.last().copy(clickAction = "Open"), field))
        assertNull(follow(source, shifted(relabeled)))
        for (unsafe in listOf(
            source.copy(tabRows = emptyList()),
            source.copy(editorSizes = listOf(3)),
            source.copy(targets = source.targets + caption.copy(clickable = true)),
            source.copy(targets = tabs + field.copy(editorFocused = true)),
            source.copy(targets = tabs + field.copy(editable = false))
        )) {
            assertNull(follow(source, shifted(unsafe)))
            assertNull(follow(unsafe, shifted(unsafe)))
        }
    }

    @Test fun aHeadingCannotReplaceASelectedTabOnTheSecondRead() {
        val goal = "Show me the Timer tab in Clock"
        val before = screen(timer, alarm, stopwatch)
        val heading = timer.copy(selected = false, node = timer.node.copy(className = "android.widget.TextView", viewId = null))
        assertTrue(before.sameNamedSelection(before, goal, "Timer"))
        assertFalse(screen(heading, alarm, stopwatch).sameNamedSelection(before, goal, "Timer"))
        assertFalse(screen(timer.copy(node = timer.node.copy(uniqueId = "other")), alarm).sameNamedSelection(before, goal, "Timer"))
        assertFalse(before.source.copy(windowId = 8).forAgent("Clock").sameNamedSelection(before, goal, "Timer"))
    }

    @Test fun aNavigationIdAloneDoesNotAuthorizeTapping() {
        val goal = "Open Clock then select Alarm"
        assertNull(screen(alarm).namedTarget(goal, "Alarm"))
        assertNull(screen(alarm, stopwatch).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm, stopwatch.copy(selected = true)).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm.copy(node = alarm.node.copy(path = "0.1.2"))).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm.copy(node = alarm.node.copy(viewId = "demo:id/tab_start"))).namedTarget(goal, "Alarm"))
        val buttons = listOf(timer, alarm).map { it.copy(node = it.node.copy(className = "android.widget.Button")) }
        assertNull(screen(*buttons.toTypedArray()).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm.copy(checked = false)).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm.copy(longClickable = true)).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, tab("Buy", 2)).namedTarget("Open Clock then show Buy", "Buy"))
    }

    @Test fun ambiguousMissingOrSensitiveTargetsNeverResolve() {
        for (goal in listOf("Open Clock then show Alarm", "Where is Alarm in Clock?")) {
            assertNull(screen(timer, alarm, alarm.copy(available = false)).namedTarget(goal, "Alarm"))
            assertNull(screen(timer, alarm, tab("ALARM", 3)).namedTarget(goal, "Alarm"))
            assertNull(screen(timer, alarm.copy(editor = true)).namedTarget(goal, "Alarm"))
            assertNull(screen(timer, alarm.copy(available = false)).namedTarget(goal, "Alarm"))
            assertNull(screen(timer, alarm, tab("Verify you are human", 3)).namedTarget(goal, "Alarm"))
            val fillers = List(AGENT_MAX_ITEMS) { tab("Item", it + 3).copy(clickable = false) }
            assertNull(screen(timer, alarm, *fillers.toTypedArray(), tab("Alarm", 90)).namedTarget(goal, "Alarm"))
        }
    }
}

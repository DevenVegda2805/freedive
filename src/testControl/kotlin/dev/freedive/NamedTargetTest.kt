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

    @Test fun aForegroundPackageProvesOnlyAnExplicitLaunch() {
        assertTrue("Open Weather".onlyOpens("Weather"))
        assertTrue("Launch the Maps".onlyOpens("Maps"))
        assertTrue("打开相机".onlyOpens("相机"))
        assertFalse("Open Weather then show the forecast".onlyOpens("Weather"))
        assertFalse("Open Weather Radar".onlyOpens("Weather"))
        assertFalse("Show me the Timer tab in Clock".onlyOpens("Clock"))
        assertFalse("Where is the timer in Clock?".onlyOpens("Clock"))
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
            turn.copy(image = "an image"),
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
            "Open Clock then show me the timer" to AgentAction.Blocked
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

    @Test fun onlyResolvesAnExplicitFinalTabOfThisApp() {
        val ui = screen(timer, alarm, stopwatch)
        assertEquals(AgentAction.Tap(3, true), ui.namedTarget("Open clock then show me the stopwatch", "stopwatch"))
        assertEquals(AgentAction.Tap(2, true), ui.namedTarget("Show me the Alarm tab in Clock", "Alarm"))
        assertEquals(AgentAction.Tap(1, true), ui.namedTarget("Could you switch to the Timer tab in Clock?", "Timer"))
        val other = screen(timer, tab("Daily Forecast", 2)).source.forAgent("Blue Sky")
        assertEquals(AgentAction.Tap(2, true), other.namedTarget("Please launch Blue Sky, then select Daily Forecast.", "Daily Forecast"))
        assertNull(ui.namedTarget("Open Clock then show me the Stopwatch", "Alarm"))
        assertNull(ui.namedTarget("Where is Alarm in Clock", "Timer"))
        assertNull(ui.namedTarget("Show me Alarm", "Alarm"))
        assertNull(ui.namedTarget("Show me the Alarm tab in World Clock", "Alarm"))
        assertNull(ui.namedTarget("Open Clock then show the stopwatch then open Timer", "Timer"))
        assertNull(ui.namedTarget("Show me the Timer tab in Clock then open Alarm", "Timer"))
        assertNull(ui.namedTarget("Open Clock then show Alarm and explain it", "Alarm"))
        assertNull(ui.namedTarget("Open Clock then show Alarm or Timer", "Timer"))
    }

    @Test fun pointingPrefersAControlOverItsCaptionAndNeverTaps() {
        val caption = timer.copy(node = timer.node.copy(className = "android.widget.TextView", viewId = null))
        val ui = screen(caption, timer, alarm)
        assertEquals(AgentAction.Point(2), ui.namedTarget("Where is the timer in Clock", "Timer"))
        assertEquals(AgentAction.Point(3), ui.namedTarget("Where’s the alarm tab in Clock?", "Alarm"))
        val button = alarm.copy(node = alarm.node.copy(className = "android.widget.Button", viewId = null))
        assertEquals(AgentAction.Point(1), screen(button).namedTarget("Point to the Alarm button in Clock", "Alarm"))
        assertNull(screen(caption).namedTarget("Locate Timer in Clock", "Timer"))
        assertNull(ui.namedTarget("Locate Timer in Clocks", "Timer"))
        assertNull(ui.namedTarget("Point to Timer in Clock then open Alarm", "Timer"))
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
        assertNull(ready.afterLayout(loading.source, row))
        assertFalse(ready.awaitingTabLayout(loading.source.copy(windowId = 2), row))
        assertFalse(ready.awaitingTabLayout(screen(timer, alarm.copy(available = false), stopwatch).source, row))
        assertFalse(ready.awaitingTabLayout(screen(timer, tab("Other", 2), stopwatch.copy(available = false)).source, row))
        assertEquals(AgentAction.Tap(2, true), ready.namedTarget(goal, "Alarm"))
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

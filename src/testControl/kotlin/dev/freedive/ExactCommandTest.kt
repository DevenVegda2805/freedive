package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExactCommandTest {
    private fun button(label: String, id: Int = 1) = ControlTarget(
        label, ControlNode("0.$id", id, "Button", null, null),
        10, id * 60, 200, id * 60 + 50, clickable = true, longClickable = true
    )

    private fun page(vararg rows: ControlTarget) = ControlScreen("test.app", 7, rows.toList()).forAgent("Atlas")

    @Test fun translatedPressesBindTheCompleteLabelAndVerifyTheObservedTap() {
        val target = button("Play trailer")
        val shorter = button("Play", 2)
        val screen = page(target, shorter)
        val result = page(button("Opened").copy(clickable = false, longClickable = false))
        for (goal in listOf("Toca Play trailer", "Appuie sur Play trailer", "Tippe auf Play trailer",
            "「Play trailer」をタップして")) {
            assertEquals(goal, ControlStep.Tap(target.label), controlSteps(goal)?.singleOrNull())
            val progress = AgentProgress(goal)
            assertTrue(goal, progress.acceptsButton(screen, target, hold = false))
            assertFalse(goal, progress.acceptsButton(screen, shorter, hold = false))
            assertFalse(goal, progress.acceptsButton(screen, target, hold = true))
            assertFalse(goal, progress.acceptsButton(page(target, button(target.label, 2)), target, hold = false))
            progress.changed(AgentAction.Tap(1), screen, "Tap Play trailer")
            progress.requireEvidence()
            assertTrue(goal, progress.canFinish(result, "Opened"))
        }
    }

    @Test fun translatedHoldsCannotBecomeTapsOrAcceptAShortenedQuotation() {
        val target = button("History button")
        val bare = button("History", 2)
        for (goal in listOf("Mantén pulsado «History button»", "Drücke lange auf „History button“",
            "「History button」を長押し")) {
            assertEquals(goal, ControlStep.Tap(target.label, hold = true), controlSteps(goal)?.singleOrNull())
            val progress = AgentProgress(goal)
            assertTrue(goal, progress.acceptsButton(page(target), target, hold = true))
            assertFalse(goal, progress.acceptsButton(page(target), target, hold = false))
            assertFalse(goal, progress.acceptsButton(page(bare), bare, hold = true))
        }
    }

    @Test fun translatedPointersCanOnlyIdentifyTheNamedRow() {
        val target = button("History")
        val other = button("Next", 2)
        val screen = page(target, other)
        for (goal in listOf("Señala History", "Montre History", "Zeige auf History", "Historyを指して")) {
            assertEquals(goal, ControlStep.Point(target.label), controlSteps(goal)?.singleOrNull())
            val progress = AgentProgress(goal)
            assertTrue(goal, progress.adviceOnly(AgentAction.Tap(1), screen))
            assertTrue(goal, progress.canPointAt(screen, target))
            assertFalse(goal, progress.canPointAt(screen, other))
            assertFalse(goal, progress.canPointAt(page(target, button(target.label, 2)), target))
        }
    }

    @Test fun anExplicitButtonNameIsNotAReadRequest() {
        for (label in listOf("Read", "Compare", "Explain")) {
            val target = button(label)
            val screen = page(target)
            val tap = AgentAction.Tap(1)
            val task = AgentProgress("Tap $label")
            assertFalse(label, task.adviceOnly(tap, screen))
            assertTrue(label, task.acceptsButton(screen, target, hold = false))
            assertTrue(label, AgentProgress("How do I tap $label?").adviceOnly(tap, screen))
        }
    }

    @Test fun exactPointersKeepNumericAndMultiwordLabelsDistinct() {
        for ((label, shorter) in listOf("7" to "8", "Play trailer" to "Play")) {
            val target = button(label)
            val other = button(shorter, 2)
            val task = AgentProgress("Point to $label")
            assertTrue(label, task.canPointAt(page(target, other), target))
            assertFalse(label, task.canPointAt(page(target, other), other))
            assertFalse(label, task.canPointAt(page(target, button(label, 2).copy(available = false)), target))
        }
    }
}

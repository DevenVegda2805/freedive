package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PointedControlTest {
    @Test fun aQuickReferenceCanOnlyPlayThroughTheVerifiedControl() {
        val goal = "Tap it"
        val node = ControlNode("0.1", 1, "android.widget.TextView", null, null)
        val button = ControlTarget("Play", node, 4, 6, 70, 95, clickable = true, longClickable = true)
        fun decision(target: ControlTarget, anotherPlay: Boolean = false): Decision? {
            val rows = if (!anotherPlay) listOf(target)
                else listOf(target, button.copy(node = node.copy(path = "0.2", source = 2), label = "Play song"))
            val page = ControlScreen("app", 3, rows).forAgent("Player")
            val progress = AgentProgress(goal)
            assertTrue(progress.bindReference(page, PointedControl(page, target, null)))
            return page.bindTarget(AgentAction.Tap(1), goal, null, emptyList(), progress, true)?.decision
        }
        assertEquals(Decision.DIRECT, decision(button))
        assertEquals(Decision.MANUAL, decision(button.copy(label = "Delete")))
        assertEquals(Decision.REVIEW, decision(button.copy(label = "Start recording")))
        assertEquals(Decision.REVIEW, decision(button.copy(label = "Never play")))
        assertEquals(Decision.REVIEW, decision(button, anotherPlay = true))
    }

    private val play = ControlTarget("Play", ControlNode("0.1", 5, "Button", "local.id", null), 30, 40, 50, 60,
        clickable = true)
    private val title = play.copy(label = "River crossing", node = play.node.copy(path = "0.2"), clickable = false)
    private val screen = ControlScreen("media", 5, listOf(title, play), visionSafe = true)
    private val view = screen.forAgent("Player")

    @Test fun onlyAnExplicitSingleInstructionUsesTheLastTarget() {
        assertEquals(ReferenceAction.POINT, "Point to it.".referenceAction())
        assertEquals(ReferenceAction.POINT, "Point to it again.".referenceAction())
        assertNull("Point to it again and open it".referenceAction())
        assertEquals(ReferenceAction.POINT, "请指向那个按钮".referenceAction())
        assertEquals(ReferenceAction.TAP, "Now press that one".referenceAction())
        assertEquals(ReferenceAction.TAP, "点击它".referenceAction())
        assertEquals(ReferenceAction.TAP, "Now open it, please.".referenceAction())
        assertEquals(ReferenceAction.POINT, "Point to it please".referenceAction())
        assertEquals(ReferenceAction.PAUSE, "Pause it, please!".referenceAction())
        for (text in listOf("Go back", "Which button should I press?", "Press that?", "Don't tap it",
            "Tap this if it's free", "Open it then buy it", "Stop", "不要点击它", "What does tap it mean")) {
            assertNull(text, text.referenceAction())
        }
    }

    @Test fun aRelativeCorrectionIsOnlyAPointerInAnUnchangedOrderedList() {
        for (goal in listOf("No, I meant the one above it", "Highlight the one above that.", "指向上面那个")) {
            assertEquals(-1, goal.pointOffset())
            assertEquals(ReferenceAction.POINT, goal.referenceAction())
        }
        assertEquals(1, "The one below that".pointOffset())
        for (goal in listOf("Not the one below it", "The one above it then delete it", "The one above it?"))
            assertNull(goal.referenceAction())
        fun row(label: String, index: Int) = play.copy(label = label,
            node = play.node.copy(path = "0.$index", source = index),
            top = 100 + 50 * index, bottom = 140 + 50 * index, listRow = ListRow(index, 2))
        val one = row("Cedar", 0)
        val two = row("Fir", 1)
        val list = screen.copy(targets = listOf(one, two))
        val page = list.forAgent("Browse")
        val frame = ScreenFrame(list, "fixture", 12)
        val first = PointedControl(page, one, frame)
        assertNull(first.adjacent(page, -1))
        assertNull(first.adjacent(page, 0))
        assertNull(first.adjacent(page, 2))
        assertNull(first.adjacent(list.copy(windowId = 6).forAgent("Browse"), 1))
        assertNull(first.adjacent(list.copy(targets = listOf(one, two.copy(label = "Ash"))).forAgent("Browse"), 1))
        val next = checkNotNull(first.adjacent(page, 1))
        assertEquals(two, next.resolve(page)?.target)
        assertTrue(next.matches(frame))
        assertFalse(next.matches(ScreenFrame(list, "different", 13)))
        assertNull(next.adjacent(page, 1))
    }

    @Test fun onlyExplicitScreenQuestionsCanStartWithAnObservation() {
        for (text in listOf("What am I looking at right now?", "What’s on my screen?", "屏幕上有什么？",
            "What does that say?", "What does that sign say?", "Which button should I press?")) assertTrue(text, text.asksAboutScreen())
        for (text in listOf("What am I looking at in the evening?", "Tell me about screens",
            "What is my cat looking at?", "What does this say about me?", "What is the weather?",
            "What does this page say about payment methods?")) {
            assertFalse(text, text.asksAboutScreen())
        }
        assertTrue("Please proceed on this screen".proceedsHere())
        assertTrue("在当前页面上继续".proceedsHere())
        assertFalse("Continue what you were doing".proceedsHere())
        assertFalse("Continue here after signing in".proceedsHere())
    }

    @Test fun matchingNamesAloneCannotResurrectAControl() {
        val reference = PointedControl(view, play, null)
        assertEquals(play, reference.resolve(view)?.target)
        for (other in listOf(screen.copy(packageName = "other"), screen.copy(windowId = 7), screen.copy(needsUser = true),
            screen.copy(targets = listOf(title, play.copy(left = 29))),
            screen.copy(targets = listOf(title, play.copy(node = play.node.copy(source = 6)))),
            screen.copy(targets = listOf(title, play.copy(available = false))),
            screen.copy(targets = listOf(title.copy(label = "Another song"), play)),
            screen.copy(targets = listOf(title, play, play.copy(top = 4))))) {
            assertNull(reference.resolve(other.forAgent("Player")))
        }
        val duplicate = screen.copy(targets = listOf(play, play.copy(top = 4))).forAgent("Player")
        assertNull(PointedControl(duplicate, play, null).resolve(duplicate))
    }

    @Test fun aLaunchedTabCanSettleOnceBeforeListeningWithoutRetargeting() {
        fun tab(name: String, index: Int) = play.copy(label = name, selected = index == 0,
            node = play.node.copy(className = "ExampleTabView", source = index, path = "1.$index"))
        val here = tab("North", 0)
        val there = tab("South", 1)
        val start = screen.copy(targets = listOf(here, there))
        val page = start.forAgent("Atlas")
        val end = start.copy(targets = start.targets + title)
        val pointer = PointedControl(page, there, null, fromLaunch = true)
        val fresh = pointer.beforeListening(end)
        assertEquals(there, fresh.resolve(end.forAgent("Atlas"))?.target)
        assertNull(fresh.resolve(page))
        assertNull(PointedControl(page, there, null).beforeListening(end).resolve(end.forAgent("Atlas")))
        for (changed in listOf(
            end.copy(windowId = 17), end.copy(targets = listOf(here.copy(label = "East"), there, title)),
            end.copy(targets = listOf(here, there.copy(top = 18), title)),
            end.copy(targets = listOf(here, there, title.copy(label = there.label))),
            end.copy(targets = listOf(here, there, title.copy(selected = true)))
        )) assertNull(pointer.beforeListening(changed).resolve(changed.forAgent("Atlas")))
    }

    @Test fun aLateNoticeOutsideTheLaunchedPageDoesNotRedirectThePointedControl() {
        val menu = play.copy(label = "Show more")
        val section = title.copy(label = "Workspaces", selected = true, left = 60, right = 95)
        val first = screen.copy(targets = listOf(section, menu), windowBounds = WindowBounds(0, 0, 100, 300, 0, 3))
        val notice = title.copy(node = title.node.copy(path = "1.1"), label = "Offline", top = 220, bottom = 250)
        val button = menu.copy(node = menu.node.copy(path = "1.2"), label = "Details", top = 250, bottom = 280)
        val next = first.copy(targets = first.targets + notice + button)
        val pointer = PointedControl(first.forAgent("Atlas"), menu, null, fromLaunch = true)
        assertEquals(menu, pointer.resolve(next.forAgent("Atlas"))?.target)
        assertTrue(first.sameTargetArea(next, menu))
        assertNull(PointedControl(first.forAgent("Atlas"), menu, null).resolve(next.forAgent("Atlas")))
        for (change in listOf(
            next.copy(windowId = 9), next.copy(editorSizes = listOf(0)), next.copy(visionSafe = false),
            next.copy(targets = first.targets + notice + button.copy(label = menu.label)),
            next.copy(targets = first.targets + notice + button.copy(top = 45)),
            next.copy(targets = first.targets + notice + button.copy(checked = false)),
            next.copy(targets = listOf(section.copy(selected = false), menu, notice, button)),
            next.copy(targets = listOf(section.copy(label = "Jobs"), menu, notice, button))
        )) {
            assertNull(pointer.resolve(change.forAgent("Atlas")))
            assertFalse(first.sameTargetArea(change, menu))
        }
    }

    @Test fun visualBindingsAreLocalAndLastOnlyOneExchange() {
        val frame = ScreenFrame(screen, "synthetic image", 50)
        val reference = PointedControl(view, play, frame)
        assertTrue(reference.matches(frame.copy(capturedAt = 100)))
        assertFalse(reference.matches(frame.copy(image = "other image")))
        val previous = PreviousExchange("Point to the button", "Here", reference = reference)
        val next = previous.followedBy("What time is it?", "It's noon")
        assertNull(next.reference)
        assertNull(next.earlier.single().reference)
    }
}

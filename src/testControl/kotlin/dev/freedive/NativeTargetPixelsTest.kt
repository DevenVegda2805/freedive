package dev.freedive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeTargetPixelsTest {
    private val target = ControlTarget("Explore", ControlNode("0.2", 3, "android.widget.TextView", null, null),
        80, 150, 260, 220, clickable = true)
    private val peer = target.copy(label = "Other", node = target.node.copy(path = "0.3", source = 4),
        top = 450, bottom = 520)
    private val source = ControlScreen("sample", 5, listOf(target, peer), visionSafe = true,
        windowBounds = WindowBounds(10, 30, 330, 620, 0, 10))

    @Test fun aSingleNativeTapCanBeIdentifiedWithoutOtherPixels() {
        val page = source.forAgent("Atlas")
        assertTrue(page.independentTap("Tap Explore", target))
        assertTrue(page.independentTap("Click Other", peer))
        assertFalse(page.independentTap("Tap Explore", peer))
        val map = target.copy(label = "地图")
        val translated = source.copy(targets = listOf(map)).forAgent("Atlas")
        assertTrue(translated.independentTap("点击地图", map))
        assertFalse(page.iconNeedsOnlyLocalPixels("Tap Explore"))
    }

    @Test fun contextAndAmbiguityRequireTheWholeScreen() {
        val page = source.forAgent("Atlas")
        for (goal in listOf("Tap \"Explore\" below the blue tag", "Tap Explore when the light turns green",
            "Tap Explore then tap Other", "Point to Explore", "Hold Explore", "Tap Missing")) {
            assertFalse(goal, page.independentTap(goal, target))
        }
        for (other in listOf(peer.copy(label = "Explore"), peer.copy(label = "Explore", available = false),
            peer.copy(editor = true), peer.copy(label = "Not a robot"), peer.copy(top = 200))) {
            assertFalse(source.copy(targets = listOf(target, other)).forAgent("Atlas").independentTap("Tap Explore", target))
        }
        assertFalse(page.copy(group = 2).independentTap("Tap Explore", target))
        assertFalse(page.copy(items = page.items.drop(1)).independentTap("Tap Explore", target))
        assertFalse(page.independentTap("Tap Explore", target.copy(left = 79)))
    }

    @Test fun localComparisonCannotPromoteAnIndirectOrStateChangingControl() {
        for (button in listOf(target.copy(checked = false), target.copy(selected = true),
            target.copy(hasDetails = true), target.copy(caption = peer.node), target.copy(clickAction = "Publish"),
            target.copy(node = target.node.copy(viewId = "sample:id/actionDeleteItem")),
            target.copy(label = "Start"), target.copy(label = "Delete"), target.copy(right = 331),
            target.copy(label = "Play"), target.copy(label = "3"), target.copy(listRow = ListRow(0, 2)))) {
            val page = source.copy(targets = listOf(button)).forAgent("Atlas")
            assertFalse(button.toString(), page.independentTap("Tap " + button.label, button))
            assertFalse(page.source.canCheckTargetPixels(button))
        }
        assertFalse(source.copy(visionSafe = false).forAgent("Atlas").independentTap("Tap Explore", target))
    }

    @Test fun aFloatingNativeButtonNeedsAnUnambiguousNodeAndIdleFields() {
        val button = target.copy(node = target.node.copy(viewId = "sample:id/categories", className = "android.widget.FrameLayout"))
        val field = peer.copy(label = "Filter", editor = true, clickable = false)
        val scroll = peer.copy(label = "", clickable = false, node = ControlNode("0.4", 5, "android.widget.ScrollView", null, null),
            scrollActions = mapOf(ScrollDirection.DOWN to 1), left = 12, top = 45, right = 327, bottom = 555)
        val page = source.copy(targets = listOf(scroll, button, field), editorSizes = listOf(0))
        fun tracks(page: ControlScreen) = page.forAgent("Atlas").tracksButton("Help me find new collections", button)
        assertTrue(tracks(page))
        assertFalse(page.canCheckTargetPixels(button))
        for (other in listOf(scroll.copy(available = false), scroll.copy(clickable = true), scroll.copy(top = 164),
            scroll.copy(label = "Other"), scroll.copy(node = scroll.node.copy(viewId = button.node.viewId)),
            scroll.copy(node = scroll.node.copy(source = button.node.source)))) {
            assertFalse(tracks(page.copy(targets = listOf(other, button, field))))
        }
        assertFalse(tracks(page.copy(editorSizes = listOf(2))))
        assertFalse(tracks(page.copy(targets = listOf(button, field.copy(editorFocused = true)))))
        assertFalse(tracks(page.copy(targets = page.targets + peer.copy(label = button.label, available = false))))
        assertFalse(tracks(page.copy(visionSafe = false)))
        assertFalse(tracks(page.copy(needsUser = true)))
    }

    @Test fun motionCannotAuthorizeReferencesOrSensitiveButtons() {
        val page = source.forAgent("Atlas")
        assertTrue(page.tracksButton("Find new collections", target))
        assertTrue(page.tracksButton("Explora colecciones recientes", target))
        for (goal in listOf("Open it", "Open the third result", "Tap Explore below the heading",
            "Tap Explore when the light turns green", "Show the one above it")) {
            assertFalse(goal, page.tracksButton(goal, target))
        }
        for (other in listOf(target.copy(checked = false), target.copy(label = "Send"), target.copy(label = "Remove"),
            target.copy(node = target.node.copy(viewId = "sample:id/upload")), target.copy(listRow = ListRow(0, 4)))) {
            val current = source.copy(targets = listOf(other)).forAgent("Atlas")
            assertFalse(current.tracksButton("Find new collections", other))
        }
    }

    @Test fun onlyIndependentNavigationUsesTheAndroidWindowAlone() {
        val home = AgentAction.Navigate(SystemNavigation.HOME)
        val open = AgentAction.Open("Canvas")
        assertTrue(home.usesWindowOnly("Return to my launcher"))
        assertTrue(open.usesWindowOnly("Find recent art in Canvas"))
        assertFalse(open.usesWindowOnly("Open the app in this picture"))
        assertFalse(home.usesWindowOnly("Go home when the light turns blue"))
        assertFalse(open.usesWindowOnly("If the counter turns green open Canvas"))
        assertFalse(AgentAction.Navigate(SystemNavigation.HIDE_KEYBOARD).usesWindowOnly("Hide the keyboard"))
        assertFalse(AgentAction.Done("Ready").usesWindowOnly("Find recent art"))
        assertFalse(AgentAction.Tap(1).usesWindowOnly("Tap Explore"))
    }
}

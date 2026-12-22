package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualTargetTest {
    private val node = ControlNode("0.1", 12, "android.widget.ImageButton", "sample:id/more", null)
    private val icon = ControlTarget("", node, 170, 220, 245, 300, clickable = true, visualOnly = true)
    private val title = ControlTarget("Gallery", node.copy(path = "0.0", source = 11, viewId = null), 30, 220, 170, 300)
    private val page = ControlScreen("sample", 11, listOf(title, icon), visionSafe = true,
        windowBounds = WindowBounds(20, 200, 320, 680, 0, 10))

    @Test fun anUnnamedControlCannotStandInForAPotentiallySensitiveOperation() {
        val view = page.forAgent("Album").withIcons()
        val button = view.icons.single()
        fun proposal(goal: String) = view.bindTarget(AgentAction.Tap(button.id), goal, null,
            emptyList(), AgentProgress(goal), referenced = false)
        assertEquals(Decision.REVIEW, proposal("Tap the magnifying glass")?.decision)
        for (goal in listOf("Tap the trash icon", "Tap Upload", "Tap the microphone", "Tap when it turns green")) {
            assertNull(goal, proposal(goal))
        }
    }

    @Test fun aLocalComparisonCannotConfirmAPositionOrComparison() {
        val view = page.forAgent("Album").withIcons()
        assertTrue(view.iconNeedsOnlyLocalPixels("Tap the magnifying glass"))
        assertTrue(view.iconNeedsOnlyLocalPixels("Tap search"))
        assertFalse(view.iconNeedsOnlyLocalPixels("Tap the magnifying glass below the yellow banner"))
        assertFalse(view.iconNeedsOnlyLocalPixels("Tap above Camera"))
        assertFalse(view.iconNeedsOnlyLocalPixels("Tap the left one"))
        assertFalse(view.iconNeedsOnlyLocalPixels("点击下面的按钮"))
    }

    @Test fun anUnnamedButtonStaysOutOfTextAndNumberedControls() {
        assertEquals(listOf(icon), page.visualTargets())
        assertEquals(listOf(title), page.numberedTargets)
        assertEquals(listOf(title), page.forAgent("Album").items.map { it.target })
        assertNull(page.resolve(ControlStep.TapAt(190, 240)))
        assertTrue(page.copy(targets = listOf(icon.copy(visualOnly = false))).visualTargets().isEmpty())
    }

    @Test fun aRejectedOrConflictingNameIsNeverAnEmptyName() {
        assertTrue(icon.visualLeaf(null, "", null, null, 0))
        assertFalse(icon.visualLeaf("Save", "Share", null, null, 0))
        assertFalse(icon.visualLeaf(null, "123456", null, null, 0))
        assertFalse(icon.visualLeaf(" ", null, null, null, 0))
        assertFalse(icon.visualLeaf(null, null, " ", null, 0))
        assertFalse(icon.visualLeaf(null, null, null, "More", 0))
        assertFalse(icon.visualLeaf(null, null, null, null, 1))
    }

    @Test fun onlySimpleNativeClickTargetsQualify() {
        for (other in listOf(icon.copy(label = "Menu"), icon.copy(available = false), icon.copy(clickable = false),
            icon.copy(longClickable = true), icon.copy(editor = true), icon.copy(editable = true),
            icon.copy(selected = true), icon.copy(checked = false), icon.copy(indeterminate = true),
            icon.copy(caption = title.node), icon.copy(clickAction = "More"), icon.copy(holdAction = "Delete"),
            icon.copy(draggable = true), icon.copy(scrollActions = mapOf(ScrollDirection.UP to 1)),
            icon.copy(listRow = ListRow(1, 4)), icon.copy(hasDetails = true),
            icon.copy(node = node.copy(className = "android.webkit.WebView")))) {
            assertFalse(other.toString(), other.visualLeaf(null, null, null, null, 0))
        }
        for (id in listOf("btn_delete", "btnSend", "submitPurchase", "record_audio", "verifyCode",
            "button_play", "payment", "confirm", "password", "toggle_state", "captcha")) {
            val candidate = icon.copy(node = node.copy(viewId = "sample:id/$id"))
            assertFalse(id, candidate.visualLeaf(null, null, null, null, 0))
        }
    }

    @Test fun screenIdentityPrivacyAndOcclusionAreCheckedIndependently() {
        val overlay = title.copy(left = 210, right = 260)
        for (screen in listOf(page.copy(visionSafe = false), page.copy(needsUser = true),
            page.copy(windowBounds = null), page.copy(editorSizes = listOf(0)),
            page.copy(targets = listOf(icon, title.copy(editor = true))),
            page.copy(targets = listOf(icon, title.copy(label = "Prove you are human"))),
            page.copy(targets = listOf(icon, overlay)), page.copy(targets = listOf(icon, overlay.copy(available = false))),
            page.copy(targets = listOf(icon, icon.copy(left = 250, right = 280))),
            page.copy(targets = listOf(icon.copy(right = 321))),
            page.copy(targets = listOf(icon.copy(left = 245))))) {
            assertTrue(screen.toString(), screen.visualTargets().isEmpty())
        }
        val shifted = page.copy(targets = listOf(title, icon.copy(node = node.copy(source = 24))))
        assertFalse(page.stillMatches(shifted))
        assertFalse(page.stillMatches(page.copy(targets = listOf(title, icon.copy(visualOnly = false)))))
    }

    @Test fun theSameNodeCannotOccupyTwoVisualRows() {
        val second = icon.copy(node = node.copy(path = "0.2", source = 13, viewId = null), left = 250, right = 310)
        val both = page.copy(targets = listOf(icon, second))
        assertEquals(listOf(icon, second), both.visualTargets())
        assertTrue(both.copy(targets = listOf(icon, icon)).visualTargets().isEmpty())
        val repeated = second.copy(node = second.node.copy(source = node.source))
        assertTrue(both.copy(targets = listOf(icon, repeated)).visualTargets().isEmpty())
    }

    @Test fun onlyAFreshFrameCanAuthorizeTheExactNativeButton() {
        val frame = ScreenFrame(page, "pixels", 1000)
        val tap = ControlStep.Tap("Highlighted button")
        assertTrue(page.canTapIcon(icon, tap, frame, 1001))
        assertFalse(page.canTapIcon(icon, tap, null, 1001))
        assertFalse(page.canTapIcon(icon, tap, frame, 1001 + MAX_FRAME_AGE_MS))
        assertFalse(page.canTapIcon(icon, tap.copy(hold = true), frame, 1001))
        assertFalse(page.canTapIcon(icon, ControlStep.TapAt(190, 240), frame, 1001))
        assertFalse(page.canTapIcon(icon.copy(left = 171), tap, frame, 1001))
        assertFalse(page.copy(windowId = 12).canTapIcon(icon, tap, frame, 1001))
        val rotated = page.copy(windowBounds = page.windowBounds!!.copy(rotation = 1))
        assertFalse(rotated.canTapIcon(icon, tap, frame, 1001))
    }
}

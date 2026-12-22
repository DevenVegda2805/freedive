package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PipContactTest {
    private val row = ControlTarget("Index", ControlNode("0.3.0", 1, "android.widget.Button", null, null),
        0, 90, 320, 170, clickable = true)
    private val cover = row.copy(label = "Guide", node = row.node.copy(path = "0.1.0", source = 2), left = 120)
    private val page = ControlScreen("example", 1, listOf(row, cover),
        drawingOrder = mapOf("0.1" to 5, "0.3" to 3, "0.3.0" to 9, "0.1.0" to 1))

    private fun bind(screen: ControlScreen): PipBinding {
        val rows = PipReferences().bind(screen.forAgent("Atlas"), false, false, null)
        return rows.bind(PipTool.Touch(requireNotNull(rows.id(row)), false), "Open Index", PipMode.ACT, false, 16)
    }

    @Test fun cursorUsesExposedAreaButClickKeepsOriginalIdentity() {
        val binding = bind(page)
        assertEquals(row, binding.target)
        assertTrue(binding.contact.right <= cover.left)
        assertEquals(80, binding.contact.right - binding.contact.left)
        assertEquals(cover, page.tapContact(cover, 16))
        val changed = page.copy(targets = listOf(row, cover.copy(left = 0)))
        val refs = PipReferences()
        val previous = refs.bind(page.forAgent("Atlas"), false, false, null)
        val stale = PipTool.Touch(requireNotNull(previous.id(row)), false)
        val current = refs.bind(changed.forAgent("Atlas"), false, false, null)
        assertThrows(PipRetry::class.java) { current.bind(stale, "Open Index", PipMode.ACT, false, 16) }
        assertNull(changed.tapContact(row, 16))
    }

    @Test fun subtractsAllRaisedControlsAndRejectsThinGaps() {
        val edge = row.copy(label = "Map", node = row.node.copy(path = "0.2", source = 3), right = 104)
        val stacked = page.copy(targets = listOf(row, edge, cover), drawingOrder = page.drawingOrder + ("0.2" to 4))
        val contact = bind(stacked).contact
        assertEquals(edge.right, contact.left)
        assertEquals(cover.left, contact.right)
        assertNull(stacked.tapContact(row, 17))
        assertNull(stacked.coveringTarget(row))
        val sliver = stacked.copy(targets = listOf(row, edge.copy(right = 159), cover.copy(left = 161)))
        assertNull(sliver.tapContact(row, 16))
    }

    @Test fun missingOrTiedOrderAndPrivateControlsCannotAuthorizeAnOffset() {
        assertNull(page.copy(drawingOrder = emptyMap()).tapContact(row, 16))
        assertNull(page.copy(drawingOrder = mapOf("0.1" to 3, "0.3" to 3)).tapContact(row, 16))
        assertNull(page.copy(masks = listOf(ScreenMask(1, 91, 5, 95))).tapContact(row, 16))
        assertNull(page.copy(targets = listOf(row, cover.copy(label = "Delete"))).tapContact(row, 16))
        assertNull(page.copy(targets = listOf(row, cover.copy(available = false))).tapContact(row, 16))
    }
}

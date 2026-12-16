package dev.freedive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoDetailTest {
    private val tide = Item(1, "Tide")
    private val expected = "Tide · High water at noon"

    @Test fun onlyTheCompleteVisibleDetailVerifies() {
        assertTrue(tide.verifiesDetail(expected, visible = true))
        assertTrue(Item(2, "Reef").verifiesDetail("Reef · Sheltered lagoon", visible = true))
        assertFalse(tide.verifiesDetail(expected, visible = false))
        assertFalse(tide.verifiesDetail("Tide · Sheltered lagoon", visible = true))
        assertFalse(tide.verifiesDetail("Tide · ", visible = true))
        assertFalse(tide.copy(id = 3).verifiesDetail(expected, visible = true))
        assertFalse(tide.copy(enabled = false).verifiesDetail(expected, visible = true))
    }
}

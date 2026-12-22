package dev.freedive

import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipContinuationJourneyTest : SessionFixture(classic = false) {
    private val goal = "Find the labradorite entry and open its details"

    private fun start(found: Boolean) {
        val scene = "${inst.context.packageName}/dev.freedive.GestureTargetActivity"
        device.executeShellCommand("am start -W -S -n $scene --ez mineralIndex $found")
        shows(By.text("No match on shelf 1"))
        device.awaitFixtureSource(service.tree)
        main {
            context.agentScreenAccess = true
            context.agentVision = false
        }
        request(goal).use { it.reply("""{"tool":"look","picture":false}""") }
    }

    private fun turn(shelf: Int) {
        request(goal, false).use {
            val current = row("No match on shelf $shelf").getInt(0)
            if (shelf > 1) {
                val effect = lastRequest.getJSONObject("effect")
                assertEquals("No match on shelf ${shelf - 1}", effect.getString("previousReadout"))
                assertEquals(current, effect.getInt("newReadout"))
                assertFalse(lastRequest.has("changed"))
            }
            it.reply("""{"tool":"do","mode":"act","tap":${row("Next shelf").getInt(0)}}""")
        }
    }

    @Test fun eachNewShelfNeedsAFreshDecisionAndOnlyTheDetailsProveArrival() {
        start(found = true)
        for (shelf in 1..3) turn(shelf)
        request(goal, false).use {
            assertEquals(3, lastRequest.getJSONArray("history").length())
            it.reply("""{"tool":"do","tap":${row("Labradorite").getInt(0)}}""")
        }
        request(goal, false).use {
            val id = row("Labradorite properties").getInt(0)
            it.reply("""{"tool":"finish","done":"The entry is open","proof":[$id]}""")
        }
        shows(view("agent_state").text(context.getString(R.string.agent_done)))
        shows(By.text("Labradorite properties"))
    }

    @Test fun aStalledShelfBlocksAnotherPress() {
        start(found = false)
        for (shelf in 1..3) turn(shelf)
        request(goal, false).use {
            assertEquals("unresolved", lastRequest.getJSONObject("effect").getString("status"))
            it.reply("""{"tool":"do","tap":${row("Next shelf").getInt(0)}}""")
        }
        shows(view("agent_state").text(context.getString(R.string.agent_stopped)))
        shows(By.text("No match on shelf 3"))
    }

    @Test fun stopRetiresThePendingDecisionAfterARealAdvance() {
        start(found = true)
        turn(1)
        request(goal, false).use {
            shows(By.text("No match on shelf 2"))
            visible("screen_cancel").click()
            visible("control_handle")
            it.soTimeout = 3000
            assertEquals(-1, it.getInputStream().read())
        }
        assertTrue(holds(500) { device.hasObject(By.text("No match on shelf 2")) })
    }
}

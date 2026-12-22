package dev.freedive

import android.content.Intent
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PipLearningJourneyTest : SessionFixture(classic = false) {
    @Test fun learnsFromCompletedVisitsThenRetiresTheRouteWhenTheAppChanges() = withSearchFixture {
        val library = PipLibrary(context)
        assumeTrue(library.skills.isEmpty() && library.routes.isEmpty() && library.draft.isEmpty() &&
            library.pausedApps.isEmpty() && !library.learning && !ChatTasks.privateMode)
        val goal = "Please show my field guide in the cabinet"
        val title = "Field guide"
        val fixture = "${inst.context.packageName}/dev.freedive.GestureTargetActivity"

        fun skills() {
            main { service.hide() }
            context.startActivity(Intent(context, PipSkills::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            shows(view("skill_create"))
            device.waitForIdle()
        }

        fun visit(divert: Boolean, confirmed: Boolean) {
            main { service.hide() }
            device.executeShellCommand("am start -W -f 0x10008000 -n $fixture --ez routeFixture $divert")
            shows(By.text("Stone cabinet"))
            device.awaitFixtureSource(service.tree)
            request(goal).use {
                assertEquals(title, lastRequest.getJSONObject("experience").getJSONArray("skills")
                    .getJSONObject(0).getString("name"))
                it.reply("""{"tool":"look","picture":false}""")
            }
            request(goal, false).use {
                val id = row("Stone cabinet").getInt(0)
                val memory = lastRequest.getJSONObject("experience")
                assertEquals(confirmed, memory.has("pastNavigation"))
                if (confirmed) assertEquals(id, memory.getJSONArray("pastNavigation")
                    .getJSONObject(0).getInt("currentId"))
                it.reply("""{"tool":"do","mode":"act","tap":$id}""")
            }
            request(goal, false).use {
                if (divert) {
                    row("Closed for repairs")
                    it.reply("""{"tool":"speak","blocked":"The cabinet is unavailable."}""")
                } else {
                    val id = row("Limestone field guide").getInt(0)
                    it.reply("""{"tool":"finish","done":"Reached the guide","proof":[$id]}""")
                }
            }
            val state = if (divert) R.string.agent_stopped else R.string.agent_done
            shows(view("agent_state").text(context.getString(state)))
        }

        try {
            skills()
            visible("skill_create").click()
            visible("skill_title").text = title
            visible("skill_notes").text = "Check the collection cover."
            device.waitForIdle()
            if (service.keyboardVisible(onFailure = false)) device.pressBack()
            visible("skill_save").click()
            shows(By.text(title))
            device.waitForIdle()
            visible("skill_learn").click()
            shows(view("skill_learn").checked(true))
            visible("skill_share").click()
            shows(view("skill_share").checked(true))
            assertTrue(PipLibrary.sharedWith(ModelSession.current))
            visit(divert = false, confirmed = false)
            assertFalse(library.routes.single().confirmed)
            visit(divert = false, confirmed = false)
            val step = library.routes.single()
            assertTrue(step.confirmed)
            assertFalse(step.json().toString().contains("Limestone"))
            visit(divert = true, confirmed = true)
            assertFalse(library.routes.single().confirmed)
            skills()
            visible("skill_teach").click()
            val accept = By.res("android", "button1")
            shows(accept)
            checkNotNull(device.findObject(accept)).click()
            shows(view("skill_teach").text(context.getString(R.string.skill_teach_cancel)))
            visit(divert = false, confirmed = false)
            assertEquals(0, library.routes.single().streak)
            assertEquals(1, library.draft.size)
            assertEquals(1, library.skills.size)
            skills()
            visible("skill_teach").click()
            val draft = checkNotNull(visible("skill_notes").text)
            assertTrue(draft.contains("route cabinet"))
            assertFalse(draft.contains("Limestone"))
            device.waitForIdle()
            device.pressHome()
            device.waitForIdle()
            main {
                service.hide()
                context.agentScreenAccess = false
                context.agentScreenAccess = true
            }
            request(goal).use {
                assertFalse(lastRequest.has("experience"))
                visible("screen_cancel").click()
            }
        } finally {
            main {
                service.hide()
                library.clear()
            }
        }
    }
}

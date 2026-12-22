package dev.freedive

import android.content.Context
import android.content.Intent
import android.view.Display
import android.view.View
import android.view.inspector.WindowInspector
import androidx.core.content.edit
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test

// Run on an English AOSP emulator with one simulated display or emulator host screen.
@SdkSuppress(minSdkVersion = 36)
class PipDisplayJourneyTest : SessionFixture(classic = false) {
    companion object {
        @BeforeClass @JvmStatic fun isolatedEmulator() {
            assumeTrue(InstrumentationRegistry.getArguments().getString("pipDisplay") == "true")
        }
    }

    private fun secondScreen() = service.tree.sessionSource()?.let { service.tree.agentSnapshot(it) { true } }

    @Test fun worksAcrossDisplaysAndHandsTheAppBackOnlyWhenAsked() = withSearchFixture {
        val prior = context.pipWorkspace
        val preferences = context.getSharedPreferences("freedive.chat", Context.MODE_PRIVATE)
        val chatOnly = preferences.getBoolean("chatOnly", false)
        val host = inst.startActivitySync(Intent(context, ControlActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val goal = "Search Meadow Index for juniper"
        val next = "In Clock, select another tab"
        try {
            host.awaitCommandFocus()
            visible("chat_new").click()
            visible("chat_mode_background").click()
            visible("pip_use_display").click()
            val id = checkNotNull(waitFor(3000) { context.pipDisplayId })
            assertTrue(id != Display.DEFAULT_DISPLAY)
            val overlay = checkNotNull(context.selectedMonitor).overlay
            assertEquals(overlay, context.hasPipPreview)
            visible("chat_mode_watch").click()
            assertTrue(waitUntil(3000) { context.pipWorkspace == PipWorkspace.SCREEN && context.pipDisplayId == null })
            visible("chat_mode_background").click()
            visible("pip_use_display").click()
            assertTrue(waitUntil(3000) { context.pipDisplayId == id })
            visible("model_prompt").text = goal
            visible("model_ask").click()
            request(goal, false).use {
                assertFalse(lastRequest.has("screen"))
                // Editing a draft leaves the current request alive, with Stop and Send available together.
                visible("model_prompt").text = "Wait a moment"
                shows(view("model_ask").enabled(true))
                shows(view("model_stop").enabled(true))
                main { assertEquals(goal, ChatTasks.pending?.question) }
                visible("model_prompt").clear()
                it.reply("""{"tool":"do","mode":"act","open":"Meadow Index","search":"juniper","resultsOnly":true}""")
            }
            request(goal, false).use {
                assertEquals(id, service.workDisplay)
                assertEquals(inst.context.packageName, secondScreen()?.packageName)
                assertFalse(lastRequest.toString().contains(context.getString(R.string.chat_background_prompt)))
                val proof = listOf(row("Search results for juniper").getInt(0), row("juniper grove").getInt(0))
                it.reply("""{"tool":"finish","done":"Results visible","proof":$proof}""")
            }
            shows(By.text(context.getString(R.string.agent_results, "juniper")))
            main {
                assertTrue(ChatTasks.messages.any { it.question == goal && it.status == ExchangeStatus.COMPLETE })
                host.startActivity(Intent(context, ControlActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            }
            host.awaitCommandFocus()
            visible("model_prompt").text = next
            visible("model_ask").click()
            request(next, false).use {
                assertFalse(lastRequest.has("screen"))
                it.reply("""{"tool":"do","mode":"act","open":"Clock"}""")
            }
            val label = request(next, false).use {
                assertEquals(id, service.workDisplay)
                val rows = lastRequest.getJSONArray("screen")
                val option = (0 until rows.length()).map(rows::getJSONArray).first { row ->
                    row.getString(1) in setOf("Timer", "Stopwatch") && "tap" in row.getString(3) &&
                        "selected" !in row.getString(3)
                }
                // Keep using the main phone during planning, then let the agent press its secondary control.
                main {
                    host.startActivity(Intent(context, ControlActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                }
                host.awaitCommandFocus()
                it.reply("""{"tool":"do","tap":${option.getInt(0)}}""")
                option.getString(1)
            }
            // Changing host focus can invalidate the observation before a tap is sent.
            var confirmed = false
            for (attempt in 0..2) {
                request(next, false).use {
                    assertEquals(id, service.workDisplay)
                    val rows = lastRequest.getJSONArray("screen")
                    val row = (0 until rows.length()).map(rows::getJSONArray).single { it.getString(1) == label }
                    val selected = "selected" in row.getString(3)
                    val actual = secondScreen()?.targets?.singleOrNull { it.label == label }
                    assertEquals(selected, actual?.selected)
                    if (selected) {
                        it.reply("""{"tool":"finish","done":"Showing $label","proof":[${row.getInt(0)}]}""")
                        confirmed = true
                    } else {
                        assertTrue(lastRequest.getString("lastResult").contains("No action was sent"))
                        assertEquals("foreground_verified", lastRequest.getJSONObject("effect").getString("status"))
                        assertTrue("tap" in row.getString(3) && attempt < 2)
                        it.reply("""{"tool":"do","tap":${row.getInt(0)}}""")
                    }
                }
                if (confirmed) break
            }
            assertTrue(confirmed)
            shows(By.text("Showing $label"))
            main {
                assertTrue(host.window.decorView.isShown)
                assertTrue(ChatTasks.messages.any { it.question == next && it.status == ExchangeStatus.COMPLETE })
                assertTrue(WindowInspector.getGlobalWindowViews().none {
                    it !== host.window.decorView && it.findViewById<View>(R.id.pip_take_over) != null
                })
            }
            val pkg = checkNotNull(secondScreen()).packageName
            visible("pip_take_over").click()
            assertTrue(waitUntil(5000) {
                service.background == null && service.workDisplay == Display.DEFAULT_DISPLAY &&
                    service.tree.sessionSource()?.packageName == pkg
            })
            assertFalse(device.hasObject(By.res(context.packageName, "pip_take_over")))
            // Never pull the app away from a user already working in it on the primary screen.
            main { assertTrue(service.startGoal("Open Clock")) }
            shows(view("screen_progress").text(context.getString(R.string.pip_display_conflict)))
            assertEquals(null, service.background?.displayId)
        } finally {
            main {
                service.hide()
                ChatTasks.history.filter { thread ->
                    thread.title == goal && thread.messages.all { it.question in setOf(goal, next, "Open Clock") }
                }.forEach { ChatTasks.delete(it.id) }
                ChatTasks.select()
                preferences.edit { putBoolean("chatOnly", chatOnly) }
                context.pipWorkspace = prior
                host.finish()
            }
        }
    }
}

package dev.freedive

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// The provider replies over loopback. Every user turn goes through the real chat surface.
class ChatJourneyTest : SessionFixture(classic = false) {
    private fun turn(goal: String, action: String) {
        visible("model_prompt").text = goal
        visible("model_ask").click()
        request(goal, false).use {
            assertFalse(receivedImage)
            assertFalse(lastRequest.has("screen"))
            it.reply(action)
        }
    }

    @Test fun floatingChatShortcutNeverForwardsAnUnsubmittedDraft() {
        main { check(service.showHandle()) }
        visible("pip_redirect_input")
        visible("chat_open")
        visible("screen_options")
        visible("screen_voice")
        visible("control_handle").click()
        shows(view("screen_text").enabled(true))
        shows(view("screen_voice").enabled(true))
        visible("chat_open")
        capture("capsule")
        visible("screen_text").click()
        visible("screen_text").text = "Which trail is shorter?"
        shows(view("screen_submit"))
        visible("chat_open")
        visible("screen_options")
        visible("screen_voice")
        capture("typing")
        visible("screen_text").clear()
        shows(view("chat_open").enabled(true))
        assertFalse(device.hasObject(view("screen_submit")))
        visible("chat_open").click()
        shows(view("model_prompt"))
        assertFalse(device.hasObject(view("screen_panel")))
        main {
            assertEquals(0, ModelSession.current?.requests)
            assertFalse(ChatTasks.active)
        }
    }

    @Test fun followUpHistoryAndTemporaryModeStaySeparateFromPhoneControl() {
        val settings = context.getSharedPreferences("freedive.chat", Context.MODE_PRIVATE)
        val before = settings.getBoolean("chatOnly", false)
        val host = inst.startActivitySync(Intent(context, ControlActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        host.awaitCommandFocus()
        val question = "What makes the sea glow at night?"
        val answer = "Tiny organisms can produce light when the water moves. It’s called bioluminescence."
        val second = "Can I see it from shore?"
        val reply = "Yes. Try a dark stretch of beach on a moonless night and watch the edges of the waves."
        val temporary = "Tell me something about tide pools."
        try {
            visible("chat_new").click()
            visible("chat_mode_only").click()
            shows(By.text(context.getString(R.string.chat_welcome)))
            capture("fresh")
            turn(question, """{"answer":"$answer"}""")
            shows(By.text(answer))
            assertFalse(lastRequest.has("conversation"))
            turn(second, """{"answer":"$reply"}""")
            shows(By.text(reply))
            assertEquals(answer, lastRequest.getJSONArray("conversation").getJSONObject(0).getString("pip"))
            capture("thread")
            main {
                ModelSession.current = ModelSession(
                    PlannerConfig("http://127.0.0.1:${server.localPort}/v1", "new-model"), null)
            }
            turn("Can you open the calendar?", """{"open":"Calendar"}""")
            shows(By.text(context.getString(R.string.chat_hint_action)))
            assertFalse(lastRequest.has("conversation"))
            assertFalse(ChatTasks.active)
            visible("chat_new").click()
            visible("chat_menu").click()
            shows(By.textStartsWith("What makes the sea"))
            capture("drawer")
            visible("chat_search").text = "moonless"
            shows(By.textStartsWith("What makes the sea"))
            device.findObject(By.textStartsWith("What makes the sea")).click()
            shows(By.text(reply))
            visible("chat_menu").click()
            shows(By.text(context.getString(R.string.chat_private)))
            device.findObject(By.text(context.getString(R.string.chat_private))).click()
            turn(temporary, """{"answer":"Sea stars use hundreds of tube feet to move."}""")
            shows(By.textStartsWith("Sea stars use"))
            assertFalse(lastRequest.has("conversation"))
            assertTrue(ChatTasks.privateMode)
            assertFalse(ChatTasks.history.any { it.messages.any { row -> row.question == temporary } })
            visible("chat_new").click()
            assertFalse(ChatTasks.privateMode)
            assertTrue(ChatTasks.messages.isEmpty())
        } finally {
            main {
                ChatTasks.history.firstOrNull { it.title == question }?.let { ChatTasks.delete(it.id) }
                ChatTasks.select()
                settings.edit { putBoolean("chatOnly", before) }
                host.finish()
            }
        }
    }

    @Test fun watchReturnsTheVerifiedSearchToItsConversation() = withSearchFixture {
        val prefs = context.getSharedPreferences("freedive.chat", Context.MODE_PRIVATE)
        val before = prefs.getBoolean("chatOnly", false)
        val workspace = context.pipWorkspace
        val launch = Intent(context, ControlActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val goal = "Search Meadow Index for birch"
        try {
            inst.startActivitySync(launch).awaitCommandFocus()
            visible("chat_new").click()
            visible("chat_mode_watch").click()
            visible("model_prompt").text = goal
            visible("model_ask").click()
            request(goal, false).use {
                it.reply("""{"tool":"do","mode":"act","open":"Meadow Index","search":"birch","resultsOnly":true}""")
            }
            request(goal, false).use {
                val rows = lastRequest.getJSONArray("screen")
                fun ref(label: String) = (0 until rows.length()).map(rows::getJSONArray)
                    .single { row -> row.getString(1).equals(label, true) }.getInt(0)
                val proof = listOf(ref("Search results for birch"), ref("birch grove"))
                it.reply("""{"tool":"finish","done":"Results visible","proof":$proof}""")
            }
            shows(By.text("birch grove"))
            shows(view("agent_state").text(context.getString(R.string.agent_done)))
            main { service.hide() }
            inst.startActivitySync(launch).awaitCommandFocus()
            shows(By.text(context.getString(R.string.agent_results, "birch")))
            visible("chat_steps").click()
            shows(By.text(context.getString(R.string.chat_collapse)))
            capture("task")
            main { assertEquals(ExchangeStatus.COMPLETE, ChatTasks.messages.single().status) }
        } finally {
            main {
                service.hide()
                ChatTasks.history.firstOrNull { it.title == goal }?.let { ChatTasks.delete(it.id) }
                prefs.edit { putBoolean("chatOnly", before) }
                context.pipWorkspace = workspace
            }
        }
    }
}

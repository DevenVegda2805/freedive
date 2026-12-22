package dev.freedive

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.AnimationDrawable
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.math.roundToInt

class PipHomeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val before = ModelSession.current
    private val model = ModelSession(PlannerConfig("https://one.example/v1", "material"), null)
    private var host: Activity? = null

    @After fun restore() {
        instrumentation.runOnMainSync {
            host?.finish()
            ModelSession.current = before
        }
    }

    private fun open(intent: Intent, check: Activity.() -> Unit) {
        val launched = instrumentation.startActivitySync(
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        val activity = instrumentation.afterPipSetup(launched)
        host = activity
        activity.awaitCommandFocus()
        instrumentation.runOnMainSync {
            assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
            activity.check()
        }
    }

    @Test fun oneLauncherOpensHomeAndIgnoresIncomingGoals() {
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        val entries = context.packageManager.queryIntentActivities(main, 0)
        assertEquals(ControlActivity::class.java.name, entries.single().activityInfo.name)
        val launch = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        open(launch.putExtra(Intent.EXTRA_TEXT, "Search for lupins").putExtra("goal", "Open camera")) {
            assertTrue(findViewById<EditText>(R.id.model_prompt).text.isEmpty())
            val minimum = (resources.displayMetrics.density * 48).roundToInt()
            val actions = listOf(R.id.model_prompt, R.id.control_model, R.id.control_toggle, R.id.control_model_status,
                R.id.pip_settings, R.id.pip_mic, R.id.model_ask)
            for (id in actions) {
                val action = findViewById<View>(id)
                assertTrue(action.isShown && action.filterTouchesWhenObscured)
                assertTrue(resources.getResourceEntryName(id), action.width >= minimum && action.height >= minimum)
            }
        }
    }

    @Test fun emptyHomePromptKeepsSendVisibleButInactive() {
        open(Intent(context, ControlActivity::class.java)) {
            val field = findViewById<EditText>(R.id.model_prompt)
            val send = findViewById<View>(R.id.model_ask)
            val stop = findViewById<View>(R.id.model_stop)
            fun checkSend(enabled: Boolean) {
                assertTrue(send.isShown && !stop.isShown)
                assertEquals(enabled, send.isEnabled)
                assertEquals(if (enabled) 1f else 0.45f, send.alpha, 0.01f)
            }
            checkSend(false)
            field.setText("   ")
            checkSend(false)
            field.setText("Open the clock")
            checkSend(true)
            field.text.clear()
            checkSend(false)
        }
    }

    @Test fun theFirstRunModelHintOpensTheModelPicker() = firstRunPicker(R.id.control_model_status)

    @Test fun aTypedQuestionBeforeSetupOffersAModelAndKeepsTheDraft() = firstRunPicker(R.id.model_ask)

    private fun firstRunPicker(action: Int) {
        assumeTrue(ControlService.connected == null)
        val question = "Why are leaves green?"
        ModelSession.current = null
        val monitor = instrumentation.addMonitor(ModelSettings::class.java.name, null, false)
        try {
            open(Intent(context, ControlActivity::class.java)) {
                assertEquals(getString(R.string.pip_setup_hint), findViewById<TextView>(R.id.control_model_status).text)
                findViewById<EditText>(R.id.model_prompt).setText(question)
                findViewById<View>(action).performClick()
            }
            val picker = checkNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 3000)) {
                "The first-run action did not open the model picker"
            }
            picker.awaitCommandFocus()
            instrumentation.runOnMainSync { picker.finish() }
            val home = checkNotNull(host)
            home.awaitCommandFocus()
            instrumentation.runOnMainSync {
                assertEquals(question, home.findViewById<EditText>(R.id.model_prompt).text.toString())
                assertNull(ModelSession.current)
                assertNull(ControlService.connected)
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test fun modelOnlyHomeDistinguishesLocalProcessingFromSharing() {
        assumeTrue(ControlService.connected == null)
        fun checkSummary(session: ModelSession, message: Int) {
            ModelSession.current = session
            open(Intent(context, ControlActivity::class.java)) {
                assertNull(ControlService.connected)
                assertEquals(getString(message), findViewById<TextView>(R.id.control_model_status).text.toString())
                assertEquals(getString(message), findViewById<View>(R.id.model_ask).stateDescription)
                assertEquals(0, session.requests)
            }
        }
        checkSummary(model, R.string.pip_no_access)
        checkSummary(ModelSession(PlannerConfig.phone(), null), R.string.model_on_phone)
    }

    @Test fun portraitPausesOutsideTheScrollViewportAndResumesOnReturn() {
        val motion = ValueAnimator.areAnimatorsEnabled()
        assumeTrue(context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT)
        lateinit var page: ScrollView
        lateinit var portrait: PipPortrait
        lateinit var art: ImageView
        fun View.descendants(): List<View> = if (this is ViewGroup) {
            (0 until childCount).flatMap { listOf(getChildAt(it)) + getChildAt(it).descendants() }
        } else emptyList()
        open(Intent(context, ControlActivity::class.java)) {
            val answer = findViewById<TextView>(R.id.model_status)
            page = generateSequence(answer.parent) { it.parent }.filterIsInstance<ScrollView>().first()
            portrait = page.descendants().filterIsInstance<PipPortrait>().single()
            art = portrait.descendants().filterIsInstance<ImageView>().first()
            answer.text = "Another line of the answer\n".repeat(80)
        }
        fun matches(visible: Boolean): Boolean {
            var matched = false
            instrumentation.runOnMainSync {
                val blinking = (art.drawable as? AnimationDrawable)?.isRunning == true
                val moving = visible && motion
                matched = portrait.getGlobalVisibleRect(Rect()) == visible &&
                    blinking == moving && (art.scaleY != 1f) == moving
            }
            return matched
        }
        assertTrue("Initial portrait motion did not follow system settings", waitUntil(2500) { matches(true) })
        if (!motion) assertTrue(holds(300) { matches(true) })
        instrumentation.runOnMainSync { page.scrollTo(0, page.getChildAt(0).height) }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync { assertFalse(portrait.getGlobalVisibleRect(Rect())) }
        assertTrue("The clipped portrait kept animating", waitUntil(1500) { matches(false) })
        assertTrue(holds(300) { matches(false) })
        instrumentation.runOnMainSync { page.scrollTo(0, 0) }
        assertTrue("Portrait motion did not match after scrolling", waitUntil(2500) { matches(true) })
        if (!motion) assertTrue(holds(300) { matches(true) })
    }

    @Test fun sharingNamesTheCustomServerWithoutItsPathOrKey() {
        val config = PlannerConfig("https://inference.example:9443/restricted-team/v1", "material", "test-secret")
        val session = ModelSession(config, null)
        ModelSession.current = session
        context.agentScreenAccess = false
        open(Intent(context, PipSettings::class.java)) {
            val agent = findViewById<Switch>(R.id.agent_screen_access)
            for (text in listOf(agent.text.toString(), session.description(context))) {
                assertTrue(text.contains("inference.example:9443"))
                assertFalse(text.contains("restricted-team"))
                assertFalse(text.contains("test-secret"))
            }
            assertFalse(agent.isChecked)
            assertFalse(agentScreenAccess)
            assertEquals(0, session.requests)
        }
    }

    @Test fun screenSharingRequiresASelectionAndVisionRequiresScreenSharing() {
        ModelSession.current = null
        open(Intent(context, PipSettings::class.java)) {
            assertFalse(findViewById<Switch>(R.id.agent_screen_access).isEnabled)
            assertFalse(findViewById<Switch>(R.id.agent_vision).isEnabled)
        }
        ModelSession.current = model
        context.agentScreenAccess = false
        open(Intent(context, PipSettings::class.java)) {
            val agent = findViewById<Switch>(R.id.agent_screen_access)
            val images = findViewById<Switch>(R.id.agent_vision)
            val recognition = findViewById<Switch>(R.id.agent_recognize)
            assertFalse(recognition.isShown || model.recognizeText)
            assertFalse(agent.isChecked || images.isChecked || images.isEnabled)
            agent.performClick()
            assertTrue(agentScreenAccess)
            assertFalse(agentVision)
            assertEquals(model.config.supportsVision, images.isEnabled)
            if (images.isEnabled) {
                images.performClick()
                assertTrue(agentVision)
                assertTrue(recognition.visibility == View.VISIBLE)
                assertFalse(recognition.isChecked || model.recognizeText)
                recognition.performClick()
                assertTrue(model.recognizeText)
                images.performClick()
                images.performClick()
                assertFalse(recognition.isChecked || model.recognizeText)
                recognition.performClick()
            }
            agent.performClick()
            assertFalse(model.recognizeText || recognition.isChecked)
            assertFalse(images.isChecked || images.isEnabled || agentVision || agentScreenAccess)
        }
    }

    @Test fun changingProvidersAndForgettingDoNotCarryAccess() {
        ModelSession.current = model
        context.agentScreenAccess = true
        context.agentVision = true
        ModelSession.current = ModelSession(PlannerConfig("https://two.example/v1", "material"), null)
        assertFalse(context.agentScreenAccess || context.agentVision)
        ModelSession.current = model
        open(Intent(context, ModelSettings::class.java)) {
            findViewById<View>(R.id.model_reset).performClick()
            assertNull(ModelSession.current)
        }
        ModelSession.current = model
        assertFalse(context.agentScreenAccess || context.agentVision)
    }

    @Test fun quickNavigationDefaultsOnAndPreservesAnExplicitOptOut() {
        val preferences = context.getSharedPreferences("control_options", android.content.Context.MODE_PRIVATE)
        val key = "quick_navigation"
        val saved = if (preferences.contains(key)) context.quickNavigation else null
        try {
            preferences.edit { remove(key) }
            assertTrue(context.quickNavigation)
            ModelSession.current = model
            open(Intent(context, PipSettings::class.java)) {
                val quick = findViewById<Switch>(R.id.screen_quick)
                assertTrue(quick.isChecked)
                quick.performClick()
                assertFalse(quickNavigation)
            }
            ModelSession.current = null
            open(Intent(context, PipSettings::class.java)) {
                val quick = findViewById<Switch>(R.id.screen_quick)
                assertFalse(quick.isChecked)
                assertFalse(quickNavigation)
                quick.performClick()
                assertTrue(quickNavigation)
            }
        } finally {
            preferences.edit { if (saved == null) remove(key) else putBoolean(key, saved) }
        }
    }

    @Test fun planningWhileListeningNeedsSeparateConsentAndStopsWhenAccessChanges() {
        val grant = JSONObject().put("scope", "resource.invoke chatgpt.tokens.use.direct")
            .put("access_token", "example").put("token_type", "Bearer").put("expires_in", 3600)
        val chat = ModelProvider.CHATGPT
        val config = PlannerConfig(chat.url, "demo", provider = chat, account = ProviderAccount.chatGpt("test", grant))
        val session = ModelSession(config, null)
        val previousQuick = context.quickNavigation
        val previousFollowUp = context.followUpVoiceEnabled
        val previousInterrupt = context.interruptibleVoiceEnabled
        try {
            ModelSession.current = session
            context.followUpVoiceEnabled = false
            context.quickNavigation = true
            context.earlyPlanning = true
            assertFalse(context.earlyPlanning)
            assertNull(session.predictionClient())
            open(Intent(context, PipSettings::class.java)) {
                val agent = findViewById<Switch>(R.id.agent_screen_access)
                val early = findViewById<Switch>(R.id.agent_early_planning)
                val quick = findViewById<Switch>(R.id.screen_quick)
                assertFalse(findViewById<Switch>(R.id.agent_live).isShown)
                assertTrue(early.isShown && !early.isEnabled)
                agent.performClick()
                assertTrue(early.isEnabled && !early.isChecked)
                agentLive = true
                assertFalse(agentLive)
                val followUp = findViewById<Switch>(R.id.pip_follow_up_voice)
                for (switch in listOf(early, quick, agent, followUp)) {
                    early.performClick()
                    assertTrue(earlyPlanning)
                    val client = requireNotNull(session.predictionClient())
                    switch.performClick()
                    assertFalse(earlyPlanning || early.isChecked)
                    if (switch === followUp) assertFalse(early.isEnabled)
                    assertNull(session.predictionClient())
                    // An empty goal never reaches a provider, even if cancellation fails.
                    assertEquals(PlannerError.CANCELLED, client.plan("").error)
                    if (switch !== early) switch.performClick()
                    assertFalse(earlyPlanning)
                    assertTrue(early.isEnabled)
                }
                early.performClick()
                val client = requireNotNull(session.predictionClient())
                ModelSession.current = ModelSession(config, null)
                agentScreenAccess = true
                assertFalse(earlyPlanning)
                assertNull(session.predictionClient())
                assertEquals(PlannerError.CANCELLED, client.plan("").error)
            }
        } finally {
            context.quickNavigation = previousQuick
            context.followUpVoiceEnabled = previousFollowUp
            context.interruptibleVoiceEnabled = previousInterrupt
        }
    }

    @Test fun realtimeConsentDoesNotEnableChatGptPredictions() {
        val session = ModelSession(PlannerConfig("http://127.0.0.1:1234/v1", "realtime/demo"), null)
        ModelSession.current = session
        context.agentScreenAccess = true
        context.agentLive = true
        context.earlyPlanning = true
        assertTrue(context.agentLive)
        assertFalse(context.earlyPlanning)
        assertNull(session.predictionClient())
        open(Intent(context, PipSettings::class.java)) {
            assertTrue(findViewById<Switch>(R.id.agent_live).isChecked)
            assertFalse(findViewById<Switch>(R.id.agent_early_planning).isShown)
        }
    }

    @Test fun differentAccountOnTheSameModelStartsWithGoalOnly() {
        fun session(key: String) = ModelSession(PlannerConfig("https://one.example/v1", "material", key), null)
        ModelSession.current = session("first")
        open(Intent(context, PipSettings::class.java)) {
            val text = findViewById<Switch>(R.id.agent_screen_access)
            val images = findViewById<Switch>(R.id.agent_vision)
            if (!text.isChecked) text.performClick()
            if (images.isEnabled && !images.isChecked) images.performClick()
            assertTrue(agentScreenAccess)
        }
        ModelSession.current = session("second")
        open(Intent(context, PipSettings::class.java)) {
            assertFalse(findViewById<Switch>(R.id.agent_screen_access).isChecked)
            assertFalse(findViewById<Switch>(R.id.agent_vision).isChecked)
        }
    }
}

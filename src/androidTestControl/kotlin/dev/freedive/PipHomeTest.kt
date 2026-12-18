package dev.freedive

import android.app.Activity
import android.content.Intent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.Switch
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        val activity = instrumentation.startActivitySync(
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        host = activity
        activity.awaitCommandFocus()
        instrumentation.runOnMainSync {
            assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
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
            assertFalse(agent.isChecked || images.isChecked || images.isEnabled)
            agent.performClick()
            assertTrue(agentScreenAccess)
            assertFalse(agentVision)
            assertEquals(model.config.supportsVision, images.isEnabled)
            if (images.isEnabled) {
                images.performClick()
                assertTrue(agentVision)
            }
            agent.performClick()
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

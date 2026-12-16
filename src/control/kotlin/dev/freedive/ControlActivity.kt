package dev.freedive

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

class ControlActivity : Activity() {
    private lateinit var access: TextView
    private lateinit var toggle: Button
    private lateinit var setup: Button
    private lateinit var summary: TextView
    private lateinit var test: LinearLayout
    private lateinit var goal: EditText
    private lateinit var status: TextView
    private lateinit var ask: Button
    private lateinit var review: Button
    private lateinit var stop: Button
    private val worker = Executors.newSingleThreadExecutor()
    private var pending: PlannerClient? = null
    private var approval: (() -> Unit)? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        }
        with(ControlViews(this)) {
            access = label(size = 16, color = mint)
            val settings = button(R.string.control_open_settings, R.id.control_access).apply {
                setOnClickListener {
                    try {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    } catch (_: ActivityNotFoundException) {
                        access.setText(R.string.control_settings_error)
                    } catch (_: SecurityException) {
                        access.setText(R.string.control_settings_error)
                    }
                }
            }
            toggle = button(R.string.control_show, R.id.control_toggle, mint).apply {
                setOnClickListener {
                    val service = ControlService.connected
                    if (service == null) {
                        access.setText(R.string.control_unavailable)
                    } else if (service.showing) {
                        service.hide()
                        refresh()
                    } else if (service.showHandle()) {
                        moveTaskToBack(true)
                    } else access.setText(R.string.control_unavailable)
                }
            }
            setup = button(R.string.control_model_setup, R.id.control_model).apply {
                setOnClickListener { startActivity(Intent(this@ControlActivity, ModelSettings::class.java)) }
            }
            summary = label(size = 15, color = mint).apply { id = R.id.control_model_status }
            goal = field(R.string.model_test_hint, R.id.model_prompt).apply {
                onEdit { cancel(null) }
            }
            ask = button(R.string.model_ask, R.id.model_ask, mint).apply {
                setOnClickListener { requestPlan() }
            }
            review = button(R.string.confirm, R.id.model_review, mint).apply {
                visibility = View.GONE
                setOnClickListener {
                    val approved = approval
                    cancel(null)
                    approved?.invoke()
                }
            }
            stop = button(R.string.stop, R.id.model_stop, rose).apply {
                setOnClickListener { cancel(R.string.model_cancelled) }
            }
            status = label(size = 16).apply {
                id = R.id.model_status
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            test = column().apply {
                line(label(R.string.model_test_intro))
                line(goal)
                row(ask, stop, stack = compact)
                line(status)
                line(review)
            }
            setContentView(page {
                line(title(R.string.control_heading, 29), 0)
                line(label(R.string.control_subheading))
                line(access, 18)
                line(label(R.string.control_disclosure, 15))
                line(label(R.string.control_privacy, 15))
                line(toggle)
                line(settings)
                line(label(R.string.control_how, 15))
                line(title(R.string.control_custom), 24)
                line(label(R.string.control_cost))
                line(summary)
                line(setup)
                line(test, 0)
                line(title(R.string.control_try), 20)
                line(label(R.string.control_example, 17, mint))
                line(label(R.string.control_try_hint, 15))
                line(button(R.string.control_back).apply { setOnClickListener { finish() } }, 16)
            })
        }
    }

    private fun refresh() {
        val service = ControlService.connected
        access.setText(if (service == null) R.string.control_not_enabled else R.string.control_enabled)
        toggle.visibility = if (service != null) View.VISIBLE else View.GONE
        toggle.setText(if (service?.showing == true) R.string.control_hide else R.string.control_show)
        val session = ModelSession.current
        test.visibility = if (session == null) View.GONE else View.VISIBLE
        setup.setText(if (session == null) R.string.control_model_setup else R.string.control_model_edit)
        summary.text = if (session == null) getString(R.string.control_model_off) else {
            getString(R.string.control_model_ready, session.config.model, session.config.baseUrl) +
                "\n" + session.quote(this)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onWindowFocusChanged(focused: Boolean) {
        super.onWindowFocusChanged(focused)
        if (!::status.isInitialized) return
        if (focused) refresh() else if (pending != null || approval != null) cancel(R.string.model_cancelled)
    }

    override fun onPause() {
        cancel(null)
        super.onPause()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun cancel(reason: Int?) {
        pending?.cancel()
        pending = null
        approval = null
        status.removeCallbacks(expire)
        ask.isEnabled = true
        review.visibility = View.GONE
        status.text = reason?.let { getString(it) }.orEmpty()
    }

    private val expire = Runnable { cancel(R.string.preview_expired) }

    private fun requestPlan() {
        val session = ModelSession.current ?: return
        cancel(null)
        if (!hasWindowFocus() || goal.text.hasAmbiguousFormatting()) return cancel(R.string.model_invalid)
        val text = goal.text.toString()
        if (parseCommand(text) == Command.Stop) return cancel(R.string.stopped)
        plannerInputError(text, emptyList())?.let {
            return cancel(if (it == PlannerError.REFUSED) R.string.model_refused else R.string.model_invalid)
        }
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(goal.windowToken, 0)
        val client = PlannerClient(session.config)
        pending = client
        ask.isEnabled = false
        status.text = getString(R.string.model_pending, session.config.model)
        worker.execute {
            if (ModelSession.current !== session) client.cancel()
            val result = client.plan(text)
            runOnUiThread {
                if (client !== pending) return@runOnUiThread
                pending = null
                ask.isEnabled = true
                if (!hasWindowFocus() || ModelSession.current !== session || goal.text.toString() != text) {
                    return@runOnUiThread cancel(R.string.model_cancelled)
                }
                val destination = (result.steps.singleOrNull() as? ControlStep.Open)?.destination
                val cost = session.usage(this, result.usage)
                if (result.error != null || destination == null) {
                    status.text = getString(R.string.model_with_cost, getString(result.problem() ?: R.string.model_other), cost)
                    return@runOnUiThread
                }
                val name = destination.displayName(this)
                status.text = getString(R.string.model_with_cost, getString(R.string.handoff_question, name), cost)
                review.text = getString(R.string.model_open, name)
                review.visibility = View.VISIBLE
                val shown = SystemClock.elapsedRealtime()
                status.postDelayed(expire, Session.LIFETIME_MS)
                approval = {
                    if (hasWindowFocus() && ModelSession.current === session && text == goal.text.toString() &&
                        !goal.text.hasAmbiguousFormatting() &&
                        SystemClock.elapsedRealtime() - shown in 0 until Session.LIFETIME_MS) {
                        try {
                            startActivity(destination.intent())
                            status.setText(R.string.handoff_result)
                        } catch (_: ActivityNotFoundException) {
                            status.text = getString(R.string.handoff_unavailable, name)
                        } catch (_: SecurityException) {
                            status.setText(R.string.handoff_blocked)
                        }
                    } else cancel(R.string.preview_expired)
                }
            }
        }
    }
}

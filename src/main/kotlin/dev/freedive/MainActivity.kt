package dev.freedive

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*

class MainActivity : Activity() {
    private val session = Session()
    private val voice by lazy { LocalVoice(this) }
    private val items = listOf(Item(1, "Tide"), Item(2, "Reef"))
    private var screen = Screen(0, items)
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var confirm: Button
    private lateinit var list: LinearLayout
    private lateinit var detail: TextView
    private var verifying: Item? = null
    private val dark = Color.rgb(6, 22, 32)
    private val panel = Color.rgb(20, 47, 60)
    private val mint = Color.rgb(119, 235, 208)
    private val muted = Color.rgb(171, 197, 209)
    private val assistant = BuildConfig.FLAVOR == "assistant"
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun tile(tint: Int) = GradientDrawable().apply {
        setColor(tint)
        cornerRadius = dp(16).toFloat()
    }

    private fun LinearLayout.label(value: String, size: Int, tint: Int = muted) =
        TextView(this@MainActivity).also {
            it.text = value
            it.textSize = size.toFloat()
            it.setTextColor(tint)
            it.setPadding(0, dp(6), 0, dp(6))
            addView(it)
        }

    private fun LinearLayout.row() = LinearLayout(this@MainActivity).also {
        it.gravity = Gravity.CENTER_VERTICAL
        addView(it, -1, -2)
    }

    private fun LinearLayout.cell(view: View, weight: Float = 1f) {
        addView(view, LinearLayout.LayoutParams(0, -2, weight).apply {
            setMargins(dp(2), dp(4), dp(2), dp(4))
        })
    }

    private fun LinearLayout.control(value: String, primary: Boolean = false, click: () -> Unit) =
        Button(this@MainActivity).also {
            it.text = value
            it.textSize = 14f
            it.isAllCaps = false
            it.setPadding(dp(6), dp(10), dp(6), dp(10))
            it.background = tile(if (primary) mint else panel)
            it.setTextColor(if (primary) dark else Color.WHITE)
            it.setOnClickListener { click() }
            cell(it)
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = dark
        window.navigationBarColor = dark
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(18))
        }
        with(column) {
            label(if (assistant) "ASSISTANT   /   ON DEVICE" else "TYPED   /   ON DEVICE", 12, mint)
            label("Freedive", 32, Color.WHITE).setTypeface(null, Typeface.BOLD)
            list = row()
            detail = label("", 17, mint)
            detail.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                val item = verifying ?: return@addOnLayoutChangeListener
                verifying = null
                val visible = detail.isShown && detail.getGlobalVisibleRect(Rect())
                status.text = if (item.verifiesDetail(detail.text, visible))
                    "Verified in demo · ${item.label}" else "Could not verify the detail."
            }
            renderList()
            val examples = row()
            for (example in listOf("Where is Tide?", "Open it", "Open Reef")) {
                examples.control(example) { submit(example) }
            }
            input = EditText(this@MainActivity).apply {
                hint = "Try “Open Wi-Fi settings”"
                setTextColor(Color.WHITE)
                setHintTextColor(muted)
                textSize = 17f
                background = tile(panel)
                setPadding(dp(16), dp(16), dp(16), dp(16))
                setSingleLine()
                imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                setOnEditorActionListener { _, id, _ ->
                    if (id == EditorInfo.IME_ACTION_GO) { preview(); true } else false
                }
            }
            addView(input, -1, -2)
            status = label("Ask where something is or preview an action.", 16, Color.WHITE)
            status.minHeight = dp(56)
            status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            with(row()) {
                if (assistant) control("Speak") { listen() }
                control("Preview") { preview() }
                confirm = control("Confirm", true) { dispatch() }
                control("Stop") { stop("Stopped. No action pending.") }
            }
            ready(false)
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    voice.cancel()
                    session.edit()
                    ready(false)
                    if (detail.visibility == View.VISIBLE) renderList()
                    status.text = "Preview before confirming."
                }
            })
            label("TRY A HANDOFF", 12, mint)
            with(row()) {
                control("Camera") { submit("Open camera") }
                control("Wi-Fi") { submit("Open Wi-Fi settings") }
                control("Change list") {
                    val changed = if (screen.visible.size == 2) items + Item(3, "Tide") else items
                    screen = Screen(screen.revision + 1, changed)
                    stop("List changed. Preview again.")
                }
            }
            if (assistant) {
                label("Optional · Replace your default assistant to find visible labels in other apps. Android may share screen context on invocation. No automatic taps.", 14)
                row().control("Choose digital assistant") { chooseAssistant() }
            }
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(dark)
            addView(column)
            setOnApplyWindowInsetsListener { view, insets ->
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or
                        WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                }
                insets
            }
        })
    }

    private fun renderList(point: Item? = null) {
        verifying = null
        list.removeAllViews()
        detail.visibility = View.GONE
        for (item in screen.visible) {
            val selected = item == point
            list.cell(TextView(this).apply {
                text = item.label
                isSelected = selected
                gravity = Gravity.CENTER
                textSize = 21f
                setPadding(0, dp(18), 0, dp(18))
                background = tile(if (selected) mint else panel)
                setTextColor(if (selected) dark else Color.WHITE)
            })
        }
    }

    private fun ready(value: Boolean) {
        confirm.isEnabled = value
        confirm.alpha = if (value) 1f else 0.4f
    }

    private fun stop(reason: String) {
        voice.cancel()
        session.cancel()
        ready(false)
        renderList()
        status.text = reason
    }

    override fun onPause() {
        if (session.hasPendingWork || voice.isListening || verifying != null) {
            stop("Session paused. Preview again.")
        }
        super.onPause()
    }

    private fun submit(text: String) {
        input.setText(text)
        preview()
    }

    private fun preview() {
        voice.cancel()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
        val command = input.text.toString()
        val action = session.preview(command, screen)
        ready(action is Action.Open || action is Action.Handoff)
        renderList((action as? Action.Point)?.item ?: (action as? Action.Open)?.item)
        status.text = when (action) {
            is Action.Point -> "Found ${action.item.label}. Say or type “Open it” to preview."
            is Action.Handoff -> "Open ${action.destination.title} in Android?"
            is Action.Open -> "Open ${action.item.label} in this list?"
            null -> {
                val parsed = parseCommand(command)
                val name = ((parsed as? Command.Guide)?.name ?: (parsed as? Command.Open)?.name)
                    ?.let(::demoLabel)
                when {
                    parsed == Command.Stop -> "Stopped. No action pending."
                    parsed == Command.FollowUp -> "Find a target first."
                    name != null && screen.visible.count { it.label.equals(name, true) } > 1 ->
                        "Multiple matches. Change the list and try again."
                    else -> "No match. Try “Where is Tide?” or “Open camera”."
                }
            }
        }
    }

    private fun dispatch() {
        ready(false)
        when (val action = session.confirm(input.text.toString(), screen)) {
            null, is Action.Point -> stop("Preview expired. Try again.")
            is Action.Handoff -> handoff(action.destination)
            is Action.Open -> {
                val item = screen.unique(action.item.label) ?: return stop("Item unavailable.")
                detail.text = item.detailText ?: return stop("Detail unavailable.")
                verifying = item
                status.text = "Checking the detail."
                detail.visibility = View.VISIBLE
            }
        }
    }

    private fun handoff(destination: Destination) {
        try {
            startActivity(destination.intent())
            status.text = "Handed off to Android. No change verified."
        } catch (_: ActivityNotFoundException) {
            stop("No app available for ${destination.title}.")
        } catch (_: SecurityException) {
            stop("Android blocked this handoff.")
        }
    }

    private fun chooseAssistant() {
        if (android.os.Build.VERSION.SDK_INT < 31 || !assistant) return
        stop("Assistant selection is optional.")
        val role = getSystemService(RoleManager::class.java)
        when {
            !role.isRoleAvailable(RoleManager.ROLE_ASSISTANT) -> status.text = "Role unavailable."
            role.isRoleHeld(RoleManager.ROLE_ASSISTANT) -> status.text = "Use your assistant gesture over another app."
            else -> try {
                startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                stop("Choose Freedive under Default apps in Android Settings.")
            } catch (_: SecurityException) {
                stop("Android blocked assistant settings.")
            }
        }
    }

    private fun listen() {
        session.edit()
        ready(false)
        renderList()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        status.text = "Listening on device…"
        voice.start({ status.text = it }, ::submit, { stop(it) })
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(code, permissions, grants)
        if (code == 1) status.text = if (grants.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            "Microphone enabled. Tap Speak to begin." else "Microphone off. Type a command instead."
    }
}

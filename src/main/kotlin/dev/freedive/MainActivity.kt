package dev.freedive

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowInsets
import android.widget.*

class MainActivity : Activity() {
    private val session = Session()
    private val items = listOf(Item(1, "Tide"), Item(2, "Reef"))
    private var screen = Screen(0, items)
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var confirm: Button
    private lateinit var cancel: Button
    private lateinit var list: TextView
    private lateinit var detail: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val spacing = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(spacing, spacing, spacing, spacing)
        }
        fun label(value: String, size: Float) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(Color.rgb(12, 55, 71))
            setPadding(0, spacing / 2, 0, spacing / 2)
            column.addView(this)
        }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value
            isAllCaps = false
            setOnClickListener { action() }
            column.addView(this)
        }

        label("Freedive", 32f)
        label("OFFLINE   /   DEMO LIST", 13f)
        list = label("", 22f)
        detail = label("", 18f)
        renderList()
        input = EditText(this).apply {
            hint = "Open Tide"
            isSingleLine = true
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            column.addView(this)
        }
        button("Preview") { preview() }
        status = label("Try “Open Tide”, “Open Reef” or “Open Wi-Fi settings”.", 17f)
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        confirm = button("Confirm") { dispatch() }
        cancel = button("Cancel") { stop("Cancelled. No action taken.") }
        controls(false)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                stop("Preview the command before confirming.")
            }
        })
        label("TEST A SCREEN CHANGE", 13f)
        button("Add or remove a second Tide") {
            val changed = if (screen.visible.size == items.size) items + Item(3, "Tide") else items
            screen = Screen(screen.revision + 1, changed)
            renderList()
            stop("List changed. Preview again.")
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.rgb(241, 249, 248))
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

    private fun renderList() {
        list.text = screen.visible.joinToString("   ·   ") { it.label }
        detail.visibility = View.GONE
    }

    private fun controls(active: Boolean) {
        confirm.isEnabled = active
        cancel.isEnabled = active
    }

    private fun stop(reason: String) {
        session.cancel()
        controls(false)
        status.text = reason
    }

    override fun onPause() {
        if (confirm.isEnabled) stop("Preview expired. Try again.")
        super.onPause()
    }

    private fun preview() {
        val command = input.text.toString()
        val action = session.preview(command, screen)
        controls(action != null)
        status.text = when (action) {
            Action.WifiSettings -> "Open Android Wi-Fi settings? You control any changes."
            is Action.Open -> "Open ${action.item.label} in the demo list?"
            null -> {
                val name = command.trim().lowercase().removePrefix("open ").trim()
                if (screen.visible.count { it.label.lowercase() == name } > 1)
                    "Multiple items match. Remove the duplicate and try again."
                else "No unique match. Try “Open Reef” or “Open Wi-Fi settings”."
            }
        }
    }

    private fun dispatch() {
        controls(false)
        when (val action = session.confirm(input.text.toString(), screen)) {
            null -> stop("Preview expired. Try again.")
            Action.WifiSettings -> try {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                status.text = "Handed off to Settings. No setting change verified."
            } catch (_: ActivityNotFoundException) {
                stop("Wi-Fi settings unavailable.")
            } catch (_: SecurityException) {
                stop("Android blocked this handoff.")
            }
            is Action.Open -> {
                val item = screen.visible.singleOrNull { it.id == action.item.id }
                    ?: return stop("Item unavailable.")
                detail.text = when (item.id) {
                    1 -> "Tide · High water at noon"
                    2 -> "Reef · Sheltered lagoon"
                    else -> return stop("Detail unavailable.")
                }
                detail.visibility = View.VISIBLE
                status.text = if (detail.isShown && detail.text.startsWith(action.item.label + " · "))
                    "Verified in demo · ${item.label}" else "Could not verify the detail."
            }
        }
    }
}

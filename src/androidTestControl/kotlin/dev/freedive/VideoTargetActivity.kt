package dev.freedive

import android.app.Activity
import android.app.Dialog
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.SurroundingText
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView

// Disposable video catalog in the test APK. It has no network or media dependencies.
class VideoTargetActivity : Activity() {
    private var submissions = 0
    private var selections = 0
    private var starts = 0
    private var route: String? = null

    private fun page() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        fitsSystemWindows = true
        isFocusableInTouchMode = true
        requestFocus()
    }

    private fun row(label: CharSequence?, click: View.OnClickListener? = null) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        minimumHeight = (56 * resources.displayMetrics.density).toInt()
        if (click != null) setOnClickListener(click)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (intent.hasExtra("loaded")) {
            results(false)
            return
        }
        if (intent.hasExtra("mediaTitle")) {
            val title = "The Start of the Alpine Season"
            val library = page()
            library.addView(row("Clip library"))
            val clip = LinearLayout(this)
            clip.contentDescription = "The Start of the Alpine Season - 6 minutes, 14 seconds -  - Field Notes - 18 thousand views - 4h ago - play video"
            clip.addView(row(title).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
            clip.setOnClickListener {
                route = "Library"
                player(title)
            }
            library.addView(clip)
            library.addView(row("Play") { setContentView(row("Unexpected playback")) })
            setContentView(library)
            return
        }
        val input = object : EditText(this) {
            private var pendingUntil = 0L
            override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
                if (intent.hasExtra("delayConnection") && action == AccessibilityNodeInfo.ACTION_SET_TEXT) {
                    pendingUntil = SystemClock.elapsedRealtime() + 850
                    postDelayed({ getSystemService(InputMethodManager::class.java)?.restartInput(this) }, 875)
                }
                return super.performAccessibilityAction(action, arguments)
            }

            override fun onCreateInputConnection(outAttrs: EditorInfo?): InputConnection? {
                val current = super.onCreateInputConnection(outAttrs) ?: return null
                if (!intent.hasExtra("delayConnection")) return current
                return object : InputConnectionWrapper(current, false) {
                    override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? =
                        if (SystemClock.elapsedRealtime() < pendingUntil) null
                        else super.getSurroundingText(beforeLength, afterLength, flags)
                }
            }
        }.apply {
            id = android.R.id.input
            hint = "Search"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { field, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) submit(field.text.toString(), "Keyboard")
                else setContentView(row("Unexpected action"))
                true
            }
        }
        val catalog = page()
        catalog.addView(row("Clip library"))
        if (intent.hasExtra("scope")) {
            catalog.addView(row("Online").apply { isSelected = true })
            catalog.addView(row("Local"))
        }
        catalog.addView(input)
        catalog.addView(row("Find") { submit(input.text.toString(), "Button") })
        if ("dev.freedive.SearchPanel".equals(intent.component?.className)) {
            val home = page()
            home.addView(row("Clip library"))
            home.addView(row("Search") { setContentView(catalog) })
            setContentView(home)
        } else setContentView(catalog)
    }

    private fun submit(query: String?, source: String?) {
        submissions++
        route = source
        if (!"amber".equals(query) || submissions != 1) {
            setContentView(row("No matching clips"))
            return
        }
        if (intent.hasExtra("ambiguous")) {
            val page = page()
            page.addView(row("Search results for amber"))
            page.addView(row("Amber schedule.txt") { setContentView(row("Unexpected report")) })
            page.addView(row("Amber schedule.pdf") { setContentView(row("Unexpected report")) })
            setContentView(page)
            return
        }
        if (intent.hasExtra("searchStatus")) {
            setContentView(row("Searching for $query"))
            return
        }
        val loading = row("Loading clips")
        setContentView(loading)
        loading.postDelayed({ results(intent.hasExtra("sorted")) }, 2_000)
    }

    private fun results(sorted: Boolean) {
        val page = page()
        page.addView(row("Search results for amber"))
        page.addView(when {
            sorted -> row("Newest first")
            intent.hasExtra("filterMenu") -> row("More options") { filterMenu() }
            else -> row("Sort by newest") { results(true) }
        })
        val recent = row("Amber orchard") { player("Amber orchard") }
        val earlier = row("Amber estuary") { player("Amber estuary") }
        page.addView(if (sorted) recent else earlier)
        page.addView(if (sorted) earlier else recent)
        if (intent.hasExtra("otherResult")) page.addView(row("Cedar crossing") { player("Cedar crossing") })
        if (intent.hasExtra("previewClock")) {
            val time = row("0 minutes 0 seconds of 1 minute 40 seconds") { setContentView(row("Unexpected seek")) }
            val remaining = row("1:40")
            val player = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val caption = row("")
            player.addView(caption)
            player.addView(time)
            player.addView(remaining)
            page.addView(player)
            fun tick(second: Int) {
                if (!time.isAttachedToWindow || second > 15) return
                time.text = "0 minutes $second seconds of 1 minute 40 seconds"
                remaining.text = "1:${40 - second}"
                caption.text = if (second % 2 == 0) "near the mountain" else "through the fog"
                time.postDelayed({ tick(second + 1) }, 1000)
            }
            time.postDelayed({ tick(1) }, 1000)
        }
        setContentView(page)
    }

    @Suppress("DEPRECATION")
    private fun filterMenu() {
        val popup = Dialog(this)
        val list = object : LinearLayout(this) {
            override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo?) {
                super.onInitializeAccessibilityNodeInfo(info)
                info?.collectionInfo = AccessibilityNodeInfo.CollectionInfo.obtain(2, 1, false)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        fun entry(label: String, index: Int) {
            val item = object : LinearLayout(this) {
                override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo?) {
                    super.onInitializeAccessibilityNodeInfo(info)
                    info?.collectionItemInfo = AccessibilityNodeInfo.CollectionItemInfo.obtain(index, 1, 0, 1, false)
                }
            }
            item.addView(row(label), LinearLayout.LayoutParams((224 * resources.displayMetrics.density).toInt(), -2))
            item.setOnClickListener {
                popup.dismiss()
                if (index == 0) filters() else setContentView(row("Unexpected option"))
            }
            list.addView(item)
        }
        entry("Search filters", 0)
        entry("Help", 1)
        popup.setContentView(list)
        popup.show()
    }

    private fun filters() {
        val page = page()
        page.addView(row("Search filters"))
        if (intent.getBooleanExtra("filterMenu", false)) {
            page.addView(row("Sort by newest") { results(true) })
        } else {
            val heading = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }
            if (intent.getBooleanExtra("privateLabel", false)) {
                heading.addView(object : TextView(this) {
                    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo?) {
                        super.onInitializeAccessibilityNodeInfo(info)
                        if (info == null) return
                        info.isEditable = true
                        info.inputType = android.text.InputType.TYPE_CLASS_TEXT
                        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)
                    }
                }.apply { text = "Private heading" })
            } else heading.addView(row("Prioritize"))
            val choice = Spinner(this, Spinner.MODE_DROPDOWN)
            val choices = if (intent.getBooleanExtra("unfamiliarOrder", false)) arrayOf("Relevance", "Zuletzt geändert")
                else arrayOf("Relevance", "Popularity")
            choice.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices)
            heading.addView(choice)
            page.addView(heading)
        }
        page.addView(row("Apply") { setContentView(row("Unexpected option")) })
        setContentView(page)
    }

    private fun player(title: String?) {
        selections++
        val page = page()
        page.addView(row(title))
        val count = row(null)
        val play = row("Play")
        play.setOnClickListener {
            starts++
            play.text = if (starts == 1) "Pause" else "Repeated"
            count.text = StringBuilder().append(route).append(" ").append(submissions)
                .append(" selected ").append(selections).append(" started ").append(starts)
        }
        page.addView(play)
        page.addView(count)
        setContentView(page)
    }
}

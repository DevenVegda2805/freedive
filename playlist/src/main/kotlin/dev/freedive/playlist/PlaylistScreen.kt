package dev.freedive.playlist

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewStructure
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

internal class PlaylistScreen(private val context: Context, describe: (ViewStructure) -> Unit) {
    private val ink = Color.rgb(7, 23, 31)
    private val mint = Color.rgb(137, 236, 214)
    private val panel = Color.rgb(21, 46, 58)
    private val muted = Color.rgb(172, 197, 207)
    private fun dp(size: Int) = (size * context.resources.displayMetrics.density).roundToInt()

    private fun tile(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(18).toFloat()
        setColor(color)
    }

    private fun label(textId: Int, size: Int, tint: Int = Color.WHITE) = TextView(context).apply {
        setText(textId)
        textSize = size.toFloat()
        setTextColor(tint)
    }

    private fun button(textId: Int) = Button(context).apply {
        setText(textId)
        textSize = 15f
        isAllCaps = false
        minHeight = dp(50)
        setTextColor(mint)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), tile(panel), null)
    }

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private fun LinearLayout.line(view: View, gap: Int = 0) {
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(gap)
        })
    }

    val root = ScrollView(context)
    private val heading = label(R.string.playlists, 34).apply {
        isAccessibilityHeading = true
        setTypeface(null, Typeface.BOLD)
    }
    val back = button(R.string.back).apply { id = R.id.back }
    val search = button(R.string.search).apply { id = R.id.search }
    private val form = column()
    private val song = object : EditText(context) {
        override fun onProvideStructure(structure: ViewStructure) {
            super.onProvideStructure(structure)
            structure.setText("")
        }
    }.apply {
        id = R.id.song
        setHint(R.string.song)
        setSingleLine()
        textSize = 18f
        minHeight = dp(56)
        setTextColor(Color.WHITE)
        setHintTextColor(muted)
        background = tile(panel)
        setPadding(dp(18), dp(12), dp(18), dp(12))
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }
    private val status = label(R.string.search_help, 16, muted).apply {
        id = R.id.search_status
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val find = button(R.string.find).apply {
        id = R.id.find
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), tile(mint), null)
        setTextColor(ink)
        setOnClickListener { findSongs() }
    }
    val open = column().apply {
        // Present one named action through the title.
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val title = object : TextView(context) {
        override fun onProvideStructure(structure: ViewStructure) {
            super.onProvideStructure(structure)
            describe(structure)
        }
    }.apply {
        setText(R.string.weekend)
        setOnClickListener { if (open.isClickable) open.performClick() }
        textSize = 25f
        setTextColor(Color.WHITE)
        setTypeface(null, Typeface.BOLD)
    }
    private val subtitle = label(R.string.track_count, 15, muted)
    private val chevron = ImageView(context).apply { setImageResource(R.drawable.chevron) }
    private val second = column()
    private val demo = column()
    val hint = label(R.string.guidance, 16, muted)
    val ask = button(R.string.ask_assistant).apply {
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), tile(mint), null)
        setTextColor(ink)
    }
    val duplicate = button(R.string.duplicate).apply { id = R.id.toggle_duplicate }
    val replace = button(R.string.replace)
    private val tracks = column().apply { id = R.id.tracks }
    private val tracksHeading = label(R.string.tracks, 20).apply { isAccessibilityHeading = true }
    private val tracksMeta = label(R.string.track_count, 15, muted)
    private val songs = mutableMapOf<TextView, View>()
    private val lastTrack = label(R.string.last_ferry, 18).apply { id = R.id.last_track }

    init {
        root.setBackgroundColor(ink)
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val page = column()
        val gutter = dp(maxOf(20, (context.resources.configuration.screenWidthDp - 480) / 2))
        page.setPadding(gutter, dp(22), gutter, dp(24))
        root.addView(page)
        page.line(label(R.string.library, 13, mint).apply {
            gravity = Gravity.CENTER_VERTICAL
            letterSpacing = 0.12f
            compoundDrawablePadding = dp(10)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.music_mark, 0, 0, 0)
        })
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            val config = resources.configuration
            if (config.screenWidthDp < 300 * config.fontScale) {
                orientation = LinearLayout.VERTICAL
                line(heading)
            } else {
                addView(heading, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            addView(search)
            addView(back)
        }
        page.line(header, 12)
        page.line(form, 18)
        form.line(song)
        form.line(find, 12)
        form.line(status, 16)
        song.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            findSongs()
            true
        }
        song.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(text: Editable?) {
                if (form.isShown) searchHint(R.string.search_help)
            }
        })
        page.line(open, 18)
        open.background = tile(panel)
        open.clipToOutline = true
        val cover = ImageView(context).apply {
            adjustViewBounds = true
            setImageResource(R.drawable.weekend_cover)
        }
        val caption = LinearLayout(context).apply {
            setPadding(dp(18), dp(14), dp(18), dp(16))
            gravity = Gravity.CENTER_VERTICAL
        }
        caption.addView(column().apply {
            addView(title)
            line(subtitle, 2)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        caption.addView(chevron)
        if (context.resources.configuration.screenHeightDp < 480) {
            open.orientation = LinearLayout.HORIZONTAL
            cover.scaleType = ImageView.ScaleType.CENTER_CROP
            open.addView(cover, dp(96), MATCH_PARENT)
            open.addView(caption, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        } else {
            open.line(cover)
            open.line(caption)
        }
        page.line(second, 12)
        second.background = tile(panel)
        second.setPadding(dp(18), dp(14), dp(18), dp(16))
        second.line(label(R.string.weekend, 25).apply { setTypeface(null, Typeface.BOLD) })
        second.line(label(R.string.another_mix, 15, muted), 2)

        page.line(demo, 26)
        demo.line(label(R.string.try_freedive, 20).apply { isAccessibilityHeading = true })
        hint.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        hint.setLineSpacing(dp(3).toFloat(), 1f)
        demo.line(hint, 6)
        demo.line(ask, 16)
        demo.line(duplicate, 10)
        demo.line(replace, 10)

        page.line(tracks, 26)
        tracks.line(tracksHeading)
        tracks.line(tracksMeta, 4)
        addTrack(R.string.track_one, label(R.string.golden_hour, 18), R.string.time_one)
        addTrack(R.string.track_two, label(R.string.sea_glass, 18), R.string.time_two)
        addTrack(R.string.track_three, lastTrack, R.string.time_three)
    }

    private fun addTrack(index: Int, name: TextView, time: Int) {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            addView(label(index, 14, mint))
            name.setPadding(dp(18), dp(6), dp(12), dp(6))
            addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(label(time, 14, muted))
        }
        tracks.line(row, 4)
        songs[name] = row
    }

    private fun searchHint(message: Int) {
        tracks.visibility = View.GONE
        status.setText(message)
        status.visibility = View.VISIBLE
    }

    private fun findSongs() {
        if (!form.isShown) return
        root.requestFocus()
        root.windowInsetsController?.hide(WindowInsets.Type.ime())
        val query = song.text.toString().trim()
        if (query.isEmpty()) return searchHint(R.string.search_empty)
        for ((name, row) in songs) {
            row.visibility = if (name.text.contains(query, ignoreCase = true)) View.VISIBLE else View.GONE
        }
        if (songs.values.none { it.visibility == View.VISIBLE }) return searchHint(R.string.search_missing)
        status.visibility = View.GONE
        tracks.visibility = View.VISIBLE
    }

    fun clearSearch() {
        song.text.clear()
        searchHint(R.string.search_help)
    }

    fun matches(state: PlaylistState): Boolean {
        if (state.searching) return false
        val bounds = Rect()
        if (!title.isShown || !title.isEnabled || title.alpha <= 0 || !open.isEnabled ||
            title.text.toString() != context.getString(R.string.weekend) ||
            !subtitle.isShown || subtitle.alpha <= 0f ||
            subtitle.text.toString() != context.getString(if (state.remixed) R.string.remixed else R.string.track_count) ||
            !title.getGlobalVisibleRect(bounds) || bounds.width() != title.width ||
            bounds.height() != title.height || second.isShown) return false
        return if (state.detail) {
            val expected = if (state.remixed) R.string.morning_light else R.string.last_ferry
            title.id == R.id.weekend_detail && tracks.isShown && back.isShown && back.isEnabled &&
                lastTrack.isShown && lastTrack.alpha > 0f && lastTrack.text.toString() == context.getString(expected)
        } else {
            title.id == R.id.weekend_title && open.isClickable && !tracks.isShown
        }
    }

    fun render(state: PlaylistState, replacing: Boolean) {
        if (form.isShown) root.windowInsetsController?.hide(WindowInsets.Type.ime())
        clearSearch()
        root.isFocusableInTouchMode = state.searching
        if (state.searching) root.requestFocus()
        heading.visibility = if (state.detail) View.GONE else View.VISIBLE
        heading.setText(if (state.searching) R.string.search else R.string.playlists)
        search.visibility = if (state.library && !state.duplicate && !replacing) View.VISIBLE else View.GONE
        back.visibility = if (state.library) View.GONE else View.VISIBLE
        form.visibility = if (state.searching) View.VISIBLE else View.GONE
        demo.visibility = if (state.library) View.VISIBLE else View.GONE
        open.visibility = if (state.searching) View.GONE else View.VISIBLE
        tracks.visibility = if (state.detail) View.VISIBLE else View.GONE
        tracksHeading.setText(if (state.searching) R.string.weekend else R.string.tracks)
        tracksMeta.visibility = if (state.searching) View.VISIBLE else View.GONE
        songs.values.forEach { it.visibility = View.VISIBLE }
        title.id = if (state.detail) R.id.weekend_detail else R.id.weekend_title
        title.isAccessibilityHeading = state.detail
        subtitle.setText(if (state.remixed) R.string.remixed else R.string.track_count)
        tracksMeta.text = subtitle.text
        lastTrack.setText(if (state.remixed) R.string.morning_light else R.string.last_ferry)
        open.isClickable = state.library && !state.duplicate
        open.isFocusable = open.isClickable
        title.isClickable = open.isClickable
        open.foreground = if (open.isClickable) RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
            null, tile(Color.WHITE)) else null
        chevron.visibility = if (open.isClickable) View.VISIBLE else View.GONE
        second.visibility = if (state.duplicate) View.VISIBLE else View.GONE
        duplicate.setText(if (state.duplicate) R.string.restore else R.string.duplicate)
        duplicate.visibility = if (replacing) View.GONE else View.VISIBLE
        replace.visibility = if (state.duplicate) View.GONE else View.VISIBLE
        replace.setText(if (replacing) R.string.cancel_replace else R.string.replace)
        hint.setText(when {
            state.duplicate -> R.string.duplicate_guidance
            replacing -> R.string.replace_guidance
            else -> R.string.guidance
        })
        root.scrollTo(0, 0)
    }
}

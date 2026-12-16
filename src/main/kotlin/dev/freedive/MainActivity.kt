package dev.freedive

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager

class MainActivity : Activity() {
    private val session = Session()
    private val voice by lazy { LocalVoice(this) }
    private val dialogs by lazy { CommandDialogs(this) }
    private val items = listOf(Item(1, "Tide"), Item(2, "Reef"))
    private val withDuplicate = items + Item(3, "Tide")
    private var screen = Screen(0, items)
    private lateinit var home: HomeScreen
    private var verifying: ViewTreeObserver.OnPreDrawListener? = null
    private var filling = false
    private val assistant = BuildConfig.FLAVOR == "assistant"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        home = HomeScreen(this, withDuplicate, assistant, ::submit)
        with(home) {
            renderList(screen, null)
            input.setOnEditorActionListener { _, id, _ ->
                if (id == EditorInfo.IME_ACTION_GO) {
                    preview()
                    true
                } else false
            }
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (filling) return
                    voice.cancel()
                    hideSuggestion()
                    session.edit()
                    ready(false)
                    clearDetail()
                    status.setText(R.string.preview_first)
                }
            })
            speak?.setOnClickListener { listen() }
            language?.text = getString(R.string.voice_choice, dialogs.languageName())
            language?.setOnClickListener {
                stop(R.string.preview_first)
                dialogs.language(voice.isAvailable()) {
                    language.text = getString(R.string.voice_choice, dialogs.languageName())
                    status.setText(if (voice.isAvailable()) R.string.language_changed else R.string.voice_absent)
                }
            }
            preview.setOnClickListener { preview() }
            confirm.setOnClickListener { dispatch() }
            stop.setOnClickListener { stop(R.string.stopped) }
            change.setOnClickListener {
                val changed = if (screen.visible == items) withDuplicate else items
                screen = Screen(screen.revision + 1, changed)
                stop(R.string.changed)
            }
            choose?.setOnClickListener { chooseAssistant() }
            setContentView(root)
        }
    }

    private fun clearDetail(point: Item? = null) {
        verifying?.let { home.root.viewTreeObserver.removeOnPreDrawListener(it) }
        verifying = null
        home.renderList(screen, point)
    }

    private fun showDetail(item: Item) {
        val detail = home.detail
        detail.text = item.detailText(::getString) ?: return stop(R.string.detail_unavailable)
        home.status.setText(R.string.checking_detail)
        detail.visibility = View.VISIBLE
        // The parent still draws if the detail was removed during layout.
        val check = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                home.root.viewTreeObserver.removeOnPreDrawListener(this)
                if (verifying !== this) return true
                verifying = null
                val bounds = Rect()
                val visible = detail.isShown && detail.alpha > 0f && detail.getGlobalVisibleRect(bounds) &&
                    bounds.width() == detail.width && bounds.height() == detail.height
                home.status.text = if (item.verifiesDetail(detail.text, visible, ::getString))
                    getString(R.string.detail_verified, item.label) else getString(R.string.detail_failed)
                return true
            }
        }
        verifying = check
        home.root.viewTreeObserver.addOnPreDrawListener(check)
    }

    private val expireSuggestion = Runnable {
        if (home.suggestion.isShown) stop(R.string.preview_expired)
    }

    private fun hideSuggestion() {
        home.root.removeCallbacks(expireSuggestion)
        home.suggestion.visibility = View.GONE
        home.suggestion.setOnClickListener(null)
    }

    private fun showSuggestion(suggestion: String) {
        home.status.setText(R.string.suggestion_help)
        home.suggestion.text = getString(R.string.suggestion, suggestion)
        home.suggestion.setOnClickListener { submit(suggestion) }
        home.suggestion.visibility = View.VISIBLE
        home.root.postDelayed(expireSuggestion, 45_000L)
    }

    private fun stop(reason: Int) {
        hideSuggestion()
        voice.cancel()
        session.cancel()
        home.ready(false)
        clearDetail()
        home.status.setText(reason)
    }

    override fun onPause() {
        dialogs.dismiss()
        if (session.hasPendingWork || voice.isListening || verifying != null || home.suggestion.isShown) stop(R.string.paused)
        super.onPause()
    }

    private fun submit(text: String) {
        // The following preview invalidates any old approval in the same UI event.
        filling = true
        try {
            val editable = home.input.text
            editable.replace(0, editable.length, text)
            home.input.setSelection(editable.length)
        } finally {
            filling = false
        }
        preview()
    }

    private fun preview() {
        hideSuggestion()
        voice.cancel()
        val field = home.input
        if (field.hasFocus() && (Build.VERSION.SDK_INT < 30 ||
                field.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true)) {
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        }
        home.root.scrollTo(0, 0)
        val command = field.text.toString()
        val action = session.preview(command, screen)
        home.ready(action is Action.Open || action is Action.Handoff)
        clearDetail((action as? Action.Point)?.item ?: (action as? Action.Open)?.item)
        home.status.text = when (action) {
            is Action.Point -> getString(R.string.found, action.item.label)
            is Action.Handoff -> getString(R.string.handoff_question, action.destination.title)
            is Action.Open -> getString(R.string.open_question, action.item.label)
            null -> {
                val parsed = parseCommand(command)
                if (parsed == null) suggestCommand(command)?.let { return showSuggestion(it) }
                val name = ((parsed as? Command.Guide)?.name ?: (parsed as? Command.Open)?.name)
                    ?.let(::demoLabel)
                getString(when {
                    parsed == Command.Stop -> R.string.stopped
                    parsed == Command.FollowUp -> R.string.find_first
                    name != null && screen.visible.count { it.label.equals(name, true) } > 1 -> R.string.ambiguous
                    else -> R.string.no_match
                })
            }
        }
    }

    private fun dispatch() {
        home.ready(false)
        when (val action = session.confirm(home.input.text.toString(), screen)) {
            null, is Action.Point -> stop(R.string.preview_expired)
            is Action.Handoff -> handoff(action.destination)
            is Action.Open -> {
                val item = screen.unique(action.item.label) ?: return stop(R.string.item_unavailable)
                showDetail(item)
            }
        }
    }

    private fun handoff(destination: Destination) {
        try {
            startActivity(destination.intent())
            home.status.setText(R.string.handoff_result)
        } catch (_: ActivityNotFoundException) {
            home.status.text = getString(R.string.handoff_unavailable, destination.title)
        } catch (_: SecurityException) {
            stop(R.string.handoff_blocked)
        }
    }

    private fun chooseAssistant() {
        if (!assistant) return
        stop(R.string.assistant_intro)
        for (action in listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) {
            try {
                startActivityForResult(Intent(action), 2)
                return
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        home.status.setText(R.string.assistant_unavailable)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 2 && assistant && Build.VERSION.SDK_INT >= 29) {
            val selected = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)
            home.status.setText(if (selected) R.string.assistant_selected else R.string.assistant_intro)
        }
    }

    private fun listen() {
        hideSuggestion()
        session.edit()
        home.ready(false)
        clearDetail()
        voice.language = VoicePreference.language
        if (!voice.isAvailable()) {
            home.status.setText(R.string.voice_absent)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        home.status.setText(R.string.voice_listening)
        voice.start({ home.status.text = it }, ::submit) {
            session.cancel()
            home.status.text = it
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(code, permissions, grants)
        if (code == 1) home.status.setText(if (grants.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            R.string.microphone_allowed else R.string.microphone_denied)
    }
}

package dev.freedive.playlist

import android.app.Activity
import android.app.DirectAction
import android.app.KeyguardManager
import android.content.LocusId
import android.os.BadParcelableException
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.PowerManager
import android.view.ViewTreeObserver
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.util.function.Consumer

class PlaylistActivity : Activity() {
    private var state = PlaylistState()
    private lateinit var screen: PlaylistScreen
    private var resumed = false
    private var replacing = false
    private val systemBack = if (Build.VERSION.SDK_INT >= 33) {
        OnBackInvokedCallback { backToList() }
    } else null
    private val replacement = Runnable {
        if (resumed && replacing) {
            show(state.replace())
            screen.hint.setText(R.string.replaced_guidance)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        }
        screen = PlaylistScreen(this) { structure ->
            if (state.action(available()) == OPEN) {
                structure.extras.putAll(identity())
            }
        }
        screen.open.setOnClickListener {
            state.perform(OPEN, WEEKEND, state.revision, available())?.let(::show)
        }
        screen.search.setOnClickListener {
            if (!replacing) show(state.search())
        }
        screen.back.setOnClickListener { backToList() }
        screen.ask.setOnClickListener {
            val invoked = try {
                showAssist(Bundle.EMPTY)
            } catch (_: SecurityException) {
                false
            }
            if (!invoked) screen.hint.setText(R.string.assist_missing)
        }
        screen.duplicate.setOnClickListener { show(state.toggleDuplicate()) }
        screen.replace.setOnClickListener {
            if (replacing) {
                cancelReplacement()
            } else {
                replacing = true
                screen.root.postDelayed(replacement, 15_000)
            }
            state = state.invalidate()
            screen.render(state, replacing)
        }
        setContentView(screen.root)
        show(state)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
    }

    override fun onPause() {
        resumed = false
        state = state.invalidate()
        voiceInteractor?.notifyDirectActionsChanged()
        if (replacing) {
            cancelReplacement()
            screen.render(state, false)
        }
        super.onPause()
    }

    override fun onStop() {
        if (state.searching) screen.clearSearch()
        super.onStop()
    }

    private fun cancelReplacement() {
        screen.root.removeCallbacks(replacement)
        replacing = false
    }

    private fun show(next: PlaylistState) {
        cancelReplacement()
        val destinationChanged = state.library != next.library
        state = next
        screen.render(next, false)
        if (destinationChanged && Build.VERSION.SDK_INT >= 33 && systemBack != null) {
            if (!next.library) {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, systemBack
                )
            } else {
                onBackInvokedDispatcher.unregisterOnBackInvokedCallback(systemBack)
            }
        }
        voiceInteractor?.notifyDirectActionsChanged()
    }

    private fun backToList() {
        if (!state.library) show(state.backToList())
    }

    @Suppress("DEPRECATION")
    @Deprecated("For Android 12")
    override fun onBackPressed() {
        if (state.library) super.onBackPressed() else backToList()
    }

    private fun available(): Boolean {
        if (!resumed || isFinishing || isInMultiWindowMode || isInPictureInPictureMode ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !getSystemService(PowerManager::class.java).isInteractive) return false
        return screen.matches(state)
    }

    private fun identity() = Bundle().apply {
        putString("item", WEEKEND)
        putString("revision", state.revision)
    }

    override fun onGetDirectActions(
        cancellationSignal: CancellationSignal,
        callback: Consumer<MutableList<DirectAction>>
    ) {
        val id = state.action(!cancellationSignal.isCanceled && available())
        val actions = mutableListOf<DirectAction>()
        if (id != null) {
            // Android 15 reads this ID unconditionally when parceling the action.
            val action = DirectAction.Builder(id)
                .setLocusId(LocusId(WEEKEND))
                .setExtras(identity())
                .build()
            actions.add(action)
        }
        callback.accept(actions)
    }

    override fun onPerformDirectAction(
        actionId: String,
        arguments: Bundle,
        cancellationSignal: CancellationSignal,
        resultListener: Consumer<Bundle>
    ) {
        val next = try {
            state.perform(
                actionId, arguments.getString("item"), arguments.getString("revision"),
                available() && !cancellationSignal.isCanceled
            )
        } catch (_: BadParcelableException) {
            null
        }
        if (next == null) {
            resultListener.accept(Bundle.EMPTY)
            return
        }
        show(next)
        // Wait for layout before the assistant checks the destination.
        screen.root.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                screen.root.viewTreeObserver.removeOnPreDrawListener(this)
                val accepted = state === next && !cancellationSignal.isCanceled && available()
                val result = if (accepted) identity().apply { putBoolean("accepted", true) } else Bundle.EMPTY
                resultListener.accept(result)
                return true
            }
        })
    }
}

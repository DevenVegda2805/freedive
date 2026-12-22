package dev.freedive

import android.graphics.Color
import android.view.View

internal fun ControlViews.pipBar(openChat: () -> Unit): CommandPill {
    val chat = iconButton(R.drawable.model_chat, R.string.chat_open, Color.TRANSPARENT).apply {
        id = R.id.chat_open
        setPadding(dp(10), dp(10), dp(10), dp(10))
        setOnClickListener { openChat() }
    }
    return CommandPill(context, PillColors(card, stroke, primaryText, muted, mint), chat).apply {
        more.visibility = View.VISIBLE
        input.setHint(R.string.screen_hint)
    }
}

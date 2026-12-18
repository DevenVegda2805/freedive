package dev.freedive

import android.content.Context
import android.os.Build

internal val PlannerConfig.supportsVision: Boolean
    get() = Build.VERSION.SDK_INT >= 34 && !phone && provider != ModelProvider.DEEPSEEK

// A different account can use the same model ID. Keep consent in this session.
internal enum class ScreenAccess { GOAL, CONTROLS, IMAGES }

internal var Context.agentScreenAccess: Boolean
    get() = (ModelSession.current?.access ?: ScreenAccess.GOAL) != ScreenAccess.GOAL
    set(value) {
        ModelSession.current?.access = if (value) ScreenAccess.CONTROLS else ScreenAccess.GOAL
    }

internal var Context.agentVision: Boolean
    get() = ModelSession.current?.access == ScreenAccess.IMAGES
    set(value) {
        val session = ModelSession.current ?: return
        if (session.access == ScreenAccess.GOAL) return
        session.access = if (value && session.config.supportsVision) ScreenAccess.IMAGES else ScreenAccess.CONTROLS
    }

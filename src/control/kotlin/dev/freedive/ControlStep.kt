package dev.freedive

internal const val MAX_STEPS = 6
internal const val MAX_GOAL = 512
internal const val MAX_LABEL = 96
internal const val MAX_ENTRY = 200

internal enum class ScrollDirection { UP, DOWN, LEFT, RIGHT }

internal sealed interface ControlStep {
    data class Tap(val label: String, val hold: Boolean = false) : ControlStep
    data class TapAt(val x: Int, val y: Int) : ControlStep
    data class Type(val label: String, val text: String) : ControlStep
    data class Scroll(val direction: ScrollDirection) : ControlStep
    data class Point(val label: String) : ControlStep
    data class Open(val destination: Destination) : ControlStep
    data object Back : ControlStep
    data object Home : ControlStep
    data object Recents : ControlStep
    data object Inspect : ControlStep
    data object Stop : ControlStep
}

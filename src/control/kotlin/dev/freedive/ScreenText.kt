package dev.freedive

import java.text.Normalizer
import kotlin.math.abs

internal fun ScreenFrame.canReadText(page: AgentScreen, now: Long) =
    source.windowBounds?.valid == true && source.targets.size <= 6 && source.editorSizes.isEmpty() &&
        source.searchField == null && source.targets.none { it.editor || it.editable || !it.available } &&
        source.targets.count { it.label.isNotEmpty() } <= 3 && forScreen(page.source, now) != null

internal class TextLine(
    val text: String, val confidence: Float, val left: Int, val top: Int, val right: Int, val bottom: Int
) {
    fun overlaps(line: TextLine) =
        left < line.right && right > line.left && top < line.bottom && bottom > line.top

    fun normalized(width: Int, height: Int): List<Any> {
        fun scale(pixel: Int, span: Int) = (pixel * 1000 + span / 2) / span
        return listOf(text, scale(left, width), scale(top, height), scale(right, width), scale(bottom, height))
    }
}

// OCR belongs only to its image. It never creates a row, target or result.
internal class ScreenText private constructor(
    private val origin: ScreenFrame, val restricted: Boolean, private val lines: List<List<Any>>
) {
    fun linesFor(frame: ScreenFrame?, page: AgentScreen?, now: Long) =
        if (!restricted && frame === origin && page != null && origin.canReadText(page, now)) lines else emptyList()

    companion object {
        fun from(
            frame: ScreenFrame, page: AgentScreen, width: Int, height: Int, lines: List<TextLine>, now: Long
        ): ScreenText? {
            if (!frame.canReadText(page, now) || width !in 1..960 || height !in 1..960) return null
            val window = frame.source.windowBounds ?: return null
            val w = window.right.toLong() - window.left
            val h = window.bottom.toLong() - window.top
            if (abs(w * height - h * width) > maxOf(w, h)) return null

            // Check every line, including low-confidence results and split credentials.
            if (lines.size > 96 || lines.any { it.text.length > 512 } ||
                lines.any { it.text.restrictedLabel() } ||
                lines.joinToString(" ") { it.text }.restrictedText()) {
                return ScreenText(frame, true, emptyList())
            }
            fun duplicatesNative(line: TextLine) = frame.source.targets.any { target ->
                target.label.equals(line.text, true) || (!target.scrollable || target.clickable) &&
                    (target.left.toLong() - window.left) * width < line.right * w &&
                    (target.right.toLong() - window.left) * width > line.left * w &&
                    (target.top.toLong() - window.top) * height < line.bottom * h &&
                    (target.bottom.toLong() - window.top) * height > line.top * h
            }
            val valid = lines.filter {
                it.confidence in 0.7f..1f && it.left >= 0 && it.right <= width && it.left < it.right &&
                    it.top >= 0 && it.bottom <= height && it.top < it.bottom &&
                    it.text.length <= 64 && controlLabel(it.text) == it.text && it.text.safeActionLabel() &&
                    !it.text.sensitiveAction() && !duplicatesNative(it)
            }
            val extra = valid.asSequence().filter { line ->
                valid.none { !line.text.equals(it.text, true) && line.overlaps(it) }
            }.distinctBy { it.text.lowercase() }.take(8).map { it.normalized(width, height) }.toList()
            return ScreenText(frame, false, extra)
        }
    }
}

private fun String.restrictedText(): Boolean {
    val words = Normalizer.normalize(this, Normalizer.Form.NFKC)
    fun unsafe(value: String) =
        value.restrictedLabel() || verificationCue(value) || !safeReplyText(value) || value.searchDecision() != Decision.DIRECT
    return unsafe(words) || unsafe(words.filterNot(Char::isWhitespace))
}

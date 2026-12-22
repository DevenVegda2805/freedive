package dev.freedive

import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Base64
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.abs

// A receipt keeps only the changed area and a fingerprint. Old pictures never enter model history.
internal class PipPixels private constructor(
    val area: List<Int>, private val watch: List<Int>, private val fingerprint: ByteArray?,
    private val window: SelectionSource, private val bounds: WindowBounds
) {
    val transition get() = fingerprint == null

    fun stillVisible(frame: ScreenFrame): Boolean {
        val expected = fingerprint ?: return false
        val source = frame.source
        if (!source.visionSafe || source.packageName != window.packageName || source.windowId != window.windowId ||
            source.windowBounds != bounds) return false
        val grid = frame.pixels() ?: return false
        return expected.contentEquals(grid.digest(grid.box(watch)))
    }

    fun covers(box: List<Int>): Boolean {
        if (transition || box.size != 4) return false
        val evidence = Rect(area[0], area[1], area[2], area[3])
        val citation = Rect(box[0], box[1], box[2], box[3])
        val common = Rect(evidence)
        if (!common.intersect(citation)) return false
        return common.width() * common.height() * 2 >= evidence.width() * evidence.height() &&
            citation.width() * citation.height() <= 400_000
    }

    companion object {
        // A list gesture depends on the whole item and the context on either side of it.
        fun sameListItem(before: ScreenFrame, after: ScreenFrame, label: ControlTarget): Boolean {
            val page = before.source
            val bounds = page.windowBounds ?: return false
            if (!page.stillMatches(after.source) || !before.shareable || !after.shareable || !after.fresh() ||
                after.capturedAt <= before.capturedAt || before.masked != after.masked ||
                label !in page.listGestures()) return false
            val item = page.cellOf(label) ?: return false
            val margin = (item.bottom - item.top) / 2
            val top = maxOf(bounds.top, item.top - margin)
            val bottom = minOf(bounds.bottom, item.bottom + margin)
            if (top >= bottom || page.masks.any { it.top < bottom && it.bottom > top }) return false
            val first = before.pixels() ?: return false
            val fresh = after.pixels() ?: return false
            val height = bounds.bottom - bounds.top
            // A fading scrollbar changes the outer JPEG block. Keep all captions and their margins.
            val edge = minOf(8, first.width / 48)
            val gutter = (bounds.right - bounds.left) * edge / first.width + margin
            val context = page.targets.filter { it.top < bottom && it.bottom > top && !it.scrollable }
            val left = if (item.left == bounds.left && context.all { it.left > bounds.left + gutter }) edge else 0
            val right = if (item.right == bounds.right && context.all { it.right < bounds.right - gutter })
                first.width - edge else first.width
            return first.matches(fresh, Rect(left, (top - bounds.top) * first.height / height, right,
                ((bottom - bounds.top) * first.height + height - 1) / height))
        }

        // Include the entire row so the same glyph next to a different item cannot inherit a tap.
        fun sameIconRow(before: ScreenFrame, after: ScreenFrame, icon: ControlTarget): Boolean {
            val screen = before.source
            val w = screen.windowBounds ?: return false
            if (!screen.visionSafe || icon !in screen.pipIcons()) return false
            val row = screen.targets.firstOrNull {
                it.clickable && icon.node.path.startsWith(it.node.path + ".")
            } ?: icon
            val margin = (icon.bottom - icon.top) / 2
            val height = w.bottom - w.top
            val top = (row.top - margin - w.top).coerceAtLeast(0)
            val bottom = (row.bottom + margin - w.top).coerceAtMost(height)
            return sameArea(before, after, listOf(0, top * 1000 / height, 1000, (bottom * 1000 + height - 1) / height))
        }

        fun sameArea(before: ScreenFrame, after: ScreenFrame, area: List<Int>): Boolean {
            if (!before.source.stillMatches(after.source) || !after.fresh()) return false
            if (before.image == after.image) return true
            if (area.size != 4 || before.masked || after.masked) return false
            val a = before.pixels() ?: return false
            val b = after.pixels() ?: return false
            return a.matches(b, a.box(area))
        }

        // A broad scene transition can justify looking again. Only a predicted readout can prove a value.
        fun between(
            before: ScreenFrame, first: ScreenFrame, second: ScreenFrame, contact: Rect, watch: List<Int>
        ): PipPixels? {
            val source = before.source
            val w = source.windowBounds ?: return null
            if (!source.visionSafe || !w.valid || !source.sameApp(first.source) ||
                source.windowId != first.source.windowId ||
                !first.source.visionSafe || first.source.windowBounds != w ||
                !source.sameEditorValues(first.source) || !first.source.stillMatches(second.source) ||
                first.capturedAt <= before.capturedAt ||
                second.capturedAt <= first.capturedAt || !second.fresh() ||
                before.image == first.image) return null
            val original = before.pixels() ?: return null
            val changed = second.pixels() ?: return null
            if (original.width != changed.width || original.height != changed.height) return null
            val width = original.width
            val height = original.height
            fun x(value: Int) = (value - w.left) * width / (w.right - w.left)
            fun y(value: Int) = (value - w.top) * height / (w.bottom - w.top)
            val ignore = Rect(x(contact.left), y(contact.top), x(contact.right), y(contact.bottom))
            ignore.inset(-12, -12)
            val observed = if (watch.size == 4) changed.box(watch) else Rect()
            val window = SelectionSource(source.windowId, source.packageName)
            val area = Rect()
            var samples = 0
            var count = 0
            val zones = IntArray(4)
            for (row in 0 until height) {
                for (col in 0 until width) {
                    if (ignore.contains(col, row)) continue
                    val i = row * width + col
                    val a = original.colors[i]
                    val b = changed.colors[i]
                    if (a == b || abs((a and 255) - (b and 255)) +
                        abs((a shr 8 and 255) - (b shr 8 and 255)) +
                        abs((a shr 16 and 255) - (b shr 16 and 255)) < 100) continue
                    count++
                    zones[(if (row * 2 < height) 0 else 2) + if (col * 2 < width) 0 else 1]++
                    if (observed.contains(col, row)) {
                        samples++
                        area.union(col, row, col + 1, row + 1)
                    }
                }
            }
            val size = width * height
            val transition = count >= size / 30 && zones.count { it > size / 250 } >= 3
            if (transition) return if (first.image == second.image)
                PipPixels(emptyList(), emptyList(), null, window, w) else null
            if (samples < 20 || area.width() < 3 || area.height() < 3 || observed.width() * observed.height() > size * 2 / 5 ||
                Rect.intersects(observed, ignore)) return null
            // Ignore motion outside the predicted readout. A new control over it invalidates the receipt.
            fun inRegion(screen: ControlScreen) = screen.targets.filter {
                (it.actionable || it.checkable || !it.available || it.editor) &&
                    x(it.left) < observed.right && x(it.right) > observed.left &&
                    y(it.top) < observed.bottom && y(it.bottom) > observed.top
            }
            if (inRegion(source) != inRegion(first.source)) return null
            if (first.image != second.image && !changed.matches(first.pixels() ?: return null, observed)) return null
            return PipPixels(listOf(area.left * 1000 / width, area.top * 1000 / height,
                (area.right * 1000 + width - 1) / width, (area.bottom * 1000 + height - 1) / height),
                watch, changed.digest(observed), window, w)
        }

        private class Grid(val width: Int, val height: Int, val colors: IntArray) {
            fun box(area: List<Int>) = Rect(area[0] * width / 1000, area[1] * height / 1000,
                (area[2] * width + 999) / 1000, (area[3] * height + 999) / 1000)

            fun matches(other: Grid, region: Rect): Boolean {
                if (other.width != width || other.height != height) return false
                for (row in region.top until region.bottom) {
                    for (i in row * width + region.left until row * width + region.right) {
                        if (colors[i] != other.colors[i]) return false
                    }
                }
                return true
            }

            fun digest(region: Rect): ByteArray {
                val digest = MessageDigest.getInstance("SHA-256")
                val row = ByteBuffer.allocate(region.width() * 4)
                val pixels = row.asIntBuffer()
                for (y in region.top until region.bottom) {
                    pixels.clear()
                    pixels.put(colors, y * width + region.left, region.width())
                    digest.update(row.array())
                }
                return digest.digest()
            }
        }

        fun visibleContact(frame: ScreenFrame, contact: Rect): Boolean {
            val w = frame.source.windowBounds ?: return false
            val grid = frame.pixels() ?: return false
            val x = (contact.centerX() - w.left) * grid.width / (w.right - w.left)
            val y = (contact.centerY() - w.top) * grid.height / (w.bottom - w.top)
            val radius = maxOf(6, minOf(grid.width, grid.height) / 28)
            if (x !in radius until grid.width - radius || y !in radius until grid.height - radius) return false
            var bright = 0
            var dark = 255
            for (row in y - radius..y + radius) for (col in x - radius..x + radius) {
                val color = grid.colors[row * grid.width + col]
                val value = ((color shr 16 and 255) + 2 * (color shr 8 and 255) + (color and 255)) / 4
                bright = maxOf(bright, value)
                dark = minOf(dark, value)
            }
            return bright - dark >= 40
        }

        private fun ScreenFrame.pixels(): Grid? {
            if (!image.startsWith(JPEG_HEADER) || image.length > 656_000) return null
            val bytes = Base64.decode(image.substring(JPEG_HEADER.length), Base64.NO_WRAP)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            try {
                if (bitmap.width !in 1..960 || bitmap.height !in 1..960) return null
                val colors = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(colors, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                return Grid(bitmap.width, bitmap.height, colors)
            } finally {
                bitmap.recycle()
            }
        }
    }
}

package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.graphics.Bitmap
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock.elapsedRealtime
import android.os.SystemClock.uptimeMillis
import android.util.Base64
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.util.concurrent.RejectedExecutionException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

internal const val JPEG_HEADER = "data:image/jpeg\u003bbase64,"
private const val PNG_HEADER = "data:image/png\u003bbase64,"
internal const val MAX_FRAME_AGE_MS = 600L
internal const val CAPTURE_INTERVAL_MS = 350L

internal fun PlannerConfig.imageError(frame: ScreenFrame?, source: ControlScreen?): PlannerError? {
    if (frame == null) return null
    val image = frame.image
    if (!supportsVision || source?.windowBounds?.valid != true || !frame.shareable || !source.stillMatches(frame.source) ||
        image.length > 656_000 || !(image.startsWith(JPEG_HEADER) || image.startsWith(PNG_HEADER))) {
        return PlannerError.REFUSED
    }
    return if (frame.fresh(elapsedRealtime())) null else PlannerError.EXPIRED_IMAGE
}

internal data class ScreenFrame(
    val source: ControlScreen, val image: String, val capturedAt: Long, val masked: Boolean = false
) {
    val shareable get() = if (masked) source.canMaskPicture else source.visionSafe && source.masks.isEmpty()

    fun fresh(now: Long = elapsedRealtime()) = now - capturedAt in 0..MAX_FRAME_AGE_MS

    fun forScreen(current: ControlScreen, now: Long): String? =
        image.takeIf { fresh(now) && shareable && source.stillMatches(current) }
}

private fun thumbnailScale(width: Int, height: Int) = minOf(1f, 960f / maxOf(width, height))

// A new capture and a matching Android tree are required in all three cases.
internal sealed interface FrameCheck {
    data object Screen : FrameCheck
    data object Window : FrameCheck
    data class Button(val target: ControlTarget, val sample: ScreenFrame? = null) : FrameCheck
}

// Compare a button and its surroundings on the read worker.
internal fun ScreenFrame.sameTargetPixels(other: ScreenFrame, target: ControlTarget, sample: ScreenFrame? = null): Boolean {
    val bounds = source.windowBounds ?: return false
    if (!source.stillMatches(other.source) || !source.canCheckTargetPixels(target, tracking = sample != null) ||
        other.capturedAt <= capturedAt || !other.fresh() || image.length > 656_000 || other.image.length > 656_000 ||
        !image.startsWith(JPEG_HEADER) || !other.image.startsWith(JPEG_HEADER)) return false
    if (sample != null && (target.visualOnly || sample.source != source ||
            sample.capturedAt <= capturedAt || sample.capturedAt >= other.capturedAt ||
            !sample.image.startsWith(JPEG_HEADER) || sample.image.length > 656_000)) return false

    fun decode(data: String): BitmapRegionDecoder {
        val bytes = Base64.decode(data.substring(JPEG_HEADER.length), Base64.NO_WRAP)
        return BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
    }
    fun compare(before: BitmapRegionDecoder, after: BitmapRegionDecoder): Boolean {
        if (before.width != after.width || before.height != after.height) return false
        val width = bounds.right - bounds.left
        val height = bounds.bottom - bounds.top
        val scale = thumbnailScale(width, height)
        if (before.width != (width * scale).roundToInt() || before.height != (height * scale).roundToInt()) return false
        val xScale = before.width.toDouble() / width
        val yScale = before.height.toDouble() / height
        val region = Rect(
            ((target.left - bounds.left) * xScale).toInt(),
            ((target.top - bounds.top) * yScale).toInt(),
            kotlin.math.ceil((target.right - bounds.left) * xScale).toInt(),
            kotlin.math.ceil((target.bottom - bounds.top) * yScale).toInt()
        )
        if (minOf(region.width(), region.height()) < 12) return false
        region.inset(-maxOf(16, region.width() / 2), -maxOf(16, region.height() / 2))
        if (!region.intersect(0, 0, before.width, before.height)) return false
        if (sample != null) {
            val during = decode(sample.image)
            return try { sameOutsideMotion(before, during, after, region) } finally { during.recycle() }
        }
        val first = before.decodeRegion(region, null) ?: return false
        return try {
            val second = after.decodeRegion(region, null) ?: return false
            try { first.sameAs(second) } finally { second.recycle() }
        } finally { first.recycle() }
    }
    return try {
        val before = decode(image)
        try {
            val after = decode(other.image)
            try { compare(before, after) } finally { after.recycle() }
        } finally { before.recycle() }
    } catch (_: java.io.IOException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}

// Compare JPEG blocks, never encoded lengths. No new region may change after the proposal.
private fun sameOutsideMotion(
    before: BitmapRegionDecoder, during: BitmapRegionDecoder, after: BitmapRegionDecoder, protected: Rect
): Boolean {
    val width = before.width
    val height = before.height
    if (during.width != width || during.height != height) return false
    val area = Rect(0, 0, width, height)
    val images = mutableListOf<Bitmap>()
    try {
        for (decoder in listOf(before, during, after)) images.add(decoder.decodeRegion(area, null) ?: return false)
        val block = 16
        val (start, sample, end) = List(3) { IntArray(block * width) }
        for (y in 0 until height step block) {
            val rows = minOf(height - y, block)
            images[0].getPixels(start, 0, width, 0, y, width, rows)
            images[1].getPixels(sample, 0, width, 0, y, width, rows)
            images[2].getPixels(end, 0, width, 0, y, width, rows)
            for (x in 0 until width step block) {
                var moving = false
                var different = false
                for (row in 0 until rows) {
                    for (column in x until minOf(x + block, width)) {
                        val i = row * width + column
                        if (start[i] == sample[i] && start[i] == end[i]) continue
                        if (protected.contains(column, y + row)) return false
                        if (start[i] != sample[i]) moving = true
                        if (start[i] != end[i]) different = true
                    }
                }
                if (different && !moving) return false
            }
        }
        return true
    } finally {
        images.forEach(Bitmap::recycle)
    }
}

// Android throttles each window separately. Keep only recent request times, never images.
internal class CaptureInterval {
    private val requests = mutableMapOf<Int, Long>()

    fun remaining(window: Int, now: Long): Long {
        val start = requests[window] ?: return 0
        return (CAPTURE_INTERVAL_MS - (now - start)).coerceIn(0L, CAPTURE_INTERVAL_MS)
    }

    fun begin(window: Int, now: Long) {
        requests.entries.removeAll { now - it.value !in 0L until CAPTURE_INTERVAL_MS }
        requests[window] = now
    }
}

// One scaled bitmap per active feed. A new capture must still match every pixel.
internal class ThumbnailCache {
    var latest: Thumbnail? = null
}

internal class Thumbnail(val source: ControlScreen, val pixels: Bitmap, val image: String)

// Window capture excludes notifications, the keyboard and Pip's own overlay.
internal fun ControlService.agentImage(
    source: ControlScreen, running: () -> Boolean, onBusy: ((Long) -> Unit)? = null,
    cache: ThumbnailCache? = null, allowMask: Boolean = false, denied: () -> Unit, ready: (ScreenFrame?) -> Unit
) {
    val model = ModelSession.current ?: return ready(null)
    val bounds = source.windowBounds?.takeIf { it.valid } ?: return ready(null)
    fun permitted() = running() && ModelSession.current === model && agentVision
    val masked = allowMask && source.canMaskPicture
    if (Build.VERSION.SDK_INT < 34 || !permitted() || !source.visionSafe && !masked || source.requiresPerson() ||
        tree.activeWindowId() != source.windowId) return ready(null)
    val started = uptimeMillis()
    val delay = captureInterval.remaining(source.windowId, started)
    if (delay > 0) return onBusy?.invoke(delay) ?: ready(null)
    val at = elapsedRealtime()
    fun current() = permitted() && elapsedRealtime() - at in 0..MAX_FRAME_AGE_MS
    fun stale() {
        PipTiming.mark("capture_stale")
        if (permitted() && onBusy != null) onBusy(captureInterval.remaining(source.windowId, uptimeMillis()))
        else ready(null)
    }
    captureInterval.begin(source.windowId, started)
    PipTiming.mark("capture_start")
    try {
        takeScreenshotOfWindow(source.windowId, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) {
                PipTiming.mark("capture_failed")
                if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) {
                    tree.protect(source)
                    return denied()
                }
                when (errorCode) {
                    AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS,
                    AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_WINDOW,
                    AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY -> denied()
                    // Android also reports an expired window screenshot callback as an internal error.
                    AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR,
                    AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ->
                        if (onBusy != null && permitted()) onBusy(captureInterval.remaining(source.windowId, uptimeMillis()))
                        else ready(null)
                    else -> ready(null)
                }
            }

            override fun onSuccess(screenshot: ScreenshotResult) {
                PipTiming.mark("captured")
                val buffer = screenshot.hardwareBuffer
                if (!current() || screenshot.timestamp !in started..uptimeMillis() ||
                    tree.activeWindowId() != source.windowId || !bounds.matches(buffer.width, buffer.height)) {
                    buffer.close()
                    return stale()
                }
                try {
                    val previous = cache?.latest?.takeIf { it.source == source }
                    // Encoding must not delay a focus check or another accessibility read.
                    Dispatchers.Default.asExecutor().execute {
                        val image = try {
                            buffer.use {
                                if (current()) Bitmap.wrapHardwareBuffer(it, screenshot.colorSpace)?.jpegThumbnail(source, previous)
                                else null
                            }
                        } catch (_: RuntimeException) {
                            null
                        }
                        PipTiming.mark(when {
                            image == null -> "capture_failed"
                            image === previous -> "encoding_reused"
                            else -> "encoded"
                        })
                        mainExecutor.execute deliver@{
                            if (!current()) return@deliver stale()
                            cache?.latest = image
                            if (cache == null) image?.pixels?.recycle()
                            ready(image?.let { ScreenFrame(source, it.image, at, masked) })
                        }
                    }
                } catch (_: RejectedExecutionException) {
                    buffer.close()
                    PipTiming.mark("capture_failed")
                    ready(null)
                }
            }
        })
    } catch (_: SecurityException) {
        PipTiming.mark("capture_failed")
        denied()
    } catch (_: RuntimeException) {
        PipTiming.mark("capture_failed")
        ready(null)
    }
}

private fun Bitmap.jpegThumbnail(source: ControlScreen, previous: Thumbnail?): Thumbnail? {
    val ratio = thumbnailScale(width, height)
    // Scaling a hardware bitmap directly uploads the result back to the GPU.
    val pixels = try {
        copy(Bitmap.Config.ARGB_8888, source.masks.isNotEmpty()) ?: return null
    } finally {
        recycle()
    }
    // Cover at native resolution before interpolation, encoding or OCR.
    if (source.masks.isNotEmpty()) {
        val w = requireNotNull(source.windowBounds)
        val canvas = Canvas(pixels)
        val paint = Paint().apply { color = Color.BLACK }
        for (box in source.masks) {
            canvas.drawRect(Rect(box.left - w.left, box.top - w.top, box.right - w.left, box.bottom - w.top), paint)
        }
        PipTiming.mark("picture_masked")
    }
    val resized = if (ratio == 1f) pixels else try {
        pixels.scale((pixels.width * ratio).roundToInt().coerceAtLeast(1),
            (pixels.height * ratio).roundToInt().coerceAtLeast(1), filter = true)
    } finally {
        pixels.recycle()
    }
    var keep = false
    try {
        if (previous != null && previous.pixels.colorSpace == resized.colorSpace &&
            previous.pixels.sameAs(resized)) return previous
        val bytes = ByteArrayOutputStream(32 * 1024)
        if (!resized.compress(Bitmap.CompressFormat.JPEG, 78, bytes) || bytes.size() > 480 * 1024) return null
        val image = JPEG_HEADER + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
        keep = true
        return Thumbnail(source, resized, image)
    } finally {
        if (!keep) resized.recycle()
    }
}

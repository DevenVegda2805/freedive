package dev.freedive

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

// This window never receives or injects touch events.
internal class PipMarks(private val service: ControlService, private val manager: WindowManager) : AutoCloseable {
    private var overlay: View? = null

    fun show(bounds: Rect) {
        close()
        val density = service.resources.displayMetrics.density
        val box = Rect(bounds).apply { inset((-6 * density).roundToInt(), (-6 * density).roundToInt()) }
        if (!box.intersect(service.area)) throw PipStop(R.string.agent_target_missing)
        val view = object : View(service) {
            private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }
            private val oval = RectF(0f, 0f, box.width().toFloat(), box.height().toFloat()).apply {
                inset(3f * density, 3f * density)
            }
            override fun onDraw(canvas: Canvas) {
                pen.strokeWidth = 5f * density
                pen.color = 0xF5FFFFFF.toInt()
                canvas.drawOval(oval, pen)
                pen.strokeWidth = 3f * density
                pen.color = service.getColor(R.color.pip_iris)
                canvas.drawOval(oval, pen)
            }
        }
        val position = service.layout(box.width()).apply {
            height = box.height()
            x = box.left
            y = box.top
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        manager.addView(view, position)
        overlay = view
        if (ValueAnimator.areAnimatorsEnabled()) {
            view.alpha = .4f
            view.scaleX = .93f
            view.scaleY = .93f
            view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(135).start()
        }
    }

    override fun close() {
        overlay?.let {
            it.animate().cancel()
            if (it.parent != null) manager.removeViewImmediate(it)
        }
        overlay = null
    }
}

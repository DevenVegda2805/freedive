package dev.freedive

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.ImageButton
import kotlin.math.abs
import kotlin.math.roundToInt

@SuppressLint("AppCompatCustomView")
internal class MantaButton(context: Context) : ImageButton(context) {
    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glass: Shader? = null
    private var rim: Shader? = null
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var tracking = false
    var move: (Int, Int) -> Unit = { _, _ -> }
    var stopping = false
        set(value) {
            field = value
            invalidate()
        }

    init {
        filterTouchesWhenObscured = true
        setImageResource(R.drawable.manta)
        background = null
        val inset = (6 * density).roundToInt()
        setPadding(inset, inset, inset, inset)
        scaleType = ScaleType.FIT_CENTER
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        glass = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            0xF52B5268.toInt(), 0xFA041521.toInt(), Shader.TileMode.CLAMP)
        rim = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            0xFF94FFEE.toInt(), 0xFF7372EB.toInt(), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        val r = c - density * 3.5f
        canvas.save()
        if (isPressed) canvas.scale(0.93f, 0.93f, c, c)
        brush.style = Paint.Style.FILL
        brush.shader = glass
        brush.setShadowLayer(3 * density, 0f, density, 0x66001326)
        canvas.drawCircle(c, c, r, brush)
        brush.clearShadowLayer()
        brush.shader = rim
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = density * 1.1f
        canvas.drawCircle(c, c, r, brush)
        brush.shader = null
        super.onDraw(canvas)
        if (stopping) {
            brush.style = Paint.Style.FILL
            val center = width - 10 * density
            brush.color = 0xFF071B27.toInt()
            canvas.drawCircle(center, center, 10 * density, brush)
            brush.color = 0xFFFF827F.toInt()
            canvas.drawCircle(center, center, 8.6f * density, brush)
            val half = 3.7f * density
            brush.color = Color.WHITE
            canvas.drawRoundRect(center - half, center - half, center + half, center + half,
                density, density, brush)
        }
        canvas.restore()
    }

    override fun performClick() = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (stopping) {
                    performClick()
                    return true
                }
                downX = event.rawX
                downY = event.rawY
                dragging = false
                tracking = true
                isPressed = true
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (tracking) {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (abs(dx) > slop || abs(dy) > slop) dragging = true
                if (dragging) {
                    move(dx.roundToInt(), dy.roundToInt())
                    downX = event.rawX
                    downY = event.rawY
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    isPressed = false
                    tracking = false
                    if (!dragging) performClick()
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                isPressed = false
            }
        }
        invalidate()
        return true
    }
}

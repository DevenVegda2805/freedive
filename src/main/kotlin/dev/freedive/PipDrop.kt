package dev.freedive

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.atan2
import kotlin.math.roundToInt

// All transforms pivot around the nib at (0, 0).
internal class PipDrop(private val dp: Float) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path().apply {
        moveTo(0f, 0f)
        cubicTo(6.3f, 2.6f, 16.2f, 2.5f, 20.6f, 9.2f)
        cubicTo(27.8f, 20.5f, 16.7f, 31.6f, 8.9f, 24f)
        cubicTo(4.2f, 19.3f, 5.4f, 10.6f, 0f, 0f)
        close()
    }
    private val shadow = RadialGradient(14f, 18.8f, 14.6f,
        intArrayOf(0x76240718, 0x3A6C2513, 0x006C2513),
        floatArrayOf(0f, .47f, 1f), Shader.TileMode.CLAMP)
    private val color = RadialGradient(8f, 6f, 21.5f,
        intArrayOf(0xFFFFBA76.toInt(), 0xFFFF7446.toInt(), 0xFFFF4D20.toInt(),
            0xFFDF3214.toInt(), 0xFFFF6735.toInt(), 0xFFFFAC6C.toInt()),
        floatArrayOf(0f, .36f, .63f, .83f, .95f, 1f), Shader.TileMode.CLAMP)
    private val edge = LinearGradient(0f, 0f, 8f, 20f,
        0xFFFFF1D8.toInt(), 0x7AFFF5E4, Shader.TileMode.CLAMP)
    private val glint = LinearGradient(10f, 6f, 11f, 16f,
        0xEAFFFFFF.toInt(), 0x2AFFFFFF, Shader.TileMode.CLAMP)

    fun draw(canvas: Canvas, x: Float, y: Float, scale: Float = 1f, tilt: Float = 0f, pulse: Float = 0f) {
        val saved = canvas.save()
        canvas.translate(x, y)
        canvas.scale(dp, dp)
        if (pulse > 0f && pulse < 1f) {
            brush.shader = null
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = 1.8f - pulse
            brush.color = 0xFFFF5B35.toInt()
            val opacity = minOf(pulse * 7f, 1f - pulse)
            brush.alpha = (opacity * 225).roundToInt()
            canvas.drawCircle(0f, 0f, 4f + 22f * pulse, brush)
            brush.alpha = (opacity * 118).roundToInt()
            canvas.drawCircle(0f, 0f, 2f + 14f * pulse, brush)
            brush.alpha = 255
        }
        val extent = 32f * dp * scale
        val right = ((x + 2f * extent - canvas.width) / extent).coerceIn(0f, 1f)
        val bottom = ((y + 2f * extent - canvas.height) / extent).coerceIn(0f, 1f)
        val direction = atan2(1f - 2f * bottom, 1f - 2f * right)
        canvas.scale(scale, scale)
        canvas.rotate(tilt + Math.toDegrees(direction.toDouble()).toFloat() - 45f)
        brush.style = Paint.Style.FILL
        brush.shader = shadow
        canvas.drawCircle(14f, 18.8f, 14.6f, brush)
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 1.5f
        brush.strokeJoin = Paint.Join.ROUND
        brush.shader = edge
        canvas.drawPath(shape, brush)
        brush.style = Paint.Style.FILL
        brush.shader = color
        canvas.drawPath(shape, brush)
        canvas.rotate(37f, 11f, 10.5f)
        brush.shader = glint
        canvas.drawOval(8.3f, 4.8f, 13.7f, 16.2f, brush)
        canvas.restoreToCount(saved)
    }
}

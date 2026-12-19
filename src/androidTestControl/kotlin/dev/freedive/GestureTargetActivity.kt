package dev.freedive

import android.app.Activity
import android.content.ClipData
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView

// A separate app that reports the gesture it actually received.
class GestureTargetActivity : Activity() {
    private var status: TextView? = null
    private var startX = 0f
    private var startY = 0f

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            fitsSystemWindows = true
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply { text = "Ready" }
        val source = object : TextView(this) {
            override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo?) {
                super.onInitializeAccessibilityNodeInfo(info)
                if (Build.VERSION.SDK_INT >= 32) info?.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_START)
            }

            override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
                if (Build.VERSION.SDK_INT >= 32 && action == AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_START.id) {
                    return startDragAndDrop(ClipData.newPlainText("label", text), DragShadowBuilder(this),
                        null, View.DRAG_FLAG_ACCESSIBILITY_ACTION)
                }
                return super.performAccessibilityAction(action, arguments)
            }
        }.apply { text = "Draft" }
        val destination = TextView(this).apply {
            text = "Folder"
            setOnLongClickListener {
                status?.text = "Held"
                true
            }
            setOnDragListener { _, event ->
                if (event.action == DragEvent.ACTION_DROP) status?.text = "Moved"
                true
            }
        }
        for (row in arrayOf(source, status, destination)) {
            row?.gravity = Gravity.CENTER
            page.addView(row, LinearLayout.LayoutParams(0, (60 * resources.displayMetrics.density).toInt(), 1f))
        }
        setContentView(page)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (event == null) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
            }
            MotionEvent.ACTION_UP -> {
                val row = Rect()
                status?.getGlobalVisibleRect(row)
                status?.text = when {
                    event.x - startX > 16 && row.contains(startX.toInt(), startY.toInt()) &&
                        row.contains(event.x.toInt(), event.y.toInt()) -> "Across"
                    event.x - startX > 50 -> "Right"
                    startX - event.x > 50 -> "Left"
                    event.y - startY > 50 -> "Down"
                    startY - event.y > 50 -> "Up"
                    else -> "Tap"
                }
            }
        }
        return true
    }
}

package dev.freedive

import android.app.Activity
import android.content.ClipData
import android.os.Bundle
import android.view.DragEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi

@RequiresApi(32)
internal fun Activity.showDragBoard(moveTarget: Boolean) {
    val group = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        fitsSystemWindows = true
    }
    val song = TextView(this).apply {
        text = "Blue Reef"
        minHeight = 160
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_START)
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                if (action != AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_START.id) {
                    return super.performAccessibilityAction(host, action, args)
                }
                return host.startDragAndDrop(ClipData.newPlainText("Song", "Blue Reef"),
                    View.DragShadowBuilder(host), host, View.DRAG_FLAG_ACCESSIBILITY_ACTION)
            }
        }
    }
    val result = TextView(this).apply { text = "Ready" }
    val album = TextView(this).apply {
        text = "Weekend"
        minHeight = 160
    }
    album.setOnDragListener { _, event ->
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> if (moveTarget) album.text = "Different list"
            DragEvent.ACTION_DROP -> result.text = "Added Blue Reef"
            DragEvent.ACTION_DRAG_ENDED -> if (!event.result) result.text = "Cancelled move"
        }
        true
    }
    group.addView(song)
    group.addView(album)
    group.addView(result)
    setContentView(group)
}

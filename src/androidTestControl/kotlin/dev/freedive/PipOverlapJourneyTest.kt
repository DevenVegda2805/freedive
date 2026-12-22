package dev.freedive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.inspector.WindowInspector
import androidx.test.filters.SdkSuppress
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class PipOverlapJourneyTest : SessionFixture(classic = false) {
    private val goal = "Open Birds in the field guide"

    private fun chooseBirds(covered: Boolean, picture: Boolean, sheet: Rect? = null, expand: Boolean = false) {
        val scene = "${inst.context.packageName}/dev.freedive.GestureTargetActivity"
        device.executeShellCommand("am start -W -S -n $scene --ez fieldGuide $covered")
        shows(By.text("Notes"))
        device.awaitFixtureSource(service.tree)
        sheet?.set(device.findObject(By.text("Notes")).visibleBounds)
        main {
            context.agentScreenAccess = true
            context.agentVision = picture
        }
        request(goal).use { it.reply("""{"tool":"look","picture":$picture}""") }
        request(goal, false).use {
            assertEquals(picture, receivedImage)
            val birds = if (covered) {
                val rows = lastRequest.getJSONArray("screen")
                assertFalse("Hidden target still offered", (0 until rows.length()).any {
                    rows.getJSONArray(it).getString(1) == "Birds"
                })
                assertTrue(row("Notes").getString(3).contains("coversControls"))
                (0 until rows.length()).maxOf { rows.getJSONArray(it).getInt(0) } + 1
            } else row("Birds").getInt(0)
            if (expand) {
                val bounds = device.findObject(By.text("Birds")).visibleBounds
                assertTrue(device.findObject(By.text("Notes")).visibleBounds.left > bounds.left)
                device.executeShellCommand("am start -W --activity-single-top -n $scene --ez coverRow true")
                assertTrue(waitUntil(3_000) { device.findObject(By.text("Notes"))?.visibleBounds == bounds })
            }
            try {
                it.reply("""{"tool":"do","mode":"act","tap":$birds}""")
            } catch (e: IOException) {
                if (!expand) throw e
            }
        }
    }

    private fun cursorX(row: Rect): Int {
        val cursor = WindowInspector.getGlobalWindowViews().filterIsInstance<PipCursor>().singleOrNull() ?: return -1
        val origin = IntArray(2).also(cursor::getLocationOnScreen)
        val pixels = Bitmap.createBitmap(cursor.width, cursor.height, Bitmap.Config.ARGB_8888)
        try {
            cursor.draw(Canvas(pixels))
            val y = row.centerY() - origin[1] + (12 * context.resources.displayMetrics.density).toInt()
            if (y !in 0 until pixels.height) return -1
            val x = (0 until pixels.width).firstOrNull { Color.alpha(pixels.getPixel(it, y)) > 220 } ?: return -1
            return x + origin[0]
        } finally {
            pixels.recycle()
        }
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun opensAnExposedRowWithItsCenterUnderAnotherButton() {
        val previous = PipTiming.onStage
        val x = AtomicInteger(-1)
        val sheet = Rect()
        try {
            PipTiming.onStage = { if (it == "native_attempt") main { x.set(cursorX(sheet)) } }
            chooseBirds(covered = false, picture = true, sheet = sheet)
            request(goal, false).use {
                assertTrue(lastRequest.optString("lastResult"), device.hasObject(By.text("Bird sightings")))
                assertTrue("Cursor at ${x.get()}, sheet $sheet", x.get() in 0 until sheet.left)
                val result = row("Bird sightings").getInt(0)
                it.reply("""{"tool":"finish","done":"Bird sightings opened","proof":[$result]}""")
            }
        } finally {
            PipTiming.onStage = previous
        }
        shows(view("agent_state").text(context.getString(R.string.agent_done)))
        shows(By.text("Bird sightings"))
    }

    @Test fun aFullyCoveredRowCannotBeActivatedBehindAnotherButton() = verifyRefusal(expand = false)

    @Test fun expandingSheetInvalidatesAnEarlierExposedContact() = verifyRefusal(expand = true)

    private fun verifyRefusal(expand: Boolean) {
        val attempts = AtomicInteger()
        val previous = PipTiming.onStage
        try {
            PipTiming.onStage = { if (it == "native_attempt") attempts.incrementAndGet() }
            chooseBirds(covered = !expand, picture = false, expand = expand)
            request(goal, false).use {
                assertEquals(0, attempts.get())
                assertTrue(lastRequest.has("lastResult"))
                assertFalse(lastRequest.has("effect"))
                visible("screen_cancel").click()
            }
        } finally {
            PipTiming.onStage = previous
        }
        visible("control_handle")
        shows(By.text("Notes"))
        assertFalse(device.hasObject(By.text("Bird sightings")))
        assertFalse(device.hasObject(By.text("Notes opened")))
    }
}

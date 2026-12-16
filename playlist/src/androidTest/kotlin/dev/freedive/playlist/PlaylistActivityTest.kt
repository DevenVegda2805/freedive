package dev.freedive.playlist

import android.app.DirectAction
import android.app.LocaleConfig
import android.content.Intent
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Parcel
import android.view.View
import android.widget.TextView
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

// Exercise the receiving Activity directly, without assigning an assistant role.
class PlaylistActivityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var activity: PlaylistActivity

    @Before fun launch() {
        val intent = Intent(instrumentation.targetContext, PlaylistActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity = instrumentation.startActivitySync(intent) as PlaylistActivity
        instrumentation.waitForIdleSync()
    }

    @After fun close() {
        instrumentation.runOnMainSync { activity.finish() }
        instrumentation.waitForIdleSync()
    }

    private fun actions(signal: CancellationSignal = CancellationSignal()): List<DirectAction> {
        val response = CompletableFuture<List<DirectAction>>()
        instrumentation.runOnMainSync {
            activity.onGetDirectActions(signal) { response.complete(it) }
        }
        return response.get(3, TimeUnit.SECONDS)
    }

    private fun perform(
        action: DirectAction,
        signal: CancellationSignal = CancellationSignal(),
        beforeDraw: () -> Unit = {}
    ): Boolean {
        val response = CompletableFuture<Bundle>()
        instrumentation.runOnMainSync {
            activity.onPerformDirectAction(action.id, requireNotNull(action.extras), signal) {
                response.complete(it)
            }
            beforeDraw()
        }
        return response.get(3, TimeUnit.SECONDS).getBoolean("accepted")
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test fun androidOffersBothAppLanguages() {
        val config = LocaleConfig(activity)
        assertEquals(LocaleConfig.STATUS_SUCCESS, config.status)
        assertEquals("en,zh-CN", config.supportedLocales?.toLanguageTags())
    }

    @Test fun openAndBackSurviveParceling() {
        for (id in listOf(OPEN, BACK)) {
            val action = actions().single()
            val parcel = Parcel.obtain()
            val copy = try {
                action.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                DirectAction.CREATOR.createFromParcel(parcel)
            } finally {
                parcel.recycle()
            }
            assertEquals(id, copy.id)
            assertEquals(WEEKEND, copy.locusId?.id)
            assertEquals(WEEKEND, copy.extras?.getString("item"))
            assertEquals(action.extras?.getString("revision"), copy.extras?.getString("revision"))
            assertTrue(perform(copy))
        }
    }

    @Test fun canceledDisabledOrHiddenTargetsCannotOpen() {
        val open = actions().single()
        val canceled = CancellationSignal().apply { cancel() }
        assertTrue(actions(canceled).isEmpty())
        assertFalse(perform(open, canceled))
        instrumentation.runOnMainSync {
            activity.requireViewById<View>(R.id.weekend_title).isEnabled = false
        }
        assertTrue(actions().isEmpty())
        assertFalse(perform(open))
        instrumentation.runOnMainSync {
            activity.requireViewById<View>(R.id.weekend_title).apply {
                isEnabled = true
                visibility = View.INVISIBLE
            }
        }
        assertTrue(actions().isEmpty())
        assertFalse(perform(open))
    }

    @Test fun cancelAfterDispatchCannotClaimSuccessOrReplay() {
        val open = actions().single()
        val signal = CancellationSignal()
        assertFalse(perform(open, signal) { signal.cancel() })
        assertEquals(BACK, actions().single().id)
        assertFalse(perform(open))
    }

    @Test fun wrongRenderedDetailDoesNotExposeVerification() {
        val open = actions().single()
        assertFalse(perform(open) {
            activity.requireViewById<TextView>(R.id.weekend_detail).text = "Wrong playlist"
        })
        assertTrue(actions().isEmpty())
        assertFalse(perform(open))
    }

    @Test fun sameTitleWithWrongMixCannotVerify() {
        val open = actions().single()
        assertFalse(perform(open) {
            activity.requireViewById<TextView>(R.id.last_track).setText(R.string.morning_light)
        })
        assertTrue(actions().isEmpty())
        assertFalse(perform(open))
    }

    @Test fun duplicateAndRestoredListRejectPreviousAction() {
        val old = actions().single()
        fun toggle() {
            instrumentation.runOnMainSync {
                activity.requireViewById<View>(R.id.toggle_duplicate).performClick()
            }
            instrumentation.waitForIdleSync()
        }
        toggle()
        assertTrue(actions().isEmpty())
        assertFalse(perform(old))
        toggle()
        assertFalse(perform(old))
        val open = actions().single()
        assertEquals(OPEN, open.id)
        assertTrue(perform(open))
        assertFalse(perform(open))
        val back = actions().single()
        assertEquals(BACK, back.id)
        assertEquals(open.extras?.getString("revision"), back.extras?.getString("revision"))
        var visible = false
        instrumentation.runOnMainSync {
            visible = activity.findViewById<View>(R.id.weekend_detail)?.isShown == true
        }
        assertTrue(visible)
    }
}

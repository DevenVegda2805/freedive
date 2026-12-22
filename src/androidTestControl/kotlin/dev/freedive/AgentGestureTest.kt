package dev.freedive

import android.animation.ValueAnimator
import android.app.UiAutomation
import android.graphics.Rect
import android.os.Build
import android.view.inspector.WindowInspector
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AgentGestureTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val config = Configurator.getInstance()
    private val flags = config.uiAutomationFlags
    private val idle = config.waitForIdleTimeout
    private lateinit var device: UiDevice
    private lateinit var service: ControlService
    private lateinit var source: SelectionSource
    private lateinit var strip: AgentStrip

    @Before fun open() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        config.waitForIdleTimeout = 140
        device = UiDevice.getInstance(inst)
        service = device.awaitControl()
        device.executeShellCommand("am start -W -S -n ${inst.context.packageName}/dev.freedive.GestureTargetActivity")
        check(device.wait(Until.hasObject(By.text("Ready")), 5_000))
        inst.runOnMainSync {
            check(service.showHandle())
            strip = service.liveStrip()
            strip.update(PipMood.WORKING, "Test", "Waiting for gesture")
        }
        source = device.awaitFixtureSource(service.tree)
    }

    @After fun close() {
        if (::device.isInitialized) {
            inst.runOnMainSync {
                if (::strip.isInitialized) strip.close()
                if (::service.isInitialized) {
                    service.clearCursor()
                    service.hide()
                }
            }
            device.pressHome()
            config.uiAutomationFlags = flags
            config.waitForIdleTimeout = idle
        }
    }

    private fun screen() = checkNotNull(service.tree.agentSnapshot(source) { true })

    private fun labelPair(conflict: Boolean): ControlScreen? {
        device.executeShellCommand("am start -W -S -n ${inst.context.packageName}/dev.freedive.GestureTargetActivity " +
            "--ez labelPair true" + if (conflict) " --ez conflict true" else "")
        assertTrue(device.wait(Until.hasObject(By.text("Choices")), 5_000))
        source = device.awaitFixtureSource(service.tree)
        return service.tree.agentSnapshot(source) { true }
    }

    @SdkSuppress(minSdkVersion = 36)
    @Test fun aPartialCheckCannotBeReadAsAnUncheckedOption() {
        val items = checkNotNull(labelPair(false)).forAgent("Trees").items
        assertTrue(items.any { it.label == "Whole" && it.target.checked == false })
        assertTrue(items.any { it.label == "Pine" && it.target.clickable })
        assertFalse(items.any { it.label == "Partial" })
    }

    @SdkSuppress(minSdkVersion = 36)
    @Test fun anUnnamedPartialCheckInvalidatesItsParentsCaption() {
        val before = checkNotNull(labelPair(false))
        val row = before.targets.single { it.label == "Maple" && it.clickable && it.caption != null }
        device.findObject(By.res("android", "button1")).click()
        assertTrue(device.wait(Until.hasObject(By.res("android", "checkbox")), 3_000))
        device.waitForIdle()
        val after = screen().forAgent("Trees")
        val dispatch = service.tree.agentPerform(source, row, ControlStep.Tap(row.label), before) { true }
        assertFalse("A partial check disappeared from the row", after.items.any { it.target.node == row.node && it.target.clickable })
        assertFalse("The old caption still authorized a tap", dispatch is AgentDispatch.Sent)
        assertTrue(device.hasObject(By.text("Choices")))
    }

    @SdkSuppress(minSdkVersion = 36)
    @Test fun conflictingAssociatedLabelsCannotResolveAButton() {
        assertFalse(labelPair(true)?.targets.orEmpty().any { it.available && it.clickable && it.label in setOf("Pine", "Oak") })
    }

    private fun openList(persistent: Boolean) {
        device.executeShellCommand("am start -W -S -n ${inst.context.packageName}/dev.freedive.GestureTargetActivity " +
            "--ez persistent $persistent")
        check(device.wait(Until.hasObject(By.text("Refresh")), 5_000))
        source = device.awaitFixtureSource(service.tree)
    }

    private fun refreshList() {
        device.findObject(By.text("Refresh")).click()
        device.waitForIdle()
    }

    private fun openItem(observed: ControlScreen): AgentDispatch {
        val button = observed.targets.single { it.label == "Open" }
        return service.tree.agentPerform(source, button, ControlStep.Tap(button.label), observed) { true }
    }

    @Test fun aMissingChildNeedsAFreshObservationBeforeDispatch() {
        openList(persistent = false)
        refreshList()
        assertNull(service.tree.agentSnapshot(source) { true })
        assertTrue(screen().targets.any { it.label == "Refreshed" })
        refreshList()
        val fresh = checkNotNull(service.tree.agentObservation(source) { true })
        assertTrue(fresh.retried)
        assertTrue(fresh.screen.targets.any { it.label == "Refreshed" })
        assertEquals(AgentDispatch.Sent(fresh.screen), openItem(fresh.screen))
        assertTrue(device.wait(Until.hasObject(By.text("Opened")), 3_000))
    }

    @Test fun aPersistentMissingChildRejectsObservationAndDispatch() {
        openList(persistent = true)
        val before = screen()
        refreshList()
        assertNull(service.tree.agentObservation(source) { true })
        assertEquals(AgentDispatch.Rejected, openItem(before))
        assertTrue(device.hasObject(By.text("Refreshing")))
    }

    private fun received(start: ((Boolean) -> Unit) -> Unit): Boolean {
        val result = ArrayBlockingQueue<Boolean>(1)
        inst.runOnMainSync { start { result.add(it) } }
        return checkNotNull(result.poll(5, TimeUnit.SECONDS)) { "Gesture never completed" }
    }

    private fun openCanvas(): InkDrawing {
        device.executeShellCommand("am start -W -S -n ${inst.context.packageName}/dev.freedive.GestureTargetActivity --ez strokes true")
        check(device.wait(Until.hasObject(By.text("Ready")), 5_000))
        source = device.awaitFixtureSource(service.tree)
        return checkNotNull(InkDrawing.from(listOf(
            listOf(0, 2, 20, 18, 80, 18), listOf(1, 2, 80, 82, 20, 82)
        )))
    }

    @Test fun interruptionBetweenCanvasStrokesRetainsTheFirstDispatch() {
        val drawing = openCanvas()
        val pen = PipInkOverlay(service)
        val between = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        var checks = 0
        var dispatched = false
        try {
            inst.runOnMainSync {
                assertTrue(pen.write(drawing, Rect(service.area), strip.bounds, {
                    val current = service.tree.agentSnapshot(source) { true }
                    if (++checks == 2) {
                        between.countDown()
                        release.await(10, TimeUnit.SECONDS)
                    }
                    current?.targets?.any { it.label.startsWith("Ready") } == true
                }) { finished.countDown() })
            }
            assertTrue(between.await(5, TimeUnit.SECONDS))
            val first = By.pkg(source.packageName).text("Ready Right")
            assertTrue(device.wait(Until.hasObject(first), 3_000))
            inst.runOnMainSync {
                dispatched = pen.hasDispatched
                pen.close()
            }
            release.countDown()
            assertFalse(finished.await(1, TimeUnit.SECONDS))
            assertTrue(device.hasObject(first))
            assertTrue("An interrupted drawing already changed the canvas", dispatched)
        } finally {
            release.countDown()
            inst.runOnMainSync { pen.close() }
        }
    }

    @Test fun reducedMotionKeepsBothCanvasStrokesWithoutAnimatingThePen() {
        val drawing = openCanvas()
        var checks = 0
        val pen = PipInkOverlay(service)
        var frames = 0
        try {
            assertTrue(received { done ->
                assertTrue(pen.write(drawing, Rect(service.area), strip.bounds, {
                    checks++
                    service.tree.agentSnapshot(source) { true }?.targets?.any { it.label.startsWith("Ready") } == true
                }, finished = done))
                val view = WindowInspector.getGlobalWindowViews().filterIsInstance<PipInkView>().single()
                view.viewTreeObserver.addOnDrawListener { frames++ }
            })
            assertEquals(3, checks)
            // Android's dispatch callback can precede the receiving app's next accessibility event.
            val receipt = By.pkg(source.packageName).text("Ready Right Left")
            if (!device.wait(Until.hasObject(receipt), 3_000)) {
                val marker = device.findObject(By.pkg(source.packageName).textStartsWith("Ready"))?.text
                error("The receiving app missed a stroke. Marker $marker")
            }
            assertTrue(frames > 0)
            android.util.Log.i("PipTiming", "penFrames=$frames motion=${ValueAnimator.areAnimatorsEnabled()}")
            if (!ValueAnimator.areAnimatorsEnabled()) assertTrue("Pen drew $frames frames", frames <= 6)
        } finally {
            inst.runOnMainSync { pen.close() }
        }
    }

    @Test fun swipesMatchTheirDirectionAndDoNotDispatchIfObscuredOrStale() {
        val first = screen()
        assertFalse(received { done ->
            service.agentSwipe(source, first, ScrollDirection.RIGHT, { Rect(service.area) }, { true }, done)
        })
        for (direction in listOf(ScrollDirection.UP, ScrollDirection.LEFT)) {
            val observed = screen()
            assertTrue(direction.name, received { done ->
                service.agentSwipe(source, observed, direction, { strip.bounds }, { true }, done)
            })
            val label = direction.name.lowercase().replaceFirstChar(Char::uppercaseChar)
            assertTrue(device.wait(Until.hasObject(By.text(label)), 3_000))
            device.waitForIdle()
        }
        assertFalse(received { done ->
            service.agentSwipe(source, first, ScrollDirection.DOWN, { strip.bounds }, { true }, done)
        })
        assertTrue(device.hasObject(By.text("Left")))
    }

    @Test fun aPendingSwipeStaysVisibleAtTheSourceUntilDispatch() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val first = screen()
        val contact = CountDownLatch(1)
        val completed = ArrayBlockingQueue<Boolean>(1)
        lateinit var resume: (ScreenFrame?) -> Unit
        inst.runOnMainSync {
            service.agentSwipe(source, first, ScrollDirection.UP, { strip.bounds }, { true }, { completed.add(it) },
                confirm = {
                    resume = it
                    contact.countDown()
                })
        }
        assertTrue(contact.await(5, TimeUnit.SECONDS))
        assertNull(completed.poll(750, TimeUnit.MILLISECONDS))
        assertTrue(device.hasObject(By.text("Ready")))
        inst.runOnMainSync {
            assertTrue(WindowInspector.getGlobalWindowViews().any { it is PipCursor && it.isShown })
            resume(null)
        }
        assertEquals(true, completed.poll(5, TimeUnit.SECONDS))
        assertTrue(device.wait(Until.hasObject(By.text("Up")), 3_000))
    }

    @Test fun scopedSwipeStaysInsideOneVisibleRow() {
        val observed = screen()
        val row = observed.targets.single { it.label == "Ready" }
        val duplicate = row.copy(node = row.node.copy(path = "other"))
        assertFalse(observed.copy(targets = observed.targets + duplicate).canAgentSwipe(row))
        for (blocked in listOf(row.copy(editor = true), row.copy(label = "Delete"), row.copy(available = false))) {
            assertFalse(observed.copy(targets = listOf(blocked)).canAgentSwipe(blocked))
        }
        fun swipe(bar: () -> Rect) = received { done ->
            service.agentSwipe(source, observed, ScrollDirection.RIGHT, bar, { true }, done, target = row)
        }
        assertFalse(swipe { Rect(row.left, row.top, row.right, row.bottom) })
        assertTrue(device.hasObject(By.text("Ready")))
        assertTrue(swipe { strip.bounds })
        assertTrue(device.wait(Until.hasObject(By.text("Across")), 3_000))
        assertFalse(swipe { strip.bounds })
    }

    @Test fun dragRequiresAVisibleAndroidDropTarget() {
        val screen = service.tree.settledFixture(source)
        val from = screen.targets.single { it.label == "Draft" }
        val to = screen.targets.single { it.label == "Folder" }
        if (Build.VERSION.SDK_INT < 32) {
            assertFalse(screen.canAgentDrag(from, to))
            return
        }
        assertTrue(screen.canAgentDrag(from, to))
        assertFalse(received { done ->
            service.agentDrag(source, screen, from, to, { strip.bounds }, { false }, done)
        })
        assertFalse(received { done ->
            service.agentDrag(source, screen, from, to, { Rect(service.area) }, { true }, done)
        })
        val unsupported = screen.targets.single { it.label == "Ready" }
        assertFalse(received { done ->
            service.agentDrag(source, screen, from, unsupported, { strip.bounds }, { true }, done)
        })
        assertTrue(device.hasObject(By.text("Ready")))
        assertTrue(received { done ->
            service.agentDrag(source, screen, from, to, { strip.bounds }, { true }, done)
        })
        assertTrue(device.wait(Until.hasObject(By.text("Moved")), 3_000))
    }
}

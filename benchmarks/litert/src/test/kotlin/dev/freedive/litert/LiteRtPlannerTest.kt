package dev.freedive.litert

import dev.freedive.Destination
import dev.freedive.benchmarkDestinations
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LiteRtPlannerTest {
    private fun read(vararg parts: String) = readDestination(flowOf(*parts), { false }, {})

    @Test fun onlyOneCompleteDestinationOrAbstentionIsAccepted() {
        for (destination in benchmarkDestinations) {
            assertEquals(destination, read(destination.name))
        }
        assertEquals(Destination.CAMERA, read(" CAM", "ERA\n"))
        assertNull(read("NONE"))
        for (reply in listOf("", "camera", "FILES", "MAPS CAMERA", "Open Camera", "CAMERA\u200B", " ".repeat(33) + "MAPS")) {
            assertThrows(InvalidReply::class.java) { read(reply) }
        }
    }

    @Test(timeout = 3000) fun cancellationStopsPendingWorkBeforeAnyTokenArrives() {
        var cancelled = false
        var stops = 0
        val stream = flow<String> {
            cancelled = true
            awaitCancellation()
        }
        assertNull(readDestination(stream, { cancelled }, { stops++ }))
        assertEquals(1, stops)
        assertNull(readDestination(flow { error("Already stopped") }, { true }, { stops++ }))
        assertEquals(1, stops)
    }

    @Test fun aLateReplyCannotBecomeASuggestion() {
        var cancelled = false
        val stream = flow {
            emit("CAMERA")
            cancelled = true
        }
        assertNull(readDestination(stream, { cancelled }, {}))
    }
}

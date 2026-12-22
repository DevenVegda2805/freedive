package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaVolumeTest {
    @Test fun aSingleExplicitMediaStepOnly() {
        for (request in listOf("Turn the volume down a little.", "Please lower my media volume",
            "Could you turn down the volume by one step?", "把音量调小一点")) {
            assertEquals(request, VolumeStep.DOWN, request.requestedVolume())
        }
        for (request in listOf("Raise the volume", "Turn up playback volume slightly", "请把媒体音量调高一格")) {
            assertEquals(request, VolumeStep.UP, request.requestedVolume())
        }
        for (request in listOf("turn it up", "Turn ringtone volume down", "Turn my volume down by five",
            "Lower the alarm volume", "Media volume up and pause", "Don't raise the volume",
            "How do I turn the volume down?", "Turn the volume to 5", "Raise call volume", "把来电音量调高")) {
            assertNull(request, request.requestedVolume())
        }
    }
}

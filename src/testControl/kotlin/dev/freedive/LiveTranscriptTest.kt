package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTranscriptTest {
    @Test fun waitOnlyUntilTheDelegationIsCoveredBySpeech() {
        val speech = LiveTranscript()
        assertTrue(speech.awaitingSpeech(800))
        speech.append("Open YouTube", 100, 300)
        assertTrue(speech.awaitingSpeech(800))
        speech.append(" and search for puffins", 350, 800)
        assertFalse(speech.awaitingSpeech(800))
        assertEquals("Open YouTube and search for puffins", speech.delegate("whole", 800))
    }

    @Test fun aFragmentStraddlingTheDelegationCannotAuthorizeAnAction() {
        val speech = LiveTranscript()
        speech.append("Open YouTube", 100, 300)
        speech.append(" or maybe not", 350, 860)
        assertFalse(speech.awaitingSpeech(800))
        assertNull(speech.delegate("ambiguous", 800))
    }

    @Test fun anAcknowledgmentDoesNotDelayAnAlreadyMatchedDelegation() {
        val speech = LiveTranscript()
        speech.append("Open Clock", 100, 300)
        speech.answered(500)
        assertFalse(speech.awaitingSpeech(400))
        assertEquals("Open Clock", speech.delegate("confirmed", 400))
    }

    @Test fun aFragmentFromAConsumedTurnCannotPoisonTheNextRequest() {
        val speech = LiveTranscript()
        speech.append("Open YouTube", 100, 300)
        assertEquals("Open YouTube", speech.delegate("first", 800))
        assertFalse(speech.append(" and search for puffins", 350, 700))
        speech.append("Open Clock", 1000, 1200)
        assertEquals("Open Clock", speech.delegate("second", 1300))
    }
}

package dev.freedive.litert

import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ToolCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LiteRtReplyTest {
    @Test fun acceptsPlainModelText() {
        assertEquals("MAPS", Message.model("MAPS").replyText())
    }

    @Test fun toolCallsOtherRolesAndHiddenChannelsAreRejected() {
        for (message in listOf(
            Message.user("CAMERA"),
            Message.model(Contents.of("CAMERA"), toolCalls = listOf(ToolCall("open", emptyMap()))),
            Message.model(Contents.of("MAPS"), channels = mapOf("thought" to "CAMERA"))
        )) {
            assertThrows(InvalidReply::class.java) { message.replyText() }
        }
    }
}

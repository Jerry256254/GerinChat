package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentStructuredContentCodecTest {
    @Test
    fun `raw content and spaces survive Room codec round trip`() {
        val content = """{"format":"github-flavored-markdown","blocks":[{"type":"markdown","text":"hello","html":"<p>hello</p>"}]}"""
        val spaces = """[{"id":"0a72e019f9099a97","name":"Aircraft Register","url":"https://heygerin.com/app/spaces/0a72e019f9099a97","public":true}]"""
        val message = AgentMessage(
            linkId = "link",
            messageId = "message",
            seq = 4L,
            fromMe = false,
            text = "hello",
            createdAtEpochMs = 1234L,
            contentJson = content,
            spacesJson = spaces,
        )
        val entity = with(AgentLocalCodec) { message.toEntity() }
        assertEquals(content, entity.contentJson)
        assertEquals(spaces, entity.spacesJson)
        val restored = with(AgentLocalCodec) { entity.toModel() }
        assertEquals(content, restored.contentJson)
        assertEquals(spaces, restored.spacesJson)
    }
}

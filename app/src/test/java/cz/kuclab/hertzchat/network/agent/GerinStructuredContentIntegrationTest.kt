package cz.kuclab.hertzchat.network.agent

import cz.kuclab.hertzchat.network.agent.features.GerinStructuredContentJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live agent.message structured payloads remain raw until the native renderer validates them. */
class GerinStructuredContentIntegrationTest {
    @Test
    fun `agent message preserves content and spaces JSON`() {
        val event = GerinAgentJson.parseEventJson(
            """{"seq":60,"type":"agent.message","messageId":"m1","origin":"agent","text":"raw markdown","final":true,"attachments":[],"content":{"format":"github-flavored-markdown","blocks":[{"type":"markdown","text":"raw markdown","html":"<p>raw markdown</p>"}]},"spaces":[{"id":"0a72e019f9099a97","name":"Aircraft Register","url":"https://heygerin.com/app/spaces/0a72e019f9099a97","public":true}]}""",
            "link-1",
        ) as AgentMessageEvent
        assertNotNull(event.message.contentJson)
        assertTrue(event.message.contentJson!!.contains("github-flavored-markdown"))
        assertTrue(event.message.spacesJson.contains("Aircraft Register"))
        assertNull(event.message.handoverJson)
        val content = GerinStructuredContentJson.parseContent(
            GerinStructuredContentJson.parseElement(event.message.contentJson),
        )
        assertNotNull(content)
        assertEquals(1, GerinStructuredContentJson.parseSpaces(
            GerinStructuredContentJson.parseElement(event.message.spacesJson),
        ).size)
    }

    @Test
    fun `legacy and user messages keep safe structured defaults`() {
        val legacy = GerinAgentJson.parseEventJson(
            """{"seq":61,"type":"agent.message","messageId":"m2","origin":"agent","text":"plain","final":true,"attachments":[]}""",
            "link-1",
        ) as AgentMessageEvent
        assertNull(legacy.message.contentJson)
        assertEquals("[]", legacy.message.spacesJson)

        val user = GerinAgentJson.parseEventJson(
            """{"seq":62,"type":"user.message","messageId":"m3","origin":"app","appLinkId":"link-1","clientMessageId":"c3","text":"user","final":true,"attachments":[],"content":{"format":"github-flavored-markdown","blocks":[]},"spaces":[{"id":"bad"}]}""",
            "link-1",
        ) as AgentMessageEvent
        assertNull(user.message.contentJson)
        assertEquals("[]", user.message.spacesJson)
    }

    @Test
    fun `oversized raw structured fields degrade without blocking the event`() {
        val content = JsonObject(
            mapOf(
                "format" to JsonPrimitive("github-flavored-markdown"),
                "blocks" to JsonArray(emptyList()),
                "padding" to JsonPrimitive("x".repeat(GerinAgentContract.MAX_STRUCTURED_FIELD_BYTES)),
            ),
        )
        val body = """{"seq":63,"type":"agent.message","messageId":"m4","origin":"agent","text":"large","final":true,"attachments":[],"content":$content}"""
        val event = GerinAgentJson.parseEventJson(body, "link-1") as AgentMessageEvent
        assertNull(event.message.contentJson)
        assertEquals("[]", event.message.spacesJson)
        assertEquals("large", event.message.text)
    }
}

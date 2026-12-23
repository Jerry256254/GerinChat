package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.data.db.AgentMessageEntity
import cz.kuclab.hertzchat.data.db.AgentOutboxEntity
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentDeliveryState
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Local toolsJson persistence: old rows, new rows, round-trips and fail-closed decode. */
class AgentToolCodecTest {
    private val tools = listOf(
        AgentTool("space", "Docs", "sp-1"),
        AgentTool("office", "Word"),
        AgentTool("video", "Video"),
        AgentTool("miniapp", "Calendar"),
    )

    @Test
    fun `encode decode round-trips the selection`() {
        val encoded = AgentToolCodec.encode(tools)
        assertEquals(tools, AgentToolCodec.decode(encoded))
        assertEquals(emptyList<AgentTool>(), AgentToolCodec.decode("[]"))
        assertEquals("[]", AgentToolCodec.encode(emptyList()))
    }

    @Test
    fun `decode fails closed on malformed or invalid payloads`() {
        listOf(
            "not json",
            "{}",
            "\"text\"",
            """[{"type":"browser","name":"x"}]""",
            """[{"type":"office","name":"Word","id":"w1"}]""",
            """[{"type":"space","name":"bad\u0001name"}]""",
            """[{"type":"space","name":""}]""",
            """[{"name":"x"}]""",
            (1..9).joinToString(",", prefix = "[", postfix = "]") { """{"type":"space","name":"s$it"}""" },
        ).forEach { value ->
            try {
                AgentToolCodec.decode(value)
                throw AssertionError("accepted invalid toolsJson: $value")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
        try {
            AgentToolCodec.encode(listOf(AgentTool("office", "Word", "w1")))
            throw AssertionError("encoded office tool with id")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `entity columns default to an empty tool array for old rows`() {
        val message = AgentMessageEntity(
            linkId = "link-1",
            messageId = "m1",
            clientMessageId = null,
            seq = 1L,
            fromMe = true,
            text = "hi",
            timestamp = 1L,
            revision = 0L,
            replyToOrigin = null,
            deleted = false,
            deliveryState = AgentDeliveryState.SENT.name,
            attachmentsJson = "[]",
        )
        assertEquals("[]", message.toolsJson)
        val outbox = AgentOutboxEntity(
            clientMessageId = "c1",
            linkId = "link-1",
            text = "hi",
            attachmentsJson = "[]",
            state = "PENDING",
            createdAtEpochMs = 1L,
            attempts = 0,
            lastErrorCode = null,
        )
        assertEquals("[]", outbox.toolsJson)
    }

    @Test
    fun `old entity rows without tools map to messages with empty tools`() {
        val legacyRow = AgentMessageEntity(
            linkId = "link-1",
            messageId = "m1",
            clientMessageId = "c1",
            seq = 5L,
            fromMe = true,
            text = "PING",
            timestamp = 1L,
            revision = 0L,
            replyToOrigin = null,
            deleted = false,
            deliveryState = AgentDeliveryState.SENT.name,
            attachmentsJson = "[]",
            toolsJson = "[]", // what MIGRATION_18_19 backfills
        )
        val model = with(AgentLocalCodec) { legacyRow.toModel() }
        assertTrue(model.tools.isEmpty())
        assertEquals("PING", model.text)
    }

    @Test
    fun `new entity rows round-trip tools through the local codec`() {
        val message = AgentMessage(
            linkId = "link-1",
            messageId = "m1",
            clientMessageId = "c1",
            seq = 5L,
            fromMe = true,
            text = "",
            createdAtEpochMs = 1L,
            tools = tools,
        )
        val entity = with(AgentLocalCodec) { message.toEntity() }
        assertEquals(tools, AgentToolCodec.decode(entity.toolsJson))
        val restored = with(AgentLocalCodec) { entity.toModel() }
        assertEquals(tools, restored.tools)
        assertEquals(message.text, restored.text)
    }

    @Test
    fun `outbox rows persist tools for identical retries`() {
        val row = AgentOutboxEntity(
            clientMessageId = "c1",
            linkId = "link-1",
            text = "",
            attachmentsJson = "[]",
            state = "PENDING",
            createdAtEpochMs = 1L,
            attempts = 0,
            lastErrorCode = null,
            toolsJson = AgentToolCodec.encode(tools),
        )
        // A retry re-reads the row and decodes the same selection every time.
        assertEquals(tools, AgentToolCodec.decode(row.toolsJson))
        assertEquals(tools, AgentToolCodec.decode(row.copy(attempts = 3, state = "SENDING").toolsJson))
    }
}

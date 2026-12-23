package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.dedupeConversationMessages
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentDeliveryState
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.advancedAgentNotificationCursor
import cz.kuclab.hertzchat.network.agent.features.AgentDeleteErrorAction
import cz.kuclab.hertzchat.network.agent.features.AgentHistoryMessage
import cz.kuclab.hertzchat.network.agent.features.AgentHistoryPage
import cz.kuclab.hertzchat.network.agent.features.GerinHistoryContract
import cz.kuclab.hertzchat.network.agent.features.agentDeleteErrorAction
import cz.kuclab.hertzchat.network.agent.shouldApplyAgentMessageRevision
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinHistoryBackfillTest {

    private val linkId = "lnk_local"
    private val json = Json.Default

    private fun rawOrNull(value: String): kotlinx.serialization.json.JsonElement? =
        if (value == "null") null else json.parseToJsonElement(value)

    private fun historyMessage(
        id: String,
        createdAt: Long,
        role: String = "assistant",
        origin: String = "agent",
        text: String = "text-$id",
        tools: String = "[]",
        content: String = "null",
        spaces: String = "[]",
    ): AgentHistoryMessage = AgentHistoryMessage(
        messageId = id,
        role = role,
        origin = origin,
        text = text,
        createdAtEpochMs = createdAt,
        final = true,
        attachments = emptyList(),
        appLinkId = if (role == "user") "lnk_app" else null,
        clientMessageId = if (role == "user") "client-$id" else null,
        tools = rawOrNull(tools),
        content = rawOrNull(content),
        spaces = rawOrNull(spaces),
        replyToOrigin = if (role == "assistant") "app" else null,
    )

    private fun page(vararg messages: AgentHistoryMessage, nextBefore: String? = null, hasMore: Boolean = false) =
        AgentHistoryPage(
            messages = messages.toList(),
            nextBefore = nextBefore,
            hasMore = hasMore,
            limit = 100,
        )

    private fun localMessage(
        id: String,
        seq: Long,
        createdAt: Long,
        text: String = "text-$id",
        fromMe: Boolean = false,
    ): AgentMessage = AgentMessage(
        linkId = linkId,
        messageId = id,
        seq = seq,
        fromMe = fromMe,
        text = text,
        createdAtEpochMs = createdAt,
        attachments = listOf(
            AgentAttachment(
                attachmentId = "att_$id",
                fileName = "f.png",
                mimeType = "image/png",
                sizeBytes = 10L,
                localPath = "/local/$id.png",
                checksum = "sha256-$id",
            ),
        ),
    )

    @Test
    fun `history rows map to the documented local negative sentinel`() {
        val local = agentHistoryMessageToLocal(historyMessage("m1", 1000L), linkId)
        assertEquals(AGENT_HISTORY_SENTINEL_SEQ, local.seq)
        assertEquals(-1L, local.seq)
        assertEquals("m1", local.messageId)
        assertEquals(linkId, local.linkId)
        assertEquals(1000L, local.createdAtEpochMs)
        assertEquals(true, local.isFinal)
        assertEquals(false, local.fromMe)
        assertEquals("app", local.replyToOrigin)
        // No nonzero server seq is ever invented.
        assertTrue(local.seq <= 0L)
    }

    @Test
    fun `app user history rows keep client identity and origin link`() {
        val local = agentHistoryMessageToLocal(
            historyMessage("m1", 1000L, role = "user", origin = "app"),
            linkId,
        )
        assertEquals(true, local.fromMe)
        assertEquals("client-m1", local.clientMessageId)
        assertEquals("lnk_app", local.sourceLinkId)
        assertEquals(-1L, local.seq)
    }

    @Test
    fun `merge skips existing canonical rows and preserves local attachments`() {
        val canonical = localMessage("m1", seq = 5L, createdAt = 1000L)
        val plan = planHistoryMerge(
            existing = listOf(canonical),
            page = page(historyMessage("m1", 1000L), historyMessage("m2", 2000L)),
            linkId = linkId,
        )
        assertEquals(listOf("m1"), plan.skippedMessageIds)
        assertEquals(listOf("m2"), plan.toInsert.map { it.message.messageId })
        assertEquals(0, plan.conflicts.size)
        // The local canonical row is untouched: seq, local path and checksum survive.
        assertEquals(5L, canonical.seq)
        assertEquals("/local/m1.png", canonical.attachments.single().localPath)
        assertEquals("sha256-m1", canonical.attachments.single().checksum)
        // Raw history payloads travel with the insert for the parent's Room integration.
        val insert = plan.toInsert.single()
        assertEquals(json.parseToJsonElement("[]"), insert.history.spaces)
        assertEquals(null, insert.history.content)
    }

    @Test
    fun `nested tools content and spaces survive the merge unchanged`() {
        val nestedTools = """[{"name":"search","args":{"query":"hertz","filters":{"deep":[1,2,{"x":true}]}}}]"""
        val nestedContent = """{"blocks":[{"type":"text","text":"hi"},{"type":"tool","call":{"id":"c1","input":{"a":{"b":[null,1.5]}}}}],"meta":{"version":2}}"""
        val nestedSpaces = """[{"id":"sp_one","ref":{"spaceId":"sp_one","meta":{"tags":["a","b"]}}}]"""
        val plan = planHistoryMerge(
            existing = emptyList(),
            page = page(
                historyMessage("m1", 1000L, role = "user", origin = "app", tools = nestedTools),
                historyMessage("m2", 2000L, content = nestedContent, spaces = nestedSpaces),
            ),
            linkId = linkId,
        )
        assertEquals(2, plan.toInsert.size)
        val userInsert = plan.toInsert[0]
        val assistantInsert = plan.toInsert[1]
        // Raw payloads reach the parent byte-structure unchanged for its own parsers.
        assertEquals(nestedTools, userInsert.history.tools.toString())
        assertEquals(json.parseToJsonElement(nestedTools), userInsert.history.tools)
        assertEquals(nestedContent, assistantInsert.history.content.toString())
        assertEquals(json.parseToJsonElement(nestedContent), assistantInsert.history.content)
        assertEquals(nestedSpaces, assistantInsert.history.spaces.toString())
        assertEquals(json.parseToJsonElement(nestedSpaces), assistantInsert.history.spaces)
        // The sentinel mapping itself never touches the raw payloads.
        assertEquals(-1L, userInsert.message.seq)
        assertEquals(-1L, assistantInsert.message.seq)
    }

    @Test
    fun `history tools decode preserves valid rows and flags invalid tools without dropping text`() {
        val valid = decodeHistoryToolsForBackfill(
            historyMessage(
                "valid",
                1000L,
                role = "user",
                origin = "app",
                tools = """[{"type":"office","name":"Word"}]""",
            ),
        )
        assertEquals(listOf(AgentTool("office", "Word")), valid.tools)
        assertNull(valid.conflict)

        val invalid = decodeHistoryToolsForBackfill(
            historyMessage("invalid", 1000L, role = "user", origin = "app", tools = """["search"]"""),
        )
        assertTrue(invalid.tools.isEmpty())
        assertEquals("invalid", invalid.conflict?.messageId)
    }

    @Test
    fun `merge is idempotent over existing sentinel rows`() {
        val sentinel = agentHistoryMessageToLocal(historyMessage("m1", 1000L), linkId)
        val plan = planHistoryMerge(
            existing = listOf(sentinel),
            page = page(historyMessage("m1", 1000L)),
            linkId = linkId,
        )
        assertEquals(listOf("m1"), plan.skippedMessageIds)
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(0, plan.conflicts.size)
    }

    @Test
    fun `divergent duplicates are flagged and the local row wins`() {
        val canonical = localMessage("m1", seq = 5L, createdAt = 1000L, text = " canonical ")
        val plan = planHistoryMerge(
            existing = listOf(canonical),
            page = page(historyMessage("m1", 1000L, text = "different")),
            linkId = linkId,
        )
        assertEquals(listOf("m1"), plan.skippedMessageIds)
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(1, plan.conflicts.size)
        assertEquals("m1", plan.conflicts.single().messageId)
        assertEquals(" canonical ", canonical.text)
    }

    @Test
    fun `web-origin user messages are refused even inside the merge`() {
        val plan = planHistoryMerge(
            existing = emptyList(),
            page = page(historyMessage("m1", 1000L, role = "user", origin = "web")),
            linkId = linkId,
        )
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(1, plan.conflicts.size)
        assertTrue(plan.conflicts.single().reason.contains("web-origin"))
    }

    @Test
    fun `real canonical events replace negative sentinel rows`() {
        val sentinel = agentHistoryMessageToLocal(historyMessage("m1", 1000L), linkId)
        assertEquals(-1L, sentinel.seq)
        // A real channel event (seq>0) may replace the backfilled sentinel.
        assertTrue(
            shouldApplyAgentMessageRevision(
                existingSeq = sentinel.seq,
                existingRevision = sentinel.revision,
                existingIsFinal = sentinel.isFinal,
                incomingSeq = 5L,
                incomingRevision = 0L,
                incomingFinal = true,
            ),
        )
    }

    @Test
    fun `canonical rows reject older negative history duplicates`() {
        val canonical = localMessage("m1", seq = 5L, createdAt = 1000L)
        // The revision policy rejects a seq=-1 row against a canonical seq>0 row.
        assertFalse(
            shouldApplyAgentMessageRevision(
                existingSeq = canonical.seq,
                existingRevision = canonical.revision,
                existingIsFinal = canonical.isFinal,
                incomingSeq = AGENT_HISTORY_SENTINEL_SEQ,
                incomingRevision = 0L,
                incomingFinal = true,
            ),
        )
        // And the merge plan never offers the duplicate for insert either.
        val plan = planHistoryMerge(
            existing = listOf(canonical),
            page = page(historyMessage("m1", 1000L)),
            linkId = linkId,
        )
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(listOf("m1"), plan.skippedMessageIds)
    }

    @Test
    fun `sentinel rows do not replace each other through the revision policy`() {
        val sentinel = agentHistoryMessageToLocal(historyMessage("m1", 1000L), linkId)
        assertFalse(
            shouldApplyAgentMessageRevision(
                existingSeq = sentinel.seq,
                existingRevision = sentinel.revision,
                existingIsFinal = sentinel.isFinal,
                incomingSeq = AGENT_HISTORY_SENTINEL_SEQ,
                incomingRevision = 0L,
                incomingFinal = true,
            ),
        )
    }

    @Test
    fun `inserts follow the DAO ordering timestamp seq messageId`() {
        val plan = planHistoryMerge(
            existing = emptyList(),
            page = page(
                historyMessage("m1", 1000L),
                historyMessage("m2", 2000L),
                historyMessage("m3", 2000L),
            ),
            linkId = linkId,
        )
        val inserted = plan.toInsert.map { it.message }
        assertEquals(listOf("m1", "m2", "m3"), inserted.map { it.messageId })
        assertTrue(isHistoryDaoOrdered(inserted))
        // Combined with canonical rows the DAO ordering still holds.
        val combined = (listOf(localMessage("m0", seq = 9L, createdAt = 500L)) + inserted)
            .sortedWith(historyDaoOrdering)
        assertTrue(isHistoryDaoOrdered(combined))
        assertEquals(listOf("m0", "m1", "m2", "m3"), combined.map { it.messageId })
    }

    @Test
    fun `hidden tombstones are never resurrected by history merge`() {
        val tombstone = localMessage("m1", seq = 8L, createdAt = 1000L).copy(
            deleted = true,
            text = "",
            isFinal = false,
        )
        val plan = planHistoryMerge(
            existing = listOf(tombstone),
            page = page(historyMessage("m1", 1000L)),
            linkId = linkId,
        )
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(listOf("m1"), plan.skippedMessageIds)
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test
    fun `origin client alias prevents an optimistic history duplicate`() {
        val history = historyMessage("server-id", 1000L, role = "user", origin = "app")
        val optimistic = AgentMessage(
            linkId = linkId,
            messageId = history.clientMessageId!!,
            clientMessageId = history.clientMessageId,
            sourceLinkId = history.appLinkId,
            seq = 0L,
            fromMe = true,
            text = history.text,
            createdAtEpochMs = history.createdAtEpochMs,
            deliveryState = AgentDeliveryState.SENDING,
        )
        val plan = planHistoryMerge(
            existing = listOf(optimistic),
            page = page(history),
            linkId = linkId,
        )
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(listOf("server-id"), plan.skippedMessageIds)
    }

    @Test
    fun `pagination tracker accepts a normal older-page walk`() {
        val tracker = HistoryPaginationTracker()
        assertEquals(null, tracker.registerPage(page(historyMessage("m3", 3000L), historyMessage("m4", 4000L), nextBefore = "m3", hasMore = true), requestedBefore = null))
        assertEquals(null, tracker.registerPage(page(historyMessage("m1", 1000L), historyMessage("m2", 2000L), nextBefore = "m1", hasMore = true), requestedBefore = "m3"))
        assertEquals(null, tracker.registerPage(page(historyMessage("m0", 500L)), requestedBefore = "m1"))
    }

    @Test
    fun `pagination tracker detects repeated request cursors`() {
        val tracker = HistoryPaginationTracker()
        tracker.registerPage(page(historyMessage("m3", 3000L), nextBefore = "m3", hasMore = true), requestedBefore = null)
        tracker.registerPage(page(historyMessage("m1", 1000L), nextBefore = "m1", hasMore = true), requestedBefore = "m3")
        val error = tracker.registerPage(page(historyMessage("m0", 500L)), requestedBefore = "m3")
        assertTrue(error!!.contains("twice"))
    }

    @Test
    fun `pagination tracker detects nextBefore loops and self references`() {
        // A cursor that was already emitted as nextBefore comes back again: loop.
        val tracker = HistoryPaginationTracker()
        assertEquals(null, tracker.registerPage(page(historyMessage("m3", 3000L), nextBefore = "m3", hasMore = true), requestedBefore = null))
        assertEquals(null, tracker.registerPage(page(historyMessage("m1", 1000L), nextBefore = "m1", hasMore = true), requestedBefore = "m3"))
        val loop = tracker.registerPage(page(historyMessage("m2", 2000L), nextBefore = "m3", hasMore = true), requestedBefore = "m1")
        assertTrue(loop!!.contains("loop"))
        // Server returns its own request cursor as nextBefore: self reference.
        val self = HistoryPaginationTracker().registerPage(
            page(historyMessage("m3", 3000L), nextBefore = "m3", hasMore = true),
            requestedBefore = "m3",
        )
        assertTrue(self!!.contains("own request cursor"))
    }

    @Test
    fun `pagination tracker flags nextBefore identity mismatches`() {
        val tracker = HistoryPaginationTracker()
        val error = tracker.registerPage(
            page(historyMessage("m3", 3000L), historyMessage("m4", 4000L), nextBefore = "m4", hasMore = true),
            requestedBefore = null,
        )
        assertTrue(error!!.contains("first returned messageId"))
    }

    @Test
    fun `pagination tracker caps runaway backfills`() {
        val tracker = HistoryPaginationTracker()
        var error: String? = null
        var cursor: String? = null
        for (index in 0..GerinHistoryContract.MAX_PAGES) {
            val id = "m$index"
            error = tracker.registerPage(
                page(historyMessage(id, index.toLong()), nextBefore = id, hasMore = true),
                requestedBefore = cursor,
            )
            if (error != null) break
            cursor = id
        }
        assertTrue(error!!.contains("exceeded"))
    }

    @Test
    fun `backfill never advances any sync cursor`() {
        val before = AgentSyncCursorSnapshot(
            eventCursor = 42L,
            baselineSeq = 10L,
            oldestSeq = 7L,
            latestSeq = 42L,
            notificationCursor = 42L,
        )
        val plan = planHistoryMerge(
            existing = listOf(localMessage("m9", seq = 42L, createdAt = 9000L)),
            page = page(historyMessage("m1", 1000L), historyMessage("m2", 2000L), nextBefore = "m1", hasMore = true),
            linkId = linkId,
        )
        val after = backfillCursorsAfter(before, plan)
        assertTrue(historyCursorsUntouched(before, after))
        assertEquals(42L, after.eventCursor)
        assertEquals(10L, after.baselineSeq)
        assertEquals(7L, after.oldestSeq)
        assertEquals(42L, after.latestSeq)
        assertEquals(42L, after.notificationCursor)
        assertEquals(HistoryCursorPolicy.NEVER_ADVANCE, plan.cursorPolicy)
    }

    @Test
    fun `sentinel rows produce no notifications and no cursor advance`() {
        val sentinel = agentHistoryMessageToLocal(historyMessage("m1", 1000L), linkId)
        // advancedAgentNotificationCursor only considers seq > lastNotifiedSeq.
        assertEquals(
            5L,
            advancedAgentNotificationCursor(
                lastNotifiedSeq = 5L,
                messages = listOf(sentinel),
                postedSeqs = setOf(0L),
            ),
        )
        assertEquals(
            0L,
            advancedAgentNotificationCursor(
                lastNotifiedSeq = 0L,
                messages = listOf(sentinel),
                postedSeqs = setOf(0L),
            ),
        )
        // Sanity: a real incoming event still advances the same cursor.
        assertEquals(
            6L,
            advancedAgentNotificationCursor(
                lastNotifiedSeq = 5L,
                messages = listOf(localMessage("m2", seq = 6L, createdAt = 2000L)),
                postedSeqs = setOf(6L),
            ),
        )
    }

    @Test
    fun `sentinel rows are excluded by the incoming-after sync predicate`() {
        val sentinel = agentHistoryMessageToLocal(historyMessage("m1", 1000L), linkId)
        // DAO incomingAgentMessagesAfter reads seq > :afterSeq with afterSeq >= 0.
        for (afterSeq in listOf(0L, 1L, 42L)) {
            assertFalse("sentinel must be excluded after $afterSeq", sentinel.seq > afterSeq)
        }
        // Real events keep passing the same predicate.
        assertTrue(localMessage("m2", seq = 6L, createdAt = 2000L).seq > 5L)
    }

    @Test
    fun `negative sentinel never hides a retryable optimistic user row`() {
        val history = agentHistoryMessageToLocal(
            historyMessage("server-message", 1000L, role = "user", origin = "app"),
            linkId,
        )
        val optimistic = AgentMessage(
            linkId = linkId,
            messageId = history.clientMessageId!!,
            clientMessageId = history.clientMessageId,
            sourceLinkId = history.sourceLinkId,
            seq = 0L,
            fromMe = true,
            text = history.text,
            createdAtEpochMs = history.createdAtEpochMs,
            deliveryState = AgentDeliveryState.SENDING,
        )
        for (rows in listOf(listOf(history, optimistic), listOf(optimistic, history))) {
            val result = dedupeConversationMessages(rows, preferredLinkId = linkId)
            assertEquals(1, result.size)
            assertEquals(optimistic.messageId, result.single().messageId)
            assertEquals(AgentDeliveryState.SENDING, result.single().deliveryState)
        }
    }

    @Test
    fun `delete error mapping covers busy missing and everything else`() {
        assertEquals(
            AgentDeleteErrorAction.MESSAGE_BUSY,
            agentDeleteErrorAction(AgentApiException(httpStatus = 409, code = "E_MESSAGE_BUSY")),
        )
        assertEquals(
            AgentDeleteErrorAction.MESSAGE_NOT_FOUND,
            agentDeleteErrorAction(AgentApiException(httpStatus = 404, code = "E_MESSAGE_NOT_FOUND")),
        )
        assertEquals(
            AgentDeleteErrorAction.FAIL,
            agentDeleteErrorAction(AgentApiException(httpStatus = 409, code = "E_OTHER")),
        )
        assertEquals(
            AgentDeleteErrorAction.FAIL,
            agentDeleteErrorAction(AgentApiException(httpStatus = 404, code = "E_OTHER")),
        )
        assertEquals(
            AgentDeleteErrorAction.FAIL,
            agentDeleteErrorAction(AgentApiException(httpStatus = 403, code = "E_MESSAGE_BUSY")),
        )
        assertEquals(
            AgentDeleteErrorAction.FAIL,
            agentDeleteErrorAction(AgentApiException(httpStatus = 500, code = "E_UNKNOWN", retryable = true)),
        )
    }
}

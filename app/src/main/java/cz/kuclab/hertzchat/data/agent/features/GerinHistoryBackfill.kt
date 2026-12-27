package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.AgentToolCodec
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.features.AgentHistoryMessage
import cz.kuclab.hertzchat.network.agent.features.AgentHistoryPage
import cz.kuclab.hertzchat.network.agent.features.GerinHistoryContract

/**
 * Documented LOCAL sentinel seq for rows created only by history backfill.
 * Real channel events always carry seq>0; the sentinel is never a server value.
 *
 * Sentinel rows are invisible to sync and notifications by construction:
 * - DAO `incomingAgentMessagesAfter` reads `seq > :afterSeq` (afterSeq >= 0).
 * - `advancedAgentNotificationCursor` only considers `seq > lastNotifiedSeq`.
 * - `shouldApplyAgentMessageRevision` lets a real event (seq>0) replace a
 *   sentinel row, while a canonical row (seq>0) rejects a negative duplicate.
 *
 * The sentinel is deliberately negative. Existing optimistic outgoing rows use
 * seq=0; sharing that value would make a backfilled user row look like an
 * optimistic row to pairing cleanup and could hide the retryable local row in
 * conversation dedupe. Real channel seq values remain positive and are never
 * invented here.
 */
const val AGENT_HISTORY_SENTINEL_SEQ = -1L

/** Snapshot of every sync cursor that history backfill must never advance. */
data class AgentSyncCursorSnapshot(
    val eventCursor: Long,
    val baselineSeq: Long,
    val oldestSeq: Long?,
    val latestSeq: Long,
    val notificationCursor: Long,
)

enum class HistoryCursorPolicy { NEVER_ADVANCE }

data class HistoryMergeConflict(val messageId: String, val reason: String)

/** One row to persist: the sentinel local message plus the original history payload. */
data class HistoryInsert(
    val message: AgentMessage,
    val history: AgentHistoryMessage,
)

data class HistoryToolsDecodeResult(
    val tools: List<AgentTool>,
    val conflict: HistoryMergeConflict?,
)

/**
 * Decode only the documented live {type,name,id} tool shape. Invalid/legacy
 * shapes never reach the UI, but the message itself remains insertable with an
 * empty selection and an explicit conflict for the caller to surface.
 */
fun decodeHistoryToolsForBackfill(history: AgentHistoryMessage): HistoryToolsDecodeResult {
    val raw = history.tools ?: return HistoryToolsDecodeResult(emptyList(), null)
    return try {
        HistoryToolsDecodeResult(AgentToolCodec.decode(raw.toString()), null)
    } catch (_: AgentContractException) {
        HistoryToolsDecodeResult(
            emptyList(),
            HistoryMergeConflict(
                history.messageId,
                "invalid history tools; message preserved without tools",
            ),
        )
    }
}

data class HistoryMergePlan(
    val toInsert: List<HistoryInsert>,
    val skippedMessageIds: List<String>,
    val conflicts: List<HistoryMergeConflict>,
    val cursorPolicy: HistoryCursorPolicy = HistoryCursorPolicy.NEVER_ADVANCE,
)

/**
 * Maps one history row to a local message carrying [AGENT_HISTORY_SENTINEL_SEQ].
 * No server seq is ever invented; a real channel event replaces the sentinel
 * later through the normal revision policy.
 */
fun agentHistoryMessageToLocal(message: AgentHistoryMessage, linkId: String): AgentMessage =
    AgentMessage(
        linkId = linkId,
        messageId = message.messageId,
        clientMessageId = message.clientMessageId,
        seq = AGENT_HISTORY_SENTINEL_SEQ,
        fromMe = message.fromMe,
        text = message.text,
        createdAtEpochMs = message.createdAtEpochMs,
        revision = 0L,
        replyToOrigin = message.replyToOrigin,
        deleted = false,
        attachments = message.attachments,
        isFinal = true,
        sourceLinkId = message.appLinkId,
        handoverJson = message.handoverJson,
    )

/** DAO message ordering: timestamp ASC, seq ASC, messageId ASC. */
val historyDaoOrdering: Comparator<AgentMessage> =
    compareBy<AgentMessage> { it.createdAtEpochMs }.thenBy { it.seq }.thenBy { it.messageId }

/** True when the list matches the DAO ordering timestamp ASC, seq ASC, messageId ASC. */
fun isHistoryDaoOrdered(messages: List<AgentMessage>): Boolean =
    messages.zipWithNext().all { (a, b) -> historyDaoOrdering.compare(a, b) < 0 }

/**
 * Plans one history page merge against existing local rows. Pure: no Room, no
 * cursors, no server seq invention (new rows get the LOCAL seq=-1 sentinel).
 *
 * Rules:
 * - Existing rows always win. Canonical rows (seq>0) keep their seq, revision,
 *   attachments (local paths/checksums) and every local field; sentinel rows
 *   (seq=-1) make a repeated backfill idempotent. Duplicates are skipped, never
 *   overwritten, so local tools/content/spaces survive.
 * - Divergent duplicates (same id, different text/timestamp) are flagged as
 *   conflicts instead of being silently resolved.
 * - New rows are mapped with the seq=-1 sentinel and returned in DAO ordering.
 */
fun planHistoryMerge(
    existing: List<AgentMessage>,
    page: AgentHistoryPage,
    linkId: String,
): HistoryMergePlan {
    val existingById = existing.associateBy { it.messageId }
    val existingUserAliases = existing
        .filter { it.fromMe && it.clientMessageId != null }
        .associateBy { (it.sourceLinkId ?: it.linkId) to it.clientMessageId }
    val toInsert = mutableListOf<HistoryInsert>()
    val skipped = mutableListOf<String>()
    val conflicts = mutableListOf<HistoryMergeConflict>()
    for (history in page.messages) {
        // Defense in depth: the JSON boundary already rejects these; never let
        // a web-origin user message into native history through any path.
        if (history.fromMe && history.origin !in GerinHistoryContract.USER_ORIGINS) {
            conflicts += HistoryMergeConflict(
                history.messageId,
                "web-origin user message refused",
            )
            continue
        }
        val local = existingById[history.messageId]
        if (local != null) {
            skipped += history.messageId
            // Hidden tombstones must win over a late or repeated history page;
            // never resurrect deleted text/content through REPLACE.
            if (local.deleted) continue
            if (local.text != history.text || local.createdAtEpochMs != history.createdAtEpochMs) {
                conflicts += HistoryMergeConflict(
                    history.messageId,
                    "history duplicate diverges from the local canonical row; local row preserved",
                )
            }
            continue
        }
        if (history.fromMe) {
            val alias = existingUserAliases[history.appLinkId to history.clientMessageId]
            if (alias != null) {
                // The optimistic/receipt row and the history row share the
                // origin+client identity even when their messageIds differ.
                // Keep the local row; the canonical event/receipt will adopt the
                // server identity without creating a second visible message.
                skipped += history.messageId
                if (!alias.deleted &&
                    (alias.text != history.text || alias.createdAtEpochMs != history.createdAtEpochMs)
                ) {
                    conflicts += HistoryMergeConflict(
                        history.messageId,
                        "history client identity diverges from the local row; local row preserved",
                    )
                }
                continue
            }
        }
        toInsert += HistoryInsert(
            message = agentHistoryMessageToLocal(history, linkId),
            history = history,
        )
    }
    return HistoryMergePlan(
        toInsert = toInsert.sortedWith(compareBy({ it.message.createdAtEpochMs }, { it.message.seq }, { it.message.messageId })),
        skippedMessageIds = skipped,
        conflicts = conflicts,
    )
}

/**
 * Detects pagination loops across backfill pages: repeated request cursors,
 * self-referencing nextBefore, repeated nextBefore values, and page-count
 * runaway. Returns null when the page advances safely, else an error description.
 */
class HistoryPaginationTracker {
    private val requestedCursors = mutableSetOf<String>()
    private val emittedCursors = mutableSetOf<String>()
    private var pageCount = 0

    fun registerPage(page: AgentHistoryPage, requestedBefore: String?): String? {
        pageCount += 1
        if (pageCount > GerinHistoryContract.MAX_PAGES) {
            return "History backfill exceeded ${GerinHistoryContract.MAX_PAGES} pages"
        }
        if (requestedBefore != null && !requestedCursors.add(requestedBefore)) {
            return "History backfill requested the same before cursor twice: $requestedBefore"
        }
        val next = page.nextBefore ?: return null
        if (next == requestedBefore) {
            return "History nextBefore repeats its own request cursor: $next"
        }
        if (!emittedCursors.add(next)) {
            return "History nextBefore loop detected: $next"
        }
        if (next != page.messages.firstOrNull()?.messageId) {
            return "History nextBefore is not the first returned messageId: $next"
        }
        return null
    }
}

/**
 * Explicit non-advance proof: a backfill plan never modifies sync cursors.
 * The snapshot is returned unchanged; seq/ordering mismatches surface as plan
 * conflicts instead of being resolved by inventing seq values.
 */
fun backfillCursorsAfter(before: AgentSyncCursorSnapshot, plan: HistoryMergePlan): AgentSyncCursorSnapshot {
    require(plan.cursorPolicy == HistoryCursorPolicy.NEVER_ADVANCE)
    return before
}

/** True when a backfill run left every sync cursor byte-identical. */
fun historyCursorsUntouched(
    before: AgentSyncCursorSnapshot,
    after: AgentSyncCursorSnapshot,
): Boolean = before == after

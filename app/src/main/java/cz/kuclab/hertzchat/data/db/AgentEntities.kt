package cz.kuclab.hertzchat.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Metadata only. OAuth access/refresh tokens never belong in this table. */
@Entity(
    tableName = "agent_links",
    indices = [Index(value = ["conversationId"], name = "index_agent_links_conversationId")],
)
data class AgentLinkEntity(
    @PrimaryKey val linkId: String,
    val conversationId: String,
    val accountLabel: String?,
    val deviceName: String?,
    val scopes: String,
    val baselineSeq: Long,
    val status: String,
    val notifyTopic: String?,
    val notifyEnabled: Boolean,
    val createdAtEpochMs: Long,
    val lastSeenAtEpochMs: Long,
    val archived: Boolean = false,
)

@Entity(tableName = "agent_sync_state")
data class AgentSyncStateEntity(
    @PrimaryKey val linkId: String,
    val afterSeq: Long,
    /** Zero is the local sentinel for the server's explicit null oldestSeq. */
    val oldestSeq: Long,
    val latestSeq: Long,
    val lastSyncAtEpochMs: Long,
    val lastErrorCode: String?,
    val notifyLastId: String? = null,
    @ColumnInfo(defaultValue = "0")
    val lastNotifiedSeq: Long = 0L,
)

@Entity(
    tableName = "agent_messages",
    primaryKeys = ["linkId", "messageId"],
    indices = [
        Index(
            value = ["linkId", "timestamp", "seq"],
            name = "index_agent_messages_linkId_timestamp_seq",
        ),
        Index(
            value = ["linkId", "clientMessageId"],
            name = "index_agent_messages_linkId_clientMessageId",
        ),
        Index(
            value = ["linkId", "sourceLinkId", "clientMessageId"],
            name = "index_agent_messages_linkId_sourceLinkId_clientMessageId",
        ),
    ],
)
data class AgentMessageEntity(
    val linkId: String,
    val messageId: String,
    val clientMessageId: String?,
    val seq: Long,
    val fromMe: Boolean,
    val text: String,
    val timestamp: Long,
    val revision: Long,
    val replyToOrigin: String?,
    val deleted: Boolean,
    val archived: Boolean = false,
    val deliveryState: String,
    /** JSON array of attachment id/name/MIME/size/localPath; no OAuth material. */
    val attachmentsJson: String,
    /** Non-final streaming revisions are retained for upsert but hidden from UI. */
    @ColumnInfo(defaultValue = "1")
    val isFinal: Boolean = true,
    val sourceLinkId: String? = null,
    /** JSON array of AgentTool values selected for this message; '[]' when none. */
    @ColumnInfo(defaultValue = "[]")
    val toolsJson: String = "[]",
    /** Raw structured assistant content; NULL on legacy/user messages. */
    val contentJson: String? = null,
    /** Raw structured Space cards; '[]' on legacy messages. */
    @ColumnInfo(defaultValue = "[]")
    val spacesJson: String = "[]",
    /** Encoded browser takeover for this message; NULL when none. */
    val handoverJson: String? = null,
)

@Entity(
    tableName = "agent_outbox",
    indices = [Index(value = ["linkId", "state"], name = "index_agent_outbox_linkId_state")],
)
data class AgentOutboxEntity(
    @PrimaryKey val clientMessageId: String,
    val linkId: String,
    val text: String,
    /** JSON array of AgentOutgoingAttachment values, including private local paths. */
    val attachmentsJson: String,
    val state: String,
    val createdAtEpochMs: Long,
    val attempts: Int,
    val lastErrorCode: String?,
    /** JSON array of AgentTool values; retries must resend the identical selection. */
    @ColumnInfo(defaultValue = "[]")
    val toolsJson: String = "[]",
)

@Dao
interface AgentDao {
    @Query("SELECT * FROM agent_links WHERE linkId = :linkId")
    suspend fun findLink(linkId: String): AgentLinkEntity?

    @Query("SELECT * FROM agent_links ORDER BY createdAtEpochMs ASC")
    suspend fun allLinks(): List<AgentLinkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLink(link: AgentLinkEntity)

    @Query("UPDATE agent_links SET status = :status, lastSeenAtEpochMs = :seenAt WHERE linkId = :linkId")
    suspend fun updateLinkStatus(linkId: String, status: String, seenAt: Long)

    @Query("UPDATE agent_links SET archived = 1, status = 'ARCHIVED' WHERE conversationId = :conversationId AND linkId <> :newLinkId")
    suspend fun archivePreviousLinks(conversationId: String, newLinkId: String)

    @Query("UPDATE agent_messages SET archived = 1 WHERE linkId IN (SELECT linkId FROM agent_links WHERE conversationId = :conversationId AND linkId <> :newLinkId)")
    suspend fun archivePreviousMessages(conversationId: String, newLinkId: String)

    @Query("SELECT * FROM agent_sync_state WHERE linkId = :linkId")
    suspend fun findSyncState(linkId: String): AgentSyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: AgentSyncStateEntity)

    @Query("UPDATE agent_sync_state SET afterSeq = :afterSeq, oldestSeq = :oldestSeq, latestSeq = :latestSeq, lastSyncAtEpochMs = :syncAt, lastErrorCode = :errorCode WHERE linkId = :linkId")
    suspend fun updateSyncState(
        linkId: String,
        afterSeq: Long,
        oldestSeq: Long,
        latestSeq: Long,
        syncAt: Long,
        errorCode: String?,
    )

    @Query("SELECT * FROM agent_messages WHERE linkId = :linkId AND archived = 0 AND isFinal = 1 ORDER BY timestamp ASC, seq ASC, messageId ASC")
    fun observeMessages(linkId: String): Flow<List<AgentMessageEntity>>

    @Query("SELECT * FROM agent_messages WHERE linkId = :linkId AND archived = 0 AND isFinal = 1 ORDER BY timestamp ASC, seq ASC, messageId ASC")
    suspend fun messages(linkId: String): List<AgentMessageEntity>

    /** Includes legacy archived rows; conversationId is the cross-account isolation boundary. */
    @Query("SELECT m.* FROM agent_messages m INNER JOIN agent_links l ON m.linkId = l.linkId WHERE l.conversationId = :conversationId AND m.isFinal = 1 ORDER BY m.timestamp ASC, m.seq ASC, m.messageId ASC")
    suspend fun conversationMessages(conversationId: String): List<AgentMessageEntity>

    /** Includes hidden tombstones so history backfill can never resurrect them. */
    @Query("SELECT m.* FROM agent_messages m INNER JOIN agent_links l ON m.linkId = l.linkId WHERE l.conversationId = :conversationId ORDER BY m.timestamp ASC, m.seq ASC, m.messageId ASC")
    suspend fun conversationMessagesIncludingHidden(conversationId: String): List<AgentMessageEntity>

    @Query("SELECT m.* FROM agent_messages m INNER JOIN agent_links l ON m.linkId = l.linkId WHERE l.conversationId = :conversationId AND m.messageId = :messageId")
    suspend fun conversationMessageCopies(conversationId: String, messageId: String): List<AgentMessageEntity>

    @Query("SELECT * FROM agent_messages WHERE linkId = :linkId")
    suspend fun allMessagesIncludingArchived(linkId: String): List<AgentMessageEntity>

    @Query("SELECT * FROM agent_messages WHERE linkId = :linkId AND archived = 0 AND isFinal = 1 AND fromMe = 0 AND deleted = 0 AND seq > :afterSeq ORDER BY seq ASC")
    suspend fun incomingAgentMessagesAfter(linkId: String, afterSeq: Long): List<AgentMessageEntity>

    /** Idempotent notification cancels, derived from Room rather than a transient push payload. */
    @Query("SELECT m.* FROM agent_messages m INNER JOIN agent_links l ON m.linkId = l.linkId WHERE l.conversationId = :conversationId AND m.isFinal = 1 AND m.fromMe = 0 AND m.deleted = 1 ORDER BY m.timestamp DESC, m.seq DESC LIMIT 500")
    suspend fun deletedConversationMessages(conversationId: String): List<AgentMessageEntity>

    @Query("SELECT * FROM agent_messages WHERE linkId = :linkId AND messageId = :messageId")
    suspend fun findMessage(linkId: String, messageId: String): AgentMessageEntity?

    @Query("SELECT * FROM agent_messages WHERE linkId = :linkId AND clientMessageId = :clientMessageId ORDER BY seq DESC, revision DESC LIMIT 1")
    suspend fun findByClientMessageId(linkId: String, clientMessageId: String): AgentMessageEntity?

    @Query("SELECT m.* FROM agent_messages m INNER JOIN agent_links l ON m.linkId = l.linkId WHERE l.conversationId = :conversationId AND m.fromMe = 1 AND m.clientMessageId = :clientMessageId AND (m.sourceLinkId = :sourceLinkId OR (m.sourceLinkId IS NULL AND m.linkId = :sourceLinkId)) ORDER BY m.seq DESC, m.revision DESC LIMIT 1")
    suspend fun findByOriginClientMessageId(
        conversationId: String,
        sourceLinkId: String,
        clientMessageId: String,
    ): AgentMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: AgentMessageEntity)

    @Query("UPDATE agent_messages SET deliveryState = :state WHERE linkId = :linkId AND clientMessageId = :clientMessageId AND seq = 0")
    suspend fun updateDeliveryByClientMessageId(linkId: String, clientMessageId: String, state: String)

    @Query("DELETE FROM agent_messages WHERE linkId = :linkId AND messageId = :messageId")
    suspend fun deleteMessage(linkId: String, messageId: String)

    @Query("DELETE FROM agent_messages WHERE linkId = :linkId AND clientMessageId = :clientMessageId AND messageId <> :exceptMessageId")
    suspend fun deleteOtherMessagesByClientMessageId(
        linkId: String,
        clientMessageId: String,
        exceptMessageId: String,
    )

    @Query("DELETE FROM agent_messages WHERE fromMe = 1 AND clientMessageId = :clientMessageId AND messageId <> :exceptMessageId AND linkId IN (SELECT linkId FROM agent_links WHERE conversationId = :conversationId) AND (sourceLinkId = :sourceLinkId OR (sourceLinkId IS NULL AND linkId = :sourceLinkId))")
    suspend fun deleteOtherMessagesByOriginClientMessageId(
        conversationId: String,
        sourceLinkId: String,
        clientMessageId: String,
        exceptMessageId: String,
    )

    @Query("UPDATE agent_messages SET deliveryState = :state, seq = :seq, messageId = :messageId WHERE linkId = :linkId AND clientMessageId = :clientMessageId")
    suspend fun updateOptimisticReceipt(
        linkId: String,
        clientMessageId: String,
        messageId: String,
        seq: Long,
        state: String,
    )

    @Query("UPDATE agent_messages SET deleted = 1, text = '', attachmentsJson = '[]', toolsJson = '[]', contentJson = NULL, spacesJson = '[]', handoverJson = NULL, replyToOrigin = NULL WHERE linkId = :linkId AND messageId = :messageId")
    suspend fun tombstoneMessage(linkId: String, messageId: String)

    @Query("UPDATE agent_messages SET deleted = 1, text = '', attachmentsJson = '[]', toolsJson = '[]', contentJson = NULL, spacesJson = '[]', handoverJson = NULL, replyToOrigin = NULL WHERE messageId = :messageId AND linkId IN (SELECT linkId FROM agent_links WHERE conversationId = :conversationId)")
    suspend fun tombstoneMessageInConversation(conversationId: String, messageId: String)

    @Query("UPDATE agent_messages SET archived = 1 WHERE linkId = :linkId")
    suspend fun archiveMessages(linkId: String)

    @Query("DELETE FROM agent_messages WHERE linkId = :linkId")
    suspend fun deleteMessages(linkId: String)

    @Query("SELECT * FROM agent_outbox WHERE linkId = :linkId ORDER BY createdAtEpochMs ASC")
    suspend fun outbox(linkId: String): List<AgentOutboxEntity>

    @Query("SELECT * FROM agent_outbox WHERE linkId = :linkId AND (state IN ('PENDING', 'SENDING') OR (state = 'FAILED' AND (lastErrorCode IS NULL OR lastErrorCode NOT IN ('LINK_REPLACED', 'ACCOUNT_ISOLATED')))) ORDER BY createdAtEpochMs ASC")
    suspend fun retryableOutbox(linkId: String): List<AgentOutboxEntity>

    @Query("SELECT * FROM agent_outbox WHERE clientMessageId = :clientMessageId")
    suspend fun findOutbox(clientMessageId: String): AgentOutboxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutbox(outbox: AgentOutboxEntity)

    @Query("UPDATE agent_outbox SET state = :state, attempts = :attempts, lastErrorCode = :errorCode, attachmentsJson = :attachmentsJson WHERE clientMessageId = :clientMessageId")
    suspend fun updateOutbox(
        clientMessageId: String,
        state: String,
        attempts: Int,
        errorCode: String?,
        attachmentsJson: String,
    )

    @Query("DELETE FROM agent_outbox WHERE clientMessageId = :clientMessageId")
    suspend fun deleteOutbox(clientMessageId: String)

    @Query("DELETE FROM agent_outbox WHERE linkId = :linkId")
    suspend fun deleteOutboxForLink(linkId: String)

    @Query("UPDATE agent_outbox SET state = 'FAILED', lastErrorCode = 'LINK_REPLACED' WHERE state IN ('PENDING', 'SENDING', 'FAILED')")
    suspend fun failAllPendingOutboxForPairing()

    @Query("UPDATE agent_messages SET deliveryState = 'FAILED' WHERE seq = 0 AND EXISTS (SELECT 1 FROM agent_outbox o WHERE o.clientMessageId = agent_messages.clientMessageId AND o.linkId = agent_messages.linkId AND o.lastErrorCode = 'LINK_REPLACED')")
    suspend fun failAllOptimisticMessagesForPairing()

    @Query("DELETE FROM agent_sync_state WHERE linkId = :linkId")
    suspend fun deleteSyncState(linkId: String)

    @Query("DELETE FROM agent_links WHERE linkId = :linkId")
    suspend fun deleteLink(linkId: String)
}

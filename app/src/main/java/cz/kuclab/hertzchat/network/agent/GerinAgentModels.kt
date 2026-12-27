package cz.kuclab.hertzchat.network.agent

/** Values shared by the OAuth client, channel client and local persistence. */
object GerinAgentContract {
    const val BASE_URL = "https://heygerin.com"
    const val CLIENT_ID = "gerinchat-android"
    const val REDIRECT_URI = "$BASE_URL/app/link/gerinchat"
    const val CALLBACK_PATH = "/app/link/gerinchat"
    const val AUTHORIZE_URL = "$BASE_URL/app/oauth/authorize"
    const val PAIRING_INTENT_PATH = "/app/api/agent/pairing-intent"
    const val TOKEN_PATH = "/app/api/oauth/token"
    const val REVOKE_PATH = "/app/api/oauth/revoke"
    const val CHANNEL_BASE_PATH = "/app/api/agent/channel/v1"
    const val DEFAULT_NTFY_SERVER = "https://ntfy.sh"
    val SCOPES = linkedSetOf("gerin.agent.read", "gerin.agent.write", "gerin.agent.notify")
    const val VAULT_SCOPE = "gerin.agent.vault"

    // Preliminary values are only a local safety net. Bootstrap limits replace them.
    const val DEFAULT_MAX_FILE_BYTES = 20L * 1024L * 1024L
    const val DEFAULT_MAX_ATTACHMENTS = 5
    const val DEFAULT_MAX_TOTAL_BYTES = 50L * 1024L * 1024L
    const val MAX_ATTACHMENT_DOWNLOAD_BYTES = 50L * 1024L * 1024L
    val DEFAULT_MIME_TYPES = linkedSetOf(
        "image/jpeg",
        "image/png",
        "image/webp",
        "image/gif",
        "application/pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "text/plain",
        "text/markdown",
        "text/csv",
    )
    val PROGRESS_PHASES = setOf("thinking", "using_tools", "waiting_for_user", "done")
    val JOB_STATES = setOf("ceka", "bezi", "hotovo", "chyba")
    val ACTIVE_JOB_STATES = setOf("ceka", "bezi")
    val TERMINAL_JOB_STATES = setOf("hotovo", "chyba")
    /** Live activity codes reported by agent progress and the per-job stream. */
    val ACTIVITY_TOOL_CODES = setOf(
        "files", "spaces", "miniapps", "web", "office", "video", "calendar",
        "mail", "todo", "watch", "connectors", "memory", "browser", "terminal",
    )

    // Tools are labels, never free-form model text. Unknown labels are discarded.
    val PROGRESS_TOOLS = setOf("browser", "files", "gallery", "spaces", "search", "code") + ACTIVITY_TOOL_CODES

    // Structured composer tools are validated fail-closed. Miniapps remain only
    // in the wire decoder so old received messages stay readable; the Android
    // composer cannot create or send them.
    const val MAX_TOOLS = 8
    const val MAX_TOOL_NAME_CHARS = 80
    const val MAX_TOOL_ID_CHARS = 100
    const val MAX_PROGRESS_LABEL_CHARS = 60
    const val MAX_STRUCTURED_FIELD_BYTES = 64 * 1024
    const val MAX_JOB_STREAM_MS = 45L * 60L * 1000L
    val TOOL_TYPES = setOf("space", "office", "video", "miniapp")
    val OUTGOING_TOOL_TYPES = setOf("space", "office", "video")
    val OFFICE_TOOL_NAMES = setOf("Word", "Excel", "PowerPoint")
    const val VIDEO_TOOL_NAME = "Video"
}

data class AgentPairingIntent(
    val pairingIntentId: String,
    val expiresInSeconds: Long,
)

data class AgentTokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val scopes: Set<String>,
    val linkId: String? = null,
    val conversationId: String? = null,
    val baselineSeq: Long? = null,
)

data class AgentSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
    val linkId: String,
    val conversationId: String,
    val baselineSeq: Long,
    val scopes: Set<String>,
)

data class AgentLimits(
    val maxFileBytes: Long = GerinAgentContract.DEFAULT_MAX_FILE_BYTES,
    val maxAttachments: Int = GerinAgentContract.DEFAULT_MAX_ATTACHMENTS,
    val maxTotalBytes: Long = GerinAgentContract.DEFAULT_MAX_TOTAL_BYTES,
    val allowedMimeTypes: Set<String> = GerinAgentContract.DEFAULT_MIME_TYPES,
)

data class AgentProgress(
    val phase: String,
    val tool: String? = null,
    /** Short server-provided activity label (max 60 chars); null means localized fallback. */
    val label: String? = null,
)

data class AgentNotifyBootstrap(
    val enabled: Boolean = false,
    val wakePing: Boolean = false,
    val contentInPing: Boolean = false,
    val transports: Set<String> = setOf("ntfy"),
    val preferredTransport: String? = "ntfy",
    val ntfyServer: String = GerinAgentContract.DEFAULT_NTFY_SERVER,
    val payloadEvents: Set<String> = emptySet(),
    val payloadFields: Set<String> = emptySet(),
)

data class AgentNotifyReceipt(
    val notifyEnabled: Boolean,
    val transport: String?,
)

data class AgentBootstrap(
    val linkId: String,
    val conversationId: String,
    val baselineSeq: Long,
    val deviceName: String?,
    val accountLabel: String?,
    val scopes: Set<String>,
    val currentProgress: AgentProgress?,
    val limits: AgentLimits,
    val notifyEnabled: Boolean,
    val serverTimeEpochMs: Long?,
    val notify: AgentNotifyBootstrap = AgentNotifyBootstrap(),
)

data class AgentAttachment(
    val attachmentId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String? = null,
    /** Persisted only after a live meta/download integrity check; canonical events omit it. */
    val checksum: String? = null,
)

enum class AgentDeliveryState { SENDING, SENT, FAILED }

/** Local sentinel: a POST receipt is visible, but its canonical event echo may still replace it. */
const val AGENT_RECEIPT_REVISION = -1L

data class AgentMessage(
    val linkId: String,
    val messageId: String,
    val clientMessageId: String? = null,
    val seq: Long,
    val fromMe: Boolean,
    val text: String = "",
    val createdAtEpochMs: Long,
    val revision: Long = 0,
    val replyToOrigin: String? = null,
    val deleted: Boolean = false,
    val deliveryState: AgentDeliveryState = AgentDeliveryState.SENT,
    val attachments: List<AgentAttachment> = emptyList(),
    val isFinal: Boolean = true,
    /** Origin app link; linkId above is only the local storage/sync link. */
    val sourceLinkId: String? = null,
    /** Local legacy visibility flag; conversation rendering intentionally includes it. */
    val archived: Boolean = false,
    /** UI-only: backed by a retryable row in the current local outbox. */
    val retryAvailable: Boolean = false,
    /** Structured composer tools echoed by the channel; empty on legacy payloads. */
    val tools: List<AgentTool> = emptyList(),
    /** Raw structured assistant content; parsed by the native content renderer. */
    val contentJson: String? = null,
    /** Raw structured Space cards; '[]' on legacy payloads. */
    val spacesJson: String = "[]",
    /** Encoded browser takeover, if this assistant message requested one. */
    val handoverJson: String? = null,
)

data class AgentMessageEvent(
    override val seq: Long,
    val message: AgentMessage,
    val origin: String,
    val final: Boolean,
    val sourceLinkId: String? = null,
    val jobId: String? = null,
    val conversationId: String? = null,
) : AgentChannelEvent

/**
 * Agent answers are visible for every known trigger origin. User messages are
 * accepted only from the app channel; web-origin user messages stay private even
 * when a local clientMessageId happens to match.
 */
fun agentMessageOriginAllowed(event: AgentMessageEvent): Boolean {
    if (!event.message.fromMe) return event.origin in setOf("agent", "web", "app")
    return event.origin == "app"
}

/** True when a canonical echo exists but its POST receipt/job still needs idempotent recovery. */
fun agentEchoNeedsReceipt(clientMessageId: String, messageId: String?, seq: Long?): Boolean =
    messageId != null && seq != null && (messageId != clientMessageId || seq > 0L)

/** Returns true when an incoming revision may replace the stored local row. */
fun shouldApplyAgentMessageRevision(
    existingSeq: Long?,
    existingRevision: Long?,
    existingIsFinal: Boolean?,
    incomingSeq: Long,
    incomingRevision: Long,
    incomingFinal: Boolean,
    existingDeleted: Boolean = false,
): Boolean {
    if (existingDeleted) return false
    if (existingSeq == null) return true
    if (existingIsFinal == true && !incomingFinal) return false
    if (existingRevision == AGENT_RECEIPT_REVISION && existingSeq == incomingSeq && incomingRevision >= 0L) {
        return true
    }
    if (existingSeq > incomingSeq || (existingRevision ?: 0L) > incomingRevision) return false
    if (existingSeq == incomingSeq && (existingRevision ?: 0L) == incomingRevision && existingIsFinal == true) {
        return false
    }
    return true
}

/** A receipt can canonicalize a history/optimistic row without lowering a real seq. */
fun agentReceiptPosition(
    existingSeq: Long,
    existingRevision: Long,
    receiptSeq: Long,
): Pair<Long, Long> = if (existingSeq <= 0L) {
    receiptSeq to AGENT_RECEIPT_REVISION
} else {
    existingSeq to existingRevision
}

/** Channel-v1 uses an exclusive `after`: the delivered cursor itself is never requested again. */
fun agentSyncRequestAfter(cursor: Long, floor: Long = 0L): Long {
    val safeCursor = cursor.coerceAtLeast(0L)
    val safeFloor = floor.coerceIn(0L, safeCursor)
    return maxOf(safeCursor, safeFloor)
}

/**
 * Durry's channel-v1 retention boundary: after=oldestSeq-1 is still valid.
 * A null/zero oldest value means that the server has no retained event floor.
 */
fun agentRetentionFloor(baselineSeq: Long, oldestSeq: Long?): Long {
    val safeBaseline = baselineSeq.coerceAtLeast(0L)
    val retentionFloor = oldestSeq?.takeIf { it > 0L }?.let { it - 1L } ?: 0L
    return maxOf(safeBaseline, retentionFloor)
}

/** True when the effective exclusive start would skip retained events. */
fun agentCursorBelowRetention(after: Long, baselineSeq: Long, oldestSeq: Long?): Boolean {
    if (oldestSeq == null || oldestSeq <= 0L) return false
    val effectiveAfter = maxOf(after, baselineSeq.coerceAtLeast(0L))
    return effectiveAfter > 0L && effectiveAfter < oldestSeq - 1L
}

/** Advance notifications only over the contiguous posted prefix, never over a gap. */
fun advancedAgentNotificationCursor(
    lastNotifiedSeq: Long,
    messages: List<AgentMessage>,
    postedSeqs: Set<Long>,
): Long {
    var cursor = lastNotifiedSeq
    val pending = messages.filter {
        it.isFinal && !it.fromMe && !it.deleted && it.seq > lastNotifiedSeq
    }.sortedBy { it.seq }
    for (message in pending) {
        if (message.seq !in postedSeqs) break
        cursor = message.seq
    }
    return cursor
}

fun isValidAgentAttachmentId(value: String): Boolean =
    value.matches(Regex("[A-Za-z0-9._-]{1,128}")) && value != "." && value != ".."

/** One structured composer tool selected for a message. */
data class AgentTool(
    val type: String,
    val name: String,
    val id: String? = null,
)

private val AGENT_TOOL_ID_REGEX = Regex("[A-Za-z0-9._:-]{1,100}")

fun isValidAgentToolId(value: String): Boolean = AGENT_TOOL_ID_REGEX.matches(value)

/**
 * Fail-closed wire validation for current and legacy payloads. space/miniapp
 * names are non-blank, control-free and 1-80 chars; office names are exactly
 * Word/Excel/PowerPoint; video is exactly Video. An optional id matching
 * [A-Za-z0-9._:-] (max 100 chars) is allowed ONLY for space/miniapp;
 * office/video must have id == null. New sends use the narrower outgoing
 * validator below, which excludes web-only miniapps.
 */
fun isValidAgentTool(tool: AgentTool): Boolean {
    if (tool.type !in GerinAgentContract.TOOL_TYPES) return false
    val idAllowed = tool.type == "space" || tool.type == "miniapp"
    if (tool.id != null && (!idAllowed || !isValidAgentToolId(tool.id))) return false
    return when (tool.type) {
        "space", "miniapp" -> isValidAgentToolName(tool.name)
        "office" -> tool.name in GerinAgentContract.OFFICE_TOOL_NAMES
        "video" -> tool.name == GerinAgentContract.VIDEO_TOOL_NAME
        else -> false
    }
}

private fun isValidAgentToolName(name: String): Boolean =
    name.length in 1..GerinAgentContract.MAX_TOOL_NAME_CHARS &&
        name.isNotBlank() &&
        name.none { it.isISOControl() }

fun isValidAgentToolSelection(tools: List<AgentTool>): Boolean =
    tools.size <= GerinAgentContract.MAX_TOOLS && tools.all(::isValidAgentTool)

fun isValidOutgoingAgentTool(tool: AgentTool): Boolean =
    tool.type in GerinAgentContract.OUTGOING_TOOL_TYPES && isValidAgentTool(tool)

fun isValidOutgoingAgentToolSelection(tools: List<AgentTool>): Boolean =
    tools.size <= GerinAgentContract.MAX_TOOLS && tools.all(::isValidOutgoingAgentTool)

/**
 * A nonempty tool echo on a send receipt must match the outgoing selection
 * exactly; legacy receipts without the field (empty echo) remain valid.
 */
fun agentReceiptToolsMatch(outgoing: List<AgentTool>, echoed: List<AgentTool>): Boolean =
    echoed.isEmpty() || echoed == outgoing

fun isValidAgentJobId(value: String): Boolean = isValidAgentAttachmentId(value)

fun isValidAgentLinkId(value: String): Boolean = isValidAgentAttachmentId(value)

data class AgentProgressEvent(
    override val seq: Long,
    val progress: AgentProgress,
    val jobId: String? = null,
    val messageId: String? = null,
    val conversationId: String? = null,
) : AgentChannelEvent

/** A stop confirmation for exactly one job; it never cancels the rest of the queue. */
data class AgentStoppedEvent(
    override val seq: Long,
    val jobId: String,
    val conversationId: String,
    val createdAtEpochMs: Long,
    val messageId: String? = null,
) : AgentChannelEvent

data class AgentDeletedEvent(
    override val seq: Long,
    val messageId: String,
    val deletedAtEpochMs: Long,
    val origin: String?,
    val sourceLinkId: String? = null,
    val conversationId: String? = null,
) : AgentChannelEvent

data class AgentErrorEvent(
    override val seq: Long,
    val code: String,
    val jobId: String? = null,
    val messageId: String? = null,
    val conversationId: String? = null,
) : AgentChannelEvent

data class AgentInputRequiredEvent(
    override val seq: Long,
) : AgentChannelEvent

data class AgentUnknownEvent(
    override val seq: Long,
    val type: String,
    /** True only when the descriptor cannot contain a chat message or attachment. */
    val safeToIgnore: Boolean = false,
) : AgentChannelEvent

sealed interface AgentChannelEvent {
    val seq: Long
}

data class AgentEventPage(
    val events: List<AgentChannelEvent>,
    val nextSeq: Long,
    val hasMore: Boolean,
    /** Null is the server's explicit "no retained event floor" value. */
    val oldestSeq: Long?,
    val latestSeq: Long,
    val baselineSeq: Long,
)

data class AgentSendReceipt(
    val messageId: String,
    val seq: Long,
    val createdAtEpochMs: Long,
    val attachments: List<AgentAttachment>,
    val clientMessageId: String,
    val jobId: String,
    val state: String,
    val idempotent: Boolean = false,
    /** Structured tools echoed by the receipt; empty on legacy payloads. */
    val tools: List<AgentTool> = emptyList(),
)

/** Live channel-v1 job snapshot returned by GET /jobs/<jobId> and POST /jobs/<jobId>/stop. */
data class AgentJobSnapshot(
    val jobId: String,
    val conversationId: String,
    val messageId: String,
    val state: String,
    val code: String? = null,
    val resultMessageId: String? = null,
    val stopped: Boolean,
    val terminal: Boolean,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
    val alreadyTerminal: Boolean = false,
) {
    val active: Boolean
        get() = !terminal && state in GerinAgentContract.ACTIVE_JOB_STATES
}

/** Web parity: Stop replaces Send only for an active current job and an empty composer. */
fun agentStopButtonVisible(
    jobId: String?,
    jobState: String?,
    stopUnconfirmed: Boolean,
    composerEmpty: Boolean,
): Boolean = composerEmpty && jobId != null &&
    (stopUnconfirmed || jobState in GerinAgentContract.ACTIVE_JOB_STATES)

fun agentStopButtonEnabled(
    networkOnline: Boolean,
    connected: Boolean,
    stopInProgress: Boolean,
): Boolean = networkOnline && connected && !stopInProgress

data class AgentUploadReceipt(
    val attachmentId: String,
    val clientUploadId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
)

data class AgentOutgoingAttachment(
    val clientUploadId: String,
    val path: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val attachmentId: String? = null,
)

class AgentContractException(message: String) : Exception(message)

class AgentApiException(
    val httpStatus: Int,
    val code: String,
    val retryable: Boolean = false,
    val requestId: String? = null,
    val oldestSeq: Long? = null,
    val latestSeq: Long? = null,
) : Exception("Agent API failed with HTTP $httpStatus ($code)")

enum class AgentStopErrorAction { RETRY_UNCONFIRMED, JOB_NOT_FOUND, FAIL }

fun agentStopErrorAction(error: AgentApiException): AgentStopErrorAction = when {
    error.httpStatus == 503 && error.code == "E_AGENT_STOP_FAILED" && error.retryable ->
        AgentStopErrorAction.RETRY_UNCONFIRMED
    error.httpStatus == 404 && error.code == "E_JOB_NOT_FOUND" ->
        AgentStopErrorAction.JOB_NOT_FOUND
    else -> AgentStopErrorAction.FAIL
}

data class AgentErrorDetails(
    val code: String,
    val retryable: Boolean,
    val requestId: String?,
    val oldestSeq: Long? = null,
    val latestSeq: Long? = null,
)

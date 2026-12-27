package cz.kuclab.hertzchat.network.agent

import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** JSON boundary for channel-v1. Unknown fields are ignored; required security fields are not guessed. */
object GerinAgentJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun parsePairingIntent(body: String): AgentPairingIntent {
        val root = objectBody(body)
        val id = root.string("pairingIntentId", "pairing_intent_id", "pairingIntent")
            ?: throw AgentContractException("Pairing intent id is missing")
        val expires = root.long("expiresIn", "expires_in") ?: 300L
        if (id.isBlank() || expires <= 0) throw AgentContractException("Invalid pairing intent")
        return AgentPairingIntent(id, expires)
    }

    fun parseToken(body: String): AgentTokenResponse {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val access = root.string("access_token", "accessToken")
            ?: throw AgentContractException("Access token is missing")
        val refresh = root.string("refresh_token", "refreshToken")
            ?: throw AgentContractException("Refresh token is missing")
        val expires = root.long("expires_in", "expiresIn") ?: 900L
        if (access.isBlank() || refresh.isBlank() || expires <= 0) {
            throw AgentContractException("Invalid token response")
        }
        return AgentTokenResponse(
            accessToken = access,
            refreshToken = refresh,
            expiresInSeconds = expires,
            scopes = root.scopes("scope", "scopes"),
            linkId = root.string("link_id", "linkId"),
            conversationId = root.string("conversation_id", "conversationId"),
            baselineSeq = root.long("baseline_seq", "baselineSeq"),
        )
    }

    fun parseBootstrap(body: String): AgentBootstrap {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val linkId = root.string("linkId", "link_id") ?: throw AgentContractException("linkId is missing")
        val conversationId = root.string("conversationId", "conversation_id")
            ?: throw AgentContractException("conversationId is missing")
        val baseline = root.long("baselineSeq", "baseline_seq")
            ?: throw AgentContractException("baselineSeq is missing")
        if (linkId.isBlank() || conversationId.isBlank() || baseline < 0) {
            throw AgentContractException("Invalid bootstrap response")
        }
        val limitsObject = root.obj("limits")
        val limits = AgentLimits(
            maxFileBytes = limitsObject?.long("maxFileBytes", "max_file_bytes", "maxFileSize")
                ?.takeIf { it > 0 } ?: GerinAgentContract.DEFAULT_MAX_FILE_BYTES,
            maxAttachments = limitsObject?.long("maxAttachments", "max_attachments")
                ?.takeIf { it in 1L..100L }?.toInt() ?: GerinAgentContract.DEFAULT_MAX_ATTACHMENTS,
            maxTotalBytes = limitsObject?.long("maxTotalBytes", "max_total_bytes", "maxMessageBytes")
                ?.takeIf { it > 0 } ?: GerinAgentContract.DEFAULT_MAX_TOTAL_BYTES,
            allowedMimeTypes = limitsObject?.stringSet(
                "allowedMimeTypes",
                "allowed_mime_types",
                "mimeTypes",
            )?.takeIf { it.isNotEmpty() } ?: GerinAgentContract.DEFAULT_MIME_TYPES,
        )
        val notify = root.obj("notify")
        val notifyEnabled = notify?.bool("enabled")
            ?: notify?.bool("wakePing")
            ?: root.bool("notifyEnabled", "notify_enabled")
            ?: false
        val transports = notify?.stringSet("transports")
            ?.filterTo(linkedSetOf()) { it in setOf("unifiedpush", "ntfy") }
            ?.takeIf { it.isNotEmpty() }
            ?: linkedSetOf("ntfy")
        val rawNtfyServer = notify?.string("ntfyServer", "ntfy_server")
        val ntfyServer = if (rawNtfyServer == null) {
            GerinAgentContract.DEFAULT_NTFY_SERVER
        } else {
            AgentPushContract.validatedNtfyServer(rawNtfyServer)
                ?: throw AgentContractException("Invalid notify ntfyServer")
        }
        val notifyConfig = AgentNotifyBootstrap(
            enabled = notifyEnabled,
            wakePing = notify?.bool("wakePing") ?: notifyEnabled,
            contentInPing = notify?.bool("contentInPing", "content_in_ping") ?: false,
            transports = transports,
            preferredTransport = notify?.string("preferredTransport", "preferred_transport")
                ?.takeIf { it in transports },
            ntfyServer = ntfyServer,
            payloadEvents = notify?.stringSet("payloadEvents", "payload_events")
                ?.filterTo(linkedSetOf()) {
                    it in setOf("agent.message", "agent.stopped", "agent.error", "message.deleted")
                } ?: linkedSetOf(),
            payloadFields = notify?.stringSet("payloadFields", "payload_fields")
                ?.filterTo(linkedSetOf()) {
                    it in setOf("eventId", "seq", "type", "messageId", "commitAtEpochMs")
                } ?: linkedSetOf(),
        )
        return AgentBootstrap(
            linkId = linkId,
            conversationId = conversationId,
            baselineSeq = baseline,
            deviceName = root.string("deviceName", "device_name"),
            accountLabel = root.string("accountLabel", "account_label"),
            scopes = root.scopes("scopes", "scope"),
            currentProgress = root.obj("currentProgress", "current_progress")?.let(::parseProgress),
            limits = limits,
            notifyEnabled = notifyEnabled,
            serverTimeEpochMs = root.string("serverTime", "server_time")?.let(::parseTimestamp)
                ?: root.long("serverTimeEpochMs", "server_time_epoch_ms"),
            notify = notifyConfig,
        )
    }

    fun parseEventPage(body: String, linkId: String): AgentEventPage {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val array = root["events"] as? JsonArray ?: throw AgentContractException("events is missing")
        val events = array.map { element ->
            val obj = element as? JsonObject ?: throw AgentContractException("Invalid event")
            parseEvent(obj, linkId)
        }
        // Cursor metadata is security-relevant: guessing a missing value could
        // turn a malformed response into a successful sync with skipped data.
        val latest = root.long("latestSeq", "latest_seq")
            ?: throw AgentContractException("latestSeq is missing")
        val next = root.long("nextSeq", "next_seq")
            ?: throw AgentContractException("nextSeq is missing")
        val oldest = root.requiredNullableLong("oldestSeq", "oldest_seq")
        val baseline = root.long("baselineSeq", "baseline_seq")
            ?: throw AgentContractException("baselineSeq is missing")
        val hasMore = root.bool("hasMore", "has_more")
            ?: throw AgentContractException("hasMore is missing")
        val maxEventSeq = events.maxOfOrNull { it.seq } ?: 0L
        if (listOf(latest, next, baseline).any { it < 0L } ||
            (oldest != null && (oldest < 0L || oldest > latest)) ||
            (oldest == null && events.isNotEmpty()) ||
            baseline > latest || maxEventSeq > latest ||
            maxEventSeq > next || next > latest ||
            events.zipWithNext().any { (previous, current) ->
                previous.seq > current.seq ||
                    (previous.seq == current.seq && agentEventIdentity(previous) != agentEventIdentity(current))
            }
        ) {
            throw AgentContractException("Invalid event cursor metadata or ordering")
        }
        return AgentEventPage(
            events = events,
            nextSeq = next,
            hasMore = hasMore,
            oldestSeq = oldest,
            latestSeq = latest,
            baselineSeq = baseline,
        )
    }

    fun parseEvent(root: JsonObject, linkId: String): AgentChannelEvent {
        val payload = root.obj("payload")
        // Payload fields are the event body; root fields remain available for seq/type/origin.
        // Descriptor fields at the root are authoritative; payload cannot rewrite seq/type/origin.
        val source = if (payload == null) root else JsonObject(payload + root)
        val seq = source.long("seq") ?: throw AgentContractException("Event seq is missing")
        if (seq < 0) throw AgentContractException("Invalid event seq")
        val type = source.string("type") ?: return AgentUnknownEvent(seq, "")
        return when (type) {
            "agent.message", "user.message" -> parseMessageEvent(source, linkId, type, seq)
            "agent.progress" -> AgentProgressEvent(
                seq = seq,
                progress = parseProgress(source),
                jobId = source.optionalJobId(),
                messageId = source.string("messageId", "message_id"),
                conversationId = source.string("conversationId", "conversation_id"),
            )
            "agent.stopped" -> {
                val conversationId = source.string("conversationId", "conversation_id")
                    ?: throw AgentContractException("Stopped conversation id is missing")
                val createdAt = source.string("createdAt", "created_at")?.let(::parseTimestamp)
                    ?: source.long("createdAtEpochMs", "created_at_epoch_ms")
                    ?: throw AgentContractException("Stopped timestamp is missing")
                if (createdAt < 0L) throw AgentContractException("Invalid stopped timestamp")
                AgentStoppedEvent(
                    seq = seq,
                    jobId = source.optionalJobId() ?: throw AgentContractException("Stopped job id is missing"),
                    conversationId = conversationId,
                    createdAtEpochMs = createdAt,
                    messageId = source.string("messageId", "message_id"),
                )
            }
            "message.deleted" -> {
                val messageId = source.string("messageId", "message_id")
                    ?: throw AgentContractException("Deleted message id is missing")
                AgentDeletedEvent(
                    seq = seq,
                    messageId = messageId,
                    deletedAtEpochMs = source.string("deletedAt", "deleted_at")?.let(::parseTimestamp)
                        ?: source.long("deletedAtEpochMs", "deleted_at_epoch_ms") ?: 0L,
                    origin = source.string("origin")
                        ?: throw AgentContractException("Deletion origin is missing"),
                    sourceLinkId = source.string("appLinkId", "app_link_id"),
                    conversationId = source.string("conversationId", "conversation_id"),
                )
            }
            "agent.error" -> AgentErrorEvent(
                seq = seq,
                code = source.string("code", "errorCode", "error_code") ?: "AGENT_ERROR",
                jobId = source.optionalJobId(),
                messageId = source.string("messageId", "message_id"),
                conversationId = source.string("conversationId", "conversation_id"),
            )
            "agent.input_required", "input_required" -> AgentInputRequiredEvent(seq)
            else -> AgentUnknownEvent(
                seq = seq,
                type = type,
                safeToIgnore = listOf("message", "messageId", "message_id", "text", "attachments")
                    .none { source.containsKey(it) },
            )
        }
    }

    fun parseEventJson(body: String, linkId: String): AgentChannelEvent =
        parseEvent(objectBody(body), linkId)

    fun parseSendReceipt(body: String): AgentSendReceipt {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val messageId = root.string("messageId", "message_id")
            ?: throw AgentContractException("messageId is missing")
        val seq = root.long("seq") ?: throw AgentContractException("seq is missing")
        if (seq < 0L) throw AgentContractException("Invalid send receipt seq")
        val created = root.string("createdAt", "created_at")?.let(::parseTimestamp)
            ?: root.long("createdAtEpochMs", "created_at_epoch_ms")
            ?: throw AgentContractException("Send receipt createdAt is missing")
        if (created < 0L) throw AgentContractException("Invalid send receipt timestamp")
        val jobId = root.optionalJobId() ?: throw AgentContractException("Send receipt jobId is missing")
        val state = root.string("state") ?: throw AgentContractException("Send receipt state is missing")
        if (state !in GerinAgentContract.JOB_STATES) {
            throw AgentContractException("Invalid send receipt job state")
        }
        val clientMessageId = root.string("clientMessageId", "client_message_id")
            ?: throw AgentContractException("Send receipt clientMessageId is missing")
        return AgentSendReceipt(
            messageId = messageId,
            seq = seq,
            createdAtEpochMs = created,
            attachments = parseAttachments(root, required = true),
            clientMessageId = clientMessageId,
            jobId = jobId,
            state = state,
            idempotent = root.bool("idempotent") ?: false,
            tools = parseTools(root),
        )
    }

    fun parseJobList(body: String): List<AgentJobSnapshot> {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val array = root["jobs"] as? JsonArray
            ?: throw AgentContractException("Jobs array is missing")
        if (array.size > 200) throw AgentContractException("Too many jobs")
        val jobs = array.map { element ->
            val obj = element as? JsonObject
                ?: throw AgentContractException("Invalid job snapshot")
            parseJobSnapshot(obj.toString())
        }
        if (jobs.map { it.jobId }.distinct().size != jobs.size) {
            throw AgentContractException("Duplicate job id")
        }
        return jobs
    }

    fun parseJobSnapshot(body: String, requireStopResponse: Boolean = false): AgentJobSnapshot {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val jobId = root.optionalJobId() ?: throw AgentContractException("jobId is missing")
        val conversationId = root.string("conversationId", "conversation_id")
            ?: throw AgentContractException("conversationId is missing")
        val messageId = root.string("messageId", "message_id")
            ?: throw AgentContractException("messageId is missing")
        val state = root.string("state") ?: throw AgentContractException("Job state is missing")
        val terminal = root.bool("terminal") ?: throw AgentContractException("Job terminal flag is missing")
        val stopped = root.bool("stopped") ?: throw AgentContractException("Job stopped flag is missing")
        val alreadyTerminal = root.bool("alreadyTerminal", "already_terminal")
            ?: if (requireStopResponse) {
                throw AgentContractException("Stop alreadyTerminal flag is missing")
            } else {
                false
            }
        val code = root.string("code")
        if (state !in GerinAgentContract.JOB_STATES ||
            terminal != (state in GerinAgentContract.TERMINAL_JOB_STATES) ||
            (alreadyTerminal && !terminal) ||
            (stopped && (!terminal || state != "chyba" || code != "E_ZRUSENO")) ||
            (code == "E_ZRUSENO" && !stopped) ||
            (requireStopResponse && (!terminal || (!alreadyTerminal && !stopped)))
        ) {
            throw AgentContractException("Invalid job snapshot")
        }
        return AgentJobSnapshot(
            jobId = jobId,
            conversationId = conversationId,
            messageId = messageId,
            state = state,
            code = code,
            resultMessageId = root.string("resultMessageId", "result_message_id"),
            stopped = stopped,
            terminal = terminal,
            createdAtEpochMs = root.string("createdAt", "created_at")?.let(::parseTimestamp)
                ?: root.long("createdAtEpochMs", "created_at_epoch_ms") ?: 0L,
            updatedAtEpochMs = root.string("updatedAt", "updated_at")?.let(::parseTimestamp)
                ?: root.long("updatedAtEpochMs", "updated_at_epoch_ms") ?: 0L,
            alreadyTerminal = alreadyTerminal,
        )
    }

    fun parseUploadReceipt(body: String, fallbackClientUploadId: String): AgentUploadReceipt {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val id = root.string("attachmentId", "attachment_id", "id")
            ?: throw AgentContractException("attachmentId is missing")
        return AgentUploadReceipt(
            attachmentId = id,
            clientUploadId = root.string("clientUploadId", "client_upload_id") ?: fallbackClientUploadId,
            fileName = root.string("filename", "fileName", "name") ?: "attachment",
            mimeType = root.string("mime", "mimeType", "contentType") ?: "application/octet-stream",
            sizeBytes = root.long("size", "sizeBytes", "size_bytes") ?: 0L,
        )
    }

    fun parseNotifyReceipt(body: String): AgentNotifyReceipt {
        val root = objectBody(body).let { it.obj("data") ?: it }
        return AgentNotifyReceipt(
            notifyEnabled = root.bool("notifyEnabled", "notify_enabled")
                ?: throw AgentContractException("notifyEnabled is missing"),
            transport = root.string("transport"),
        )
    }

    fun errorFromBody(body: String): Triple<String, Boolean, String?>? = errorDetails(body)?.let {
        Triple(it.code, it.retryable, it.requestId)
    }

    fun errorDetails(body: String): AgentErrorDetails? = runCatching {
        val root = objectBody(body)
        val error = root.obj("error")
        val source = error ?: root
        val code = source.string("code") ?: root.string("code") ?: root.string("error")
        if (code == null) return@runCatching null
        AgentErrorDetails(
            code = code,
            retryable = source.bool("retryable") ?: false,
            requestId = source.string("requestId", "request_id") ?: root.string("requestId", "request_id"),
            oldestSeq = source.long("oldestSeq", "oldest_seq") ?: root.long("oldestSeq", "oldest_seq"),
            latestSeq = source.long("latestSeq", "latest_seq") ?: root.long("latestSeq", "latest_seq"),
        )
    }.getOrNull()

    private fun parseMessageEvent(source: JsonObject, linkId: String, type: String, seq: Long): AgentMessageEvent {
        val nested = source.obj("message")
        val messageSource = if (nested == null) source else JsonObject(nested + source)
        val messageId = messageSource.string("messageId", "message_id", "id")
            ?: throw AgentContractException("messageId is missing")
        val origin = messageSource.string("origin") ?: source.string("origin").orEmpty()
        val created = messageSource.string("createdAt", "created_at")?.let(::parseTimestamp)
            ?: messageSource.long("createdAtEpochMs", "created_at_epoch_ms") ?: 0L
        if (created < 0L) throw AgentContractException("Invalid message timestamp")
        val attachments = parseAttachments(messageSource)
        val finalValue = messageSource.bool("final")
        if (type == "agent.message" && finalValue == null) {
            throw AgentContractException("Agent message final flag is missing")
        }
        val sourceLinkId = messageSource.string("appLinkId", "app_link_id")
            ?: source.string("appLinkId", "app_link_id")
        val message = AgentMessage(
            linkId = linkId,
            messageId = messageId,
            clientMessageId = messageSource.string("clientMessageId", "client_message_id"),
            sourceLinkId = sourceLinkId,
            seq = seq,
            fromMe = type == "user.message",
            text = messageSource.string("text") ?: "",
            createdAtEpochMs = created,
            revision = messageSource.long("revision") ?: 0L,
            replyToOrigin = messageSource.string("replyToOrigin", "reply_to_origin"),
            attachments = attachments,
            tools = parseTools(messageSource),
            contentJson = if (type == "agent.message") messageSource.rawJson("content") else null,
            spacesJson = if (type == "agent.message") {
                messageSource.rawJson("spaces") ?: "[]"
            } else {
                "[]"
            },
            handoverJson = if (type == "agent.message") {
                GerinHandoverJson.parseFromMessage(messageSource)?.let(GerinHandoverJson::encode)
            } else {
                null
            },
            isFinal = type == "user.message" || finalValue == true,
        )
        return AgentMessageEvent(
            seq = seq,
            message = message,
            origin = origin,
            final = finalValue ?: true,
            sourceLinkId = sourceLinkId,
            jobId = messageSource.optionalJobId() ?: source.optionalJobId(),
            conversationId = messageSource.string("conversationId", "conversation_id")
                ?: source.string("conversationId", "conversation_id"),
        )
    }

    private fun parseAttachments(source: JsonObject, required: Boolean = false): List<AgentAttachment> {
        val element = source["attachments"]
        if (element == null && !required) return emptyList()
        val array = element as? JsonArray ?: throw AgentContractException("attachments is missing or invalid")
        return array.map { itemElement ->
            val item = itemElement as? JsonObject ?: throw AgentContractException("Invalid attachment")
            val id = item.string("attachmentId", "attachment_id", "id")
                ?: throw AgentContractException("attachmentId is missing")
            if (!isValidAgentAttachmentId(id)) throw AgentContractException("Invalid attachment id")
            val sizeBytes = item.long("size", "sizeBytes", "size_bytes") ?: 0L
            if (sizeBytes < 0L) throw AgentContractException("Invalid attachment size")
            AgentAttachment(
                attachmentId = id,
                fileName = item.string("filename", "fileName", "name") ?: "attachment",
                mimeType = item.string("mime", "mimeType", "contentType") ?: "application/octet-stream",
                sizeBytes = sizeBytes,
            )
        }
    }

    private fun JsonObject.optionalJobId(): String? {
        val value = string("jobId", "job_id") ?: return null
        if (!isValidAgentJobId(value)) throw AgentContractException("Invalid job id")
        return value
    }

    private fun parseProgress(source: JsonObject): AgentProgress {
        // Progress is ephemeral and must never prevent message delivery. Unknown
        // labels collapse to a neutral state; free-form model text is never read.
        val phase = source.string("phase")
            ?.takeIf { it in GerinAgentContract.PROGRESS_PHASES }
            ?: "thinking"
        val tool = source.string("tool")?.takeIf { it in GerinAgentContract.PROGRESS_TOOLS }
        // The short activity label is optional; over-long or blank labels are
        // discarded so old payloads without label parse exactly as before.
        val label = source.string("label")
            ?.takeIf { it.length <= GerinAgentContract.MAX_PROGRESS_LABEL_CHARS }
        return AgentProgress(phase, tool, label)
    }

    /** Raw structured JSON is persisted unchanged; the UI parser validates it. */
    private fun JsonObject.rawJson(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val serialized = element.toString()
        if (serialized.toByteArray(Charsets.UTF_8).size > GerinAgentContract.MAX_STRUCTURED_FIELD_BYTES) {
            // Never let one oversized structured payload poison the event queue.
            // The raw message text remains available and the UI uses its normal
            // fallback; spaces simply degrade to an empty list.
            return null
        }
        return serialized
    }

    /** Structured composer tools; absent on legacy payloads, fail-closed when present. */
    private fun parseTools(source: JsonObject): List<AgentTool> {
        val element = source["tools"] ?: return emptyList()
        val array = element as? JsonArray ?: throw AgentContractException("tools is invalid")
        if (array.size > GerinAgentContract.MAX_TOOLS) {
            throw AgentContractException("Too many tools")
        }
        val tools = array.map { itemElement ->
            val item = itemElement as? JsonObject ?: throw AgentContractException("Invalid tool")
            AgentTool(
                type = item.string("type") ?: throw AgentContractException("Tool type is missing"),
                name = item.string("name") ?: throw AgentContractException("Tool name is missing"),
                id = item.string("id"),
            )
        }
        if (!isValidAgentToolSelection(tools)) throw AgentContractException("Invalid tool selection")
        return tools
    }

    private fun objectBody(body: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON")
        }
        return element as? JsonObject ?: throw AgentContractException("Expected a JSON object")
    }

    private fun JsonObject.obj(vararg keys: String): JsonObject? {
        keys.forEach { key -> (this[key] as? JsonObject)?.let { return it } }
        return null
    }

    private fun JsonObject.string(vararg keys: String): String? {
        keys.forEach { key ->
            val element = this[key] as? JsonPrimitive ?: return@forEach
            // JsonNull is also a JsonPrimitive; its content is the literal
            // string "null", which must never become an id/origin/code value.
            if (element == JsonNull) return@forEach
            val value = runCatching { element.jsonPrimitive.content }.getOrNull() ?: return@forEach
            if (value.isNotBlank()) return value
        }
        return null
    }

    private fun JsonObject.long(vararg keys: String): Long? {
        keys.forEach { key ->
            val value = (this[key] as? JsonPrimitive)?.let { primitive ->
                runCatching { primitive.jsonPrimitive.content.toLong() }.getOrNull()
            }
            if (value != null) return value
        }
        return null
    }

    /** Required field which may explicitly be JSON null, but never omitted or malformed. */
    private fun JsonObject.requiredNullableLong(vararg keys: String): Long? {
        for (key in keys) {
            if (!containsKey(key)) continue
            val element = this[key]
            if (element is JsonNull) return null
            val value = (element as? JsonPrimitive)?.let { primitive ->
                runCatching { primitive.jsonPrimitive.content.toLong() }.getOrNull()
            }
            return value ?: throw AgentContractException("Invalid $key")
        }
        throw AgentContractException("${keys.first()} is missing")
    }

    private fun JsonObject.bool(vararg keys: String): Boolean? {
        keys.forEach { key ->
            val value = (this[key] as? JsonPrimitive)?.let { primitive ->
                runCatching { primitive.jsonPrimitive.content.toBooleanStrict() }.getOrNull()
            }
            if (value != null) return value
        }
        return null
    }

    private fun JsonObject.scopes(vararg keys: String): Set<String> {
        keys.forEach { key ->
            when (val element = this[key]) {
                is JsonArray -> return element.mapNotNull { (it as? JsonPrimitive)?.jsonPrimitive?.content }
                    .filter { it.isNotBlank() }.toCollection(linkedSetOf())
                is JsonPrimitive -> {
                    val value = runCatching { element.jsonPrimitive.content }.getOrNull()
                    if (value != null) return value.split(' ', ',').filter { it.isNotBlank() }.toCollection(linkedSetOf())
                }
                else -> Unit
            }
        }
        return emptySet()
    }

    private fun JsonObject.stringSet(vararg keys: String): Set<String>? {
        keys.forEach { key ->
            val element = this[key] as? JsonArray ?: return@forEach
            return element.mapNotNull { item ->
                val primitive = item as? JsonPrimitive ?: return@mapNotNull null
                if (primitive == JsonNull) null else primitive.jsonPrimitive.content
            }.filter { it.isNotBlank() }.toCollection(linkedSetOf())
        }
        return null
    }
}

/** Parse either an ISO-8601 timestamp or numeric epoch seconds/milliseconds. */
fun parseAgentTimestamp(value: String): Long {
    value.toLongOrNull()?.let { numeric ->
        return if (numeric < 100_000_000_000L) numeric * 1000L else numeric
    }
    return runCatching { Instant.parse(value).toEpochMilli() }.getOrElse {
        throw AgentContractException("Invalid timestamp")
    }
}

private fun parseTimestamp(value: String): Long = parseAgentTimestamp(value)

private fun agentEventIdentity(event: AgentChannelEvent): String = when (event) {
    is AgentMessageEvent -> "message:${event.message.messageId}:${event.origin}:${event.message.fromMe}"
    is AgentProgressEvent -> "progress:${event.jobId}:${event.progress.phase}"
    is AgentStoppedEvent -> "stopped:${event.jobId}:${event.conversationId}:${event.messageId}"
    is AgentDeletedEvent -> "deleted:${event.messageId}:${event.origin}"
    is AgentErrorEvent -> "error:${event.jobId}:${event.code}"
    is AgentInputRequiredEvent -> "input-required"
    is AgentUnknownEvent -> "unknown:${event.type}"
}

/**
 * Stateful SSE framing parser. It handles multiline data, comments/heartbeats,
 * id/event fields and rejects an id/seq or event/type mismatch.
 */
class AgentSseParser(private val linkId: String) {
    private var eventType: String? = null
    private var eventId: String? = null
    private var lastSeq: Long? = null
    private var lastIdentity: String? = null
    private val data = StringBuilder()

    fun feed(line: String): AgentChannelEvent? {
        if (line.isEmpty()) return finishBlock()
        if (line.startsWith(":")) return null
        val colon = line.indexOf(':')
        val field = if (colon >= 0) line.substring(0, colon) else line
        val value = if (colon >= 0) line.substring(colon + 1).removePrefix(" ") else ""
        when (field) {
            "event" -> eventType = value
            "id" -> if (!value.contains('\u0000')) eventId = value
            "data" -> {
                if (data.isNotEmpty()) data.append('\n')
                data.append(value)
            }
            // retry and unknown extension fields do not carry message content.
        }
        return null
    }

    private fun finishBlock(): AgentChannelEvent? {
        val rawData = data.toString()
        val type = eventType
        val id = eventId
        eventType = null
        eventId = null
        data.clear()
        if (rawData.isBlank()) return null
        val event = GerinAgentJson.parseEventJson(rawData, linkId)
        if (type != null && type.isNotBlank() && type != eventType(event)) {
            throw AgentContractException("SSE event/type mismatch")
        }
        if (id != null && id.isNotBlank() && id.toLongOrNull() != event.seq) {
            throw AgentContractException("SSE id/seq mismatch")
        }
        val previousSeq = lastSeq
        val identity = agentEventIdentity(event)
        if (previousSeq != null && (event.seq < previousSeq ||
                (event.seq == previousSeq && identity != lastIdentity))
        ) {
            throw AgentContractException("SSE event ordering or same-seq identity mismatch")
        }
        lastSeq = event.seq
        lastIdentity = identity
        return event
    }

    private fun eventType(event: AgentChannelEvent): String = when (event) {
        is AgentMessageEvent -> if (event.message.fromMe) "user.message" else "agent.message"
        is AgentProgressEvent -> "agent.progress"
        is AgentStoppedEvent -> "agent.stopped"
        is AgentDeletedEvent -> "message.deleted"
        is AgentErrorEvent -> "agent.error"
        is AgentInputRequiredEvent -> "agent.input_required"
        is AgentUnknownEvent -> event.type
    }
}

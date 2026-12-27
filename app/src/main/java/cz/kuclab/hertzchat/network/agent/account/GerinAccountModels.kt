package cz.kuclab.hertzchat.network.agent.account

import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.net.URI
import java.time.LocalDate
import java.time.ZoneId

/**
 * Live Durry account contract (v0.46.21+). Base:
 * https://heygerin.com/app/api/agent/channel/v1/account with a Bearer access
 * token. GET endpoints require gerin.agent.read, mutations gerin.agent.write.
 * Connector/Calendar/Gmail secret mutations additionally require the
 * gerin.agent.vault scope on the paired device credential. Routine operations
 * do not use a password, TOTP or X-Gerin-Vault-Token unlock header.
 *
 * Errors arrive as {error:{code,message,retryable,requestId}} and are mapped by
 * the shared feature HTTP layer; the codes below name the ones the native UI
 * distinguishes.
 */
object GerinAccountContract {
    const val ACCOUNT_PATH = "/account"
    const val USAGE_PATH = "$ACCOUNT_PATH/usage"
    const val CONNECTORS_PATH = "$ACCOUNT_PATH/connectors"
    const val CONNECTIONS_PATH = "$ACCOUNT_PATH/connections"
    const val CALENDAR_PATH = "$CONNECTIONS_PATH/calendar"
    const val CALENDAR_SYNC_PATH = "$CALENDAR_PATH/sync"
    const val GMAIL_PATH = "$CONNECTIONS_PATH/gmail"
    const val SCHEDULES_PATH = "$ACCOUNT_PATH/schedules"
    const val WATCHES_PATH = "$ACCOUNT_PATH/watches"
    const val BRAIN_PATH = "$ACCOUNT_PATH/brain"
    const val SKILLS_PATH = "$ACCOUNT_PATH/skills"
    const val AGENT_DOCUMENTS_PATH = "$ACCOUNT_PATH/agent-documents"
    const val AGENT_PROFILE_PATH = "$ACCOUNT_PATH/agent-profile"
    const val BEHAVIOR_PATH = "$ACCOUNT_PATH/behavior"
    const val CALENDAR_EVENTS_PATH = "$ACCOUNT_PATH/calendar"
    const val DREAMS_PATH = "$ACCOUNT_PATH/dreams"
    const val TIMEZONE_PATH = "$ACCOUNT_PATH/timezone"
    const val TODOS_PATH = "$ACCOUNT_PATH/todos"
    const val BROWSER_PATH = "$ACCOUNT_PATH/browser"
    const val BROWSER_HANDOVER_PATH = "$BROWSER_PATH/handover"
    const val BROWSER_INPUT_PATH = "$BROWSER_PATH/input"
    const val E_HANDOVER_INACTIVE = "E_HANDOVER_INACTIVE"
    const val MAX_BROWSER_PREVIEW_BYTES = 4L * 1024L * 1024L
    const val MAX_BROWSER_INPUT_CHARS = 2_000

    const val SCOPE_READ = "gerin.agent.read"
    const val SCOPE_WRITE = "gerin.agent.write"
    const val VAULT_SCOPE = GerinAgentContract.VAULT_SCOPE

    // Server error codes the native UI maps to dedicated messages.
    const val E_UNAUTHENTICATED = "E_UNAUTHENTICATED"
    const val E_TOKEN_EXPIRED = "E_TOKEN_EXPIRED"
    const val E_LINK_REVOKED = "E_LINK_REVOKED"
    const val E_VAULT_LOCKED = "E_VAULT_LOCKED"
    const val E_FORBIDDEN_SCOPE = "E_FORBIDDEN_SCOPE"
    const val E_INVALID_REQUEST = "E_INVALID_REQUEST"
    const val E_PAST_ONCE = "E_PAST_ONCE"
    const val E_GMAIL_REJECTED = "E_GMAIL_REJECTED"
    const val E_NOT_FOUND = "E_NOT_FOUND"
    const val E_NOT_CONNECTED = "E_NOT_CONNECTED"
    const val E_SUBSCRIPTION = "E_SUBSCRIPTION"
    const val E_CALENDAR_SYNC_FAILED = "E_CALENDAR_SYNC_FAILED"
    const val E_UNAVAILABLE = "E_UNAVAILABLE"
    const val E_VERSION_CONFLICT = "E_VERSION_CONFLICT"

    val BEHAVIOR_OPTIONS = listOf("balanced", "concise", "thorough")

    // Client-side limits mirrored from the live contract. The server stays
    // authoritative; these keep invalid input away from the transport.
    const val MAX_CALENDAR_ICS_URL_CHARS = 2000
    const val MAX_WATCHES = 20
    const val WATCH_INTERVAL_MIN_MINUTES = 10
    const val WATCH_INTERVAL_MAX_MINUTES = 1440
    const val MAX_WATCH_TITLE_CHARS = 120
    const val MAX_WATCH_EXPRESSION_CHARS = 200
    const val MAX_WATCH_URL_CHARS = 2048
    const val MAX_GMAIL_ACCOUNTS = 10
    const val GMAIL_APP_PASSWORD_MIN_CHARS = 16
    const val GMAIL_APP_PASSWORD_MAX_CHARS = 64
    const val MAX_GMAIL_ADDRESS_CHARS = 254
    const val MAX_GMAIL_LABEL_CHARS = 120
    const val MAX_SKILL_PATH_CHARS = 512
    const val MAX_BRAIN_NODE_PATH_CHARS = 512
    const val MAX_AGENT_NAME_CHARS = 50
    const val MAX_AGENT_INSTRUCTIONS_CHARS = 12000
    const val MAX_AGENT_BEHAVIOR_CHARS = 12000
    const val HEARTBEAT_INTERVAL_MIN_MINUTES = 5
    const val HEARTBEAT_INTERVAL_MAX_MINUTES = 1440
    const val MAX_HEARTBEAT_PROMPT_CHARS = 4000
    const val MAX_HEARTBEAT_CONVERSATION_CHARS = 128
    const val MAX_CONNECTOR_PROVIDER_CHARS = 64
    const val MAX_CONNECTOR_CREDENTIAL_KEY_CHARS = 64
    const val MAX_CONNECTOR_CREDENTIAL_VALUE_CHARS = 4096
    const val MAX_CONNECTOR_CREDENTIAL_FIELDS = 32
    const val MAX_TIMEZONE_CHARS = 64
    const val MAX_CALENDAR_EVENTS = 2000
    const val CALENDAR_PAGE_SIZE = 500
    const val MAX_CALENDAR_TITLE_CHARS = 500
    const val MAX_CALENDAR_NOTES_CHARS = 12000

    val WATCH_MODES = setOf("zmena", "obsahuje", "neobsahuje")
    val SCHEDULE_ACTIONS = setOf("pause", "resume", "delete")
}

/** GET /account/usage. */
data class AccountUsage(
    val subscription: AccountSubscription,
    val allowance: AccountAllowance,
    val usage: AccountUsageCounters,
)

data class AccountSubscription(
    val active: Boolean,
    val state: String?,
    val expiresAtEpochMs: Long?,
    val lifetime: Boolean,
)

data class AccountAllowance(
    val remainingPercent: Double?,
    val resetAtEpochMs: Long?,
    val active: Boolean,
    val lifetime: Boolean,
    val connected: Boolean,
)

data class AccountUsageCounters(
    val messages: Long,
    val inputTokens: Long,
    val outputTokens: Long,
    val days: List<AccountUsageDay>,
)

data class AccountUsageDay(
    val date: String,
    val messages: Long,
    val inputTokens: Long,
    val outputTokens: Long,
)

/** GET /account/connectors. Secrets are never part of this model. */
data class AccountConnectorProvider(
    val id: String,
    val name: String,
    val description: String?,
    val docs: String?,
    val fields: List<AccountConnectorField>,
    val hint: String?,
    val connected: Boolean,
    val account: String?,
    val connectedAtEpochMs: Long?,
)

data class AccountConnectorField(
    val key: String,
    val label: String,
    val secret: Boolean,
)

/** GET /account/connections. */
data class AccountConnections(
    val calendar: AccountCalendarConnection,
    val gmail: AccountGmailConnection,
    val email: AccountEmailConnection,
)

data class AccountCalendarConnection(
    val connected: Boolean,
    val timeZone: String?,
    val lastSyncAtEpochMs: Long?,
    val lastError: String?,
    val imported: Long?,
    val host: String?,
)

data class AccountGmailConnection(
    val connected: Boolean,
    val address: String?,
    val accounts: List<AccountMailAccount>,
    val lastCheckAtEpochMs: Long?,
    val lastError: String?,
)

data class AccountEmailConnection(
    val connected: Boolean,
    val accounts: List<AccountMailAccount>,
    val lastError: String?,
)

/**
 * One connected mail account as returned inside the gmail/email accounts
 * arrays. The live fixture returns JSON arrays (possibly empty); elements are
 * bounded objects whose address/label fields are optional.
 */
data class AccountMailAccount(
    val address: String?,
    val label: String?,
)

/** GET /account/schedules task row. */
data class AccountScheduleTask(
    val id: String,
    val title: String?,
    val prompt: String?,
    val conversationId: String?,
    val status: String?,
    val schedule: AccountSchedule?,
    val nextRunAtEpochMs: Long?,
    val lastRunAtEpochMs: Long?,
    val lastOutcome: String?,
    val lastError: String?,
    val runCount: Long,
    val pending: AccountSchedulePending?,
    val createdAtEpochMs: Long? = null,
    val updatedAtEpochMs: Long? = null,
)

data class AccountSchedule(
    val type: String?,
    val minutes: Int?,
    val maxMinutes: Int?,
    val time: String?,
    val timezone: String?,
    val days: List<Int>,
    val at: String?,
)

data class AccountSchedulePending(
    val phase: String?,
    val runId: String?,
    val jobId: String?,
    val messageId: String?,
    val claimedAtEpochMs: Long? = null,
    val dueAtEpochMs: Long? = null,
    val rawJson: String = "",
)

/** GET /account/watches row. */
data class AccountWatch(
    val id: String,
    val url: String?,
    val title: String?,
    val mode: String?,
    val expression: String?,
    val intervalMinutes: Int?,
    val active: Boolean,
    val lastError: String?,
)

/** GET /account/brain list response. */
data class AccountBrainList(
    val nodes: List<AccountBrainNode>,
    val edges: List<AccountBrainEdge>,
    val brokenLinks: List<String>,
)

data class AccountBrainNode(
    val id: String,
    val title: String?,
    val type: String?,
    val words: Long?,
    /** Live channel returns link id arrays; older fixtures returned a count. */
    val links: List<String>?,
    val linkCount: Long? = null,
)

data class AccountBrainEdge(
    val from: String,
    val to: String,
)

/** GET /account/brain?node=<id> detail response. Read-only. */
data class AccountBrainNodeDetail(
    val id: String,
    val content: String,
)

/** GET /account/skills list response. Read-only. */
data class AccountSkillsList(
    val skills: List<AccountSkill>,
    val ready: Boolean,
    val truncated: Boolean,
)

data class AccountSkill(
    val path: String,
    val name: String?,
    val description: String?,
)

/** GET /account/skills?path=<path> detail response. Read-only. */
data class AccountSkillDetail(
    val path: String,
    val name: String?,
    val description: String?,
    val content: String,
)

/** GET /account/agent-documents. soul/memory appear as text or as a flag. */
data class AccountAgentDocuments(
    val ready: Boolean,
    val soulContent: String?,
    val memoryContent: String?,
    val soulAvailable: Boolean,
    val memoryAvailable: Boolean,
    val soulVersion: String?,
    val memoryVersion: String?,
    val name: String?,
    val instructions: String?,
    val behavior: String?,
    val heartbeat: AccountHeartbeat,
    val timeZone: String?,
)

data class AccountHeartbeat(
    val enabled: Boolean,
    val intervalMinutes: Int?,
    val prompt: String?,
    val conversationId: String?,
    val lastRunEpochMs: Long?,
)

/** PUT /account/agent-profile body. */
data class AccountAgentProfileUpdate(
    val name: String,
    val instructions: String,
    val behavior: String,
    val heartbeat: AccountHeartbeatUpdate,
)

data class AccountHeartbeatUpdate(
    val enabled: Boolean,
    val intervalMinutes: Int?,
    val prompt: String?,
    val conversationId: String?,
)

/** GET/PATCH /account/behavior. Version is the server profile hash. */
data class AccountBehavior(
    val behavior: String,
    val version: String,
    val options: List<String>,
)

/** Native local-calendar event from /account/calendar. */
data class AccountCalendarEvent(
    val id: String,
    val revision: Long,
    val title: String,
    val date: String,
    val endDate: String?,
    val time: String?,
    val endTime: String?,
    val allDay: Boolean,
    val timeZone: String,
    val kind: String?,
    val calendar: String?,
    val notes: String?,
    val description: String?,
    val done: Boolean,
    val status: String,
    val createdAtEpochMs: Long?,
    val updatedAtEpochMs: Long?,
    val deletedAtEpochMs: Long?,
    val system: Boolean = false,
) {
    val readOnly: Boolean get() = system || revision <= 0L
}

data class AccountCalendarEventPage(
    val events: List<AccountCalendarEvent>,
    val total: Long,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)

/** Full create/patch representation; PATCH additionally sends revision. */
data class AccountCalendarEventInput(
    val title: String,
    val date: String,
    val endDate: String? = null,
    val time: String? = null,
    val endTime: String? = null,
    val timeZone: String,
    val notes: String? = null,
    val done: Boolean = false,
)

/** GET /account/dreams list response. Read-only. */
data class AccountDreamsList(
    val available: Boolean,
    val files: List<AccountDreamFile>,
)

data class AccountDreamFile(
    val name: String,
    val sizeBytes: Long,
)

/** GET /account/dreams?file=<name> content response. Read-only. */
data class AccountDreamFileContent(
    val name: String,
    val content: String,
    val files: List<AccountDreamFile> = emptyList(),
)

/** GET/PUT /account/timezone. Null means the server default (unset). */
data class AccountTimeZone(
    val timeZone: String?,
)

private val ACCOUNT_ID_REGEX = Regex("[A-Za-z0-9._-]{1,128}")
private val CONNECTOR_ID_REGEX = Regex("[A-Za-z0-9._-]{1,64}")
private val DREAM_FILE_REGEX = Regex("[A-Za-z0-9._-]{1,64}")
private val SCHEDULE_TASK_ID_REGEX = Regex("[a-f0-9-]{36}")
private val BEHAVIOR_VERSION_REGEX = Regex("[a-f0-9]{64}")
private val GMAIL_ADDRESS_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
private val IPV4_LITERAL_REGEX = Regex("(\\d{1,3}\\.){3}\\d{1,3}")
private val SECRET_KEY_REGEX = Regex("(?i).*(password|passwd|secret|token|credential|appkey|api[-_]?key|private[-_]?key).*")

/** Ids that travel in URL paths or query parameters. */
fun isValidAccountId(value: String): Boolean =
    ACCOUNT_ID_REGEX.matches(value) && value != "." && value != ".."

/**
 * Schedule task ids are Durry UUIDs: exactly 36 lowercase hex/dash chars.
 * Uppercase or wrong-length ids are rejected before the transport.
 */
fun isValidScheduleTaskId(value: String): Boolean = SCHEDULE_TASK_ID_REGEX.matches(value)

fun isValidBehaviorOption(value: String): Boolean = value in GerinAccountContract.BEHAVIOR_OPTIONS

fun isValidBehaviorVersion(value: String): Boolean = BEHAVIOR_VERSION_REGEX.matches(value)

fun isValidCalendarEventId(value: String): Boolean = SCHEDULE_TASK_ID_REGEX.matches(value)

/** Display ids may be UUIDs or the bounded ids used by TODO system events. */
fun isValidCalendarEventDisplayId(value: String): Boolean =
    isValidCalendarEventId(value.lowercase()) || isValidAccountId(value)

fun isValidCalendarDate(value: String): Boolean =
    value.length == 10 && runCatching { LocalDate.parse(value).toString() == value }.getOrDefault(false)

fun isValidCalendarTime(value: String): Boolean =
    value.matches(Regex("([01][0-9]|2[0-3]):[0-5][0-9]"))

fun isValidCalendarEventInput(value: AccountCalendarEventInput): Boolean {
    if (value.title.isBlank() || value.title.length > GerinAccountContract.MAX_CALENDAR_TITLE_CHARS) return false
    if (!isValidCalendarDate(value.date) || !isValidIanaTimeZone(value.timeZone)) return false
    if (value.endDate != null && (!isValidCalendarDate(value.endDate) || value.endDate < value.date)) return false
    if (value.time != null && !isValidCalendarTime(value.time)) return false
    if (value.endTime != null && (value.time == null || !isValidCalendarTime(value.endTime))) return false
    if ((value.notes?.length ?: 0) > GerinAccountContract.MAX_CALENDAR_NOTES_CHARS) return false
    return true
}

fun isValidConnectorProviderId(value: String): Boolean =
    CONNECTOR_ID_REGEX.matches(value) && value != "." && value != ".."

fun isValidConnectorCredentialKey(value: String): Boolean =
    CONNECTOR_ID_REGEX.matches(value) && value != "." && value != ".."

fun isValidDreamFileName(value: String): Boolean =
    DREAM_FILE_REGEX.matches(value) && value != "." && value != ".."

private val PATH_SEGMENT_REGEX = Regex("[A-Za-z0-9._~-]{1,128}")

/**
 * Shared relative-path shape: bounded length, no control chars or backslashes,
 * never absolute, no traversal, no empty segments.
 */
private fun isValidRelativePath(value: String, maxChars: Int): Boolean {
    if (value.isEmpty() || value.length > maxChars) return false
    if (value.any { it.isISOControl() || it == '\\' }) return false
    if (value.startsWith('/') || value.startsWith('~') ||
        value.endsWith('/') || value.contains("//")
    ) return false
    return value.split('/').none { segment ->
        segment.isEmpty() || segment == "." || segment == ".." ||
            !PATH_SEGMENT_REGEX.matches(segment)
    }
}

/**
 * Skill paths stay relative, carry no traversal and fit the 512-char contract.
 */
fun isValidAccountSkillPath(value: String): Boolean =
    isValidRelativePath(value, GerinAccountContract.MAX_SKILL_PATH_CHARS)

/**
 * Brain node ids are opaque server strings. They are URL-encoded at the
 * transport boundary, bounded and control-free; the client never interprets
 * them as local paths.
 */
fun isValidBrainNodePath(value: String): Boolean =
    value.isNotBlank() &&
        value.length <= GerinAccountContract.MAX_BRAIN_NODE_PATH_CHARS &&
        value.none { it.isISOControl() }

/** IANA region name (Europe/Prague, UTC, ...). Fixed offsets are not accepted. */
fun isValidIanaTimeZone(value: String): Boolean {
    if (value.isBlank() || value.length > GerinAccountContract.MAX_TIMEZONE_CHARS) return false
    if (value.any { it.isISOControl() }) return false
    if (value.startsWith('+') || value.startsWith('-')) return false
    return ZoneId.getAvailableZoneIds().contains(value)
}

/** Calendar ICS source: HTTPS only, no userinfo, bounded length. */
fun isValidCalendarIcsUrl(value: String): Boolean {
    if (value.isBlank() || value.length > GerinAccountContract.MAX_CALENDAR_ICS_URL_CHARS) return false
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    if (uri.scheme?.lowercase() != "https") return false
    if (uri.rawUserInfo != null) return false
    if (uri.host.isNullOrBlank()) return false
    return true
}

/**
 * Watch target: public http/https only. Defense in depth ahead of the server
 * SSRF guard: no userinfo, no single-label intranet names, no localhost/local
 * suffixes, and literal IPs must be public. DNS rebinding stays server-side.
 */
fun isValidPublicWatchUrl(value: String): Boolean {
    if (value.isBlank() || value.length > GerinAccountContract.MAX_WATCH_URL_CHARS) return false
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != "https" && scheme != "http") return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase()?.removeSurrounding("[", "]") ?: return false
    if (host == "localhost" || host.endsWith(".localhost") ||
        host.endsWith(".local") || host.endsWith(".internal") ||
        host.endsWith(".home") || host.endsWith(".lan") || host.endsWith(".corp")
    ) return false
    parseIpv4Literal(host)?.let { octets -> return octets.isPublicIpv4() }
    if (host.contains(':')) {
        // IPv6 literal: allow global unicast 2000::/3 only; everything else
        // (loopback, link-local, unique-local, multicast, mapped private) fails.
        if (!host.matches(Regex("[0-9a-fA-F:.%]+"))) return false
        val firstHextet = host.substringBefore(':').toIntOrNull(16) ?: return false
        return firstHextet and 0xe000 == 0x2000
    }
    // Single-label hostnames are intranet names; public DNS names carry a dot.
    return host.contains('.')
}

private fun parseIpv4Literal(host: String): List<Int>? {
    if (!IPV4_LITERAL_REGEX.matches(host)) return null
    val octets = host.split('.').map { it.toIntOrNull() ?: return null }
    if (octets.any { it > 255 }) return null
    return octets
}

private fun List<Int>.isPublicIpv4(): Boolean {
    val a = this[0]
    val b = this[1]
    return when {
        a == 0 || a == 10 || a == 127 || a >= 224 -> false // "this" net, private, loopback, multicast/reserved
        a == 100 && b in 64..127 -> false // CGNAT
        a == 169 && b == 254 -> false // link-local
        a == 172 && b in 16..31 -> false // private
        a == 192 && b == 168 -> false // private
        a == 192 && b == 0 -> false // IETF protocol assignments
        a == 198 && (b == 18 || b == 19) -> false // benchmarking
        a == 198 && b == 51 -> false // TEST-NET-2
        a == 203 && b == 0 -> false // TEST-NET-3
        else -> true
    }
}

/** Gmail app password: 16-64 chars, no spaces (the server verifies over IMAP). */
fun isValidGmailAppPassword(value: String): Boolean =
    value.length in GerinAccountContract.GMAIL_APP_PASSWORD_MIN_CHARS..GerinAccountContract.GMAIL_APP_PASSWORD_MAX_CHARS &&
        value.none { it.isWhitespace() }

fun isValidGmailAddress(value: String): Boolean =
    value.length <= GerinAccountContract.MAX_GMAIL_ADDRESS_CHARS && GMAIL_ADDRESS_REGEX.matches(value)

fun isValidWatchMode(value: String): Boolean = value in GerinAccountContract.WATCH_MODES

fun isValidWatchInterval(minutes: Int): Boolean =
    minutes in GerinAccountContract.WATCH_INTERVAL_MIN_MINUTES..GerinAccountContract.WATCH_INTERVAL_MAX_MINUTES

fun isValidScheduleAction(value: String): Boolean = value in GerinAccountContract.SCHEDULE_ACTIONS

/** Connector credential map: known-shaped keys, bounded non-empty values. */
fun areValidConnectorCredentials(credentials: Map<String, String>): Boolean =
    credentials.isNotEmpty() &&
        credentials.size <= GerinAccountContract.MAX_CONNECTOR_CREDENTIAL_FIELDS &&
        credentials.all { (key, value) ->
            isValidConnectorCredentialKey(key) &&
                value.isNotEmpty() &&
                value.length <= GerinAccountContract.MAX_CONNECTOR_CREDENTIAL_VALUE_CHARS &&
                value.none { it.isISOControl() }
        }

/**
 * Response-side guard: connector listings must never carry secret-shaped keys.
 * The live contract never returns secrets; a response that does is rejected
 * before any of it reaches the UI.
 */
fun containsSecretShapedKey(keys: Collection<String>): Boolean =
    keys.any { SECRET_KEY_REGEX.matches(it) }

/** Agent profile input validation (PUT /account/agent-profile). */
fun isValidAgentProfileUpdate(update: AccountAgentProfileUpdate): Boolean {
    if (update.name.length > GerinAccountContract.MAX_AGENT_NAME_CHARS) return false
    if (update.instructions.length > GerinAccountContract.MAX_AGENT_INSTRUCTIONS_CHARS) return false
    if (update.behavior.length > GerinAccountContract.MAX_AGENT_BEHAVIOR_CHARS) return false
    if (update.name.any { it.isISOControl() } ||
        update.instructions.any { it.isISOControl() } ||
        update.behavior.any { it.isISOControl() }
    ) return false
    val heartbeat = update.heartbeat
    if (heartbeat.enabled) {
        val interval = heartbeat.intervalMinutes
        if (interval == null ||
            interval !in GerinAccountContract.HEARTBEAT_INTERVAL_MIN_MINUTES..GerinAccountContract.HEARTBEAT_INTERVAL_MAX_MINUTES
        ) return false
        if (heartbeat.conversationId.isNullOrBlank() ||
            heartbeat.conversationId.length > GerinAccountContract.MAX_HEARTBEAT_CONVERSATION_CHARS ||
            !isValidAccountId(heartbeat.conversationId)
        ) return false
    }
    if (heartbeat.prompt != null &&
        (heartbeat.prompt.length > GerinAccountContract.MAX_HEARTBEAT_PROMPT_CHARS ||
            heartbeat.prompt.any { it.isISOControl() })
    ) return false
    return true
}

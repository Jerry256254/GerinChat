package cz.kuclab.hertzchat.network.agent.account

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.parseAgentTimestamp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Strict JSON boundary for the account contract. Unknown fields are ignored,
 * but required identity fields are never guessed, timestamps must parse,
 * lists are bounded, duplicate ids are rejected and connector responses that
 * carry secret-shaped keys fail closed before reaching the UI.
 */
object GerinAccountJson {
    private val json = Json { ignoreUnknownKeys = true }

    private const val MAX_PROVIDERS = 64
    private const val MAX_FIELDS_PER_PROVIDER = 64
    private const val MAX_TASKS = 500
    private const val MAX_WATCHES = 100
    private const val MAX_BRAIN_NODES = 1000
    private const val MAX_BRAIN_EDGES = 5000
    private const val MAX_BROKEN_LINKS = 1000
    private const val MAX_SKILLS = 500
    private const val MAX_DREAM_FILES = 500
    private const val MAX_MAIL_ACCOUNTS = 50
    private const val MAX_USAGE_DAYS = 400
    private const val MAX_TEXT_CHARS = 1_000_000
    private const val MAX_LABEL_CHARS = 500

    // ---------- GET /account/usage ----------

    fun parseUsage(body: String): AccountUsage {
        val root = objectBody(body)
        val subscription = root.obj("subscription")
            ?: throw AgentContractException("subscription is missing")
        val allowance = root.obj("allowance")
            ?: throw AgentContractException("allowance is missing")
        val usage = root.obj("usage")
            ?: throw AgentContractException("usage is missing")
        val days = usage.array("days")
            ?: throw AgentContractException("usage.days is missing")
        if (days.size > MAX_USAGE_DAYS) throw AgentContractException("Too many usage days")
        return AccountUsage(
            subscription = AccountSubscription(
                active = subscription.requiredBool("active"),
                state = subscription.optionalString("state", MAX_LABEL_CHARS),
                expiresAtEpochMs = subscription.optionalTimestamp("expiresAt"),
                lifetime = subscription.requiredBool("lifetime"),
            ),
            allowance = AccountAllowance(
                remainingPercent = allowance.optionalDouble("remainingPercent")?.also {
                    if (it < 0.0 || it > 100.0) throw AgentContractException("Invalid remainingPercent")
                },
                resetAtEpochMs = allowance.optionalTimestamp("resetAt"),
                active = allowance.requiredBool("active"),
                lifetime = allowance.requiredBool("lifetime"),
                connected = allowance.requiredBool("connected"),
            ),
            usage = AccountUsageCounters(
                messages = usage.requiredNonNegativeLong("messages"),
                inputTokens = usage.requiredNonNegativeLong("inputTokens"),
                outputTokens = usage.requiredNonNegativeLong("outputTokens"),
                days = days.map { element ->
                    val day = element.asObject("usage day")
                    AccountUsageDay(
                        date = day.requiredString("date", 64),
                        messages = day.requiredNonNegativeLong("messages"),
                        inputTokens = day.requiredNonNegativeLong("inputTokens"),
                        outputTokens = day.requiredNonNegativeLong("outputTokens"),
                    )
                },
            ),
        )
    }

    // ---------- GET /account/connectors ----------

    fun parseConnectors(body: String): List<AccountConnectorProvider> {
        val root = objectBody(body)
        val array = root.array("providers")
            ?: throw AgentContractException("providers is missing")
        if (array.size > MAX_PROVIDERS) throw AgentContractException("Too many connector providers")
        val providers = array.map { element ->
            val obj = element.asObject("connector provider")
            if (containsSecretShapedKey(obj.keys)) {
                throw AgentContractException("Connector response carries a secret-shaped key")
            }
            parseProvider(obj)
        }
        if (providers.map { it.id }.distinct().size != providers.size) {
            throw AgentContractException("Duplicate connector provider id")
        }
        return providers
    }

    private fun parseProvider(root: JsonObject): AccountConnectorProvider {
        val id = root.requiredString("id", GerinAccountContract.MAX_CONNECTOR_PROVIDER_CHARS)
        if (!isValidConnectorProviderId(id)) throw AgentContractException("Invalid connector provider id")
        val fields = root.array("fields")
            ?: throw AgentContractException("Connector fields are missing")
        if (fields.size > MAX_FIELDS_PER_PROVIDER) throw AgentContractException("Too many connector fields")
        val parsedFields = fields.map { element ->
            val field = element.asObject("connector field")
            // key/label/secret are the legitimate declaration keys; anything
            // else secret-shaped means the server leaked a value.
            val extraKeys = field.keys.filter { it !in setOf("key", "label", "secret") }
            if (containsSecretShapedKey(extraKeys)) {
                throw AgentContractException("Connector field carries a secret-shaped key")
            }
            val key = field.requiredString("key", GerinAccountContract.MAX_CONNECTOR_CREDENTIAL_KEY_CHARS)
            if (!isValidConnectorCredentialKey(key)) throw AgentContractException("Invalid connector field key")
            AccountConnectorField(
                key = key,
                label = field.requiredString("label", MAX_LABEL_CHARS),
                secret = field.requiredBool("secret"),
            )
        }
        if (parsedFields.map { it.key }.distinct().size != parsedFields.size) {
            throw AgentContractException("Duplicate connector field key")
        }
        return AccountConnectorProvider(
            id = id,
            name = root.requiredString("name", MAX_LABEL_CHARS),
            description = root.optionalString("description", MAX_TEXT_CHARS),
            docs = root.optionalString("docs", 2048),
            fields = parsedFields,
            hint = root.optionalString("hint", MAX_TEXT_CHARS),
            connected = root.requiredBool("connected"),
            account = root.optionalString("account", MAX_LABEL_CHARS),
            connectedAtEpochMs = root.optionalTimestamp("connectedAt"),
        )
    }

    // ---------- GET /account/connections ----------

    fun parseConnections(body: String): AccountConnections {
        val root = objectBody(body)
        val calendar = root.obj("calendar")
            ?: throw AgentContractException("calendar is missing")
        val gmail = root.obj("gmail")
            ?: throw AgentContractException("gmail is missing")
        val email = root.obj("email")
            ?: throw AgentContractException("email is missing")
        return AccountConnections(
            calendar = AccountCalendarConnection(
                connected = calendar.requiredBool("connected"),
                timeZone = calendar.optionalString("timeZone", GerinAccountContract.MAX_TIMEZONE_CHARS),
                lastSyncAtEpochMs = calendar.optionalTimestamp("lastSyncAt"),
                lastError = calendar.optionalString("lastError", MAX_LABEL_CHARS),
                imported = calendar.optionalNonNegativeLong("imported"),
                host = calendar.optionalString("host", 256),
            ),
            gmail = AccountGmailConnection(
                connected = gmail.requiredBool("connected"),
                address = gmail.optionalString("address", GerinAccountContract.MAX_GMAIL_ADDRESS_CHARS),
                accounts = gmail.mailAccounts("accounts"),
                lastCheckAtEpochMs = gmail.optionalTimestamp("lastCheckAt"),
                lastError = gmail.optionalString("lastError", MAX_LABEL_CHARS),
            ),
            email = AccountEmailConnection(
                connected = email.requiredBool("connected"),
                accounts = email.mailAccounts("accounts"),
                lastError = email.optionalString("lastError", MAX_LABEL_CHARS),
            ),
        )
    }

    /**
     * The live contract returns gmail/email accounts as JSON arrays (the
     * fixture ships empty arrays). Elements are bounded objects; address and
     * label are optional, a present address must be valid. A numeric legacy
     * count is deliberately not accepted: the documented shape is the array.
     */
    private fun JsonObject.mailAccounts(key: String): List<AccountMailAccount> {
        val element = this[key] ?: throw AgentContractException("$key is missing")
        val array = element as? JsonArray
            ?: throw AgentContractException("$key must be an array")
        if (array.size > MAX_MAIL_ACCOUNTS) throw AgentContractException("Too many mail accounts")
        return array.map { item ->
            val obj = item as? JsonObject
                ?: throw AgentContractException("Invalid mail account entry")
            val address = obj.optionalString("address", GerinAccountContract.MAX_GMAIL_ADDRESS_CHARS)
                ?: obj.optionalString("email", GerinAccountContract.MAX_GMAIL_ADDRESS_CHARS)
            if (address != null && !isValidGmailAddress(address)) {
                throw AgentContractException("Invalid mail account address")
            }
            AccountMailAccount(
                address = address,
                label = obj.optionalString("label", MAX_LABEL_CHARS)
                    ?: obj.optionalString("name", MAX_LABEL_CHARS),
            )
        }
    }

    // ---------- GET/POST/PATCH/DELETE /account/calendar ----------

    fun parseCalendarEvents(body: String): AccountCalendarEventPage {
        val root = objectBody(body)
        val array = root.arrayAny("events", "entries")
            ?: throw AgentContractException("events is missing")
        if (array.size > GerinAccountContract.MAX_CALENDAR_EVENTS) {
            throw AgentContractException("Too many calendar events")
        }
        val events = array.map { element -> parseCalendarEvent(element.asObject("calendar event")) }
            .filter { it.status != "deleted" }
        if (events.map { it.id }.distinct().size != events.size) {
            throw AgentContractException("Duplicate calendar event id")
        }
        val total = root.optionalNonNegativeLong("total") ?: events.size.toLong()
        val rawLimit = root.optionalNonNegativeLong("limit")
            ?: events.size.toLong().coerceAtLeast(1L)
        val limit = if (rawLimit <= 0L) events.size.toLong().coerceAtLeast(1L) else rawLimit
        val offset = root.optionalNonNegativeLong("offset") ?: 0L
        if (limit > GerinAccountContract.MAX_CALENDAR_EVENTS || offset > Int.MAX_VALUE) {
            throw AgentContractException("Invalid calendar pagination")
        }
        return AccountCalendarEventPage(
            events = events,
            total = total,
            limit = limit.toInt(),
            offset = offset.toInt(),
            hasMore = root.optionalBool("hasMore") ?: (total > offset + events.size.toLong()),
        )
    }

    fun parseCalendarEventMutation(body: String, expectedId: String? = null): AccountCalendarEvent {
        val root = objectBody(body)
        val event = parseCalendarEvent(root.obj("event") ?: root.obj("entry") ?: root)
        if (expectedId != null && event.id != expectedId) {
            throw AgentContractException("Calendar event id mismatch")
        }
        return event
    }

    /** Delete may return no body, a simple ack, or the deleted event envelope. */
    fun parseCalendarDeleteAck(body: String, expectedId: String) {
        val root = objectBody(body)
        listOf("deleted", "ok", "success").forEach { key ->
            if (root.containsKey(key) && root.optionalBool(key) != true) {
                throw AgentContractException("Calendar delete was not acknowledged")
            }
        }
        if (root.obj("event") != null || root["id"] != null) {
            parseCalendarEventMutation(body, expectedId)
        }
    }

    private fun parseCalendarEvent(root: JsonObject): AccountCalendarEvent {
        val id = root.requiredString("id", 128)
        if (!isValidCalendarEventDisplayId(id)) throw AgentContractException("Invalid calendar event id")
        val revision = root.optionalNonNegativeLong("revision") ?: 1L
        val date = normalizeCalendarDate(root.requiredString("date", 32))
            ?: throw AgentContractException("Invalid calendar event date")
        val endDate = root.blankAsNull("endDate", 32)?.let { normalizeCalendarDate(it) }
            ?.takeIf { it >= date }
            ?: date
        val time = normalizeCalendarTime(root.blankAsNull("time", 8))
        val endTime = normalizeCalendarTime(root.blankAsNull("endTime", 8))
            ?.takeIf { time != null }
        val allDay = time == null
        val rawZone = root.blankAsNull("timeZone", GerinAccountContract.MAX_TIMEZONE_CHARS)
        val timeZone = rawZone?.takeIf { isValidIanaTimeZone(it) } ?: "UTC"
        val done = root.optionalBool("done") ?: false
        val status = root.blankAsNull("status", 32)?.takeIf { it in setOf("scheduled", "done", "deleted") }
            ?: if (done) "done" else "scheduled"
        val title = root.optionalString("title", GerinAccountContract.MAX_CALENDAR_TITLE_CHARS).orEmpty()
        return AccountCalendarEvent(
            id = id,
            revision = revision,
            title = title,
            date = date,
            endDate = endDate,
            time = time,
            endTime = endTime,
            allDay = allDay,
            timeZone = timeZone,
            kind = root.blankAsNull("kind", 64),
            calendar = root.blankAsNull("calendar", 64),
            notes = root.blankAsNull("notes", GerinAccountContract.MAX_CALENDAR_NOTES_CHARS),
            description = root.blankAsNull("description", GerinAccountContract.MAX_CALENDAR_NOTES_CHARS),
            done = done || status == "done",
            status = status,
            createdAtEpochMs = root.optionalTimestamp("createdAt"),
            updatedAtEpochMs = root.optionalTimestamp("updatedAt"),
            deletedAtEpochMs = root.optionalTimestamp("deletedAt"),
            system = root.optionalBool("system") == true,
        )
    }

    private fun JsonObject.blankAsNull(key: String, maxChars: Int): String? =
        optionalString(key, maxChars)?.takeIf { it.isNotBlank() }

    private fun normalizeCalendarDate(value: String): String? {
        val day = if (value.length >= 10) value.take(10) else value
        return day.takeIf { isValidCalendarDate(it) }
    }

    private fun normalizeCalendarTime(value: String?): String? {
        if (value == null) return null
        val trimmed = if (value.length >= 5) value.take(5) else value
        return trimmed.takeIf { isValidCalendarTime(it) }
    }

    // ---------- GET /account/schedules ----------

    fun parseSchedules(body: String): List<AccountScheduleTask> {
        val root = objectBody(body)
        val array = root.array("tasks")
            ?: throw AgentContractException("tasks is missing")
        if (array.size > MAX_TASKS) throw AgentContractException("Too many schedule tasks")
        val tasks = array.map { element ->
            val obj = element.asObject("schedule task")
            val id = obj.requiredString("id", 36)
            if (!isValidScheduleTaskId(id)) throw AgentContractException("Invalid schedule task id")
            AccountScheduleTask(
                id = id,
                title = obj.optionalString("title", MAX_LABEL_CHARS),
                prompt = obj.optionalString("prompt", MAX_TEXT_CHARS),
                conversationId = obj.optionalString("conversationId", 128),
                status = obj.optionalString("status", 64),
                schedule = obj.parseSchedule(),
                nextRunAtEpochMs = obj.optionalTimestamp("nextRunAt"),
                lastRunAtEpochMs = obj.optionalTimestamp("lastRunAt"),
                lastOutcome = obj.optionalString("lastOutcome", MAX_LABEL_CHARS),
                lastError = obj.optionalString("lastError", MAX_LABEL_CHARS),
                runCount = obj.optionalNonNegativeLong("runCount") ?: 0L,
                pending = obj.parseSchedulePending(),
                createdAtEpochMs = obj.optionalTimestamp("createdAt"),
                updatedAtEpochMs = obj.optionalTimestamp("updatedAt"),
            )
        }
        if (tasks.map { it.id }.distinct().size != tasks.size) {
            throw AgentContractException("Duplicate schedule task id")
        }
        return tasks
    }

    private fun JsonObject.parseSchedule(): AccountSchedule? {
        val schedule = optionalObject("schedule") ?: return null
        val type = schedule.optionalString("type", 32)?.takeIf { it.isNotBlank() }
        if (type != null && type !in setOf("interval", "daily", "once")) {
            throw AgentContractException("Invalid schedule type")
        }
        val minutes = schedule.optionalLong("minutes")?.let {
            if (it <= 0L || it > 525600L) throw AgentContractException("Invalid schedule minutes")
            it.toInt()
        }
        val maxMinutes = schedule.optionalLong("maxMinutes")?.let {
            if (it <= 0L || it > Int.MAX_VALUE) throw AgentContractException("Invalid schedule maxMinutes")
            it.toInt()
        }
        val time = schedule.optionalString("time", 5)?.takeIf { it.isNotBlank() }
        if (time != null && !time.matches(Regex("([01][0-9]|2[0-3]):[0-5][0-9]"))) {
            throw AgentContractException("Invalid schedule time")
        }
        val timezone = schedule.optionalString("timezone", GerinAccountContract.MAX_TIMEZONE_CHARS)
            ?.takeIf { it.isNotBlank() }
        if (timezone != null && !isValidIanaTimeZone(timezone)) {
            throw AgentContractException("Invalid schedule timezone")
        }
        val days = schedule.array("days")?.map { element ->
            val primitive = element as? JsonPrimitive
                ?: throw AgentContractException("Invalid schedule day")
            val day = primitive.content.toIntOrNull()
                ?: throw AgentContractException("Invalid schedule day")
            if (day !in 1..7) throw AgentContractException("Invalid schedule day")
            day
        } ?: emptyList()
        if (days.size > 7 || days.distinct().size != days.size) {
            throw AgentContractException("Invalid schedule days")
        }
        val at = schedule.optionalString("at", 64)?.takeIf { it.isNotBlank() }
        if (at != null) {
            runCatching { parseAgentTimestamp(at) }.getOrElse {
                throw AgentContractException("Invalid schedule at")
            }
        }
        return AccountSchedule(
            type = type,
            minutes = minutes,
            maxMinutes = maxMinutes,
            time = time,
            timezone = timezone,
            days = days,
            at = at,
        )
    }

    private fun JsonObject.parseSchedulePending(): AccountSchedulePending? {
        val pending = optionalObject("pending") ?: return null
        // Pending is an opaque server claim. New phases and fields must not
        // make an otherwise valid schedule disappear from the client.
        return AccountSchedulePending(
            phase = pending.optionalString("phase", 64),
            runId = pending.optionalString("runId", 128),
            jobId = pending.optionalString("jobId", 128),
            messageId = pending.optionalString("messageId", 128),
            claimedAtEpochMs = pending.optionalTimestamp("claimedAt"),
            dueAtEpochMs = pending.optionalTimestamp("dueAt"),
            rawJson = pending.toString().take(MAX_TEXT_CHARS),
        )
    }

    /** POST /account/schedules ack. Echoed id/action must match when present. */
    fun parseScheduleActionAck(body: String, expectedId: String, expectedAction: String) {
        val root = objectBody(body)
        root.optionalString("id", 128)?.let {
            if (it != expectedId) throw AgentContractException("Schedule action id mismatch")
        }
        root.optionalString("action", 32)?.let {
            if (it != expectedAction) throw AgentContractException("Schedule action mismatch")
        }
    }

    // ---------- GET /account/watches ----------

    fun parseWatches(body: String): List<AccountWatch> {
        val root = objectBody(body)
        val array = root.array("watches")
            ?: throw AgentContractException("watches is missing")
        if (array.size > MAX_WATCHES) throw AgentContractException("Too many watches")
        val watches = array.map { element -> parseWatch(element.asObject("watch")) }
        if (watches.map { it.id }.distinct().size != watches.size) {
            throw AgentContractException("Duplicate watch id")
        }
        return watches
    }

    private fun parseWatch(root: JsonObject): AccountWatch {
        val id = root.requiredString("id", 128)
        if (!isValidAccountId(id)) throw AgentContractException("Invalid watch id")
        val url = root.optionalString("url", GerinAccountContract.MAX_WATCH_URL_CHARS)
        if (url != null && !isValidPublicWatchUrl(url)) {
            throw AgentContractException("Invalid watch url")
        }
        val mode = root.optionalString("mode", 32)
            ?: root.optionalString("rezim", 32)
        if (mode != null && mode !in GerinAccountContract.WATCH_MODES) {
            throw AgentContractException("Invalid watch mode")
        }
        val interval = root.optionalLong("intervalMinutes")
        if (interval != null && (interval <= 0L || interval > Int.MAX_VALUE)) {
            throw AgentContractException("Invalid watch interval")
        }
        return AccountWatch(
            id = id,
            url = url,
            title = root.optionalString("title", GerinAccountContract.MAX_WATCH_TITLE_CHARS)
                ?: root.optionalString("nazev", GerinAccountContract.MAX_WATCH_TITLE_CHARS),
            mode = mode,
            expression = root.optionalString("expression", GerinAccountContract.MAX_WATCH_EXPRESSION_CHARS)
                ?: root.optionalString("vyraz", GerinAccountContract.MAX_WATCH_EXPRESSION_CHARS),
            intervalMinutes = interval?.toInt(),
            active = root.optionalBool("active")
                ?: root.optionalBool("aktivni")
                ?: false,
            lastError = root.optionalString("lastError", MAX_LABEL_CHARS),
        )
    }

    /**
     * Watch mutation ack (create/patch/delete). Returns the echoed watch id
     * when the server sends one; a present echo must be valid and match
     * [expectedId] when given.
     */
    fun parseWatchMutationAck(body: String, expectedId: String?): String? {
        val root = objectBody(body)
        val echoed = root.optionalString("id", 128)
            ?: root.obj("watch")?.optionalString("id", 128)
        if (echoed != null) {
            if (!isValidAccountId(echoed)) throw AgentContractException("Invalid watch id echo")
            if (expectedId != null && echoed != expectedId) {
                throw AgentContractException("Watch id mismatch")
            }
        }
        return echoed
    }

    // ---------- GET /account/brain ----------

    fun parseBrainList(body: String): AccountBrainList {
        val root = objectBody(body)
        val nodes = root.arrayAny("nodes", "uzly")
            ?: throw AgentContractException("nodes is missing")
        val edges = root.arrayAny("edges", "hrany")
            ?: throw AgentContractException("edges is missing")
        val broken = root.arrayAny("brokenLinks", "slepe")
            ?: throw AgentContractException("brokenLinks is missing")
        if (nodes.size > MAX_BRAIN_NODES) throw AgentContractException("Too many brain nodes")
        if (edges.size > MAX_BRAIN_EDGES) throw AgentContractException("Too many brain edges")
        if (broken.size > MAX_BROKEN_LINKS) throw AgentContractException("Too many broken links")
        val parsedNodes = nodes.map { element ->
            val obj = element.asObject("brain node")
            val id = obj.requiredString("id", GerinAccountContract.MAX_BRAIN_NODE_PATH_CHARS)
            if (!isValidBrainNodePath(id)) throw AgentContractException("Invalid brain node id")
            val parsedLinks = obj.parseBrainLinks()
            AccountBrainNode(
                id = id,
                title = obj.optionalString("title", MAX_LABEL_CHARS)
                    ?: obj.optionalString("titul", MAX_LABEL_CHARS),
                type = obj.optionalString("type", 64)
                    ?: obj.optionalString("typ", 64),
                words = obj.optionalNonNegativeLong("words")
                    ?: obj.optionalNonNegativeLong("slova"),
                links = parsedLinks.first,
                linkCount = parsedLinks.second,
            )
        }
        if (parsedNodes.map { it.id }.distinct().size != parsedNodes.size) {
            throw AgentContractException("Duplicate brain node id")
        }
        val parsedEdges = edges.map { element ->
            val obj = element.asObject("brain edge")
            val from = obj.optionalString("from", GerinAccountContract.MAX_BRAIN_NODE_PATH_CHARS)
                ?: obj.optionalString("od", GerinAccountContract.MAX_BRAIN_NODE_PATH_CHARS)
                ?: throw AgentContractException("Brain edge from is missing")
            val to = obj.optionalString("to", GerinAccountContract.MAX_BRAIN_NODE_PATH_CHARS)
                ?: obj.optionalString("do", GerinAccountContract.MAX_BRAIN_NODE_PATH_CHARS)
                ?: throw AgentContractException("Brain edge to is missing")
            if (!isValidBrainNodePath(from) || !isValidBrainNodePath(to)) {
                throw AgentContractException("Invalid brain edge id")
            }
            AccountBrainEdge(from = from, to = to)
        }
        val brokenLinks = broken.map { element ->
            val primitive = element as? JsonPrimitive
                ?: throw AgentContractException("Invalid broken link")
            if (!primitive.isString) throw AgentContractException("Invalid broken link")
            val value = primitive.content
            if (!isValidBrainNodePath(value)) throw AgentContractException("Invalid broken link id")
            value
        }
        return AccountBrainList(parsedNodes, parsedEdges, brokenLinks)
    }

    private fun JsonObject.parseBrainLinks(): Pair<List<String>?, Long?> {
        val element = this["links"] ?: this["odkazy"] ?: return null to null
        if (element == JsonNull) return null to null
        if (element is JsonArray) {
            if (element.size > MAX_BRAIN_EDGES) {
                throw AgentContractException("Too many brain node links")
            }
            val links = element.map { item ->
                val primitive = item as? JsonPrimitive
                    ?: throw AgentContractException("Invalid brain node link")
                if (!primitive.isString) throw AgentContractException("Invalid brain node link")
                val value = primitive.content
                if (!isValidBrainNodePath(value)) {
                    throw AgentContractException("Invalid brain node link id")
                }
                value
            }
            return links to links.size.toLong()
        }
        return null to (optionalNonNegativeLong("links")
            ?: optionalNonNegativeLong("odkazy"))
    }

    /** GET /account/brain?node=<id>. The echoed id must match the request. */
    fun parseBrainNode(body: String, expectedId: String): AccountBrainNodeDetail {
        val root = objectBody(body)
        // Live responses wrap the node in {"node": ...}; retain the old
        // root shape for older servers without guessing a missing id.
        val node = root.obj("node") ?: root
        val id = node.requiredString("id", GerinAccountContract.MAX_BRAIN_NODE_PATH_CHARS)
        if (id != expectedId) throw AgentContractException("Brain node id mismatch")
        if (!isValidBrainNodePath(id)) throw AgentContractException("Invalid brain node id")
        return AccountBrainNodeDetail(
            id = id,
            content = node.optionalString("content", MAX_TEXT_CHARS)
                ?: node.optionalString("obsah", MAX_TEXT_CHARS)
                ?: throw AgentContractException("Brain node content is missing"),
        )
    }

    // ---------- GET /account/skills ----------

    fun parseSkillsList(body: String): AccountSkillsList {
        val root = objectBody(body)
        val array = root.array("skills")
            ?: throw AgentContractException("skills is missing")
        if (array.size > MAX_SKILLS) throw AgentContractException("Too many skills")
        val skills = array.map { element ->
            val obj = element.asObject("skill")
            val path = obj.requiredString("path", GerinAccountContract.MAX_SKILL_PATH_CHARS)
            if (!isValidAccountSkillPath(path)) throw AgentContractException("Invalid skill path")
            AccountSkill(
                path = path,
                name = obj.optionalString("name", MAX_LABEL_CHARS),
                description = obj.optionalString("description", MAX_TEXT_CHARS),
            )
        }
        if (skills.map { it.path }.distinct().size != skills.size) {
            throw AgentContractException("Duplicate skill path")
        }
        return AccountSkillsList(
            skills = skills,
            ready = root.requiredBool("ready"),
            truncated = root.requiredBool("truncated"),
        )
    }

    /** GET /account/skills?path=<path>. A present path echo must match. */
    fun parseSkillDetail(body: String, expectedPath: String): AccountSkillDetail {
        val root = objectBody(body)
        val skill = root.obj("skill") ?: root
        val echoedPath = skill.optionalString("path", GerinAccountContract.MAX_SKILL_PATH_CHARS)
        if (echoedPath != null && echoedPath != expectedPath) {
            throw AgentContractException("Skill path mismatch")
        }
        return AccountSkillDetail(
            path = expectedPath,
            name = skill.optionalString("name", MAX_LABEL_CHARS),
            description = skill.optionalString("description", MAX_TEXT_CHARS),
            content = skill.optionalString("content", MAX_TEXT_CHARS)
                ?: skill.optionalString("obsah", MAX_TEXT_CHARS)
                ?: skill.optionalString("text", MAX_TEXT_CHARS)
                ?: throw AgentContractException("Skill content is missing"),
        )
    }

    // ---------- GET /account/agent-documents ----------

    fun parseAgentDocuments(body: String): AccountAgentDocuments {
        val root = objectBody(body)
        val soul = root.nullableTextOrFlag("soul")
        val memory = root.nullableTextOrFlag("memory")
        val heartbeat = root.obj("heartbeat")?.let { obj ->
            AccountHeartbeat(
                enabled = obj.requiredBool("enabled"),
                intervalMinutes = obj.optionalLong("intervalMinutes")?.also {
                    if (it <= 0L || it > Int.MAX_VALUE) {
                        throw AgentContractException("Invalid heartbeat interval")
                    }
                }?.toInt(),
                prompt = obj.optionalString("prompt", GerinAccountContract.MAX_HEARTBEAT_PROMPT_CHARS),
                conversationId = obj.optionalString("conversationId", 128),
                lastRunEpochMs = obj.optionalTimestamp("lastRun"),
            )
        } ?: AccountHeartbeat(
            enabled = false,
            intervalMinutes = null,
            prompt = null,
            conversationId = null,
            lastRunEpochMs = null,
        )
        return AccountAgentDocuments(
            ready = root.requiredBool("ready"),
            soulContent = soul.first,
            memoryContent = memory.first,
            soulAvailable = soul.second,
            memoryAvailable = memory.second,
            soulVersion = root.optionalString("soulVersion", 128),
            memoryVersion = root.optionalString("memoryVersion", 128),
            name = root.optionalString("name", 200),
            instructions = root.optionalString("instructions", MAX_TEXT_CHARS),
            behavior = root.optionalString("behavior", MAX_TEXT_CHARS),
            heartbeat = heartbeat,
            timeZone = root.optionalString("timeZone", GerinAccountContract.MAX_TIMEZONE_CHARS),
        )
    }

    /** GET/PATCH /account/behavior. */
    fun parseBehavior(body: String): AccountBehavior {
        val root = objectBody(body)
        val behavior = root.requiredString("behavior", 32)
        val version = root.requiredString("version", 64)
        if (!isValidBehaviorOption(behavior)) throw AgentContractException("Invalid behavior")
        if (!isValidBehaviorVersion(version)) throw AgentContractException("Invalid behavior version")
        val array = root.array("options") ?: throw AgentContractException("options is missing")
        if (array.size != GerinAccountContract.BEHAVIOR_OPTIONS.size) {
            throw AgentContractException("Invalid behavior options")
        }
        val options = array.map { element ->
            val primitive = element as? JsonPrimitive
                ?: throw AgentContractException("Invalid behavior option")
            if (!primitive.isString) throw AgentContractException("Invalid behavior option")
            primitive.content.also {
                if (!isValidBehaviorOption(it)) throw AgentContractException("Invalid behavior option")
            }
        }
        if (options.distinct().size != options.size ||
            options.toSet() != GerinAccountContract.BEHAVIOR_OPTIONS.toSet() ||
            behavior !in options
        ) {
            throw AgentContractException("Invalid behavior options")
        }
        return AccountBehavior(behavior, version, options)
    }

    /** PUT /account/agent-profile ack: a JSON object, nothing else required. */
    fun parseMutationAck(body: String) {
        objectBody(body)
    }

    // ---------- GET /account/dreams ----------

    fun parseDreamsList(body: String): AccountDreamsList {
        val root = objectBody(body)
        return AccountDreamsList(
            available = root.requiredBool("available"),
            files = root.dreamFiles(required = true),
        )
    }

    private fun JsonObject.dreamFiles(required: Boolean): List<AccountDreamFile> {
        val array = array("files") ?: if (required) {
            throw AgentContractException("files is missing")
        } else {
            return emptyList()
        }
        if (array.size > MAX_DREAM_FILES) throw AgentContractException("Too many dream files")
        val files = array.map { element ->
            val obj = element.asObject("dream file")
            val name = obj.requiredString("name", 64)
            if (!isValidDreamFileName(name)) throw AgentContractException("Invalid dream file name")
            AccountDreamFile(
                name = name,
                sizeBytes = obj.requiredNonNegativeLong("size"),
            )
        }
        if (files.map { it.name }.distinct().size != files.size) {
            throw AgentContractException("Duplicate dream file name")
        }
        return files
    }

    /**
     * GET /account/dreams?file=<name>. Accepts a JSON object with a content
     * string (a name echo must match) or a raw text body that does not look
     * like JSON. Malformed JSON object responses fail closed.
     */
    fun parseDreamFile(body: String, expectedName: String): AccountDreamFileContent {
        val trimmed = body.trimStart()
        if (!trimmed.startsWith("{")) {
            if (body.length > MAX_TEXT_CHARS) throw AgentContractException("Dream file is too large")
            return AccountDreamFileContent(name = expectedName, content = body)
        }
        val root = objectBody(body)
        val echoedName = root.optionalString("name", 64)
            ?: root.optionalString("nazev", 64)
        if (echoedName != null && echoedName != expectedName) {
            throw AgentContractException("Dream file name mismatch")
        }
        val content = root.optionalString("content", MAX_TEXT_CHARS)
            ?: root.optionalString("obsah", MAX_TEXT_CHARS)
            ?: root.optionalString("text", MAX_TEXT_CHARS)
            ?: throw AgentContractException("Dream file content is missing")
        return AccountDreamFileContent(
            name = expectedName,
            content = content,
            files = root.dreamFiles(required = false),
        )
    }

    // ---------- GET /account/timezone ----------

    fun parseTimeZone(body: String): AccountTimeZone {
        val root = objectBody(body)
        val element = root["timeZone"]
            ?: throw AgentContractException("timeZone is missing")
        if (element == JsonNull) return AccountTimeZone(null)
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("timeZone must be a string or null")
        if (!primitive.isString) throw AgentContractException("timeZone must be a string or null")
        val value = primitive.content
        if (!isValidIanaTimeZone(value)) throw AgentContractException("Invalid timeZone")
        return AccountTimeZone(value)
    }

    // ---------- request bodies ----------

    fun connectorConnectBody(provider: String, credentials: Map<String, String>): String =
        JsonObject(
            mapOf(
                "provider" to JsonPrimitive(provider),
                "credentials" to JsonObject(credentials.mapValues { JsonPrimitive(it.value) }),
            ),
        ).toString()

    fun calendarConnectBody(icsUrl: String, timeZone: String): String =
        JsonObject(
            mapOf(
                "icsUrl" to JsonPrimitive(icsUrl),
                "timeZone" to JsonPrimitive(timeZone),
            ),
        ).toString()

    fun gmailConnectBody(address: String, appPassword: String, label: String?): String {
        val fields = mutableMapOf<String, JsonElement>(
            "address" to JsonPrimitive(address),
            "appPassword" to JsonPrimitive(appPassword),
        )
        if (label != null) fields["label"] = JsonPrimitive(label)
        return JsonObject(fields).toString()
    }

    fun scheduleActionBody(action: String, id: String): String =
        JsonObject(
            mapOf(
                "action" to JsonPrimitive(action),
                "id" to JsonPrimitive(id),
            ),
        ).toString()

    fun watchCreateBody(
        url: String,
        title: String?,
        mode: String,
        expression: String?,
        intervalMinutes: Int,
    ): String {
        val fields = mutableMapOf<String, JsonElement>(
            "url" to JsonPrimitive(url),
            "mode" to JsonPrimitive(mode),
            "intervalMinutes" to JsonPrimitive(intervalMinutes),
        )
        if (title != null) fields["title"] = JsonPrimitive(title)
        if (expression != null) fields["expression"] = JsonPrimitive(expression)
        return JsonObject(fields).toString()
    }

    fun watchPatchBody(active: Boolean): String =
        JsonObject(mapOf("active" to JsonPrimitive(active))).toString()

    fun agentProfileBody(update: AccountAgentProfileUpdate): String {
        val heartbeat = mutableMapOf<String, JsonElement>(
            "enabled" to JsonPrimitive(update.heartbeat.enabled),
        )
        update.heartbeat.intervalMinutes?.let { heartbeat["intervalMinutes"] = JsonPrimitive(it) }
        update.heartbeat.prompt?.let { heartbeat["prompt"] = JsonPrimitive(it) }
        update.heartbeat.conversationId?.let { heartbeat["conversationId"] = JsonPrimitive(it) }
        return JsonObject(
            mapOf(
                "name" to JsonPrimitive(update.name),
                "instructions" to JsonPrimitive(update.instructions),
                "behavior" to JsonPrimitive(update.behavior),
                "heartbeat" to JsonObject(heartbeat),
            ),
        ).toString()
    }

    fun calendarEventBody(input: AccountCalendarEventInput, revision: Long? = null): String {
        require(isValidCalendarEventInput(input)) { "Invalid calendar event" }
        require(revision == null || revision > 0L) { "Invalid calendar event revision" }
        val fields = mutableMapOf<String, JsonElement>(
            "title" to JsonPrimitive(input.title.trim()),
            "date" to JsonPrimitive(input.date),
            "endDate" to JsonPrimitive(input.endDate ?: input.date),
            "time" to (input.time?.let { JsonPrimitive(it) } ?: JsonNull),
            "endTime" to (input.endTime?.let { JsonPrimitive(it) } ?: JsonNull),
            "allDay" to JsonPrimitive(input.time == null),
            "timeZone" to JsonPrimitive(input.timeZone),
            "notes" to (input.notes?.let { JsonPrimitive(it) } ?: JsonNull),
            "done" to JsonPrimitive(input.done),
        )
        if (revision != null) fields["revision"] = JsonPrimitive(revision)
        return JsonObject(fields).toString()
    }

    fun behaviorBody(behavior: String, version: String): String {
        require(isValidBehaviorOption(behavior)) { "Invalid behavior" }
        require(isValidBehaviorVersion(version)) { "Invalid behavior version" }
        return JsonObject(
            mapOf(
                "behavior" to JsonPrimitive(behavior),
                "version" to JsonPrimitive(version),
            ),
        ).toString()
    }

    fun timeZoneBody(timeZone: String?): String =
        JsonObject(
            mapOf("timeZone" to (timeZone?.let { JsonPrimitive(it) } ?: JsonNull)),
        ).toString()

    // ---------- strict helpers ----------

    private fun objectBody(body: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON")
        }
        return element as? JsonObject ?: throw AgentContractException("Expected a JSON object")
    }

    private fun JsonElement.asObject(what: String): JsonObject =
        this as? JsonObject ?: throw AgentContractException("Invalid $what")

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.optionalObject(key: String): JsonObject? {
        val element = this[key] ?: return null
        if (element == JsonNull) return null
        return element as? JsonObject
            ?: throw AgentContractException("$key must be an object or null")
    }

    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.arrayAny(vararg keys: String): JsonArray? {
        keys.forEach { key ->
            val element = this[key] ?: return@forEach
            return element as? JsonArray
                ?: throw AgentContractException("$key must be an array")
        }
        return null
    }

    private fun JsonObject.requiredString(key: String, maxChars: Int): String {
        val primitive = this[key] as? JsonPrimitive
            ?: throw AgentContractException("$key is missing")
        if (!primitive.isString) throw AgentContractException("$key must be a string")
        val value = primitive.content
        if (value.isEmpty() || value.length > maxChars || value.any { it.isISOControl() }) {
            throw AgentContractException("Invalid $key")
        }
        return value
    }

    private fun JsonObject.optionalString(key: String, maxChars: Int): String? {
        val element = this[key] ?: return null
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("$key must be a string or null")
        if (!primitive.isString) throw AgentContractException("$key must be a string or null")
        val value = primitive.content
        if (value.length > maxChars || value.any { it.isISOControl() }) {
            throw AgentContractException("Invalid $key")
        }
        return value
    }

    private fun JsonObject.requiredBool(key: String): Boolean {
        val primitive = this[key] as? JsonPrimitive
            ?: throw AgentContractException("$key is missing")
        return runCatching { primitive.content.toBooleanStrict() }.getOrElse {
            throw AgentContractException("$key must be a boolean")
        }
    }

    private fun JsonObject.optionalBool(key: String): Boolean? {
        val element = this[key] ?: return null
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("$key must be a boolean")
        return runCatching { primitive.content.toBooleanStrict() }.getOrElse {
            throw AgentContractException("$key must be a boolean")
        }
    }

    private fun JsonObject.requiredNonNegativeLong(key: String): Long {
        val value = optionalLong(key) ?: throw AgentContractException("$key is missing")
        if (value < 0L) throw AgentContractException("Invalid $key")
        return value
    }

    private fun JsonObject.optionalNonNegativeLong(key: String): Long? {
        val value = optionalLong(key) ?: return null
        if (value < 0L) throw AgentContractException("Invalid $key")
        return value
    }

    private fun JsonObject.optionalLong(key: String): Long? {
        val element = this[key] ?: return null
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("$key must be a number")
        return primitive.content.toLongOrNull()
            ?: throw AgentContractException("$key must be a number")
    }

    private fun JsonObject.optionalDouble(key: String): Double? {
        val element = this[key] ?: return null
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("$key must be a number")
        return primitive.content.toDoubleOrNull()
            ?: throw AgentContractException("$key must be a number")
    }

    private fun JsonObject.optionalTimestamp(key: String): Long? {
        val element = this[key] ?: return null
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("$key must be a timestamp")
        // The live connections fixture uses empty strings for "never".
        if (primitive.content.isBlank()) return null
        val epoch = runCatching { parseAgentTimestamp(primitive.content) }.getOrElse {
            throw AgentContractException("Invalid $key timestamp")
        }
        if (epoch < 0L) throw AgentContractException("Invalid $key timestamp")
        return epoch
    }

    /** soul/memory appear either as a text document or as a boolean flag. */
    private fun JsonObject.nullableTextOrFlag(key: String): Pair<String?, Boolean> {
        val element = this[key] ?: return null to false
        if (element == JsonNull) return null to false
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("$key must be a string, boolean or null")
        if (primitive.isString) {
            val value = primitive.content
            if (value.length > MAX_TEXT_CHARS) throw AgentContractException("Invalid $key")
            return value to true
        }
        val flag = runCatching { primitive.content.toBooleanStrict() }.getOrElse {
            throw AgentContractException("$key must be a string, boolean or null")
        }
        return null to flag
    }
}

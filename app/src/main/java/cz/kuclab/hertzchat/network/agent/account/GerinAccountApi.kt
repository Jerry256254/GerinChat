package cz.kuclab.hertzchat.network.agent.account

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentHandover
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.GerinHandoverJson
import cz.kuclab.hertzchat.network.agent.features.GerinVaultContract
import cz.kuclab.hertzchat.network.agent.features.defaultFeatureHttpClient
import cz.kuclab.hertzchat.network.agent.features.executeFeatureBinary
import cz.kuclab.hertzchat.network.agent.features.executeFeatureJson
import cz.kuclab.hertzchat.network.agent.features.jsonRequestBody
import javax.inject.Inject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Native client for the live Durry account contract under
 * https://heygerin.com/app/api/agent/channel/v1/account.
 *
 * Bearer tokens and the X-Gerin-Vault-Token stay in headers, never in query
 * parameters; redirects are disabled by the shared feature client. Connector
 * credentials, calendar ICS URLs and Gmail app passwords exist only as
 * transient request bodies and are never logged. Every identifier, path, URL
 * and input size is validated before the transport (defense in depth behind
 * the repository) and every response identity is checked by
 * [GerinAccountJson].
 */
class GerinAccountApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    @Inject constructor() : this(
        GerinAgentContract.BASE_URL + GerinAgentContract.CHANNEL_BASE_PATH,
        defaultFeatureHttpClient(),
    )

    init {
        require(this.baseUrl.startsWith("https://")) { "Account API requires HTTPS" }
    }

    companion object {
        fun production(): GerinAccountApi = GerinAccountApi(
            GerinAgentContract.BASE_URL + GerinAgentContract.CHANNEL_BASE_PATH,
            defaultFeatureHttpClient(),
        )
    }

    // ---------- read endpoints (gerin.agent.read) ----------

    /** GET /account/usage -> 200. */
    suspend fun getUsage(accessToken: String): AccountUsage {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.USAGE_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get usage expected HTTP 200")
        return GerinAccountJson.parseUsage(response.body)
    }

    /** GET /account/connectors -> 200. Never returns secrets; the parser rejects any. */
    suspend fun getConnectors(accessToken: String): List<AccountConnectorProvider> {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.CONNECTORS_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get connectors expected HTTP 200")
        return GerinAccountJson.parseConnectors(response.body)
    }

    /** GET /account/connections -> 200. */
    suspend fun getConnections(accessToken: String): AccountConnections {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.CONNECTIONS_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get connections expected HTTP 200")
        return GerinAccountJson.parseConnections(response.body)
    }

    /** GET /account/calendar?from=YYYY-MM-DD&to=YYYY-MM-DD. */
    suspend fun getCalendarEvents(
        accessToken: String,
        from: String,
        to: String,
        limit: Int = GerinAccountContract.CALENDAR_PAGE_SIZE,
        offset: Int = 0,
        includeDeleted: Boolean = false,
    ): AccountCalendarEventPage {
        require(isValidCalendarDate(from) && isValidCalendarDate(to) && from <= to) { "Invalid calendar range" }
        require(limit in 1..GerinAccountContract.MAX_CALENDAR_EVENTS && offset >= 0) { "Invalid calendar pagination" }
        val query = mutableMapOf(
            "from" to from,
            "to" to to,
            "limit" to limit.toString(),
            "offset" to offset.toString(),
        )
        if (includeDeleted) query["includeDeleted"] = "1"
        val response = executeFeatureJson(
            client,
            authorizedGet(GerinAccountContract.CALENDAR_EVENTS_PATH, accessToken, query),
        )
        if (response.code != 200) throw AgentContractException("Get calendar expected HTTP 200")
        return GerinAccountJson.parseCalendarEvents(response.body)
    }

    /** GET /account/calendar/<id>. */
    suspend fun getCalendarEvent(accessToken: String, id: String): AccountCalendarEvent {
        require(isValidCalendarEventId(id)) { "Invalid calendar event id" }
        val response = executeFeatureJson(
            client,
            authorizedGet(GerinAccountContract.CALENDAR_EVENTS_PATH + "/" + id, accessToken),
        )
        if (response.code != 200) throw AgentContractException("Get calendar event expected HTTP 200")
        return GerinAccountJson.parseCalendarEventMutation(response.body, id)
    }

    /** GET /account/schedules -> 200. */
    suspend fun getSchedules(accessToken: String): List<AccountScheduleTask> {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.SCHEDULES_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get schedules expected HTTP 200")
        return GerinAccountJson.parseSchedules(response.body)
    }

    /** GET /account/watches -> 200. */
    suspend fun getWatches(accessToken: String): List<AccountWatch> {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.WATCHES_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get watches expected HTTP 200")
        return GerinAccountJson.parseWatches(response.body)
    }

    /** GET /account/brain (?node=<id>) -> 200 list or detail. Read-only. */
    suspend fun getBrainList(accessToken: String): AccountBrainList {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.BRAIN_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get brain expected HTTP 200")
        return GerinAccountJson.parseBrainList(response.body)
    }

    /** GET /account/brain?node=<id> -> 200 detail. Read-only. */
    suspend fun getBrainNode(accessToken: String, nodeId: String): AccountBrainNodeDetail {
        require(isValidBrainNodePath(nodeId)) { "Invalid brain node id" }
        val response = executeFeatureJson(
            client,
            authorizedGet(GerinAccountContract.BRAIN_PATH, accessToken, mapOf("node" to nodeId)),
        )
        if (response.code != 200) throw AgentContractException("Get brain node expected HTTP 200")
        return GerinAccountJson.parseBrainNode(response.body, nodeId)
    }

    /** GET /account/skills -> 200 list. Read-only. */
    suspend fun getSkillsList(accessToken: String): AccountSkillsList {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.SKILLS_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get skills expected HTTP 200")
        return GerinAccountJson.parseSkillsList(response.body)
    }

    /** GET /account/skills?path=<path> -> 200 detail. Read-only. */
    suspend fun getSkillDetail(accessToken: String, path: String): AccountSkillDetail {
        require(isValidAccountSkillPath(path)) { "Invalid skill path" }
        val response = executeFeatureJson(
            client,
            authorizedGet(GerinAccountContract.SKILLS_PATH, accessToken, mapOf("path" to path)),
        )
        if (response.code != 200) throw AgentContractException("Get skill detail expected HTTP 200")
        return GerinAccountJson.parseSkillDetail(response.body, path)
    }

    /** GET /account/agent-documents -> 200. */
    suspend fun getAgentDocuments(accessToken: String): AccountAgentDocuments {
        val response = executeFeatureJson(
            client,
            authorizedGet(GerinAccountContract.AGENT_DOCUMENTS_PATH, accessToken),
        )
        if (response.code != 200) throw AgentContractException("Get agent documents expected HTTP 200")
        return GerinAccountJson.parseAgentDocuments(response.body)
    }

    /** GET /account/behavior -> 200. */
    suspend fun getBehavior(accessToken: String): AccountBehavior {
        val response = executeFeatureJson(
            client,
            authorizedGet(GerinAccountContract.BEHAVIOR_PATH, accessToken),
        )
        if (response.code != 200) throw AgentContractException("Get behavior expected HTTP 200")
        return GerinAccountJson.parseBehavior(response.body)
    }

    /** GET /account/dreams -> 200 list. Read-only. */
    suspend fun getDreamsList(accessToken: String): AccountDreamsList {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.DREAMS_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get dreams expected HTTP 200")
        return GerinAccountJson.parseDreamsList(response.body)
    }

    /** GET /account/dreams?file=<name> -> 200 content. Read-only. */
    suspend fun getDreamFile(accessToken: String, name: String): AccountDreamFileContent {
        require(isValidDreamFileName(name)) { "Invalid dream file name" }
        val response = executeFeatureJson(
            client,
            authorizedGet(GerinAccountContract.DREAMS_PATH, accessToken, mapOf("file" to name)),
        )
        if (response.code != 200) throw AgentContractException("Get dream file expected HTTP 200")
        return GerinAccountJson.parseDreamFile(response.body, name)
    }

    /** GET /account/timezone -> 200 {timeZone}. */
    suspend fun getTimeZone(accessToken: String): AccountTimeZone {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.TIMEZONE_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get timezone expected HTTP 200")
        return GerinAccountJson.parseTimeZone(response.body)
    }

    // ---------- secret mutations (write + vault scope; legacy header optional) ----------

    /** POST /account/connectors {provider,credentials}. Requires write+vault scope. */
    suspend fun connectConnector(
        accessToken: String,
        vaultToken: String? = null,
        provider: String,
        credentials: Map<String, String>,
    ) {
        require(isValidConnectorProviderId(provider)) { "Invalid connector provider" }
        require(areValidConnectorCredentials(credentials)) { "Invalid connector credentials" }
        val request = authorized(GerinAccountContract.CONNECTORS_PATH, accessToken, vaultToken)
            .post(GerinAccountJson.connectorConnectBody(provider, credentials).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    /** DELETE /account/connectors?provider=<id>. Requires write+vault scope. */
    suspend fun disconnectConnector(accessToken: String, vaultToken: String? = null, provider: String) {
        require(isValidConnectorProviderId(provider)) { "Invalid connector provider" }
        val request = authorized(
            GerinAccountContract.CONNECTORS_PATH,
            accessToken,
            vaultToken,
            mapOf("provider" to provider),
        ).delete().build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    /** POST /account/connections/calendar {icsUrl,timeZone}. Requires write+vault scope. */
    suspend fun connectCalendar(
        accessToken: String,
        vaultToken: String? = null,
        icsUrl: String,
        timeZone: String,
    ) {
        require(isValidCalendarIcsUrl(icsUrl)) { "Invalid calendar ICS url" }
        require(isValidIanaTimeZone(timeZone)) { "Invalid calendar timezone" }
        val request = authorized(GerinAccountContract.CALENDAR_PATH, accessToken, vaultToken)
            .post(GerinAccountJson.calendarConnectBody(icsUrl, timeZone).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    /** DELETE /account/connections/calendar. Requires write+vault scope. */
    suspend fun disconnectCalendar(accessToken: String, vaultToken: String? = null) {
        val request = authorized(GerinAccountContract.CALENDAR_PATH, accessToken, vaultToken)
            .delete()
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    /** POST /account/connections/gmail {address,appPassword,label}. Requires write+vault scope. */
    suspend fun connectGmail(
        accessToken: String,
        vaultToken: String? = null,
        address: String,
        appPassword: String,
        label: String?,
    ) {
        require(isValidGmailAddress(address)) { "Invalid gmail address" }
        require(isValidGmailAppPassword(appPassword)) { "Invalid gmail app password" }
        require(label == null || label.length <= GerinAccountContract.MAX_GMAIL_LABEL_CHARS) {
            "Invalid gmail label"
        }
        val request = authorized(GerinAccountContract.GMAIL_PATH, accessToken, vaultToken)
            .post(GerinAccountJson.gmailConnectBody(address, appPassword, label).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    /** DELETE /account/connections/gmail?address=<address>. Requires write+vault scope. */
    suspend fun disconnectGmail(accessToken: String, vaultToken: String? = null, address: String) {
        require(isValidGmailAddress(address)) { "Invalid gmail address" }
        val request = authorized(
            GerinAccountContract.GMAIL_PATH,
            accessToken,
            vaultToken,
            mapOf("address" to address),
        ).delete().build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    // ---------- write mutations (gerin.agent.write) ----------

    /** POST /account/connections/calendar/sync with write+vault scope. */
    suspend fun syncCalendar(accessToken: String, vaultToken: String? = null) {
        val request = authorized(GerinAccountContract.CALENDAR_SYNC_PATH, accessToken, vaultToken)
            .post("{}".jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    /** POST /account/calendar -> 201 {event}. */
    suspend fun createCalendarEvent(accessToken: String, input: AccountCalendarEventInput): AccountCalendarEvent {
        require(isValidCalendarEventInput(input)) { "Invalid calendar event" }
        val request = authorized(GerinAccountContract.CALENDAR_EVENTS_PATH, accessToken)
            .post(GerinAccountJson.calendarEventBody(input).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request)
        if (response.code != 201) throw AgentContractException("Create calendar event expected HTTP 201")
        return GerinAccountJson.parseCalendarEventMutation(response.body)
    }

    /** PATCH /account/calendar/<id> with revision; conflicts map to 409. */
    suspend fun updateCalendarEvent(
        accessToken: String,
        id: String,
        revision: Long,
        input: AccountCalendarEventInput,
    ): AccountCalendarEvent {
        require(isValidCalendarEventId(id) && revision > 0L) { "Invalid calendar event identity" }
        require(isValidCalendarEventInput(input)) { "Invalid calendar event" }
        val request = authorized(GerinAccountContract.CALENDAR_EVENTS_PATH + "/" + id, accessToken)
            .patch(GerinAccountJson.calendarEventBody(input, revision).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request)
        if (response.code != 200) throw AgentContractException("Update calendar event expected HTTP 200")
        return GerinAccountJson.parseCalendarEventMutation(response.body, id)
    }

    /** DELETE /account/calendar/<id>?revision=N (soft tombstone). */
    suspend fun deleteCalendarEvent(accessToken: String, id: String, revision: Long) {
        require(isValidCalendarEventId(id) && revision > 0L) { "Invalid calendar event identity" }
        val request = authorized(
            GerinAccountContract.CALENDAR_EVENTS_PATH + "/" + id,
            accessToken,
            query = mapOf("revision" to revision.toString()),
        ).delete().build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseCalendarDeleteAck(response.body, id)
    }

    /** POST /account/schedules {action,id}. Resume may answer 402 E_SUBSCRIPTION. */
    suspend fun scheduleAction(accessToken: String, action: String, id: String) {
        require(isValidScheduleAction(action)) { "Invalid schedule action" }
        require(isValidScheduleTaskId(id)) { "Invalid schedule task id" }
        val request = authorized(GerinAccountContract.SCHEDULES_PATH, accessToken)
            .post(GerinAccountJson.scheduleActionBody(action, id).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) {
            GerinAccountJson.parseScheduleActionAck(response.body, id, action)
        }
    }

    /** POST /account/watches {url,title,mode,expression,intervalMinutes}. */
    suspend fun createWatch(
        accessToken: String,
        url: String,
        title: String?,
        mode: String,
        expression: String?,
        intervalMinutes: Int,
    ): String? {
        require(isValidPublicWatchUrl(url)) { "Invalid watch url" }
        require(isValidWatchMode(mode)) { "Invalid watch mode" }
        require(isValidWatchInterval(intervalMinutes)) { "Invalid watch interval" }
        require(title == null || title.length <= GerinAccountContract.MAX_WATCH_TITLE_CHARS) {
            "Invalid watch title"
        }
        require(expression == null || expression.length <= GerinAccountContract.MAX_WATCH_EXPRESSION_CHARS) {
            "Invalid watch expression"
        }
        val request = authorized(GerinAccountContract.WATCHES_PATH, accessToken)
            .post(GerinAccountJson.watchCreateBody(url, title, mode, expression, intervalMinutes).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        return if (response.body.isBlank()) {
            null
        } else {
            GerinAccountJson.parseWatchMutationAck(response.body, expectedId = null)
        }
    }

    /** PATCH /account/watches/<id> {active}. */
    suspend fun setWatchActive(accessToken: String, id: String, active: Boolean) {
        require(isValidAccountId(id)) { "Invalid watch id" }
        val request = authorized(GerinAccountContract.WATCHES_PATH + "/" + id, accessToken)
            .patch(GerinAccountJson.watchPatchBody(active).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) {
            GerinAccountJson.parseWatchMutationAck(response.body, expectedId = id)
        }
    }

    /** DELETE /account/watches/<id>. */
    suspend fun deleteWatch(accessToken: String, id: String) {
        require(isValidAccountId(id)) { "Invalid watch id" }
        val request = authorized(GerinAccountContract.WATCHES_PATH + "/" + id, accessToken)
            .delete()
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) {
            GerinAccountJson.parseWatchMutationAck(response.body, expectedId = id)
        }
    }

    /** PUT /account/agent-profile {name,instructions,behavior,heartbeat}. */
    suspend fun putAgentProfile(accessToken: String, update: AccountAgentProfileUpdate) {
        require(isValidAgentProfileUpdate(update)) { "Invalid agent profile" }
        val request = authorized(GerinAccountContract.AGENT_PROFILE_PATH, accessToken)
            .put(GerinAccountJson.agentProfileBody(update).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    /** PATCH /account/behavior {behavior,version}; stale versions map to 409. */
    suspend fun patchBehavior(accessToken: String, behavior: String, version: String): AccountBehavior {
        require(isValidBehaviorOption(behavior)) { "Invalid behavior" }
        require(isValidBehaviorVersion(version)) { "Invalid behavior version" }
        val request = authorized(GerinAccountContract.BEHAVIOR_PATH, accessToken)
            .patch(GerinAccountJson.behaviorBody(behavior, version).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request)
        if (response.code != 200) throw AgentContractException("Patch behavior expected HTTP 200")
        return GerinAccountJson.parseBehavior(response.body)
    }

    /** PUT /account/timezone {timeZone}. Null restores the server default. */
    suspend fun putTimeZone(accessToken: String, timeZone: String?) {
        require(timeZone == null || isValidIanaTimeZone(timeZone)) { "Invalid timezone" }
        val request = authorized(GerinAccountContract.TIMEZONE_PATH, accessToken)
            .put(GerinAccountJson.timeZoneBody(timeZone).jsonRequestBody())
            .build()
        val response = executeFeatureJson(client, request, allowEmpty = true)
        if (response.body.isNotBlank()) GerinAccountJson.parseMutationAck(response.body)
    }

    /** GET /account/todos -> 200. Read-only; requires gerin.agent.read. */
    suspend fun getTodos(accessToken: String): AccountTodos {
        val response = executeFeatureJson(client, authorizedGet(GerinAccountContract.TODOS_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get todos expected HTTP 200")
        return GerinTodosJson.parseTodos(response.body)
    }

    /** GET /account/browser/handover -> {handover} or {handover:null}. */
    suspend fun getBrowserHandover(accessToken: String): AgentHandover? {
        val response = executeFeatureJson(
            client,
            authorizedGet(GerinAccountContract.BROWSER_HANDOVER_PATH, accessToken),
            allowEmpty = true,
        )
        if (response.body.isBlank()) return null
        return GerinHandoverJson.parseHandoverResponse(response.body)
    }

    /** GET /account/browser?session=... returns a JPEG frame, or 204 when no browser is open. */
    suspend fun getBrowserPreview(accessToken: String, session: String): ByteArray? {
        require(GerinHandoverJson.isValidHandoverSession(session)) { "Invalid browser session" }
        val request = authorized(
            GerinAccountContract.BROWSER_PATH,
            accessToken,
            query = mapOf("session" to session),
        ).header("Accept", "image/jpeg").get().build()
        val response = executeFeatureBinary(client, request, GerinAccountContract.MAX_BROWSER_PREVIEW_BYTES)
        if (response.code == 204 || response.body.isEmpty()) return null
        if (response.body.firstOrNull() == '{'.code.toByte()) {
            return GerinBrowserJson.parseJpegFromJson(response.body.toString(Charsets.UTF_8))
        }
        return response.body
    }

    /** GET /account/browser?session=...&status=1 */
    suspend fun getBrowserStatus(accessToken: String, session: String): AccountBrowserStatus {
        require(GerinHandoverJson.isValidHandoverSession(session)) { "Invalid browser session" }
        val response = executeFeatureJson(
            client,
            authorizedGet(
                GerinAccountContract.BROWSER_PATH,
                accessToken,
                query = mapOf("session" to session, "status" to "1"),
            ),
        )
        return GerinBrowserJson.parseStatus(response.body)
    }

    /** GET /account/browser?session=...&tabs=1 */
    suspend fun getBrowserTabs(accessToken: String, session: String): AccountBrowserTabs {
        require(GerinHandoverJson.isValidHandoverSession(session)) { "Invalid browser session" }
        val response = executeFeatureJson(
            client,
            authorizedGet(
                GerinAccountContract.BROWSER_PATH,
                accessToken,
                query = mapOf("session" to session, "tabs" to "1"),
            ),
        )
        return GerinBrowserJson.parseTabs(response.body)
    }

    /** POST /account/browser/input. Requires gerin.agent.write. */
    suspend fun postBrowserInput(accessToken: String, body: String) {
        val request = authorized(GerinAccountContract.BROWSER_INPUT_PATH, accessToken)
            .post(body.jsonRequestBody())
            .build()
        executeFeatureJson(client, request, allowEmpty = true)
    }

    /** POST /account/browser/handover {request, action: done|cancel}. */
    suspend fun postBrowserHandover(accessToken: String, requestId: String, action: String) {
        require(GerinHandoverJson.isValidHandoverId(requestId)) { "Invalid handover id" }
        require(action == "done" || action == "cancel") { "Invalid handover action" }
        val request = authorized(GerinAccountContract.BROWSER_HANDOVER_PATH, accessToken)
            .post(GerinBrowserJson.handoverBody(requestId, action).jsonRequestBody())
            .build()
        executeFeatureJson(client, request, allowEmpty = true)
    }

    /** POST /account/browser {action, index, session}. */
    suspend fun postBrowserTab(accessToken: String, action: String, index: Int, session: String) {
        require(action == "select_tab" || action == "close_tab") { "Invalid tab action" }
        require(index >= 0) { "Invalid tab index" }
        require(GerinHandoverJson.isValidHandoverSession(session)) { "Invalid browser session" }
        val request = authorized(GerinAccountContract.BROWSER_PATH, accessToken)
            .post(GerinBrowserJson.tabBody(action, index, session).jsonRequestBody())
            .build()
        executeFeatureJson(client, request, allowEmpty = true)
    }

    // ---------- request plumbing ----------

    private fun authorizedGet(
        path: String,
        accessToken: String,
        query: Map<String, String> = emptyMap(),
    ): Request = authorized(path, accessToken, vaultToken = null, query = query).get().build()

    private fun authorized(
        path: String,
        accessToken: String,
        vaultToken: String? = null,
        query: Map<String, String> = emptyMap(),
    ): Request.Builder {
        val url = (baseUrl + path).toHttpUrl().newBuilder().apply {
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        return Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
            .apply {
                if (!vaultToken.isNullOrEmpty()) header(GerinVaultContract.TOKEN_HEADER, vaultToken)
            }
    }
}

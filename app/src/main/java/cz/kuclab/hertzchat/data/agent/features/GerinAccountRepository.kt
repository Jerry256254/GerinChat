package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.account.AccountAgentDocuments
import cz.kuclab.hertzchat.network.agent.account.AccountAgentProfileUpdate
import cz.kuclab.hertzchat.network.agent.account.AccountBehavior
import cz.kuclab.hertzchat.network.agent.account.AccountBrainList
import cz.kuclab.hertzchat.network.agent.account.AccountBrainNodeDetail
import cz.kuclab.hertzchat.network.agent.account.AccountCalendarEvent
import cz.kuclab.hertzchat.network.agent.account.AccountCalendarEventInput
import cz.kuclab.hertzchat.network.agent.account.AccountCalendarEventPage
import cz.kuclab.hertzchat.network.agent.account.AccountConnections
import cz.kuclab.hertzchat.network.agent.account.AccountConnectorProvider
import cz.kuclab.hertzchat.network.agent.account.AccountDreamFileContent
import cz.kuclab.hertzchat.network.agent.account.AccountDreamsList
import cz.kuclab.hertzchat.network.agent.account.AccountScheduleTask
import cz.kuclab.hertzchat.network.agent.account.AccountSkillDetail
import cz.kuclab.hertzchat.network.agent.account.AccountSkillsList
import cz.kuclab.hertzchat.network.agent.account.AccountTimeZone
import cz.kuclab.hertzchat.network.agent.account.AccountTodos
import cz.kuclab.hertzchat.network.agent.account.AccountUsage
import cz.kuclab.hertzchat.network.agent.account.AccountWatch
import cz.kuclab.hertzchat.network.agent.account.GerinAccountApi
import cz.kuclab.hertzchat.network.agent.account.GerinAccountContract
import cz.kuclab.hertzchat.network.agent.account.areValidConnectorCredentials
import cz.kuclab.hertzchat.network.agent.account.isValidAccountId
import cz.kuclab.hertzchat.network.agent.account.isValidBehaviorOption
import cz.kuclab.hertzchat.network.agent.account.isValidBehaviorVersion
import cz.kuclab.hertzchat.network.agent.account.isValidBrainNodePath
import cz.kuclab.hertzchat.network.agent.account.isValidAccountSkillPath
import cz.kuclab.hertzchat.network.agent.account.isValidAgentProfileUpdate
import cz.kuclab.hertzchat.network.agent.account.isValidCalendarDate
import cz.kuclab.hertzchat.network.agent.account.isValidCalendarEventId
import cz.kuclab.hertzchat.network.agent.account.isValidCalendarEventInput
import cz.kuclab.hertzchat.network.agent.account.isValidCalendarIcsUrl
import cz.kuclab.hertzchat.network.agent.account.isValidConnectorProviderId
import cz.kuclab.hertzchat.network.agent.account.isValidDreamFileName
import cz.kuclab.hertzchat.network.agent.account.isValidGmailAddress
import cz.kuclab.hertzchat.network.agent.account.isValidGmailAppPassword
import cz.kuclab.hertzchat.network.agent.account.isValidIanaTimeZone
import cz.kuclab.hertzchat.network.agent.account.isValidPublicWatchUrl
import cz.kuclab.hertzchat.network.agent.account.isValidScheduleAction
import cz.kuclab.hertzchat.network.agent.account.isValidScheduleTaskId
import cz.kuclab.hertzchat.network.agent.account.isValidWatchInterval
import cz.kuclab.hertzchat.network.agent.account.isValidWatchMode
import cz.kuclab.hertzchat.network.agent.features.AgentScopeException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val MAX_CALENDAR_EVENTS_PER_RANGE = 10_000

private data class SectionRequest(
    val resetGeneration: Long,
    val requestGeneration: Long,
)

private data class MutationOutcome(
    val success: Boolean,
    val errorCode: String? = null,
    val resetGeneration: Long,
    val stateCurrent: Boolean,
)

private class SupersededRequestException : CancellationException("Superseded account request")

/** Immutable snapshot of one account section for the native profile UI. */
data class GerinAccountSectionState<out T>(
    val data: T? = null,
    val busy: Boolean = false,
    val errorCode: String? = null,
)

/**
 * Account API backend for the native profile UI (usage, connectors,
 * connections, schedules, watches, brain, skills, agent documents, dreams,
 * timezone). Every section keeps its own immutable state so network errors
 * stay isolated from chat state and from each other. Read endpoints require
 * gerin.agent.read, mutations gerin.agent.write; connector/calendar/gmail
 * secret mutations additionally require the paired gerin.agent.vault scope.
 *
 * All identifiers, paths, URLs and input sizes are validated fail-closed
 * before the transport; response identities are verified by the JSON layer.
 */
@Singleton
class GerinAccountRepository internal constructor(
    private val sessionAccess: GerinFeatureSessionAccess,
    private val api: GerinAccountApi,
) {
    @Inject
    constructor(
        agentRepository: GerinAgentRepository,
        api: GerinAccountApi,
    ) : this(
        sessionAccess = agentRepository.asFeatureSessionAccess(),
        api = api,
    )

    private val generation = AtomicLong(0L)
    private val requestGenerations = ConcurrentHashMap<MutableStateFlow<*>, AtomicLong>()
    private val stateLock = Any()

    private fun nextRequest(state: MutableStateFlow<*>): Long = synchronized(stateLock) {
        requestGenerations.computeIfAbsent(state) { AtomicLong(0L) }.incrementAndGet()
    }

    private fun ensureResetGeneration(expectedResetGeneration: Long?) {
        if (expectedResetGeneration != null && expectedResetGeneration != generation.get()) {
            throw SupersededRequestException()
        }
    }

    private fun <T> beginRequest(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        expectedResetGeneration: Long? = null,
        quietIfCached: Boolean = false,
    ): SectionRequest = synchronized(stateLock) {
        ensureResetGeneration(expectedResetGeneration)
        val currentResetGeneration = generation.get()
        val request = SectionRequest(currentResetGeneration, nextRequest(state))
        // A refresh of data already on screen stays quiet, so opening a section
        // is not the moment the loading state appears.
        val busy = !quietIfCached || state.value.data == null
        state.update { it.copy(busy = busy, errorCode = null) }
        request
    }

    private fun isCurrentRequest(state: MutableStateFlow<*>, request: SectionRequest): Boolean =
        synchronized(stateLock) {
            request.resetGeneration == generation.get() &&
                requestGenerations[state]?.get() == request.requestGeneration
        }

    private val _usage = MutableStateFlow<GerinAccountSectionState<AccountUsage>>(GerinAccountSectionState())
    val usage: StateFlow<GerinAccountSectionState<AccountUsage>> = _usage.asStateFlow()

    private val _connectors = MutableStateFlow<GerinAccountSectionState<List<AccountConnectorProvider>>>(GerinAccountSectionState())
    val connectors: StateFlow<GerinAccountSectionState<List<AccountConnectorProvider>>> = _connectors.asStateFlow()

    private val _connections = MutableStateFlow<GerinAccountSectionState<AccountConnections>>(GerinAccountSectionState())
    val connections: StateFlow<GerinAccountSectionState<AccountConnections>> = _connections.asStateFlow()

    private val _calendarEvents = MutableStateFlow<GerinAccountSectionState<AccountCalendarEventPage>>(GerinAccountSectionState())
    val calendarEvents: StateFlow<GerinAccountSectionState<AccountCalendarEventPage>> = _calendarEvents.asStateFlow()
    @Volatile
    private var calendarRange: Pair<String, String>? = null

    private val _schedules = MutableStateFlow<GerinAccountSectionState<List<AccountScheduleTask>>>(GerinAccountSectionState())
    val schedules: StateFlow<GerinAccountSectionState<List<AccountScheduleTask>>> = _schedules.asStateFlow()

    private val _watches = MutableStateFlow<GerinAccountSectionState<List<AccountWatch>>>(GerinAccountSectionState())
    val watches: StateFlow<GerinAccountSectionState<List<AccountWatch>>> = _watches.asStateFlow()

    private val _brain = MutableStateFlow<GerinAccountSectionState<AccountBrainList>>(GerinAccountSectionState())
    val brain: StateFlow<GerinAccountSectionState<AccountBrainList>> = _brain.asStateFlow()

    private val _brainNode = MutableStateFlow<GerinAccountSectionState<AccountBrainNodeDetail>>(GerinAccountSectionState())
    val brainNode: StateFlow<GerinAccountSectionState<AccountBrainNodeDetail>> = _brainNode.asStateFlow()

    private val _skills = MutableStateFlow<GerinAccountSectionState<AccountSkillsList>>(GerinAccountSectionState())
    val skills: StateFlow<GerinAccountSectionState<AccountSkillsList>> = _skills.asStateFlow()

    private val _skillDetail = MutableStateFlow<GerinAccountSectionState<AccountSkillDetail>>(GerinAccountSectionState())
    val skillDetail: StateFlow<GerinAccountSectionState<AccountSkillDetail>> = _skillDetail.asStateFlow()

    private val _agentDocuments = MutableStateFlow<GerinAccountSectionState<AccountAgentDocuments>>(GerinAccountSectionState())
    val agentDocuments: StateFlow<GerinAccountSectionState<AccountAgentDocuments>> = _agentDocuments.asStateFlow()

    private val _behavior = MutableStateFlow<GerinAccountSectionState<AccountBehavior>>(GerinAccountSectionState())
    val behavior: StateFlow<GerinAccountSectionState<AccountBehavior>> = _behavior.asStateFlow()

    private val _dreams = MutableStateFlow<GerinAccountSectionState<AccountDreamsList>>(GerinAccountSectionState())
    val dreams: StateFlow<GerinAccountSectionState<AccountDreamsList>> = _dreams.asStateFlow()

    private val _dreamFile = MutableStateFlow<GerinAccountSectionState<AccountDreamFileContent>>(GerinAccountSectionState())
    val dreamFile: StateFlow<GerinAccountSectionState<AccountDreamFileContent>> = _dreamFile.asStateFlow()

    private val _timeZone = MutableStateFlow<GerinAccountSectionState<AccountTimeZone>>(GerinAccountSectionState())
    val timeZone: StateFlow<GerinAccountSectionState<AccountTimeZone>> = _timeZone.asStateFlow()

    private val _todos = MutableStateFlow<GerinAccountSectionState<AccountTodos>>(GerinAccountSectionState())
    val todos: StateFlow<GerinAccountSectionState<AccountTodos>> = _todos.asStateFlow()

    // ---------- loads (gerin.agent.read) ----------

    suspend fun loadUsage() = loadSection(_usage, GerinAccountContract.SCOPE_READ) { session ->
        api.getUsage(session.accessToken)
    }

    suspend fun loadTodos() = loadSection(_todos, GerinAccountContract.SCOPE_READ) { session ->
        api.getTodos(session.accessToken)
    }

    suspend fun loadConnectors(expectedResetGeneration: Long? = null) =
        loadSection(_connectors, GerinAccountContract.SCOPE_READ, expectedResetGeneration) { session ->
        api.getConnectors(session.accessToken)
    }

    suspend fun loadConnections(expectedResetGeneration: Long? = null) =
        loadSection(_connections, GerinAccountContract.SCOPE_READ, expectedResetGeneration) { session ->
        api.getConnections(session.accessToken)
    }

    suspend fun loadCalendarEvents(from: String, to: String, expectedResetGeneration: Long? = null) {
        synchronized(stateLock) {
            // Validate lineage before any range, busy or error state is written.
            ensureResetGeneration(expectedResetGeneration)
            if (!isValidCalendarDate(from) || !isValidCalendarDate(to) || from > to) {
                publishLocalError(_calendarEvents, GerinAccountContract.E_INVALID_REQUEST)
                return
            }
            val newRange = from to to
            val rangeChanged = calendarRange != newRange
            calendarRange = newRange
            if (rangeChanged) {
                // Invalidate and clear atomically with reset/publication.
                nextRequest(_calendarEvents)
                _calendarEvents.value = GerinAccountSectionState(busy = true)
            }
        }
        loadSectionCancellable(_calendarEvents, GerinAccountContract.SCOPE_READ, expectedResetGeneration) { session, isStale ->
            val accumulated = mutableListOf<AccountCalendarEvent>()
            var offset = 0
            var lastPage: AccountCalendarEventPage? = null
            while (true) {
                if (isStale()) throw SupersededRequestException()
                val page = api.getCalendarEvents(
                    session.accessToken,
                    from,
                    to,
                    limit = GerinAccountContract.MAX_CALENDAR_EVENTS,
                    offset = offset,
                )
                if (page.offset != offset) throw AgentContractException("Calendar page offset mismatch")
                accumulated += page.events
                if (accumulated.size > MAX_CALENDAR_EVENTS_PER_RANGE) {
                    throw AgentContractException("Too many calendar events in range")
                }
                if (page.hasMore && page.events.isEmpty()) {
                    throw AgentContractException("Calendar pagination made no progress")
                }
                offset += page.events.size
                lastPage = page
                if (!page.hasMore) break
            }
            if (accumulated.map { it.id }.distinct().size != accumulated.size) {
                throw AgentContractException("Duplicate calendar event across pages")
            }
            val finalPage = lastPage ?: throw AgentContractException("Calendar page is missing")
            finalPage.copy(events = accumulated, offset = 0, hasMore = false)
        }
    }

    suspend fun loadSchedules(expectedResetGeneration: Long? = null) =
        loadSection(_schedules, GerinAccountContract.SCOPE_READ, expectedResetGeneration) { session ->
        api.getSchedules(session.accessToken)
    }

    suspend fun loadWatches(expectedResetGeneration: Long? = null) =
        loadSection(_watches, GerinAccountContract.SCOPE_READ, expectedResetGeneration) { session ->
        api.getWatches(session.accessToken)
    }

    suspend fun loadBrain() = loadSection(_brain, GerinAccountContract.SCOPE_READ) { session ->
        api.getBrainList(session.accessToken)
    }

    suspend fun loadBrainNode(nodeId: String) {
        if (!isValidBrainNodePath(nodeId)) {
            publishLocalError(_brainNode, GerinAccountContract.E_INVALID_REQUEST)
            return
        }
        loadSection(_brainNode, GerinAccountContract.SCOPE_READ) { session ->
            api.getBrainNode(session.accessToken, nodeId)
        }
    }

    suspend fun loadSkills() = loadSection(_skills, GerinAccountContract.SCOPE_READ) { session ->
        api.getSkillsList(session.accessToken)
    }

    suspend fun loadSkillDetail(path: String) {
        if (!isValidAccountSkillPath(path)) {
            publishLocalError(_skillDetail, GerinAccountContract.E_INVALID_REQUEST)
            return
        }
        loadSection(_skillDetail, GerinAccountContract.SCOPE_READ) { session ->
            api.getSkillDetail(session.accessToken, path)
        }
    }

    suspend fun loadAgentDocuments(expectedResetGeneration: Long? = null) =
        loadSection(_agentDocuments, GerinAccountContract.SCOPE_READ, expectedResetGeneration) { session ->
        api.getAgentDocuments(session.accessToken)
    }

    suspend fun loadBehavior(expectedResetGeneration: Long? = null) =
        loadSection(_behavior, GerinAccountContract.SCOPE_READ, expectedResetGeneration) { session ->
        api.getBehavior(session.accessToken)
    }

    suspend fun loadDreams() = loadSection(_dreams, GerinAccountContract.SCOPE_READ) { session ->
        api.getDreamsList(session.accessToken)
    }

    suspend fun loadDreamFile(name: String) {
        if (!isValidDreamFileName(name)) {
            publishLocalError(_dreamFile, GerinAccountContract.E_INVALID_REQUEST)
            return
        }
        loadSection(_dreamFile, GerinAccountContract.SCOPE_READ) { session ->
            api.getDreamFile(session.accessToken, name)
        }
    }

    suspend fun loadTimeZone(expectedResetGeneration: Long? = null) =
        loadSection(_timeZone, GerinAccountContract.SCOPE_READ, expectedResetGeneration) { session ->
        api.getTimeZone(session.accessToken)
    }

    // ---------- secret mutations (write + vault scope, no unlock token) ----------

    /** POST /account/connectors. Refreshes the connector list on success. */
    suspend fun connectConnector(provider: String, credentials: Map<String, String>): Boolean {
        if (!isValidConnectorProviderId(provider) || !areValidConnectorCredentials(credentials)) {
            publishLocalError(_connectors, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runScopedMutation(_connectors) { session ->
            api.connectConnector(session.accessToken, provider = provider, credentials = credentials)
        }
        refreshAfterMutation(outcome) { loadConnectors(outcome.resetGeneration) }
        return outcome.success
    }

    /** DELETE /account/connectors?provider=<id>. Refreshes the list on success. */
    suspend fun disconnectConnector(provider: String): Boolean {
        if (!isValidConnectorProviderId(provider)) {
            publishLocalError(_connectors, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runScopedMutation(_connectors) { session ->
            api.disconnectConnector(session.accessToken, provider = provider)
        }
        refreshAfterMutation(outcome) { loadConnectors(outcome.resetGeneration) }
        return outcome.success
    }

    /** POST /account/connections/calendar. Refreshes connections on success. */
    suspend fun connectCalendar(icsUrl: String, timeZone: String): Boolean {
        if (!isValidCalendarIcsUrl(icsUrl) || !isValidIanaTimeZone(timeZone)) {
            publishLocalError(_connections, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runScopedMutation(_connections) { session ->
            api.connectCalendar(session.accessToken, icsUrl = icsUrl, timeZone = timeZone)
        }
        refreshAfterMutation(outcome) { loadConnections(outcome.resetGeneration) }
        return outcome.success
    }

    /** DELETE /account/connections/calendar. Refreshes connections on success. */
    suspend fun disconnectCalendar(): Boolean {
        val outcome = runScopedMutation(_connections) { session ->
            api.disconnectCalendar(session.accessToken)
        }
        refreshAfterMutation(outcome) { loadConnections(outcome.resetGeneration) }
        return outcome.success
    }

    /** POST /account/connections/gmail. Refreshes connections on success. */
    suspend fun connectGmail(address: String, appPassword: String, label: String?): Boolean {
        val accounts = _connections.value.data?.gmail?.accounts?.size ?: 0
        if (!isValidGmailAddress(address) || !isValidGmailAppPassword(appPassword) ||
            (label != null && label.length > GerinAccountContract.MAX_GMAIL_LABEL_CHARS) ||
            accounts >= GerinAccountContract.MAX_GMAIL_ACCOUNTS
        ) {
            publishLocalError(_connections, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runScopedMutation(_connections) { session ->
            api.connectGmail(
                session.accessToken,
                address = address,
                appPassword = appPassword,
                label = label,
            )
        }
        refreshAfterMutation(outcome) { loadConnections(outcome.resetGeneration) }
        return outcome.success
    }

    /** DELETE /account/connections/gmail?address=<address>. Refreshes on success. */
    suspend fun disconnectGmail(address: String): Boolean {
        if (!isValidGmailAddress(address)) {
            publishLocalError(_connections, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runScopedMutation(_connections) { session ->
            api.disconnectGmail(session.accessToken, address = address)
        }
        refreshAfterMutation(outcome) { loadConnections(outcome.resetGeneration) }
        return outcome.success
    }

    // ---------- write mutations (gerin.agent.write) ----------

    /** POST /account/connections/calendar/sync using the paired write+vault scopes. */
    suspend fun syncCalendar(): Boolean {
        val outcome = runScopedMutation(_connections) { session ->
            api.syncCalendar(session.accessToken)
        }
        refreshAfterMutation(outcome) { loadConnections(outcome.resetGeneration) }
        return outcome.success
    }

    /** Native local-calendar mutations need only the paired write scope. */
    suspend fun createCalendarEvent(input: AccountCalendarEventInput): Boolean {
        if (!isValidCalendarEventInput(input)) {
            publishLocalError(_calendarEvents, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_calendarEvents) { session ->
            api.createCalendarEvent(session.accessToken, input)
        }
        refreshAfterMutation(outcome) { refreshCalendarEvents(outcome.resetGeneration) }
        return outcome.success
    }

    suspend fun updateCalendarEvent(id: String, revision: Long, input: AccountCalendarEventInput): Boolean {
        if (!isValidCalendarEventId(id) || revision <= 0L || !isValidCalendarEventInput(input)) {
            publishLocalError(_calendarEvents, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_calendarEvents) { session ->
            api.updateCalendarEvent(session.accessToken, id, revision, input)
        }
        refreshAfterMutation(outcome) { refreshCalendarEvents(outcome.resetGeneration) }
        return outcome.success
    }

    suspend fun deleteCalendarEvent(id: String, revision: Long): Boolean {
        if (!isValidCalendarEventId(id) || revision <= 0L) {
            publishLocalError(_calendarEvents, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_calendarEvents) { session ->
            api.deleteCalendarEvent(session.accessToken, id, revision)
        }
        refreshAfterMutation(outcome) { refreshCalendarEvents(outcome.resetGeneration) }
        return outcome.success
    }

    private suspend fun refreshCalendarEvents(expectedResetGeneration: Long) {
        val range = calendarRange ?: return
        loadCalendarEvents(range.first, range.second, expectedResetGeneration)
    }

    /** POST /account/schedules {action,id}. Resume may fail with 402. */
    suspend fun scheduleAction(action: String, id: String): Boolean {
        if (!isValidScheduleAction(action) || !isValidScheduleTaskId(id)) {
            publishLocalError(_schedules, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_schedules) { session ->
            api.scheduleAction(session.accessToken, action, id)
        }
        refreshAfterMutation(outcome) { loadSchedules(outcome.resetGeneration) }
        return outcome.success
    }

    /** POST /account/watches. Refreshes the watch list on success. */
    suspend fun createWatch(
        url: String,
        title: String?,
        mode: String,
        expression: String?,
        intervalMinutes: Int,
    ): Boolean {
        val count = _watches.value.data?.size ?: 0
        if (!isValidPublicWatchUrl(url) || !isValidWatchMode(mode) ||
            !isValidWatchInterval(intervalMinutes) ||
            (title != null && title.length > GerinAccountContract.MAX_WATCH_TITLE_CHARS) ||
            (expression != null && expression.length > GerinAccountContract.MAX_WATCH_EXPRESSION_CHARS) ||
            count >= GerinAccountContract.MAX_WATCHES
        ) {
            publishLocalError(_watches, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_watches) { session ->
            api.createWatch(session.accessToken, url, title, mode, expression, intervalMinutes)
        }
        refreshAfterMutation(outcome) { loadWatches(outcome.resetGeneration) }
        return outcome.success
    }

    /** PATCH /account/watches/<id> {active}. Refreshes the list on success. */
    suspend fun setWatchActive(id: String, active: Boolean): Boolean {
        if (!isValidAccountId(id)) {
            publishLocalError(_watches, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_watches) { session ->
            api.setWatchActive(session.accessToken, id, active)
        }
        refreshAfterMutation(outcome) { loadWatches(outcome.resetGeneration) }
        return outcome.success
    }

    /** DELETE /account/watches/<id>. Refreshes the list on success. */
    suspend fun deleteWatch(id: String): Boolean {
        if (!isValidAccountId(id)) {
            publishLocalError(_watches, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_watches) { session ->
            api.deleteWatch(session.accessToken, id)
        }
        refreshAfterMutation(outcome) { loadWatches(outcome.resetGeneration) }
        return outcome.success
    }

    /** PUT /account/agent-profile. Refreshes the documents on success. */
    suspend fun updateAgentProfile(update: AccountAgentProfileUpdate): Boolean {
        if (!isValidAgentProfileUpdate(update)) {
            publishLocalError(_agentDocuments, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_agentDocuments) { session ->
            api.putAgentProfile(session.accessToken, update)
        }
        refreshAfterMutation(outcome) { loadAgentDocuments(outcome.resetGeneration) }
        return outcome.success
    }

    /** PATCH /account/behavior with optimistic profile-version checking. */
    suspend fun updateBehavior(behavior: String, version: String): Boolean {
        if (!isValidBehaviorOption(behavior) || !isValidBehaviorVersion(version)) {
            publishLocalError(_behavior, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        var updated: AccountBehavior? = null
        val outcome = runWriteMutation(_behavior) { session ->
            updated = api.patchBehavior(session.accessToken, behavior, version)
        }
        if (outcome.success && updated != null) {
            // Refresh inherits the PATCH reset generation; a reset or newer
            // user load can supersede it without changing the confirmed result.
            refreshAfterMutation(outcome) { loadBehavior(outcome.resetGeneration) }
        }
        return outcome.success && updated != null
    }

    /** PUT /account/timezone. Null restores the server default. */
    suspend fun updateTimeZone(timeZone: String?): Boolean {
        if (timeZone != null && !isValidIanaTimeZone(timeZone)) {
            publishLocalError(_timeZone, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val outcome = runWriteMutation(_timeZone) { session ->
            api.putTimeZone(session.accessToken, timeZone)
        }
        refreshAfterMutation(outcome) { loadTimeZone(outcome.resetGeneration) }
        return outcome.success
    }

    /** Clears every cached account section on logout or a new pairing. */
    fun reset() = synchronized(stateLock) {
        generation.incrementAndGet()
        _usage.value = GerinAccountSectionState()
        _connectors.value = GerinAccountSectionState()
        _connections.value = GerinAccountSectionState()
        _calendarEvents.value = GerinAccountSectionState()
        calendarRange = null
        _schedules.value = GerinAccountSectionState()
        _watches.value = GerinAccountSectionState()
        _brain.value = GerinAccountSectionState()
        _brainNode.value = GerinAccountSectionState()
        _skills.value = GerinAccountSectionState()
        _skillDetail.value = GerinAccountSectionState()
        _agentDocuments.value = GerinAccountSectionState()
        _behavior.value = GerinAccountSectionState()
        _dreams.value = GerinAccountSectionState()
        _dreamFile.value = GerinAccountSectionState()
        _timeZone.value = GerinAccountSectionState()
        _todos.value = GerinAccountSectionState()
    }

    fun clearBrainNode() = synchronized(stateLock) {
        nextRequest(_brainNode)
        _brainNode.value = GerinAccountSectionState()
    }

    fun clearSkillDetail() = synchronized(stateLock) {
        nextRequest(_skillDetail)
        _skillDetail.value = GerinAccountSectionState()
    }

    fun clearDreamFile() = synchronized(stateLock) {
        nextRequest(_dreamFile)
        _dreamFile.value = GerinAccountSectionState()
    }

    // ---------- shared plumbing ----------

    private suspend fun <T> loadSection(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        scope: String,
        expectedResetGeneration: Long? = null,
        fetch: suspend (AgentSession) -> T,
    ) = loadSectionCancellable(state, scope, expectedResetGeneration) { session, _ -> fetch(session) }

    /** Fetch may stop expensive work when a newer request or reset supersedes it. */
    private suspend fun <T> loadSectionCancellable(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        scope: String,
        expectedResetGeneration: Long? = null,
        fetch: suspend (AgentSession, isStale: () -> Boolean) -> T,
    ) {
        val request = beginRequest(state, expectedResetGeneration, quietIfCached = true)
        try {
            val result = sessionAccess.withFreshSession { session ->
                if (scope !in session.scopes) throw AgentScopeException(scope)
                fetch(session) { !isCurrentRequest(state, request) }
            }
            synchronized(stateLock) {
                if (!isCurrentRequest(state, request)) return
                state.value = GerinAccountSectionState(data = result)
            }
        } catch (error: CancellationException) {
            synchronized(stateLock) {
                if (isCurrentRequest(state, request)) state.update { it.copy(busy = false) }
            }
            throw error
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (!isCurrentRequest(state, request)) return
                state.update { it.copy(busy = false, errorCode = error.featureErrorCode()) }
            }
        }
    }

    /** Write-scope mutation; UI supersession never changes the server outcome. */
    private suspend fun <T> runWriteMutation(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        block: suspend (AgentSession) -> Unit,
    ): MutationOutcome = runMutation(state, setOf(GerinAccountContract.SCOPE_WRITE), block)

    /** Secret mutation requiring write+vault; no unlock token is involved. */
    private suspend fun <T> runScopedMutation(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        block: suspend (AgentSession) -> Unit,
    ): MutationOutcome = runMutation(
        state,
        setOf(GerinAccountContract.SCOPE_WRITE, GerinAccountContract.VAULT_SCOPE),
        block,
    )

    private suspend fun <T> runMutation(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        requiredScopes: Set<String>,
        block: suspend (AgentSession) -> Unit,
    ): MutationOutcome {
        val request = beginRequest(state)
        try {
            sessionAccess.withFreshSession { session ->
                requiredScopes.forEach { scope ->
                    if (scope !in session.scopes) throw AgentScopeException(scope)
                }
                block(session)
            }
            return synchronized(stateLock) {
                val resetIsCurrent = request.resetGeneration == generation.get()
                if (resetIsCurrent) {
                    // The completed mutation wins over every read that started
                    // before it, including reads that began while it was running.
                    nextRequest(state)
                    state.update { it.copy(busy = false, errorCode = null) }
                }
                MutationOutcome(
                    success = true,
                    resetGeneration = request.resetGeneration,
                    stateCurrent = resetIsCurrent,
                )
            }
        } catch (error: CancellationException) {
            synchronized(stateLock) {
                if (isCurrentRequest(state, request)) state.update { it.copy(busy = false) }
            }
            throw error
        } catch (error: Throwable) {
            val code = error.featureErrorCode()
            return synchronized(stateLock) {
                val resetIsCurrent = request.resetGeneration == generation.get()
                if (resetIsCurrent) {
                    // Error/conflict outcomes are mutation results too; never
                    // discard them merely because a newer read owns the section.
                    nextRequest(state)
                    state.update { it.copy(busy = false, errorCode = code) }
                }
                MutationOutcome(
                    success = false,
                    errorCode = code,
                    resetGeneration = request.resetGeneration,
                    stateCurrent = resetIsCurrent,
                )
            }
        }
    }

    /** A refresh never changes an already confirmed mutation outcome. */
    private suspend fun refreshAfterMutation(
        outcome: MutationOutcome,
        refresh: suspend () -> Unit,
    ) {
        if (!outcome.success || !outcome.stateCurrent) return
        try {
            refresh()
        } catch (_: SupersededRequestException) {
            // A newer user load or reset owns the UI now. The mutation result
            // remains successful and must not be retried or rewritten.
        }
    }

    private fun <T> publishLocalError(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        code: String,
    ) {
        synchronized(stateLock) {
            nextRequest(state)
            state.update { it.copy(busy = false, errorCode = code) }
        }
    }
}

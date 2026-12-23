package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.account.AccountAgentDocuments
import cz.kuclab.hertzchat.network.agent.account.AccountAgentProfileUpdate
import cz.kuclab.hertzchat.network.agent.account.AccountBrainList
import cz.kuclab.hertzchat.network.agent.account.AccountBrainNodeDetail
import cz.kuclab.hertzchat.network.agent.account.AccountConnections
import cz.kuclab.hertzchat.network.agent.account.AccountConnectorProvider
import cz.kuclab.hertzchat.network.agent.account.AccountDreamFileContent
import cz.kuclab.hertzchat.network.agent.account.AccountDreamsList
import cz.kuclab.hertzchat.network.agent.account.AccountScheduleTask
import cz.kuclab.hertzchat.network.agent.account.AccountSkillDetail
import cz.kuclab.hertzchat.network.agent.account.AccountSkillsList
import cz.kuclab.hertzchat.network.agent.account.AccountTimeZone
import cz.kuclab.hertzchat.network.agent.account.AccountUsage
import cz.kuclab.hertzchat.network.agent.account.AccountWatch
import cz.kuclab.hertzchat.network.agent.account.GerinAccountApi
import cz.kuclab.hertzchat.network.agent.account.GerinAccountContract
import cz.kuclab.hertzchat.network.agent.account.areValidConnectorCredentials
import cz.kuclab.hertzchat.network.agent.account.isValidAccountId
import cz.kuclab.hertzchat.network.agent.account.isValidBrainNodePath
import cz.kuclab.hertzchat.network.agent.account.isValidAccountSkillPath
import cz.kuclab.hertzchat.network.agent.account.isValidAgentProfileUpdate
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
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Immutable snapshot of one account section for the native profile UI. */
data class GerinAccountSectionState<out T>(
    val data: T? = null,
    val busy: Boolean = false,
    val errorCode: String? = null,
)

/**
 * Narrow vault seam for account secret mutations. Production wiring delegates
 * to [GerinVaultRepository], which resolves the fresh agent session, enforces
 * the gerin.agent.vault scope and the in-memory link-bound token, then runs
 * the block with the session and the vault token. The token exists only as a
 * block argument: it is never persisted, logged or returned. A null result
 * means a vault-level failure (locked, scope missing, session gone or a server
 * rejection); [errorCode] then carries the vault core's code.
 */
internal interface GerinAccountVaultAccess {
    suspend fun <T> withVaultToken(block: suspend (session: AgentSession, vaultToken: String) -> T): T?
    val errorCode: StateFlow<String?>
}

/**
 * Account API backend for the native profile UI (usage, connectors,
 * connections, schedules, watches, brain, skills, agent documents, dreams,
 * timezone). Every section keeps its own immutable state so network errors
 * stay isolated from chat state and from each other. Read endpoints require
 * gerin.agent.read, mutations gerin.agent.write; connector/calendar/gmail
 * secret mutations additionally run through [GerinAccountVaultAccess].
 *
 * All identifiers, paths, URLs and input sizes are validated fail-closed
 * before the transport; response identities are verified by the JSON layer.
 */
@Singleton
class GerinAccountRepository internal constructor(
    private val sessionAccess: GerinFeatureSessionAccess,
    private val api: GerinAccountApi,
    private val vaultAccess: GerinAccountVaultAccess,
) {
    @Inject
    constructor(
        agentRepository: GerinAgentRepository,
        api: GerinAccountApi,
        vaultRepository: GerinVaultRepository,
    ) : this(
        sessionAccess = agentRepository.asFeatureSessionAccess(),
        api = api,
        vaultAccess = vaultRepository.asAccountVaultAccess(),
    )

    private val generation = AtomicLong(0L)

    private val _usage = MutableStateFlow<GerinAccountSectionState<AccountUsage>>(GerinAccountSectionState())
    val usage: StateFlow<GerinAccountSectionState<AccountUsage>> = _usage.asStateFlow()

    private val _connectors = MutableStateFlow<GerinAccountSectionState<List<AccountConnectorProvider>>>(GerinAccountSectionState())
    val connectors: StateFlow<GerinAccountSectionState<List<AccountConnectorProvider>>> = _connectors.asStateFlow()

    private val _connections = MutableStateFlow<GerinAccountSectionState<AccountConnections>>(GerinAccountSectionState())
    val connections: StateFlow<GerinAccountSectionState<AccountConnections>> = _connections.asStateFlow()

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

    private val _dreams = MutableStateFlow<GerinAccountSectionState<AccountDreamsList>>(GerinAccountSectionState())
    val dreams: StateFlow<GerinAccountSectionState<AccountDreamsList>> = _dreams.asStateFlow()

    private val _dreamFile = MutableStateFlow<GerinAccountSectionState<AccountDreamFileContent>>(GerinAccountSectionState())
    val dreamFile: StateFlow<GerinAccountSectionState<AccountDreamFileContent>> = _dreamFile.asStateFlow()

    private val _timeZone = MutableStateFlow<GerinAccountSectionState<AccountTimeZone>>(GerinAccountSectionState())
    val timeZone: StateFlow<GerinAccountSectionState<AccountTimeZone>> = _timeZone.asStateFlow()

    // ---------- loads (gerin.agent.read) ----------

    suspend fun loadUsage() = loadSection(_usage, GerinAccountContract.SCOPE_READ) { session ->
        api.getUsage(session.accessToken)
    }

    suspend fun loadConnectors() = loadSection(_connectors, GerinAccountContract.SCOPE_READ) { session ->
        api.getConnectors(session.accessToken)
    }

    suspend fun loadConnections() = loadSection(_connections, GerinAccountContract.SCOPE_READ) { session ->
        api.getConnections(session.accessToken)
    }

    suspend fun loadSchedules() = loadSection(_schedules, GerinAccountContract.SCOPE_READ) { session ->
        api.getSchedules(session.accessToken)
    }

    suspend fun loadWatches() = loadSection(_watches, GerinAccountContract.SCOPE_READ) { session ->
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

    suspend fun loadAgentDocuments() = loadSection(_agentDocuments, GerinAccountContract.SCOPE_READ) { session ->
        api.getAgentDocuments(session.accessToken)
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

    suspend fun loadTimeZone() = loadSection(_timeZone, GerinAccountContract.SCOPE_READ) { session ->
        api.getTimeZone(session.accessToken)
    }

    // ---------- secret mutations (write scope + vault token) ----------

    /** POST /account/connectors. Refreshes the connector list on success. */
    suspend fun connectConnector(provider: String, credentials: Map<String, String>): Boolean {
        if (!isValidConnectorProviderId(provider) || !areValidConnectorCredentials(credentials)) {
            publishLocalError(_connectors, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runVaultMutation(_connectors) { session, vaultToken ->
            api.connectConnector(session.accessToken, vaultToken, provider, credentials)
        } ?: return false
        if (succeeded) loadConnectors()
        return succeeded
    }

    /** DELETE /account/connectors?provider=<id>. Refreshes the list on success. */
    suspend fun disconnectConnector(provider: String): Boolean {
        if (!isValidConnectorProviderId(provider)) {
            publishLocalError(_connectors, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runVaultMutation(_connectors) { session, vaultToken ->
            api.disconnectConnector(session.accessToken, vaultToken, provider)
        } ?: return false
        if (succeeded) loadConnectors()
        return succeeded
    }

    /** POST /account/connections/calendar. Refreshes connections on success. */
    suspend fun connectCalendar(icsUrl: String, timeZone: String): Boolean {
        if (!isValidCalendarIcsUrl(icsUrl) || !isValidIanaTimeZone(timeZone)) {
            publishLocalError(_connections, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runVaultMutation(_connections) { session, vaultToken ->
            api.connectCalendar(session.accessToken, vaultToken, icsUrl, timeZone)
        } ?: return false
        if (succeeded) loadConnections()
        return succeeded
    }

    /** DELETE /account/connections/calendar. Refreshes connections on success. */
    suspend fun disconnectCalendar(): Boolean {
        val succeeded = runVaultMutation(_connections) { session, vaultToken ->
            api.disconnectCalendar(session.accessToken, vaultToken)
        } ?: return false
        if (succeeded) loadConnections()
        return succeeded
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
        val succeeded = runVaultMutation(_connections) { session, vaultToken ->
            api.connectGmail(session.accessToken, vaultToken, address, appPassword, label)
        } ?: return false
        if (succeeded) loadConnections()
        return succeeded
    }

    /** DELETE /account/connections/gmail?address=<address>. Refreshes on success. */
    suspend fun disconnectGmail(address: String): Boolean {
        if (!isValidGmailAddress(address)) {
            publishLocalError(_connections, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runVaultMutation(_connections) { session, vaultToken ->
            api.disconnectGmail(session.accessToken, vaultToken, address)
        } ?: return false
        if (succeeded) loadConnections()
        return succeeded
    }

    // ---------- write mutations (gerin.agent.write) ----------

    /**
     * POST /account/connections/calendar/sync. Sync runs against the stored
     * calendar secret, so like connect/disconnect it goes through the vault
     * token seam. Refreshes connections on success.
     */
    suspend fun syncCalendar(): Boolean {
        val succeeded = runVaultMutation(_connections) { session, vaultToken ->
            api.syncCalendar(session.accessToken, vaultToken)
        } ?: return false
        if (succeeded) loadConnections()
        return succeeded
    }

    /** POST /account/schedules {action,id}. Resume may fail with 402. */
    suspend fun scheduleAction(action: String, id: String): Boolean {
        if (!isValidScheduleAction(action) || !isValidScheduleTaskId(id)) {
            publishLocalError(_schedules, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runWriteMutation(_schedules) { session ->
            api.scheduleAction(session.accessToken, action, id)
        }
        if (succeeded) loadSchedules()
        return succeeded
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
        val succeeded = runWriteMutation(_watches) { session ->
            api.createWatch(session.accessToken, url, title, mode, expression, intervalMinutes)
        }
        if (succeeded) loadWatches()
        return succeeded
    }

    /** PATCH /account/watches/<id> {active}. Refreshes the list on success. */
    suspend fun setWatchActive(id: String, active: Boolean): Boolean {
        if (!isValidAccountId(id)) {
            publishLocalError(_watches, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runWriteMutation(_watches) { session ->
            api.setWatchActive(session.accessToken, id, active)
        }
        if (succeeded) loadWatches()
        return succeeded
    }

    /** DELETE /account/watches/<id>. Refreshes the list on success. */
    suspend fun deleteWatch(id: String): Boolean {
        if (!isValidAccountId(id)) {
            publishLocalError(_watches, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runWriteMutation(_watches) { session ->
            api.deleteWatch(session.accessToken, id)
        }
        if (succeeded) loadWatches()
        return succeeded
    }

    /** PUT /account/agent-profile. Refreshes the documents on success. */
    suspend fun updateAgentProfile(update: AccountAgentProfileUpdate): Boolean {
        if (!isValidAgentProfileUpdate(update)) {
            publishLocalError(_agentDocuments, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runWriteMutation(_agentDocuments) { session ->
            api.putAgentProfile(session.accessToken, update)
        }
        if (succeeded) loadAgentDocuments()
        return succeeded
    }

    /** PUT /account/timezone. Null restores the server default. */
    suspend fun updateTimeZone(timeZone: String?): Boolean {
        if (timeZone != null && !isValidIanaTimeZone(timeZone)) {
            publishLocalError(_timeZone, GerinAccountContract.E_INVALID_REQUEST)
            return false
        }
        val succeeded = runWriteMutation(_timeZone) { session ->
            api.putTimeZone(session.accessToken, timeZone)
        }
        if (succeeded) loadTimeZone()
        return succeeded
    }

    /** Clears every cached account section on logout or a new pairing. */
    fun reset() {
        generation.incrementAndGet()
        _usage.value = GerinAccountSectionState()
        _connectors.value = GerinAccountSectionState()
        _connections.value = GerinAccountSectionState()
        _schedules.value = GerinAccountSectionState()
        _watches.value = GerinAccountSectionState()
        _brain.value = GerinAccountSectionState()
        _brainNode.value = GerinAccountSectionState()
        _skills.value = GerinAccountSectionState()
        _skillDetail.value = GerinAccountSectionState()
        _agentDocuments.value = GerinAccountSectionState()
        _dreams.value = GerinAccountSectionState()
        _dreamFile.value = GerinAccountSectionState()
        _timeZone.value = GerinAccountSectionState()
    }

    fun clearBrainNode() {
        _brainNode.value = GerinAccountSectionState()
    }

    fun clearSkillDetail() {
        _skillDetail.value = GerinAccountSectionState()
    }

    fun clearDreamFile() {
        _dreamFile.value = GerinAccountSectionState()
    }

    // ---------- shared plumbing ----------

    private suspend fun <T> loadSection(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        scope: String,
        fetch: suspend (AgentSession) -> T,
    ) {
        val requestGeneration = generation.get()
        state.update { it.copy(busy = true, errorCode = null) }
        try {
            val result = sessionAccess.withFreshSession { session ->
                if (scope !in session.scopes) throw AgentScopeException(scope)
                fetch(session)
            }
            if (requestGeneration != generation.get()) return
            state.value = GerinAccountSectionState(data = result)
        } catch (error: CancellationException) {
            if (requestGeneration == generation.get()) state.update { it.copy(busy = false) }
            throw error
        } catch (error: Throwable) {
            if (requestGeneration != generation.get()) return
            state.update { it.copy(busy = false, errorCode = error.featureErrorCode()) }
        }
    }

    /**
     * Write-scope mutation without vault involvement. Returns true only after
     * a confirmed success response; failures set the section error code.
     */
    private suspend fun <T> runWriteMutation(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        block: suspend (AgentSession) -> Unit,
    ): Boolean {
        val requestGeneration = generation.get()
        state.update { it.copy(busy = true, errorCode = null) }
        try {
            sessionAccess.withFreshSession { session ->
                if (GerinAccountContract.SCOPE_WRITE !in session.scopes) {
                    throw AgentScopeException(GerinAccountContract.SCOPE_WRITE)
                }
                block(session)
            }
            if (requestGeneration != generation.get()) return false
            state.update { it.copy(busy = false, errorCode = null) }
            return true
        } catch (error: CancellationException) {
            if (requestGeneration == generation.get()) state.update { it.copy(busy = false) }
            throw error
        } catch (error: Throwable) {
            if (requestGeneration == generation.get()) {
                state.update { it.copy(busy = false, errorCode = error.featureErrorCode()) }
            }
            return false
        }
    }

    /**
     * Vault-gated secret mutation. The block receives the vault core's own
     * fresh session (so the write-scope check and the link-bound token always
     * agree) plus the in-memory vault token. Returns null when the vault layer
     * refused the call; the section error then mirrors the vault core code.
     * Server rejections inside the block also surface as null with the server
     * code preserved in the vault core.
     */
    private suspend fun <T> runVaultMutation(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        block: suspend (AgentSession, String) -> Unit,
    ): Boolean? {
        val requestGeneration = generation.get()
        state.update { it.copy(busy = true, errorCode = null) }
        val outcome = try {
            vaultAccess.withVaultToken { session, vaultToken ->
                if (GerinAccountContract.SCOPE_WRITE !in session.scopes) {
                    throw AgentScopeException(GerinAccountContract.SCOPE_WRITE)
                }
                block(session, vaultToken)
                true
            }
        } catch (error: CancellationException) {
            if (requestGeneration == generation.get()) state.update { it.copy(busy = false) }
            throw error
        } catch (error: Throwable) {
            if (requestGeneration == generation.get()) {
                state.update { it.copy(busy = false, errorCode = error.featureErrorCode()) }
            }
            return false
        }
        if (requestGeneration != generation.get()) return false
        if (outcome == null) {
            state.update {
                it.copy(
                    busy = false,
                    errorCode = vaultAccess.errorCode.value ?: GerinAccountContract.E_VAULT_LOCKED,
                )
            }
            return null
        }
        state.update { it.copy(busy = false, errorCode = null) }
        return true
    }

    private fun <T> publishLocalError(
        state: MutableStateFlow<GerinAccountSectionState<T>>,
        code: String,
    ) {
        state.update { it.copy(busy = false, errorCode = code) }
    }
}

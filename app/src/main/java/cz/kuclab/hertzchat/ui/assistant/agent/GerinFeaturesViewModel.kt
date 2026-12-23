package cz.kuclab.hertzchat.ui.assistant.agent

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.data.agent.features.GerinAccountRepository
import cz.kuclab.hertzchat.data.agent.features.GerinAccountSectionState
import cz.kuclab.hertzchat.data.agent.features.GerinDevicesRepository
import cz.kuclab.hertzchat.data.agent.features.GerinDevicesState
import cz.kuclab.hertzchat.data.agent.features.GerinFilesRepository
import cz.kuclab.hertzchat.data.agent.features.GerinGalleryPagination
import cz.kuclab.hertzchat.data.agent.features.GerinGalleryRepository
import cz.kuclab.hertzchat.data.agent.features.GerinMemorySoulRepository
import cz.kuclab.hertzchat.data.agent.features.GerinMemoryState
import cz.kuclab.hertzchat.data.agent.features.GerinSoulState
import cz.kuclab.hertzchat.data.agent.features.GerinSpacesPagination
import cz.kuclab.hertzchat.data.agent.features.GerinSpacesRepository
import cz.kuclab.hertzchat.data.agent.features.GerinVaultRepository
import cz.kuclab.hertzchat.media.MediaStorage
import cz.kuclab.hertzchat.network.agent.account.AccountAgentDocuments
import cz.kuclab.hertzchat.network.agent.account.AccountAgentProfileUpdate
import cz.kuclab.hertzchat.network.agent.account.AccountBrainList
import cz.kuclab.hertzchat.network.agent.account.AccountBrainNodeDetail
import cz.kuclab.hertzchat.network.agent.account.AccountConnections
import cz.kuclab.hertzchat.network.agent.account.AccountConnectorProvider
import cz.kuclab.hertzchat.network.agent.account.AccountDreamFileContent
import cz.kuclab.hertzchat.network.agent.account.AccountDreamsList
import cz.kuclab.hertzchat.network.agent.account.AccountHeartbeatUpdate
import cz.kuclab.hertzchat.network.agent.account.AccountScheduleTask
import cz.kuclab.hertzchat.network.agent.account.AccountSkillDetail
import cz.kuclab.hertzchat.network.agent.account.AccountSkillsList
import cz.kuclab.hertzchat.network.agent.account.AccountTimeZone
import cz.kuclab.hertzchat.network.agent.account.AccountUsage
import cz.kuclab.hertzchat.network.agent.account.AccountWatch
import cz.kuclab.hertzchat.network.agent.features.AgentFileMeta
import cz.kuclab.hertzchat.network.agent.features.AgentGallerySpace
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.network.agent.features.GerinMemorySoulContract
import cz.kuclab.hertzchat.network.agent.features.VaultCredentialMetadata
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Native, API-only sections reachable from the Gerin profile. No WebView is involved. */
enum class GerinFeature {
    MEMORY,
    SOUL,
    SPACES,
    FILES,
    GALLERY,
    DEVICES,
    VAULT,
    USAGE,
    CONNECTORS,
    CALENDAR,
    GMAIL,
    SCHEDULES,
    WATCHES,
    BRAIN,
    SKILLS,
    AGENT_DOCUMENTS,
    DREAMS,
    TIMEZONE,
}

/** Sections whose write actions need the in-memory vault token. */
private fun GerinFeature.usesVaultToken(): Boolean =
    this == GerinFeature.VAULT || this == GerinFeature.CONNECTORS ||
        this == GerinFeature.CALENDAR || this == GerinFeature.GMAIL

@HiltViewModel
class GerinFeaturesViewModel @Inject constructor(
    private val agentRepository: GerinAgentRepository,
    private val memorySoulRepository: GerinMemorySoulRepository,
    private val spacesRepository: GerinSpacesRepository,
    private val galleryRepository: GerinGalleryRepository,
    private val filesRepository: GerinFilesRepository,
    private val devicesRepository: GerinDevicesRepository,
    private val vaultRepository: GerinVaultRepository,
    private val accountRepository: GerinAccountRepository,
    private val mediaStorage: MediaStorage,
) : ViewModel() {
    private val _activeFeature = MutableStateFlow<GerinFeature?>(null)
    val activeFeature: StateFlow<GerinFeature?> = _activeFeature.asStateFlow()
    private val _noticeCode = MutableStateFlow<String?>(null)
    val noticeCode: StateFlow<String?> = _noticeCode.asStateFlow()

    val memoryState: StateFlow<GerinMemoryState> = memorySoulRepository.memoryState
    val soulState: StateFlow<GerinSoulState> = memorySoulRepository.soulState

    val spaces: StateFlow<List<AgentSpace>> = spacesRepository.spaces
    val spacesBusy: StateFlow<Boolean> = spacesRepository.busy
    val spacesError: StateFlow<String?> = spacesRepository.errorCode
    val spacesPagination: StateFlow<GerinSpacesPagination> = spacesRepository.pagination

    val gallery: StateFlow<List<AgentGallerySpace>> = galleryRepository.spaces
    val galleryBusy: StateFlow<Boolean> = galleryRepository.busy
    val galleryError: StateFlow<String?> = galleryRepository.errorCode
    val galleryPagination: StateFlow<GerinGalleryPagination> = galleryRepository.pagination

    val files: StateFlow<List<AgentFileMeta>> = filesRepository.files
    val filesBusy: StateFlow<Boolean> = filesRepository.busy
    val filesError: StateFlow<String?> = filesRepository.errorCode
    val filesTotal: StateFlow<Int> = filesRepository.total
    val filesHasMore: StateFlow<Boolean> = filesRepository.hasMore
    val filesUsedBytes: StateFlow<Long> = filesRepository.usedBytes
    val filesQuotaBytes: StateFlow<Long> = filesRepository.quotaBytes

    val devicesState: StateFlow<GerinDevicesState> = devicesRepository.state

    val vaultCredentials: StateFlow<List<VaultCredentialMetadata>> = vaultRepository.credentials
    val vaultLocked: StateFlow<Boolean> = vaultRepository.locked
    val vaultScopeRequired: StateFlow<Boolean> = vaultRepository.scopeRequired
    val vaultBusy: StateFlow<Boolean> = vaultRepository.busy
    val vaultError: StateFlow<String?> = vaultRepository.errorCode

    val accountUsage: StateFlow<GerinAccountSectionState<AccountUsage>> = accountRepository.usage
    val accountConnectors: StateFlow<GerinAccountSectionState<List<AccountConnectorProvider>>> = accountRepository.connectors
    val accountConnections: StateFlow<GerinAccountSectionState<AccountConnections>> = accountRepository.connections
    val accountSchedules: StateFlow<GerinAccountSectionState<List<AccountScheduleTask>>> = accountRepository.schedules
    val accountWatches: StateFlow<GerinAccountSectionState<List<AccountWatch>>> = accountRepository.watches
    val accountBrain: StateFlow<GerinAccountSectionState<AccountBrainList>> = accountRepository.brain
    val accountBrainNode: StateFlow<GerinAccountSectionState<AccountBrainNodeDetail>> = accountRepository.brainNode
    val accountSkills: StateFlow<GerinAccountSectionState<AccountSkillsList>> = accountRepository.skills
    val accountSkillDetail: StateFlow<GerinAccountSectionState<AccountSkillDetail>> = accountRepository.skillDetail
    val accountAgentDocuments: StateFlow<GerinAccountSectionState<AccountAgentDocuments>> = accountRepository.agentDocuments
    val accountDreams: StateFlow<GerinAccountSectionState<AccountDreamsList>> = accountRepository.dreams
    val accountDreamFile: StateFlow<GerinAccountSectionState<AccountDreamFileContent>> = accountRepository.dreamFile
    val accountTimeZone: StateFlow<GerinAccountSectionState<AccountTimeZone>> = accountRepository.timeZone

    private var resetJob: Job? = null
    private var lifecycleGeneration = 0L

    /** Loads the live Space list for message cards without opening the feature sheet. */
    fun ensureSpacesLoaded() {
        if (spacesRepository.busy.value || spacesRepository.spaces.value.isNotEmpty()) return
        viewModelScope.launch { spacesRepository.load() }
    }

    /** Explicit picker refresh: bypass the cache so a retry can recover an error. */
    fun reloadSpaces() {
        if (spacesRepository.busy.value) return
        viewModelScope.launch { spacesRepository.load() }
    }

    fun open(feature: GerinFeature) {
        val generation = ++lifecycleGeneration
        val current = _activeFeature.value
        if (current != null && current.usesVaultToken() && !feature.usesVaultToken()) {
            vaultRepository.lock()
        }
        _noticeCode.value = null
        viewModelScope.launch {
            resetJob?.join()
            if (generation != lifecycleGeneration) return@launch
            _activeFeature.value = feature
            refresh(feature)
        }
    }

    fun close() {
        lifecycleGeneration += 1L
        val current = _activeFeature.value
        _activeFeature.value = null
        _noticeCode.value = null
        if (current != null && current.usesVaultToken()) vaultRepository.lock()
        if (current == GerinFeature.BRAIN) accountRepository.clearBrainNode()
        if (current == GerinFeature.SKILLS) accountRepository.clearSkillDetail()
        if (current == GerinFeature.DREAMS) accountRepository.clearDreamFile()
    }

    /** Closes private sections and clears cached account data before another pairing. */
    fun clearPrivateFeatureState() {
        lifecycleGeneration += 1L
        _activeFeature.value = null
        _noticeCode.value = null
        vaultRepository.lock()
        devicesRepository.reset()
        accountRepository.reset()
        resetJob = viewModelScope.launch {
            memorySoulRepository.reset()
            spacesRepository.reset()
            filesRepository.reset()
        }
    }

    fun showNotice(code: String) {
        _noticeCode.value = code
    }

    fun refreshActive() {
        val feature = _activeFeature.value ?: return
        val generation = lifecycleGeneration
        viewModelScope.launch {
            resetJob?.join()
            if (generation != lifecycleGeneration) return@launch
            refresh(feature)
        }
    }

    private suspend fun refresh(feature: GerinFeature) {
        when (feature) {
            GerinFeature.MEMORY -> memorySoulRepository.loadMemory()
            GerinFeature.SOUL -> memorySoulRepository.loadSoul()
            GerinFeature.SPACES -> spacesRepository.load()
            GerinFeature.FILES -> filesRepository.load()
            GerinFeature.GALLERY -> galleryRepository.load()
            GerinFeature.DEVICES -> devicesRepository.load()
            GerinFeature.VAULT -> vaultRepository.list()
            GerinFeature.USAGE -> accountRepository.loadUsage()
            GerinFeature.CONNECTORS -> accountRepository.loadConnectors()
            GerinFeature.CALENDAR, GerinFeature.GMAIL -> accountRepository.loadConnections()
            GerinFeature.SCHEDULES -> accountRepository.loadSchedules()
            GerinFeature.WATCHES -> accountRepository.loadWatches()
            GerinFeature.BRAIN -> accountRepository.loadBrain()
            GerinFeature.SKILLS -> accountRepository.loadSkills()
            GerinFeature.AGENT_DOCUMENTS -> accountRepository.loadAgentDocuments()
            GerinFeature.DREAMS -> accountRepository.loadDreams()
            GerinFeature.TIMEZONE -> accountRepository.loadTimeZone()
        }
    }

    fun loadMoreSpaces() {
        viewModelScope.launch { spacesRepository.loadMore() }
    }

    fun loadMoreGallery() {
        viewModelScope.launch { galleryRepository.loadMore() }
    }

    fun loadMoreFiles() {
        viewModelScope.launch { filesRepository.loadMore() }
    }

    fun saveMemory(
        entries: List<String>,
        successNotice: String,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            memorySoulRepository.saveMemory(entries)
            val error = memorySoulRepository.memoryState.value.errorCode
            val success = error == null
            if (success) {
                _noticeCode.value = successNotice
            } else if (error == GerinMemorySoulContract.E_VERSION_CONFLICT) {
                _noticeCode.value = "MEMORY_CONFLICT"
                memorySoulRepository.loadMemory()
            }
            onResult(success)
        }
    }

    fun createSpace(name: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val created = spacesRepository.create(name.trim().takeIf { it.isNotEmpty() })
            if (created != null) _noticeCode.value = "SPACE_CREATED"
            onResult(created != null)
        }
    }

    fun renameSpace(id: String, name: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val renamed = spacesRepository.rename(id, name)
            if (renamed != null) _noticeCode.value = "SAVED"
            onResult(renamed != null)
        }
    }

    fun deleteSpace(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val deleted = spacesRepository.delete(id)
            if (deleted) _noticeCode.value = "DELETED"
            onResult(deleted)
        }
    }

    fun searchGallery(query: String) {
        _noticeCode.value = null
        viewModelScope.launch { galleryRepository.search(query) }
    }

    fun uploadFile(uri: Uri) {
        _noticeCode.value = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { filesRepository.upload(uri) }
            }
            _noticeCode.value = if (result.isSuccess) "FILE_UPLOADED" else "ACTION_FAILED"
        }
    }

    fun downloadFile(file: AgentFileMeta) {
        _noticeCode.value = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val download = filesRepository.download(file.id)
                    try {
                        mediaStorage.saveToPublic(
                            download.file,
                            download.meta.mime,
                            download.meta.filename,
                        )
                    } finally {
                        download.file.delete()
                    }
                }
            }
            val saved = result.getOrNull()
            _noticeCode.value = when {
                saved?.isSuccess == true -> "FILE_DOWNLOADED"
                else -> "ACTION_FAILED"
            }
        }
    }

    fun deleteFile(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { filesRepository.delete(id) }
            }
            val success = result.isSuccess
            _noticeCode.value = if (success) "DELETED" else "ACTION_FAILED"
            onResult(success)
        }
    }

    fun revokeDevice(linkId: String, onResult: (Boolean) -> Unit = {}) {
        _noticeCode.value = null
        viewModelScope.launch {
            val revoked = devicesRepository.revoke(linkId)
            if (revoked) _noticeCode.value = "DEVICE_REVOKED"
            onResult(revoked)
        }
    }

    fun pairVault() {
        _noticeCode.value = null
        viewModelScope.launch { agentRepository.beginPairing(vaultRequested = true) }
    }

    fun unlockVault(password: String, totp: String?, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val unlocked = vaultRepository.unlock(password, totp?.trim()?.ifBlank { null })
            onResult(unlocked)
        }
    }

    fun lockVault() {
        vaultRepository.lock()
        _noticeCode.value = null
    }

    fun saveVaultCredential(
        origin: String,
        label: String,
        username: String,
        password: String,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val id = vaultRepository.save(origin.trim(), label.trim(), username.trim(), password)
            val success = id != null
            if (success) _noticeCode.value = "VAULT_SAVED"
            onResult(success)
        }
    }

    fun deleteVaultCredential(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val deleted = vaultRepository.delete(id)
            if (deleted) _noticeCode.value = "DELETED"
            onResult(deleted)
        }
    }

    fun revokeVaultCredential(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val revoked = vaultRepository.revoke(id)
            if (revoked) _noticeCode.value = "VAULT_REVOKED"
            onResult(revoked)
        }
    }

    // ---------- account sections ----------

    fun connectConnector(provider: String, credentials: Map<String, String>, onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val connected = accountRepository.connectConnector(provider, credentials)
            if (connected) _noticeCode.value = "ACCOUNT_CONNECTED"
            onResult(connected)
        }
    }

    fun disconnectConnector(provider: String, onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val disconnected = accountRepository.disconnectConnector(provider)
            if (disconnected) _noticeCode.value = "ACCOUNT_DISCONNECTED"
            onResult(disconnected)
        }
    }

    fun connectCalendar(icsUrl: String, timeZone: String, onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val connected = accountRepository.connectCalendar(icsUrl.trim(), timeZone.trim())
            if (connected) _noticeCode.value = "ACCOUNT_CONNECTED"
            onResult(connected)
        }
    }

    fun disconnectCalendar(onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val disconnected = accountRepository.disconnectCalendar()
            if (disconnected) _noticeCode.value = "ACCOUNT_DISCONNECTED"
            onResult(disconnected)
        }
    }

    fun syncCalendar(onResult: (Boolean) -> Unit = {}) {
        _noticeCode.value = null
        viewModelScope.launch {
            val synced = accountRepository.syncCalendar()
            _noticeCode.value = if (synced) "ACCOUNT_SYNC_STARTED" else "ACTION_FAILED"
            onResult(synced)
        }
    }

    fun connectGmail(address: String, appPassword: String, label: String?, onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val connected = accountRepository.connectGmail(
                address.trim(),
                appPassword,
                label?.trim()?.ifBlank { null },
            )
            if (connected) _noticeCode.value = "ACCOUNT_CONNECTED"
            onResult(connected)
        }
    }

    fun disconnectGmail(address: String, onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val disconnected = accountRepository.disconnectGmail(address)
            if (disconnected) _noticeCode.value = "ACCOUNT_DISCONNECTED"
            onResult(disconnected)
        }
    }

    fun scheduleAction(action: String, id: String, onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val done = accountRepository.scheduleAction(action, id)
            if (done) _noticeCode.value = "ACCOUNT_SCHEDULE_UPDATED"
            onResult(done)
        }
    }

    fun createWatch(
        url: String,
        title: String?,
        mode: String,
        expression: String?,
        intervalMinutes: Int,
        onResult: (Boolean) -> Unit,
    ) {
        _noticeCode.value = null
        viewModelScope.launch {
            val created = accountRepository.createWatch(
                url.trim(),
                title?.trim()?.ifBlank { null },
                mode,
                expression?.trim()?.ifBlank { null },
                intervalMinutes,
            )
            if (created) _noticeCode.value = "ACCOUNT_WATCH_CREATED"
            onResult(created)
        }
    }

    fun setWatchActive(id: String, active: Boolean, onResult: (Boolean) -> Unit = {}) {
        _noticeCode.value = null
        viewModelScope.launch {
            val updated = accountRepository.setWatchActive(id, active)
            if (updated) _noticeCode.value = "SAVED"
            onResult(updated)
        }
    }

    fun deleteWatch(id: String, onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val deleted = accountRepository.deleteWatch(id)
            if (deleted) _noticeCode.value = "DELETED"
            onResult(deleted)
        }
    }

    fun loadBrainNode(nodeId: String) {
        _noticeCode.value = null
        viewModelScope.launch { accountRepository.loadBrainNode(nodeId) }
    }

    fun closeBrainNode() {
        accountRepository.clearBrainNode()
    }

    fun loadSkillDetail(path: String) {
        _noticeCode.value = null
        viewModelScope.launch { accountRepository.loadSkillDetail(path) }
    }

    fun closeSkillDetail() {
        accountRepository.clearSkillDetail()
    }

    fun loadDreamFile(name: String) {
        _noticeCode.value = null
        viewModelScope.launch { accountRepository.loadDreamFile(name) }
    }

    fun closeDreamFile() {
        accountRepository.clearDreamFile()
    }

    fun updateAgentProfile(
        name: String,
        instructions: String,
        behavior: String,
        heartbeatEnabled: Boolean,
        heartbeatIntervalMinutes: Int?,
        heartbeatPrompt: String?,
        heartbeatConversationId: String?,
        onResult: (Boolean) -> Unit,
    ) {
        _noticeCode.value = null
        viewModelScope.launch {
            val update = AccountAgentProfileUpdate(
                name = name.trim(),
                instructions = instructions.trim(),
                behavior = behavior.trim(),
                heartbeat = AccountHeartbeatUpdate(
                    enabled = heartbeatEnabled,
                    intervalMinutes = heartbeatIntervalMinutes,
                    prompt = heartbeatPrompt?.trim()?.ifBlank { null },
                    conversationId = heartbeatConversationId?.trim()?.ifBlank { null },
                ),
            )
            val saved = accountRepository.updateAgentProfile(update)
            if (saved) _noticeCode.value = "SAVED"
            onResult(saved)
        }
    }

    fun updateTimeZone(timeZone: String?, onResult: (Boolean) -> Unit) {
        _noticeCode.value = null
        viewModelScope.launch {
            val saved = accountRepository.updateTimeZone(timeZone?.trim()?.ifBlank { null })
            if (saved) _noticeCode.value = "SAVED"
            onResult(saved)
        }
    }

    override fun onCleared() {
        vaultRepository.lock()
        super.onCleared()
    }
}

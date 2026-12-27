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
import cz.kuclab.hertzchat.ui.common.NOTICE_VISIBLE_MS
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
import cz.kuclab.hertzchat.network.agent.features.AgentFileMeta
import cz.kuclab.hertzchat.network.agent.features.AgentGallerySpace
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.network.agent.features.GerinMemorySoulContract
import cz.kuclab.hertzchat.network.agent.features.VaultCredentialMetadata
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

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
    AGENDA,
    GMAIL,
    SCHEDULES,
    BRAIN,
    SKILLS,
    BEHAVIOR,
    DREAMS,
    TIMEZONE,
    TODOS,
}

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
    val vaultScopeRequired: StateFlow<Boolean> = vaultRepository.scopeRequired
    val vaultBusy: StateFlow<Boolean> = vaultRepository.busy
    val vaultError: StateFlow<String?> = vaultRepository.errorCode

    val accountUsage: StateFlow<GerinAccountSectionState<AccountUsage>> = accountRepository.usage
    val accountConnectors: StateFlow<GerinAccountSectionState<List<AccountConnectorProvider>>> = accountRepository.connectors
    val accountConnections: StateFlow<GerinAccountSectionState<AccountConnections>> = accountRepository.connections
    val accountCalendarEvents: StateFlow<GerinAccountSectionState<AccountCalendarEventPage>> = accountRepository.calendarEvents
    private val _agendaMonth = MutableStateFlow(YearMonth.now())
    val agendaMonth: StateFlow<YearMonth> = _agendaMonth.asStateFlow()
    val accountSchedules: StateFlow<GerinAccountSectionState<List<AccountScheduleTask>>> = accountRepository.schedules
    val accountBrain: StateFlow<GerinAccountSectionState<AccountBrainList>> = accountRepository.brain
    val accountBrainNode: StateFlow<GerinAccountSectionState<AccountBrainNodeDetail>> = accountRepository.brainNode
    val accountSkills: StateFlow<GerinAccountSectionState<AccountSkillsList>> = accountRepository.skills
    val accountSkillDetail: StateFlow<GerinAccountSectionState<AccountSkillDetail>> = accountRepository.skillDetail
    val accountBehavior: StateFlow<GerinAccountSectionState<AccountBehavior>> = accountRepository.behavior
    val accountDreams: StateFlow<GerinAccountSectionState<AccountDreamsList>> = accountRepository.dreams
    val accountDreamFile: StateFlow<GerinAccountSectionState<AccountDreamFileContent>> = accountRepository.dreamFile
    val accountTimeZone: StateFlow<GerinAccountSectionState<AccountTimeZone>> = accountRepository.timeZone
    val accountTodos: StateFlow<GerinAccountSectionState<AccountTodos>> = accountRepository.todos

    private var resetJob: Job? = null
    private var prefetchJob: Job? = null
    private var noticeDismissJob: Job? = null
    private var lifecycleGeneration = 0L
    private var galleryReturnToSpaces = false

    /**
     * Loads every profile section in the background so opening one is not the
     * first network request. Failures stay on that section and do not stop the rest.
     */
    fun prefetchAll() {
        if (prefetchJob?.isActive == true) return
        prefetchJob = viewModelScope.launch {
            resetJob?.join()
            GerinFeature.entries.forEach { feature ->
                launch { runCatching { refresh(feature) } }
            }
        }
    }

    /** Loads the live Space list for message cards without opening the feature sheet. */
    fun ensureSpacesLoaded() {
        if (spacesRepository.busy.value || spacesRepository.spaces.value.isNotEmpty()) return
        viewModelScope.launch { spacesRepository.load() }
    }

    /** Loads the compact Usage bar when the profile is opened. */
    fun ensureUsageLoaded() {
        if (accountUsage.value.data != null || accountUsage.value.busy) return
        viewModelScope.launch { accountRepository.loadUsage() }
    }

    /** Explicit picker refresh: bypass the cache so a retry can recover an error. */
    fun reloadSpaces() {
        if (spacesRepository.busy.value) return
        viewModelScope.launch { spacesRepository.load() }
    }

    fun open(feature: GerinFeature) {
        val generation = ++lifecycleGeneration
        val current = _activeFeature.value
        publishNotice(null)
        viewModelScope.launch {
            resetJob?.join()
            if (generation != lifecycleGeneration) return@launch
            galleryReturnToSpaces = current == GerinFeature.SPACES && feature == GerinFeature.GALLERY
            _activeFeature.value = feature
            refresh(feature)
        }
    }

    /** Goes back one level; Gallery nested under Spaces returns to Spaces. */
    fun close() {
        if (_activeFeature.value == GerinFeature.GALLERY && galleryReturnToSpaces) {
            galleryReturnToSpaces = false
            open(GerinFeature.SPACES)
            return
        }
        closeAll()
    }

    /** Closes the whole profile sheet rather than only one nested feature. */
    fun closeAll() {
        lifecycleGeneration += 1L
        val current = _activeFeature.value
        galleryReturnToSpaces = false
        _activeFeature.value = null
        publishNotice(null)
        if (current == GerinFeature.BRAIN) accountRepository.clearBrainNode()
        if (current == GerinFeature.SKILLS) accountRepository.clearSkillDetail()
        if (current == GerinFeature.DREAMS) accountRepository.clearDreamFile()
    }

    /** Closes private sections and clears cached account data before another pairing. */
    fun clearPrivateFeatureState() {
        lifecycleGeneration += 1L
        galleryReturnToSpaces = false
        _activeFeature.value = null
        publishNotice(null)
        vaultRepository.lock()
        devicesRepository.reset()
        accountRepository.reset()
        prefetchJob?.cancel()
        prefetchJob = null
        resetJob = viewModelScope.launch {
            memorySoulRepository.reset()
            spacesRepository.reset()
            filesRepository.reset()
        }
    }

    fun showNotice(code: String) {
        publishNotice(code)
    }

    /**
     * Profile notices such as "Uloženo." and "Soubor uložený do zařízení." are
     * one-shot banners. They stay visible for three seconds, then clear themselves.
     * A later notice replaces the timer so the new text gets its own three seconds.
     */
    private fun publishNotice(code: String?) {
        noticeDismissJob?.cancel()
        noticeDismissJob = null
        _noticeCode.value = code
        if (code == null) return
        noticeDismissJob = viewModelScope.launch {
            delay(NOTICE_VISIBLE_MS)
            if (_noticeCode.value == code) _noticeCode.value = null
        }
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
            GerinFeature.CONNECTORS -> {
                vaultRepository.checkScope()
                accountRepository.loadConnectors()
            }
            GerinFeature.CALENDAR, GerinFeature.GMAIL -> {
                vaultRepository.checkScope()
                accountRepository.loadConnections()
            }
            GerinFeature.AGENDA -> loadAgendaMonth(_agendaMonth.value)
            GerinFeature.SCHEDULES -> accountRepository.loadSchedules()
            GerinFeature.BRAIN -> accountRepository.loadBrain()
            GerinFeature.SKILLS -> accountRepository.loadSkills()
            GerinFeature.BEHAVIOR -> accountRepository.loadBehavior()
            GerinFeature.DREAMS -> accountRepository.loadDreams()
            GerinFeature.TIMEZONE -> accountRepository.loadTimeZone()
            GerinFeature.TODOS -> accountRepository.loadTodos()
        }
    }

    fun changeAgendaMonth(month: YearMonth) {
        _agendaMonth.value = month
        viewModelScope.launch { loadAgendaMonth(month) }
    }

    private suspend fun loadAgendaMonth(month: YearMonth) {
        accountRepository.loadCalendarEvents(
            month.atDay(1).toString(),
            month.atEndOfMonth().toString(),
        )
    }

    fun createCalendarEvent(input: AccountCalendarEventInput, onResult: (Boolean) -> Unit = {}) {
        publishNotice(null)
        viewModelScope.launch {
            val saved = accountRepository.createCalendarEvent(input)
            if (saved) publishNotice("SAVED")
            onResult(saved)
        }
    }

    fun updateCalendarEvent(
        event: AccountCalendarEvent,
        input: AccountCalendarEventInput,
        onResult: (Boolean) -> Unit = {},
    ) {
        publishNotice(null)
        viewModelScope.launch {
            val saved = accountRepository.updateCalendarEvent(event.id, event.revision, input)
            if (saved) {
                publishNotice("SAVED")
            } else if (accountRepository.calendarEvents.value.errorCode == "E_VERSION_CONFLICT") {
                publishNotice("CALENDAR_CONFLICT")
                loadAgendaMonth(_agendaMonth.value)
            }
            onResult(saved)
        }
    }

    fun deleteCalendarEvent(event: AccountCalendarEvent, onResult: (Boolean) -> Unit = {}) {
        publishNotice(null)
        viewModelScope.launch {
            val deleted = accountRepository.deleteCalendarEvent(event.id, event.revision)
            if (deleted) {
                publishNotice("DELETED")
            } else if (accountRepository.calendarEvents.value.errorCode == "E_VERSION_CONFLICT") {
                publishNotice("CALENDAR_CONFLICT")
                loadAgendaMonth(_agendaMonth.value)
            }
            onResult(deleted)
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
                publishNotice(successNotice)
            } else if (error == GerinMemorySoulContract.E_VERSION_CONFLICT) {
                publishNotice("MEMORY_CONFLICT")
                memorySoulRepository.loadMemory()
            }
            onResult(success)
        }
    }

    fun createSpace(name: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val created = spacesRepository.create(name.trim().takeIf { it.isNotEmpty() })
            if (created != null) publishNotice("SPACE_CREATED")
            onResult(created != null)
        }
    }

    fun renameSpace(id: String, name: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val renamed = spacesRepository.rename(id, name)
            if (renamed != null) publishNotice("SAVED")
            onResult(renamed != null)
        }
    }

    fun deleteSpace(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val deleted = spacesRepository.delete(id)
            if (deleted) publishNotice("DELETED")
            onResult(deleted)
        }
    }

    fun searchGallery(query: String) {
        publishNotice(null)
        viewModelScope.launch { galleryRepository.search(query) }
    }

    fun uploadFile(uri: Uri) {
        publishNotice(null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { filesRepository.upload(uri) }
            }
            publishNotice(if (result.isSuccess) "FILE_UPLOADED" else "ACTION_FAILED")
        }
    }

    fun downloadFile(file: AgentFileMeta) {
        publishNotice(null)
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
            publishNotice(
                when {
                    saved?.isSuccess == true -> "FILE_DOWNLOADED"
                    else -> "ACTION_FAILED"
                },
            )
        }
    }

    fun deleteFile(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { filesRepository.delete(id) }
            }
            val success = result.isSuccess
            publishNotice(if (success) "DELETED" else "ACTION_FAILED")
            onResult(success)
        }
    }

    fun revokeDevice(linkId: String, onResult: (Boolean) -> Unit = {}) {
        publishNotice(null)
        viewModelScope.launch {
            val revoked = devicesRepository.revoke(linkId)
            if (revoked) publishNotice("DEVICE_REVOKED")
            onResult(revoked)
        }
    }

    fun pairVault() {
        publishNotice(null)
        viewModelScope.launch { agentRepository.beginPairing(vaultRequested = true) }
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
            if (success) publishNotice("VAULT_SAVED")
            onResult(success)
        }
    }

    fun deleteVaultCredential(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val deleted = vaultRepository.delete(id)
            if (deleted) publishNotice("DELETED")
            onResult(deleted)
        }
    }

    fun revokeVaultCredential(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val revoked = vaultRepository.revoke(id)
            if (revoked) publishNotice("VAULT_REVOKED")
            onResult(revoked)
        }
    }

    // ---------- account sections ----------

    fun connectConnector(provider: String, credentials: Map<String, String>, onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val connected = accountRepository.connectConnector(provider, credentials)
            if (connected) publishNotice("ACCOUNT_CONNECTED")
            onResult(connected)
        }
    }

    fun disconnectConnector(provider: String, onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val disconnected = accountRepository.disconnectConnector(provider)
            if (disconnected) publishNotice("ACCOUNT_DISCONNECTED")
            onResult(disconnected)
        }
    }

    fun connectCalendar(icsUrl: String, timeZone: String, onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val connected = accountRepository.connectCalendar(icsUrl.trim(), timeZone.trim())
            if (connected) publishNotice("ACCOUNT_CONNECTED")
            onResult(connected)
        }
    }

    fun disconnectCalendar(onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val disconnected = accountRepository.disconnectCalendar()
            if (disconnected) publishNotice("ACCOUNT_DISCONNECTED")
            onResult(disconnected)
        }
    }

    fun syncCalendar(onResult: (Boolean) -> Unit = {}) {
        publishNotice(null)
        viewModelScope.launch {
            val synced = accountRepository.syncCalendar()
            publishNotice(if (synced) "ACCOUNT_SYNC_STARTED" else "ACTION_FAILED")
            onResult(synced)
        }
    }

    fun connectGmail(address: String, appPassword: String, label: String?, onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val connected = accountRepository.connectGmail(
                address.trim(),
                appPassword,
                label?.trim()?.ifBlank { null },
            )
            if (connected) publishNotice("ACCOUNT_CONNECTED")
            onResult(connected)
        }
    }

    fun disconnectGmail(address: String, onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val disconnected = accountRepository.disconnectGmail(address)
            if (disconnected) publishNotice("ACCOUNT_DISCONNECTED")
            onResult(disconnected)
        }
    }

    fun scheduleAction(action: String, id: String, onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val done = accountRepository.scheduleAction(action, id)
            if (done) publishNotice("ACCOUNT_SCHEDULE_UPDATED")
            onResult(done)
        }
    }

    fun loadBrainNode(nodeId: String) {
        publishNotice(null)
        viewModelScope.launch { accountRepository.loadBrainNode(nodeId) }
    }

    fun closeBrainNode() {
        accountRepository.clearBrainNode()
    }

    fun loadSkillDetail(path: String) {
        publishNotice(null)
        viewModelScope.launch { accountRepository.loadSkillDetail(path) }
    }

    fun closeSkillDetail() {
        accountRepository.clearSkillDetail()
    }

    fun loadDreamFile(name: String) {
        publishNotice(null)
        viewModelScope.launch { accountRepository.loadDreamFile(name) }
    }

    fun closeDreamFile() {
        accountRepository.clearDreamFile()
    }

    fun updateBehavior(behavior: String, onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val version = accountRepository.behavior.value.data?.version
            if (version == null) {
                onResult(false)
                return@launch
            }
            val saved = accountRepository.updateBehavior(behavior, version)
            if (saved) {
                publishNotice("SAVED")
            } else if (accountRepository.behavior.value.errorCode == "E_VERSION_CONFLICT") {
                publishNotice("BEHAVIOR_CONFLICT")
                accountRepository.loadBehavior()
            }
            onResult(saved)
        }
    }

    fun updateTimeZone(timeZone: String?, onResult: (Boolean) -> Unit) {
        publishNotice(null)
        viewModelScope.launch {
            val saved = accountRepository.updateTimeZone(timeZone?.trim()?.ifBlank { null })
            if (saved) publishNotice("SAVED")
            onResult(saved)
        }
    }

    override fun onCleared() {
        vaultRepository.lock()
        super.onCleared()
    }
}

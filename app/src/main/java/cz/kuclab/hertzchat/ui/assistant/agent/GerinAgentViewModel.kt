package cz.kuclab.hertzchat.ui.assistant.agent

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.data.agent.GerinAgentNotice
import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.data.agent.GerinAgentState
import cz.kuclab.hertzchat.network.agent.AgentProgress
import cz.kuclab.hertzchat.data.agent.OAuthCallback
import cz.kuclab.hertzchat.data.agent.parseGerinOAuthCallback
import cz.kuclab.hertzchat.data.agent.features.GerinPreviewRepository
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentAttachmentKind
import cz.kuclab.hertzchat.network.agent.AgentJobDraft
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.agentAttachmentKind
import cz.kuclab.hertzchat.network.agent.features.AgentFilePreviewMeta
import cz.kuclab.hertzchat.network.agent.isValidOutgoingAgentTool
import cz.kuclab.hertzchat.media.MediaStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GerinAgentDownload(
    val file: File,
    val mimeType: String,
    val fileName: String,
    val openWhenReady: Boolean,
)

@HiltViewModel
class GerinAgentViewModel @Inject constructor(
    private val repository: GerinAgentRepository,
    private val mediaStorage: MediaStorage,
    private val previewRepository: GerinPreviewRepository,
) : ViewModel() {
    /**
     * Screen chrome state with high-frequency job-stream fields stripped, so a
     * draft token or typing tick does not recompose the whole Gerin transcript.
     */
    val state: StateFlow<GerinAgentState> = repository.state
        .map { current ->
            current.copy(
                progress = null,
                jobTyping = false,
                jobTypingUntilEpochMs = 0L,
                agentDrafts = emptyList(),
                activityLabel = null,
                activityStep = null,
                activityTools = emptyMap(),
            )
        }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            repository.state.value.copy(
                progress = null,
                jobTyping = false,
                jobTypingUntilEpochMs = 0L,
                agentDrafts = emptyList(),
                activityLabel = null,
                activityStep = null,
                activityTools = emptyMap(),
            ),
        )
    val progress: StateFlow<AgentProgress?> = repository.state
        .map { it.progress }
        .stateIn(viewModelScope, SharingStarted.Eagerly, repository.state.value.progress)
    val messages = repository.messages
    val authorizationUrl = repository.authorizationUrl

    private val _draft = MutableStateFlow("")
    private val draftVersion = AtomicLong(0L)
    private val sendClickGate = AgentSendClickGate()
    val draft: StateFlow<String> = _draft.asStateFlow()
    private val _pending = MutableStateFlow<List<AgentOutgoingAttachment>>(emptyList())
    val pending: StateFlow<List<AgentOutgoingAttachment>> = _pending.asStateFlow()

    /** Structured tools selected for the next send; validated and capped at 8. */
    private val _pendingTools = MutableStateFlow<List<AgentTool>>(emptyList())
    val pendingTools: StateFlow<List<AgentTool>> = _pendingTools.asStateFlow()

    // Live job-stream state, exposed as immutable flows for the Screen.
    val jobTyping: StateFlow<Boolean> = repository.state
        .map { it.jobTyping }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Ephemeral partial ASSISTANT answer text for a draft bubble; never persisted. */
    val agentDrafts: StateFlow<List<AgentJobDraft>> = repository.state
        .map { it.agentDrafts }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Server-provided short activity label; null means localized UI fallback. */
    val activityLabel: StateFlow<String?> = repository.state
        .map { it.activityLabel }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val activityStep: StateFlow<String?> = repository.state
        .map { it.activityStep }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val activityTools: StateFlow<Map<String, Boolean>> = repository.state
        .map { it.activityTools }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    private val _noticeCodes = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val noticeCodes: SharedFlow<String> = _noticeCodes.asSharedFlow()
    private val _downloads = MutableSharedFlow<GerinAgentDownload>(extraBufferCapacity = 4)
    val downloads: SharedFlow<GerinAgentDownload> = _downloads.asSharedFlow()

    init {
        repository.restore()
        viewModelScope.launch {
            repository.notices.collect { notice: GerinAgentNotice -> _noticeCodes.emit(notice.code) }
        }
        viewModelScope.launch(Dispatchers.Default) {
            repository.messages.collect { messages ->
                warmGerinAgentMessageRows(messages)
            }
        }
    }

    fun onDraftChange(value: String) {
        draftVersion.incrementAndGet()
        _draft.value = value
    }

    fun beginPairing() {
        viewModelScope.launch { repository.beginPairing() }
    }

    fun authorizationLaunched() = repository.authorizationLaunched()

    fun cancelPairing() = repository.cancelPairing()

    fun handleCallback(uri: Uri) {
        viewModelScope.launch {
            val callback = try {
                parseGerinOAuthCallback(uri)
            } catch (error: Throwable) {
                repository.completePairing(OAuthCallback.Error("invalid_callback"))
                _noticeCodes.emit("PAIRING_FAILED")
                return@launch
            }
            repository.completePairing(callback)
        }
    }

    fun stageAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            uris.forEach { uri ->
                try {
                    val attachment = repository.stageAttachment(uri)
                    val maximum = state.value.limits.maxAttachments
                    _pending.update { current ->
                        if (current.size >= maximum) current else current + attachment
                    }
                    if (_pending.value.none { it.path == attachment.path }) {
                        repository.removeStagedAttachment(attachment)
                        _noticeCodes.emit("TOO_MANY_ATTACHMENTS")
                    }
                } catch (error: Throwable) {
                    _noticeCodes.emit("ATTACHMENT_REJECTED")
                }
            }
        }
    }

    fun removePending(attachment: AgentOutgoingAttachment) {
        _pending.update { current -> current.filterNot { it.path == attachment.path } }
        repository.removeStagedAttachment(attachment)
    }

    /** Toggles one structured tool; invalid tools and selections over 8 are ignored. */
    fun togglePendingTool(tool: AgentTool) {
        _pendingTools.update { current ->
            when {
                current.contains(tool) -> current.filterNot { it == tool }
                current.size >= GerinAgentContract.MAX_TOOLS -> current
                !isValidOutgoingAgentTool(tool) -> current
                else -> current + tool
            }
        }
    }

    fun removePendingTool(tool: AgentTool) {
        _pendingTools.update { current -> current.filterNot { it == tool } }
    }

    fun clearPendingTools() {
        _pendingTools.value = emptyList()
    }

    fun send() {
        val text = _draft.value
        val version = draftVersion.get()
        val attachments = _pending.value
        val tools = _pendingTools.value
        // Empty text is accepted when tools (or attachments) are selected.
        if (text.isBlank() && attachments.isEmpty() && tools.isEmpty()) return
        // This CAS runs synchronously on the UI thread. Repeated taps cannot
        // queue duplicate coroutines while the first send waits for Room/network.
        if (!sendClickGate.tryBegin()) return
        val sentPaths = attachments.mapTo(hashSetOf()) { it.path }
        if (draftVersion.get() == version) _draft.value = ""
        try {
            repository.sendMessage(
                text = text,
                attachments = attachments,
                tools = tools,
                onAccepted = {
                    try {
                        _pending.update { current -> current.filterNot { it.path in sentPaths } }
                        _pendingTools.value = emptyList()
                    } finally {
                        sendClickGate.finish()
                    }
                },
                onRejected = {
                    if (draftVersion.get() == version && _draft.value.isEmpty()) _draft.value = text
                    sendClickGate.finish()
                },
            )
        } catch (error: Throwable) {
            sendClickGate.finish()
            throw error
        }
    }

    fun retrySync() = repository.syncNow()

    fun backfillHistory() = repository.backfillHistory()

    suspend fun previewMeta(fileId: String): AgentFilePreviewMeta =
        previewRepository.meta(fileId)

    suspend fun previewPage(fileId: String, page: Int): ByteArray =
        previewRepository.page(fileId, page)

    fun stopWork(jobId: String) = repository.stopWork(jobId)

    fun retryOutbox() = repository.retryOutbox()

    fun startForeground() = repository.startForeground()

    fun stopForeground() = repository.stopForeground()

    fun resyncConfirmed() = repository.resyncConfirmed()

    fun revoke() = repository.revoke()

    fun setNotifyEnabled(enabled: Boolean) = repository.setNotifyEnabled(enabled)

    fun notifyAttachmentOpenFailed() {
        viewModelScope.launch { _noticeCodes.emit("DOWNLOAD_FAILED") }
    }

    fun download(message: AgentMessage, attachment: AgentAttachment, openWhenReady: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // A file already on disk opens immediately. The checksum pass in
                // downloadAttachment still runs afterwards and repairs a bad cache.
                val cached = if (openWhenReady) repository.cachedLocalAttachment(attachment) else null
                if (cached != null &&
                    agentAttachmentKind(attachment.fileName, attachment.mimeType) == AgentAttachmentKind.FILE
                ) {
                    _downloads.emit(
                        GerinAgentDownload(
                            cached,
                            attachment.mimeType,
                            attachment.fileName,
                            true,
                        ),
                    )
                    runCatching { repository.downloadAttachment(message, attachment) }
                    return@launch
                }
                val download = repository.downloadAttachment(message, attachment)
                val previewKind = agentAttachmentKind(attachment.fileName, download.mimeType)
                if (openWhenReady && previewKind == AgentAttachmentKind.FILE) {
                    _downloads.emit(
                        GerinAgentDownload(download.file, download.mimeType, download.fileName, true),
                    )
                } else if (!openWhenReady) {
                    val saved = mediaStorage.saveToPublic(
                        download.file,
                        download.mimeType,
                        download.fileName,
                    )
                    _noticeCodes.emit(if (saved.isSuccess) "DOWNLOAD_SAVED" else "DOWNLOAD_FAILED")
                }
                // Image/video open downloads into the existing native bubble viewer;
                // the updated localPath replaces the file row without an external intent.
            } catch (error: Throwable) {
                _noticeCodes.emit("DOWNLOAD_FAILED")
            }
        }
    }

    fun saveDownload(download: GerinAgentDownload) {
        viewModelScope.launch(Dispatchers.IO) {
            val saved = mediaStorage.saveToPublic(download.file, download.mimeType, download.fileName)
            _noticeCodes.emit(if (saved.isSuccess) "DOWNLOAD_SAVED" else "DOWNLOAD_FAILED")
        }
    }

    override fun onCleared() {
        repository.stopForeground()
        super.onCleared()
    }
}

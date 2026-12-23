package cz.kuclab.hertzchat.ui.assistant.agent

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.data.agent.GerinAgentNotice
import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.data.agent.OAuthCallback
import cz.kuclab.hertzchat.data.agent.parseGerinOAuthCallback
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentAttachmentKind
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import cz.kuclab.hertzchat.network.agent.agentAttachmentKind
import cz.kuclab.hertzchat.media.MediaStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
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
) : ViewModel() {
    val state = repository.state
    val messages = repository.messages
    val authorizationUrl = repository.authorizationUrl

    private val _draft = MutableStateFlow("")
    private val draftVersion = AtomicLong(0L)
    val draft: StateFlow<String> = _draft.asStateFlow()
    private val _pending = MutableStateFlow<List<AgentOutgoingAttachment>>(emptyList())
    val pending: StateFlow<List<AgentOutgoingAttachment>> = _pending.asStateFlow()
    private val _noticeCodes = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val noticeCodes: SharedFlow<String> = _noticeCodes.asSharedFlow()
    private val _downloads = MutableSharedFlow<GerinAgentDownload>(extraBufferCapacity = 4)
    val downloads: SharedFlow<GerinAgentDownload> = _downloads.asSharedFlow()

    init {
        repository.restore()
        viewModelScope.launch {
            repository.notices.collect { notice: GerinAgentNotice -> _noticeCodes.emit(notice.code) }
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

    fun send() {
        val text = _draft.value
        val version = draftVersion.get()
        val attachments = _pending.value
        if (text.isBlank() && attachments.isEmpty()) return
        val sentPaths = attachments.mapTo(hashSetOf()) { it.path }
        repository.sendMessage(text, attachments) {
            if (draftVersion.get() == version) _draft.value = ""
            _pending.update { current -> current.filterNot { it.path in sentPaths } }
        }
    }

    fun retrySync() = repository.syncNow()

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

    override fun onCleared() {
        repository.stopForeground()
        super.onCleared()
    }
}

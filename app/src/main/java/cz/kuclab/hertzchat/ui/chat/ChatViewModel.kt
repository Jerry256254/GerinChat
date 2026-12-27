package cz.kuclab.hertzchat.ui.chat

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.db.ContactDao
import cz.kuclab.hertzchat.data.db.MessageDao
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.ThreadReadStateDao
import cz.kuclab.hertzchat.data.db.ThreadReadStateEntity
import cz.kuclab.hertzchat.data.model.MessageBatch
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.data.repository.DebouncedDraftSaver
import cz.kuclab.hertzchat.data.repository.DraftStore
import cz.kuclab.hertzchat.data.repository.P2pChatService
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import cz.kuclab.hertzchat.media.MediaStorage
import cz.kuclab.hertzchat.network.p2p.I2pState
import cz.kuclab.hertzchat.p2p.ActiveChatTracker
import cz.kuclab.hertzchat.p2p.MessageNotifier
import cz.kuclab.hertzchat.ui.chatlist.isGerinContactId
import cz.kuclab.hertzchat.ui.common.MediaViewerNoticeBus
import cz.kuclab.hertzchat.ui.common.PendingAttachment
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val messageDao: MessageDao,
    private val contactDao: ContactDao,
    private val readStateDao: ThreadReadStateDao,
    private val p2pChatService: P2pChatService,
    private val settingsRepository: SettingsRepository,
    private val draftStore: DraftStore,
    identityKeyManager: IdentityKeyManager,
    private val mediaStorage: MediaStorage,
    private val activeChatTracker: ActiveChatTracker,
    private val messageNotifier: MessageNotifier,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val contactId: String = checkNotNull(savedStateHandle["contactId"])
    val isSelf: Boolean = contactId == identityKeyManager.contactId()
    private val draftSaver = DebouncedDraftSaver(draftStore, contactId, viewModelScope)
    private val visibleIncomingMessages = MutableStateFlow<List<MessageEntity>>(emptyList())

    init {
        // The peer dials while the user reads/types - the first send then finds
        // a live connection instead of paying the multi-second I2P dial.
        p2pChatService.warmConnection(contactId)
        // Local-only unread watermark, driven by rows actually visible in the
        // LazyColumn while this activity is foregrounded. Merely creating a
        // ViewModel, opening a chat off-screen, or backgrounding the app never
        // marks anything read and no read receipt is sent to the peer.
        viewModelScope.launch {
            combine(
                visibleIncomingMessages,
                activeChatTracker.activeThreadId,
                activeChatTracker.appInForeground,
            ) { visible, activeThread, foreground -> Triple(visible, activeThread, foreground) }
                .distinctUntilChanged()
                .collect { (visible, activeThread, foreground) ->
                    if (!foreground || activeThread != contactId || visible.isEmpty()) return@collect
                    val newestVisible = visible.maxOf { it.timestamp }
                    val previous = readStateDao.lastSeenAt(contactId) ?: 0L
                    if (newestVisible > previous) {
                        readStateDao.upsert(ThreadReadStateEntity(contactId, newestVisible))
                    }
                    // Cancel only alerts for rows on screen. Newer messages that the
                    // user has not reached keep both their badge and notification.
                    messageNotifier.dismissMessages(contactId, visible)
                }
        }
    }

    fun setVisibleIncomingMessages(messages: List<MessageEntity>) {
        visibleIncomingMessages.value = messages
    }

    /** Composition owns visibility so forward navigation cannot leave a hidden thread marked open. */
    fun setThreadVisible(visible: Boolean) {
        if (visible) {
            activeChatTracker.setActiveThread(contactId)
            messageNotifier.dismissThread(contactId)
        } else {
            activeChatTracker.clearActiveThread(contactId)
        }
    }

    override fun onCleared() {
        draftSaver.flush(_draft.value)
        super.onCleared()
    }

    private val _draft = MutableStateFlow("")
    val draft: StateFlow<String> = _draft

    init {
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) { draftStore.get(contactId) }
            // Do not paint over text typed while the cold-start read was running.
            if (draftSaver.canRestore()) _draft.value = restored
        }
    }

    private val _contactNickname = MutableStateFlow("")
    val contactNickname: StateFlow<String> = _contactNickname

    private val _contactAvatarPath = MutableStateFlow<String?>(null)
    val contactAvatarPath: StateFlow<String?> = _contactAvatarPath

    /** The add-friend QR payload for this contact (HertzId JSON, the same shape the scanner parses) - ours when this is the self chat. */
    private val _contactQrText = MutableStateFlow<String?>(null)
    val contactQrText: StateFlow<String?> = _contactQrText
    private val _contactQrLoading = MutableStateFlow(true)
    val contactQrLoading: StateFlow<Boolean> = _contactQrLoading
    private val qrJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    private val _imageJpegQuality = MutableStateFlow(70)
    val imageJpegQuality: StateFlow<Int> = _imageJpegQuality

    /** One-shot user-facing notices (cold-start deferred send, ...). */
    private val _userNotice = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val userNotice: SharedFlow<String> = _userNotice

    /** Attachments staged in the input tray - sent together with the message, never alone. */
    private val _pending = MutableStateFlow<List<PendingAttachment>>(emptyList())
    val pending: StateFlow<List<PendingAttachment>> = _pending

    init {
        viewModelScope.launch {
            // Observed, not one-shot: the header/details refresh live when the peer's
            // PROFILE_UPDATE or AVATAR transfer lands while the chat is open.
            contactDao.observeContact(contactId).collect { contact ->
                _contactNickname.value = contact?.nickname.orEmpty()
                // Own photo is already on this device - showing it never depends on I2P
                // round-tripping an AVATAR transfer to yourself.
                _contactAvatarPath.value = if (isSelf) {
                    mediaStorage.selfAvatarFile().takeIf { it.exists() }?.absolutePath
                } else {
                    contact?.avatarPath
                }
                if (!isSelf) {
                    _contactQrText.value = contact?.let {
                        qrJson.encodeToString(
                            cz.kuclab.hertzchat.network.p2p.HertzId.serializer(),
                            cz.kuclab.hertzchat.network.p2p.HertzId(
                                contactId = it.contactId,
                                nickname = it.nickname,
                                identityKeyBase64 = android.util.Base64.encodeToString(it.identityKeyBytes, android.util.Base64.NO_WRAP),
                                i2pDestination = it.i2pDestination,
                            ),
                        )
                    }
                    // The first database emission resolves loading; null after it
                    // is a steady missing-contact state, not an infinite spinner.
                    _contactQrLoading.value = false
                }
            }
        }
        if (isSelf) {
            viewModelScope.launch {
                combine(
                    p2pChatService.i2pDestination,
                    p2pChatService.i2pState,
                ) { address, state -> address to state }.collect { (address, state) ->
                    val hasDestination = !address.isNullOrBlank()
                    _contactQrText.value = if (hasDestination) {
                        p2pChatService.myHertzId()?.let { id ->
                            qrJson.encodeToString(cz.kuclab.hertzchat.network.p2p.HertzId.serializer(), id)
                        }
                    } else {
                        null
                    }
                    // Only pre-connection states are real work. STOPPED, or
                    // CONNECTED without a destination, is a static unavailable state.
                    _contactQrLoading.value = !hasDestination &&
                        (state == I2pState.NOT_STARTED || state == I2pState.STARTING)
                }
            }
        }
        viewModelScope.launch {
            _imageJpegQuality.value = when (settingsRepository.settings.first().mediaQuality) {
                "HIGH" -> 85
                "BALANCED" -> 70
                else -> 95
            }
        }
        // Accept-time pushes can miss while the fresh session settles - opening the
        // chat pulls the peer's profile again when their photo is missing, so new
        // contacts' pictures appear without anyone re-saving anything.
        if (!isSelf) {
            viewModelScope.launch {
                val contact = contactDao.find(contactId)
                val avatarFile = contact?.avatarPath?.let { java.io.File(it) }
                if (contact != null && (avatarFile == null || !avatarFile.exists())) {
                    p2pChatService.requestProfile(contactId)
                }
            }
        }
    }

    val uiState = messageDao.observeMessages(contactId)
        .map { messages -> ChatUiState(messages = messages) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ChatUiState())

    fun onDraftChange(value: String) {
        _draft.value = value
        draftSaver.save(value)
    }

    fun send() {
        val text = _draft.value.trim()
        val staged = _pending.value
        if (text.isEmpty() && staged.isEmpty()) return
        val hasText = text.isNotEmpty()
        val batch = if ((hasText && staged.isNotEmpty()) || staged.size > 1) {
            MessageBatch(
                id = UUID.randomUUID().toString(),
                index = 0,
                total = staged.size + if (hasText) 1 else 0,
                sentAt = System.currentTimeMillis(),
            )
        } else {
            null
        }
        if (hasText) p2pChatService.sendText(contactId, text, batch)
        if (staged.isNotEmpty()) {
            // The composer clears as soon as the batch is handed off. Files stay
            // alive until the IO sends finish, so early removal cannot truncate them.
            detachPending(staged)
            viewModelScope.launch(Dispatchers.IO) {
                // Bounded pool: parallel enough to hide I2P latency, small enough that
                // a photo burst cannot exhaust sockets, file handles or heap.
                val pool = Semaphore(2)
                staged.mapIndexed { index, attachment ->
                    async {
                        pool.withPermit {
                            p2pChatService.sendMediaAwait(
                                contactId = contactId,
                                sourceFile = attachment.file,
                                mimeType = attachment.mimeType,
                                kind = attachment.kind,
                                fileName = attachment.fileName,
                                batch = batch?.copy(index = index + if (hasText) 1 else 0),
                            )
                        }
                    }
                }.awaitAll()
                deletePendingFiles(staged)
            }
        }
        _draft.value = ""
        draftSaver.clear()
    }

    /** Stages picked bytes without sending - they go out with [send] together with the message. */
    fun stageAttachment(bytes: ByteArray, mimeType: String, kind: PayloadKind, fileName: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(context.cacheDir, "pending").apply { mkdirs() }
            val ext = mediaStorage.extensionFor(mimeType)
            val file = File(dir, "pending_${System.currentTimeMillis()}_${(0..9999).random()}.$ext")
            file.writeBytes(bytes)
            _pending.value = _pending.value + PendingAttachment(file, mimeType, kind, fileName)
        }
    }

    /**
     * Stages a picked document/video straight off its content stream - copying to
     * the pending file in 64KB blocks, so a large attachment never sits in RAM.
     * (Edited photos still arrive as bytes via [stageAttachment]; those already
     * went through an in-memory editor and are JPEG-capped.)
     */
    fun stageAttachmentUri(uri: Uri, kind: PayloadKind) = stageAttachments(listOf(uri), kind)

    /** Copies a multi-select in input order with at most two content providers open at once. */
    fun stageAttachments(uris: List<Uri>, kind: PayloadKind) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val pool = Semaphore(2)
            val staged = uris.map { uri ->
                async { pool.withPermit { copyPendingAttachment(uri, kind) } }
            }.awaitAll().filterNotNull()
            _pending.value = _pending.value + staged
        }
    }

    private fun copyPendingAttachment(uri: Uri, kind: PayloadKind): PendingAttachment? {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(uri.toString().substringAfterLast('.', ""))
            ?: "application/octet-stream"
        val dir = File(context.cacheDir, "pending").apply { mkdirs() }
        val ext = mediaStorage.extensionFor(mimeType)
        val file = File(dir, "pending_${System.currentTimeMillis()}_${(0..9999).random()}.$ext")
        val staged = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            } ?: error(context.getString(R.string.attachment_open_failed))
        }.isSuccess
        if (!staged || file.length() <= 0) {
            runCatching { file.delete() }
            return null
        }
        return PendingAttachment(file, mimeType, kind, displayNameOf(uri).takeIf { kind == PayloadKind.FILE })
    }

    fun removePending(attachment: PendingAttachment) {
        _pending.value = _pending.value - attachment
        viewModelScope.launch(Dispatchers.IO) { runCatching { attachment.file.delete() } }
    }

    private fun detachPending(sent: List<PendingAttachment>) {
        val sentPaths = sent.map { it.file.absolutePath }.toSet()
        _pending.value = _pending.value.filterNot { it.file.absolutePath in sentPaths }
    }

    /** Called on IO after every send has finished; never delete a source before then. */
    private fun deletePendingFiles(sent: List<PendingAttachment>) {
        sent.forEach { runCatching { it.file.delete() } }
    }

    fun sendVoice(file: File, durationMs: Long) {
        if (!file.exists() || file.length() <= 0L) {
            runCatching { file.delete() }
            _userNotice.tryEmit(context.getString(R.string.voice_send_failed))
            return
        }
        // Delete only from the service callback. Unlike a cancellable await,
        // this keeps the source alive even if the screen/ViewModel is closed
        // while the independent IO send is still copying or chunking it.
        p2pChatService.sendMedia(
            contactId = contactId,
            sourceFile = file,
            mimeType = "audio/m4a",
            kind = PayloadKind.VOICE,
            fileName = file.name,
            durationMs = durationMs,
            onComplete = { sent ->
                // The private outgoing copy remains in media storage for retry/history.
                runCatching { file.delete() }
                if (!sent) _userNotice.tryEmit(context.getString(R.string.voice_send_failed))
            },
        )
    }

    /** In-chat find - LIKE wildcards in the query are escaped so they match literally. */
    suspend fun searchInChat(rawQuery: String): List<MessageEntity> {
        val escaped = rawQuery.trim()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        if (escaped.isEmpty()) return emptyList()
        return messageDao.searchInThread(contactId, escaped)
    }

    /** Wipes this conversation locally only - the contact, trust and Signal session stay untouched. */
    fun clearChat() {
        viewModelScope.launch { messageDao.deleteAllForContact(contactId) }
    }

    /** Saves an attachment to shared storage (Gallery/Downloads) and reports where it landed. */
    fun downloadMessage(message: MessageEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val file = message.mediaPath?.let { File(it) }
            if (file == null || !file.exists()) {
                val notice = context.getString(R.string.media_file_unavailable)
                MediaViewerNoticeBus.post(notice)
                _userNotice.emit(notice)
                return@launch
            }
            mediaStorage.saveToPublic(file, message.mediaMimeType, message.mediaFileName ?: file.name)
                .onSuccess { location ->
                    val notice = context.getString(R.string.media_saved_to, location)
                    MediaViewerNoticeBus.post(notice)
                    _userNotice.emit(notice)
                }
                .onFailure {
                    val notice = context.getString(R.string.media_save_failed)
                    MediaViewerNoticeBus.post(notice)
                    _userNotice.emit(notice)
                }
        }
    }

    fun blockContact() {
        if (isGerinContactId(contactId)) return
        viewModelScope.launch { contactDao.setBlocked(contactId, true) }
    }

    /** The user-facing filename behind a content:// uri, so a received file arrives named as it was sent. */
    private fun displayNameOf(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
}

data class ChatUiState(
    val messages: List<cz.kuclab.hertzchat.data.db.MessageEntity> = emptyList(),
)

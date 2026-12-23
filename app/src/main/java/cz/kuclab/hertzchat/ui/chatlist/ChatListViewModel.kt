package cz.kuclab.hertzchat.ui.chatlist

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.data.db.ContactDao
import cz.kuclab.hertzchat.data.db.GroupDao
import cz.kuclab.hertzchat.data.db.MessageDao
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.db.LogicalMessageGroup
import cz.kuclab.hertzchat.data.db.groupLogicalMessages
import cz.kuclab.hertzchat.data.repository.AppSettings
import cz.kuclab.hertzchat.data.repository.IncomingFriendRequest
import cz.kuclab.hertzchat.data.repository.P2pChatService
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import cz.kuclab.hertzchat.media.MediaStorage
import cz.kuclab.hertzchat.p2p.P2pServiceStarter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ChatListItemKind { CONTACT, GROUP, GERIN }

internal data class GerinRowState(
    val pinState: GerinPinState,
    val preview: GerinPreview?,
)

data class ChatListItem(
    val contactId: String,
    val nickname: String,
    val avatarPath: String?,
    val pinned: Boolean,
    val pinOrder: Int = 0,
    val lastMessagePreview: String?,
    val lastMessageAt: Long?,
    val kind: ChatListItemKind = ChatListItemKind.CONTACT,
    /** True for the auto-added contact that is this device's own identity - see P2pChatService.ensureSelfContact(). */
    val isSelf: Boolean = false,
    /** Blocked rows stay visible on Home but cannot be opened, pinned or badged. */
    val isBlocked: Boolean = false,
    /** Incoming messages newer than the last-seen watermark - drives the unread dot. */
    val unreadCount: Int = 0,
)

@HiltViewModel
class ChatListViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contactDao: ContactDao,
    private val messageDao: MessageDao,
    private val groupDao: GroupDao,
    private val p2pChatService: P2pChatService,
    private val settingsRepository: SettingsRepository,
    private val p2pServiceStarter: P2pServiceStarter,
    private val identityKeyManager: IdentityKeyManager,
    private val mediaStorage: MediaStorage,
    private val agentRepository: GerinAgentRepository,
) : ViewModel() {

    val i2pState = p2pChatService.i2pState.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val bootstrapPercent = p2pChatService.bootstrapPercent.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val bootstrapLabel = p2pChatService.bootstrapLabel.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val i2pError = p2pChatService.i2pError.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val settings = settingsRepository.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AppSettings(),
    )

    fun retryI2p() = p2pChatService.retryI2p()
    fun setDiscoverable(value: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            // Persist first so the service collector never reads the old value and stops a fresh start.
            settingsRepository.setDiscoverable(value)
            if (value) p2pServiceStarter.startIfReady()
        }
    }
    fun setAutoAcceptFriendRequests(value: Boolean) = viewModelScope.launch {
        settingsRepository.setAutoAcceptFriendRequests(value)
    }
    fun setFriendRequestsEnabled(value: Boolean) = viewModelScope.launch {
        settingsRepository.setFriendRequestsEnabled(value)
    }

    /** Own photo for the profile button - re-read whenever contacts change so a new avatar appears without restart. */
    val myAvatarPath = contactDao.observeContacts()
        .map { mediaStorage.selfAvatarFile().takeIf { it.exists() }?.absolutePath }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), mediaStorage.selfAvatarFile().takeIf { it.exists() }?.absolutePath)

    val incomingRequests = combine(
        p2pChatService.incomingRequests,
        contactDao.observeAllContacts(),
    ) { requests, contacts ->
        val contactIds = contacts.mapTo(hashSetOf()) { it.contactId }
        requests.filterNot { it.contactId in contactIds }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun respond(request: IncomingFriendRequest, accept: Boolean) {
        p2pChatService.respondFriendRequest(request, accept)
    }

    // The permanent Gerin row has no database row of its own, so its manual
    // pin/move state lives in private SharedPreferences and is mirrored into a
    // state flow to take part in the same sorted items flow as real threads.
    private val gerinPrefs = context.getSharedPreferences(GERIN_PREFS_NAME, Context.MODE_PRIVATE)
    private val gerinPinState = MutableStateFlow(readGerinPinState())
    private val gerinRowState = combine(
        gerinPinState,
        agentRepository.messages,
    ) { pinState, messages ->
        GerinRowState(pinState, latestGerinPreview(messages, currentPreviewLabels()))
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        GerinRowState(gerinPinState.value, null),
    )

    private fun readGerinPinState() = GerinPinState(
        pinned = gerinPrefs.getBoolean(GERIN_PREF_PINNED, false),
        pinOrder = gerinPrefs.getInt(GERIN_PREF_PIN_ORDER, 0),
    )

    private fun persistGerinPinState(state: GerinPinState) {
        gerinPrefs.edit()
            .putBoolean(GERIN_PREF_PINNED, state.pinned)
            .putInt(GERIN_PREF_PIN_ORDER, state.pinOrder)
            .apply()
        gerinPinState.value = state
    }

    val items = combine(
        contactDao.observeAllContacts(),
        groupDao.observeGroups(),
        messageDao.observeRecent(),
        messageDao.observeUnreadCounts(),
        gerinRowState,
    ) { contacts, groups, recent, unreadCounts, gerinRow ->
        val labels = currentPreviewLabels()
        val unreadByThread = unreadCounts.associate { it.threadId to it.unreadCount }
        // Newest logical message per thread. Batch items share one preview and one
        // position in the list instead of pushing each other through the row.
        val lastByThread = recent.groupBy { it.contactId }
            .mapValues { (_, messages) -> groupLogicalMessages(messages).maxByOrNull { it.newest.timestamp } }

        val myContactId = identityKeyManager.contactId()
        val selfAvatarPath = mediaStorage.selfAvatarFile().takeIf { it.exists() }?.absolutePath
        val contactItems = contacts.map { contact ->
            val last = lastByThread[contact.contactId]
            val isSelf = contact.contactId == myContactId
            ChatListItem(
                contactId = contact.contactId,
                nickname = contact.nickname,
                // Own photo is already on this device - showing it never depends on I2P
                // round-tripping an AVATAR transfer to yourself.
                avatarPath = if (isSelf) selfAvatarPath else contact.avatarPath,
                pinned = contact.pinned && !contact.blocked,
                pinOrder = contact.pinOrder,
                lastMessagePreview = last?.let { previewForLogicalGroup(it, labels) },
                lastMessageAt = last?.newest?.timestamp,
                isSelf = isSelf,
                isBlocked = contact.blocked,
                unreadCount = if (contact.blocked) 0 else (unreadByThread[contact.contactId] ?: 0),
            )
        }

        val groupItems = groups.map { group ->
            val last = lastByThread[group.groupId]
            ChatListItem(
                contactId = group.groupId,
                nickname = group.name,
                avatarPath = null,
                pinned = group.pinned,
                pinOrder = group.pinOrder,
                lastMessagePreview = last?.let { previewForLogicalGroup(it, labels) },
                lastMessageAt = last?.newest?.timestamp,
                kind = ChatListItemKind.GROUP,
                unreadCount = unreadByThread[group.groupId] ?: 0,
            )
        }

        // The permanent Gerin row uses its real local preview and timestamp in
        // exactly the same recency sort as every other conversation. With no
        // messages it stays idle and the shared UI shows the standard empty label.
        val gerinItem = gerinChatListItem(
            nickname = context.getString(R.string.settings_section_assistant),
            subtitle = gerinRow.preview?.text,
            pinState = gerinRow.pinState,
            lastMessageAt = gerinRow.preview?.timestamp,
        )

        // Pinned first (in hand-set order), then most-recently-active (incoming or
        // outgoing alike) - a new message always floats its thread to the top,
        // just under pinned rows.
        sortChatListItems(listOf(gerinItem) + contactItems + groupItems)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Preview labels resolved from the current resources on every emission, so a
     * language change is picked up when the flow re-subscribes after recreate.
     */
    private fun currentPreviewLabels() = ChatListPreviewLabels(
        photo = context.getString(R.string.chatlist_preview_photo),
        video = context.getString(R.string.common_video),
        voice = context.getString(R.string.chatlist_preview_voice),
        file = context.getString(R.string.common_file),
        fromMeFormat = context.getString(R.string.chatlist_preview_from_me),
        textPlusAttachmentsFormat = context.getString(R.string.chatlist_preview_text_plus_attachments),
        photosCountFormat = context.getString(R.string.chatlist_preview_photos_count),
        attachmentsCountFormat = context.getString(R.string.chatlist_preview_attachments_count),
    )

    fun togglePin(item: ChatListItem) {
        if (item.isBlocked) return
        viewModelScope.launch {
            if (!item.pinned) {
                // A fresh pin lands at the bottom of the pinned section - the user
                // moves it up from there if they want it higher.
                val bottom = items.value.filter { it.pinned && !it.isBlocked }.maxOfOrNull { it.pinOrder }?.plus(1) ?: 0
                setPinOrder(item, bottom)
            }
            when (item.kind) {
                ChatListItemKind.GROUP -> groupDao.setPinned(item.contactId, !item.pinned)
                ChatListItemKind.CONTACT -> contactDao.setPinned(item.contactId, !item.pinned)
                ChatListItemKind.GERIN -> persistGerinPinState(gerinPinState.value.copy(pinned = !item.pinned))
            }
        }
    }

    /** Moves a pinned row and normalizes the whole section to unique consecutive orders. */
    fun movePinned(item: ChatListItem, up: Boolean) {
        if (item.isBlocked) return
        viewModelScope.launch {
            val reordered = reorderPinnedItems(items.value, item, up) ?: return@launch
            reordered.forEachIndexed { order, pinnedItem ->
                if (pinnedItem.pinOrder != order) setPinOrder(pinnedItem, order)
            }
        }
    }

    private suspend fun setPinOrder(item: ChatListItem, order: Int) {
        when (item.kind) {
            ChatListItemKind.GROUP -> groupDao.setPinOrder(item.contactId, order)
            ChatListItemKind.CONTACT -> contactDao.setPinOrder(item.contactId, order)
            ChatListItemKind.GERIN -> persistGerinPinState(gerinPinState.value.copy(pinOrder = order))
        }
    }

    fun block(contactId: String) {
        // The permanent Gerin contact is not a real thread and can never be blocked.
        if (isGerinContactId(contactId)) return
        viewModelScope.launch { contactDao.setBlocked(contactId, true) }
    }

    fun unblock(contactId: String) {
        if (isGerinContactId(contactId)) return
        viewModelScope.launch { contactDao.setBlocked(contactId, false) }
    }
}

/**
 * Resource-resolved labels for chat-list previews. Format fields are raw
 * [java.lang.String.format] patterns so every locale can reorder the parts.
 * Tests supply their own explicit labels; production has no hardcoded fallback.
 */
internal data class ChatListPreviewLabels(
    val photo: String,
    val video: String,
    val voice: String,
    val file: String,
    val fromMeFormat: String,
    val textPlusAttachmentsFormat: String,
    val photosCountFormat: String,
    val attachmentsCountFormat: String,
)

/**
 * One-line preview of a thread's newest message: the text itself, or a label for
 * media (which carries no text) - prefixed with who it came from.
 */
internal fun previewFor(
    message: cz.kuclab.hertzchat.data.db.MessageEntity,
    labels: ChatListPreviewLabels,
): String {
    val body = when (message.type) {
        cz.kuclab.hertzchat.data.db.MessageType.TEXT -> message.text.orEmpty().lines().firstOrNull().orEmpty()
        cz.kuclab.hertzchat.data.db.MessageType.IMAGE -> labels.photo
        cz.kuclab.hertzchat.data.db.MessageType.VIDEO -> labels.video
        cz.kuclab.hertzchat.data.db.MessageType.VOICE -> labels.voice
        cz.kuclab.hertzchat.data.db.MessageType.FILE -> message.mediaFileName ?: labels.file
    }
    return if (message.fromMe) String.format(labels.fromMeFormat, body) else body
}

internal fun previewForLogicalGroup(
    group: LogicalMessageGroup,
    labels: ChatListPreviewLabels,
): String {
    val latest = group.newest
    if (group.items.size == 1) return previewFor(latest, labels)
    val text = group.items
        .filter { it.type == MessageType.TEXT && !it.text.isNullOrBlank() }
        .joinToString(" ") { it.text.orEmpty().lines().firstOrNull().orEmpty() }
        .takeIf { it.isNotBlank() }
    val attachments = group.items.count { it.type != MessageType.TEXT }
    val body = when {
        text != null && attachments > 0 -> String.format(labels.textPlusAttachmentsFormat, text, attachments)
        text != null -> text
        attachments > 1 && group.items.all { it.type == MessageType.IMAGE } -> String.format(labels.photosCountFormat, attachments)
        attachments > 1 -> String.format(labels.attachmentsCountFormat, attachments)
        else -> return previewFor(latest, labels)
    }
    return if (latest.fromMe) String.format(labels.fromMeFormat, body) else body
}

/**
 * Chat-list order, extracted pure so the contract stays pinned by [ChatListSortTest]:
 * active rows follow pin/recency rules; blocked rows always stay at the bottom.
 */
internal fun incomingRequestRowKey(contactId: String): String = "request:$contactId"

internal fun chatListRowKey(item: ChatListItem): String = "${item.kind.name}:${item.contactId}"

internal fun sortChatListItems(items: List<ChatListItem>): List<ChatListItem> =
    items.sortedWith(
        compareBy<ChatListItem> { it.isBlocked }
            .thenByDescending { it.pinned }
            // pinOrder belongs only to the pinned partition. Stale orders on
            // unpinned rows must never override message recency.
            .thenBy { if (it.pinned) it.pinOrder else 0 }
            .thenByDescending { it.lastMessageAt ?: 0L },
    )

/** Returns the pinned section after one move, or null at an edge/missing row. */
internal fun reorderPinnedItems(
    items: List<ChatListItem>,
    target: ChatListItem,
    up: Boolean,
): List<ChatListItem>? {
    val pinned = items.filter { it.pinned && !it.isBlocked }
    val index = pinned.indexOfFirst {
        it.contactId == target.contactId && it.kind == target.kind
    }
    if (index == -1) return null
    val destination = if (up) index - 1 else index + 1
    if (destination !in pinned.indices) return null
    return pinned.toMutableList().apply {
        add(destination, removeAt(index))
    }
}

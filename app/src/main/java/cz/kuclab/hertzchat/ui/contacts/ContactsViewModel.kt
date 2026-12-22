package cz.kuclab.hertzchat.ui.contacts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.db.ContactDao
import cz.kuclab.hertzchat.data.db.ContactEntity
import cz.kuclab.hertzchat.data.repository.FriendRequestSendStatus
import cz.kuclab.hertzchat.data.repository.P2pChatService
import cz.kuclab.hertzchat.network.p2p.HertzId
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val p2pChatService: P2pChatService,
    private val contactDao: ContactDao,
    private val identityKeyManager: IdentityKeyManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }

    // Excludes the self contact: it exists so "message yourself" has a normal-looking
    // chat row, but it never has a real Signal session (self-messages are delivered
    // locally, see P2pChatService.isSelf) - picking it here would build a group that
    // tries to send a peer-to-peer invite to yourself and crash with NoSessionException.
    val contacts = contactDao.observeContacts()
        .map { list -> list.filterNot { it.contactId == identityKeyManager.contactId() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Active and blocked contacts stay in one searchable list; [ContactEntity.blocked] drives the row treatment. */
    val contactRows = contactDao.observeAllContacts()
        .map { list -> list.filterNot { it.contactId == identityKeyManager.contactId() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun createGroup(name: String, memberContactIds: List<String>) {
        // Empty members are fine - that's a solo group (just me), members can be added later.
        if (name.isBlank()) return
        p2pChatService.createGroup(name.trim(), memberContactIds)
    }

    fun unblock(contactId: String) = viewModelScope.launch { contactDao.setBlocked(contactId, false) }

    private val _addError = MutableStateFlow<String?>(null)
    val addError: StateFlow<String?> = _addError

    private val _addSuccess = MutableStateFlow(false)
    val addSuccess: StateFlow<Boolean> = _addSuccess

    private val _addInfo = MutableStateFlow<String?>(null)
    val addInfo: StateFlow<String?> = _addInfo

    private val _addSending = MutableStateFlow(false)
    /** True while the request is on its way - the scanner already closed, so the card must show progress instead of silence. */
    val addSending: StateFlow<Boolean> = _addSending

    fun addByHertzId(text: String) {
        val trimmed = text.trim()
        val id = runCatching { json.decodeFromString(HertzId.serializer(), trimmed) }.getOrNull()
        if (id == null) {
            _addError.value = explainUnusableId(trimmed)
            return
        }
        if (id.i2pDestination.isBlank() || id.contactId.isBlank()) {
            _addError.value = context.getString(R.string.contacts_error_incomplete_id)
            return
        }
        _addError.value = null
        _addInfo.value = null
        _addSuccess.value = false
        viewModelScope.launch {
            _addSending.value = true
            try {
                val selfId = withContext(Dispatchers.IO) { identityKeyManager.contactId() }
                if (id.contactId == selfId) {
                    _addInfo.value = context.getString(R.string.contacts_info_own_code)
                    return@launch
                }
                val existing = withContext(Dispatchers.IO) { contactDao.find(id.contactId) }
                if (existing != null) {
                    _addInfo.value = context.getString(R.string.contacts_info_already_saved)
                    return@launch
                }
                p2pChatService.sendFriendRequest(id).fold(
                    onSuccess = { status ->
                        when (status) {
                            FriendRequestSendStatus.SENT -> _addSuccess.value = true
                            FriendRequestSendStatus.ALREADY_TRUSTED ->
                                _addInfo.value = context.getString(R.string.contacts_info_already_saved)
                            FriendRequestSendStatus.SELF ->
                                _addInfo.value = context.getString(R.string.contacts_info_own_code)
                            FriendRequestSendStatus.GROUP ->
                                _addInfo.value = context.getString(R.string.contacts_info_group_id)
                            FriendRequestSendStatus.ALREADY_PENDING ->
                                _addInfo.value = context.getString(R.string.contacts_info_already_pending)
                        }
                    },
                    onFailure = { error ->
                        _addError.value = error.message ?: context.getString(R.string.contacts_error_send_failed)
                    },
                )
            } finally {
                _addSending.value = false
            }
        }
    }

    /**
     * A bare "invalid Gerin ID" gives the user nothing to act on - every failure
     * looked identical whether they scanned the wrong code, the other phone was still
     * connecting, or it runs a version that predates I2P. Each of those needs a
     * different thing done about it, so each says so.
     */
    private fun explainUnusableId(text: String): String {
        if (text.isEmpty()) return context.getString(R.string.contacts_error_empty_code)
        val looksLikeJson = text.startsWith("{") && text.endsWith("}")
        return when {
            // The identity-transfer code from Profil carries the private key material, not
            // a contact - it's for moving your own account to a new phone.
            looksLikeJson && text.contains("\"identityKeyPair\"") ->
                context.getString(R.string.contacts_error_identity_code)
            // Pre-0.9 builds shared a Tor onion address; those can't be reached at all now.
            looksLikeJson && text.contains("\"onionAddress\"") ->
                context.getString(R.string.contacts_error_old_version)
            looksLikeJson ->
                context.getString(R.string.contacts_error_wrong_shape)
            else -> {
                val preview = text.take(30) + if (text.length > 30) "…" else ""
                context.getString(R.string.contacts_error_not_gerin_id, preview)
            }
        }
    }

    fun clearAddSuccess() {
        _addSuccess.value = false
    }

    fun clearAddInfo() {
        _addInfo.value = null
    }
}

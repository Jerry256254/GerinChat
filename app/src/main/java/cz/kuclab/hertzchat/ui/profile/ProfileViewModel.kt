package cz.kuclab.hertzchat.ui.profile

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.repository.P2pChatService
import cz.kuclab.hertzchat.media.MediaStorage
import cz.kuclab.hertzchat.network.p2p.HertzId
import cz.kuclab.hertzchat.network.p2p.I2pState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val profileQrJson = Json { ignoreUnknownKeys = true }

internal fun encodeProfileQrText(destination: String?, hertzId: HertzId?): String? {
    if (destination.isNullOrBlank() || hertzId == null) return null
    return profileQrJson.encodeToString(HertzId.serializer(), hertzId)
}

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val identityKeyManager: IdentityKeyManager,
    private val mediaStorage: MediaStorage,
    private val p2pChatService: P2pChatService,
) : ViewModel() {

    val contactId: String = identityKeyManager.contactId()

    private val _nickname = MutableStateFlow(identityKeyManager.nickname)
    val nickname: StateFlow<String> = _nickname

    fun avatarFile(): File? = mediaStorage.selfAvatarFile().takeIf { it.exists() }

    // Avatar picks overwrite the same stable file path, so this counter is
    // what actually drives recomposition/re-fetch of the image - the path
    // string alone never changes.
    private val _avatarVersion = MutableStateFlow(0)
    val avatarVersion: StateFlow<Int> = _avatarVersion

    /** Last saved nickname - the draft in [_nickname] only commits on explicit save. */
    private val _committedNickname = MutableStateFlow(identityKeyManager.nickname)
    val committedNickname: StateFlow<String> = _committedNickname

    val i2pError = p2pChatService.i2pError.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun retryI2p() = p2pChatService.retryI2p()

    /** Null until I2P has opened our destination - the QR/ID isn't shareable before that. */
    val myHertzIdQrText: StateFlow<String?> = combine(
        p2pChatService.i2pDestination,
        _committedNickname,
    ) { destination, _ ->
        // Re-read after a committed nickname change; never serialize a null ID as "null".
        encodeProfileQrText(destination, p2pChatService.myHertzId())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** True only while the router can still produce the first destination. */
    val myHertzIdQrLoading: StateFlow<Boolean> = combine(
        p2pChatService.i2pDestination,
        p2pChatService.i2pState,
    ) { address, state ->
        address.isNullOrBlank() &&
            (state == I2pState.NOT_STARTED || state == I2pState.STARTING)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    /** Draft only - typing never writes through, so half-typed names can't leak to contacts. */
    fun onNicknameChange(value: String) {
        _nickname.value = value
    }

    private var nicknameSaveInFlight = false

    /** Commits the draft locally and pushes it to every contact in one sync. */
    fun saveNickname() {
        val value = _nickname.value.trim()
        if (value.isEmpty() || value == _committedNickname.value || nicknameSaveInFlight) return
        nicknameSaveInFlight = true
        viewModelScope.launch {
            try {
                p2pChatService.updateMyNickname(value)
                _committedNickname.value = value
                // Do not overwrite a newer draft typed while the IO write was running.
                if (_nickname.value.trim() == value) _nickname.value = value
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Keep the draft so the user can retry instead of losing their input.
                Log.w(TAG, "Nickname save failed", error)
            } finally {
                nicknameSaveInFlight = false
            }
        }
    }

    private companion object {
        const val TAG = "ProfileViewModel"
    }

    fun onAvatarPicked(jpegBytes: ByteArray) {
        p2pChatService.updateMyAvatar(jpegBytes)
        _avatarVersion.value += 1
    }
}

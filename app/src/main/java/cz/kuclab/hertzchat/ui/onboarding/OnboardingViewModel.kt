package cz.kuclab.hertzchat.ui.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.crypto.IdentityStatus
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import cz.kuclab.hertzchat.locale.LANGUAGE_SYSTEM
import cz.kuclab.hertzchat.locale.LocalePrefs
import cz.kuclab.hertzchat.p2p.P2pServiceStarter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OnboardingState(
    val nickname: String = "",
    val acceptedTerms: Boolean = false,
    val creating: Boolean = false,
    val languageCode: String = LANGUAGE_SYSTEM,
    val identityStatus: IdentityStatus? = null,
    val creationError: String? = null,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val identityKeyManager: IdentityKeyManager,
    private val settingsRepository: SettingsRepository,
    private val p2pServiceStarter: P2pServiceStarter,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingState())
    val state: StateFlow<OnboardingState> = _state

    init {
        _state.value = _state.value.copy(languageCode = LocalePrefs.getLanguageCode(context) ?: LANGUAGE_SYSTEM)
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) { identityKeyManager.identityStatus() }
            _state.value = _state.value.copy(identityStatus = status)
        }
    }

    fun onNicknameChange(value: String) {
        _state.value = _state.value.copy(nickname = value)
    }

    fun onAcceptTermsChange(value: Boolean) {
        _state.value = _state.value.copy(acceptedTerms = value)
    }

    /** Persists to both stores - caller (the Activity) is responsible for recreating to apply it immediately. */
    fun onLanguageChange(code: String) {
        _state.value = _state.value.copy(languageCode = code)
        LocalePrefs.setLanguageCode(context, code)
        viewModelScope.launch { settingsRepository.setLanguageCode(code) }
    }

    fun createIdentity() {
        if (_state.value.creating || _state.value.identityStatus != IdentityStatus.MISSING) return
        _state.value = _state.value.copy(creating = true, creationError = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    identityKeyManager.createIdentityAndPreKeys(_state.value.nickname)
                }
                // Fresh onboarding happens after MainActivity's first onResume.
                // Start now instead of waiting for the user to background/reopen the app.
                p2pServiceStarter.startIfReady()
                _state.value = _state.value.copy(creating = false, identityStatus = IdentityStatus.READY)
            } catch (error: Exception) {
                val status = withContext(Dispatchers.IO) { identityKeyManager.identityStatus() }
                _state.value = _state.value.copy(
                    creating = false,
                    identityStatus = status,
                    creationError = error.message
                        ?: context.getString(R.string.migration_identity_create_failed),
                )
            }
        }
    }
}

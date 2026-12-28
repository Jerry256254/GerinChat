package cz.kuclab.hertzchat.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import cz.kuclab.hertzchat.ui.assistant.agent.warmGerinAgentMessageRows
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class RootViewModel @Inject constructor(
    private val identityKeyManager: IdentityKeyManager,
    private val updateChecker: cz.kuclab.hertzchat.update.UpdateChecker,
    private val agentRepository: GerinAgentRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _startDestination = MutableStateFlow<String?>(null)
    val startDestination: StateFlow<String?> = _startDestination

    /** Signed-in home used after onboarding. Cold start still reads this once. */
    private val _homeDestination = MutableStateFlow(SpawnScreen.DEFAULT)
    val homeDestination: StateFlow<String> = _homeDestination

    /** A newer release found by the cold-start check, if any - navigation offers the update once per launch. */
    private val _startupUpdate = MutableStateFlow<cz.kuclab.hertzchat.update.UpdateInfo?>(null)
    val startupUpdate: StateFlow<cz.kuclab.hertzchat.update.UpdateInfo?> = _startupUpdate

    init {
        // Restore the local timeline immediately, then catch up at process start
        // instead of waiting for the Gerin screen to be opened. restore() is
        // idempotent and still leaves continuous SSE owned by the visible screen.
        agentRepository.restore()
        viewModelScope.launch(Dispatchers.Default) {
            agentRepository.messages.collect { messages ->
                warmGerinAgentMessageRows(messages)
            }
        }
        viewModelScope.launch {
            val hasIdentity = withContext(Dispatchers.IO) { identityKeyManager.hasIdentity }
            val spawnScreen = settingsRepository.settings.first().spawnScreen
            _homeDestination.value = SpawnScreen.sanitize(spawnScreen)
            _startDestination.value = signedInStartDestination(hasIdentity, spawnScreen)
        }
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _homeDestination.value = SpawnScreen.sanitize(settings.spawnScreen)
            }
        }
        viewModelScope.launch {
            // Silent best-effort: a failed check (offline, rate-limited) just means
            // no prompt this launch - settings always allow a manual check.
            updateChecker.checkLatestVersion().fold(
                onSuccess = { info ->
                    if (cz.kuclab.hertzchat.update.isNewerVersion(info.latestVersion, cz.kuclab.hertzchat.BuildConfig.VERSION_NAME)) {
                        _startupUpdate.value = info
                    }
                },
                onFailure = { },
            )
        }
    }
}

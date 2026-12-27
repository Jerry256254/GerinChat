package cz.kuclab.hertzchat.ui.assistant.agent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.data.agent.features.GerinBrowserRepository
import cz.kuclab.hertzchat.data.agent.features.HandoverInactiveException
import cz.kuclab.hertzchat.data.agent.features.featureErrorCode
import cz.kuclab.hertzchat.network.agent.AgentHandover
import cz.kuclab.hertzchat.network.agent.GerinHandoverJson
import cz.kuclab.hertzchat.network.agent.account.AccountBrowserStatus
import cz.kuclab.hertzchat.network.agent.account.AccountBrowserTabs
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GerinBrowserTakeoverState(
    val handover: AgentHandover? = null,
    val preview: Bitmap? = null,
    val status: AccountBrowserStatus? = null,
    val tabs: AccountBrowserTabs? = null,
    val busy: Boolean = false,
    val errorCode: String? = null,
    val ended: Boolean = false,
)

@HiltViewModel
class GerinBrowserViewModel @Inject constructor(
    private val repository: GerinBrowserRepository,
) : ViewModel() {
    private val _manualHandover = MutableStateFlow<AgentHandover?>(null)
    val manualHandover: StateFlow<AgentHandover?> = _manualHandover.asStateFlow()

    private val _takeover = MutableStateFlow(GerinBrowserTakeoverState())
    val takeover: StateFlow<GerinBrowserTakeoverState> = _takeover.asStateFlow()

    private var pollJob: Job? = null
    private var tabsTick = 0

    fun refreshManualHandover() {
        viewModelScope.launch {
            val handover = runCatching { repository.loadHandover() }.getOrNull()
            _manualHandover.value = handover
        }
    }

    fun open(handover: AgentHandover) {
        pollJob?.cancel()
        _takeover.value = GerinBrowserTakeoverState(handover = handover, busy = true)
        pollJob = viewModelScope.launch {
            var active = handover
            if (active.id.isBlank()) {
                val remote = runCatching { repository.loadHandover() }.getOrNull()
                if (remote != null) {
                    active = remote
                    _takeover.update { it.copy(handover = remote) }
                }
            }
            while (isActive) {
                refreshFrame(active)
                delay(PREVIEW_INTERVAL_MS)
            }
        }
    }

    fun closeLocal() {
        pollJob?.cancel()
        pollJob = null
        _takeover.value = GerinBrowserTakeoverState()
    }

    fun click(x: Float, y: Float) {
        val session = currentSession() ?: return
        viewModelScope.launch {
            runCatching { repository.click(session, x.toDouble().coerceIn(0.0, 1.0), y.toDouble().coerceIn(0.0, 1.0)) }
                .onFailure { publishError(it) }
        }
    }

    fun type(text: String) {
        val session = currentSession() ?: return
        val trimmed = text.take(2_000)
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching { repository.type(session, trimmed) }.onFailure { publishError(it) }
        }
    }

    fun pressEnter() {
        val session = currentSession() ?: return
        viewModelScope.launch {
            runCatching { repository.pressEnter(session) }.onFailure { publishError(it) }
        }
    }

    fun scroll(dy: Int) {
        val session = currentSession() ?: return
        viewModelScope.launch {
            runCatching { repository.scroll(session, dy) }.onFailure { publishError(it) }
        }
    }

    fun selectTab(index: Int) {
        val session = currentSession() ?: return
        viewModelScope.launch {
            runCatching { repository.selectTab(session, index) }.onFailure { publishError(it) }
        }
    }

    fun finish(action: String, onClosed: () -> Unit) {
        val handover = _takeover.value.handover ?: return
        viewModelScope.launch {
            try {
                if (handover.id.isNotBlank()) {
                    repository.finish(handover.id, action)
                } else {
                    val remote = repository.loadHandover()
                    if (remote != null && remote.id.isNotBlank()) {
                        repository.finish(remote.id, action)
                    }
                }
                _manualHandover.value = null
                closeLocal()
                onClosed()
            } catch (_: HandoverInactiveException) {
                _manualHandover.value = null
                closeLocal()
                onClosed()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                publishError(error)
            }
        }
    }

    private suspend fun refreshFrame(handover: AgentHandover) {
        try {
            val session = handover.session.ifBlank { GerinHandoverJson.DEFAULT_SESSION }
            val bytes = repository.loadPreview(session)
            val bitmap = if (bytes == null) {
                null
            } else {
                withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
            }
            tabsTick += 1
            val status = if (tabsTick % 2 == 0) runCatching { repository.loadStatus(session) }.getOrNull() else _takeover.value.status
            val tabs = if (tabsTick % 4 == 0) runCatching { repository.loadTabs(session) }.getOrNull() else _takeover.value.tabs
            _takeover.update {
                it.copy(
                    preview = bitmap ?: it.preview,
                    status = status ?: it.status,
                    tabs = tabs ?: it.tabs,
                    busy = false,
                    errorCode = null,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            _takeover.update { it.copy(busy = false, errorCode = error.featureErrorCode()) }
        }
    }

    private fun currentSession(): String? =
        _takeover.value.handover?.session?.ifBlank { GerinHandoverJson.DEFAULT_SESSION }

    private fun publishError(error: Throwable) {
        if (error is CancellationException) throw error
        _takeover.update { it.copy(errorCode = error.featureErrorCode()) }
    }

    companion object {
        const val PREVIEW_INTERVAL_MS = 500L
    }
}

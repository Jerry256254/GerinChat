package cz.kuclab.hertzchat.ui.assistant.agent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.data.agent.features.GerinBrowserRepository
import cz.kuclab.hertzchat.data.agent.features.HandoverInactiveException
import cz.kuclab.hertzchat.data.agent.features.featureErrorCode
import cz.kuclab.hertzchat.network.agent.AgentContractException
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
    val finishing: Boolean = false,
    val errorCode: String? = null,
    val ended: Boolean = false,
)

@HiltViewModel
class GerinBrowserViewModel @Inject constructor(
    private val repository: GerinBrowserRepository,
    @ApplicationContext context: Context,
) : ViewModel() {
    private val finishedPrefs = context.getSharedPreferences(FINISHED_PREFS, Context.MODE_PRIVATE)
    private val _manualHandover = MutableStateFlow<AgentHandover?>(null)
    val manualHandover: StateFlow<AgentHandover?> = _manualHandover.asStateFlow()
    private val _liveHandoverKnown = MutableStateFlow(false)
    val liveHandoverKnown: StateFlow<Boolean> = _liveHandoverKnown.asStateFlow()
    private val _finishedHandoverIds = MutableStateFlow(readFinishedIds())
    val finishedHandoverIds: StateFlow<Set<String>> = _finishedHandoverIds.asStateFlow()

    private val _takeover = MutableStateFlow(GerinBrowserTakeoverState())
    val takeover: StateFlow<GerinBrowserTakeoverState> = _takeover.asStateFlow()

    private var pollJob: Job? = null
    private var statusTick = 0

    fun refreshManualHandover() {
        viewModelScope.launch {
            val result = runCatching { repository.loadHandover() }
            if (result.isSuccess) {
                _liveHandoverKnown.value = true
                _manualHandover.value = result.getOrNull()
            }
        }
    }

    fun rememberFinishedHandover(requestId: String) {
        if (requestId.isBlank()) return
        val next = (_finishedHandoverIds.value + requestId).toList().takeLast(50).toSet()
        _finishedHandoverIds.value = next
        finishedPrefs.edit().putStringSet(FINISHED_KEY, next).apply()
    }

    private fun readFinishedIds(): Set<String> =
        finishedPrefs.getStringSet(FINISHED_KEY, emptySet())?.toSet().orEmpty()

    fun open(handover: AgentHandover) {
        pollJob?.cancel()
        statusTick = 0
        _takeover.value = GerinBrowserTakeoverState(handover = handover, busy = true)
        pollJob = viewModelScope.launch {
            if (handover.id.isBlank()) {
                val remote = runCatching { repository.loadHandover() }.getOrNull()
                if (remote != null) {
                    _takeover.update { current ->
                        current.copy(handover = remote.copy(
                            reason = remote.reason ?: handover.reason,
                            url = remote.url ?: handover.url,
                            session = remote.session.ifBlank { handover.session },
                        ))
                    }
                }
            }
            while (isActive) {
                refreshFrame()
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
                .onSuccess { clearError() }
                .onFailure { publishError(it) }
        }
    }

    fun type(text: String) {
        val session = currentSession() ?: return
        val trimmed = text.take(2_000)
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching { repository.type(session, trimmed) }
                .onSuccess { clearError() }
                .onFailure { publishError(it) }
        }
    }

    fun pressEnter() {
        val session = currentSession() ?: return
        viewModelScope.launch {
            runCatching { repository.pressEnter(session) }
                .onSuccess { clearError() }
                .onFailure { publishError(it) }
        }
    }

    fun scroll(dy: Int) {
        val session = currentSession() ?: return
        viewModelScope.launch {
            runCatching { repository.scroll(session, dy) }
                .onSuccess { clearError() }
                .onFailure { publishError(it) }
        }
    }

    fun selectTab(index: Int) {
        val session = currentSession() ?: return
        val active = _takeover.value.tabs?.activeIndex
        if (active == index) return
        viewModelScope.launch {
            runCatching {
                repository.selectTab(session, index)
                repository.loadTabs(session)
            }.onSuccess { tabs ->
                _takeover.update { it.copy(tabs = tabs, errorCode = null) }
            }.onFailure { publishError(it) }
        }
    }

    fun closeTab(index: Int) {
        val session = currentSession() ?: return
        viewModelScope.launch {
            runCatching {
                repository.closeTab(session, index)
                repository.loadTabs(session)
            }.onSuccess { tabs ->
                _takeover.update { it.copy(tabs = tabs, errorCode = null) }
            }.onFailure { publishError(it) }
        }
    }

    fun finish(action: String, onClosed: () -> Unit) {
        val handover = _takeover.value.handover ?: return
        if (_takeover.value.finishing) return
        viewModelScope.launch {
            _takeover.update { it.copy(finishing = true, errorCode = null) }
            try {
                val requestId = resolveFinishRequestId(handover)
                if (requestId != null) {
                    repository.finish(requestId, action)
                    rememberFinishedHandover(requestId)
                } else {
                    handover.id.takeIf { it.isNotBlank() }?.let(::rememberFinishedHandover)
                }
                _manualHandover.value = null
                _liveHandoverKnown.value = true
                closeLocal()
                onClosed()
            } catch (_: HandoverInactiveException) {
                handover.id.takeIf { it.isNotBlank() }?.let(::rememberFinishedHandover)
                _manualHandover.value = null
                _liveHandoverKnown.value = true
                closeLocal()
                onClosed()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _takeover.update { it.copy(finishing = false) }
                publishError(error)
            }
        }
    }

    /**
     * The live web client posts the message `handover` value as `request`.
     * Channel messages may omit that id, so the active GET handover is the
     * authority immediately before POST /account/browser/handover.
     */
    private suspend fun resolveFinishRequestId(handover: AgentHandover): String? {
        val remoteResult = runCatching { repository.loadHandover() }
        val remote = remoteResult.getOrNull()
        if (remote != null) {
            _takeover.update { current ->
                current.copy(
                    handover = remote.copy(
                        reason = remote.reason ?: handover.reason,
                        url = remote.url ?: handover.url,
                        session = remote.session.ifBlank { handover.session },
                    ),
                )
            }
            if (remote.id.isNotBlank()) return remote.id
        }
        if (handover.id.isNotBlank()) return handover.id
        if (remoteResult.isSuccess && remote == null) {
            // GET succeeded with handover:null and the message had no request id.
            return null
        }
        remoteResult.exceptionOrNull()?.let { throw it }
        throw AgentContractException("Handover request id is missing")
    }

    private suspend fun refreshFrame() {
        val handover = _takeover.value.handover ?: return
        try {
            val session = handover.session.ifBlank { GerinHandoverJson.DEFAULT_SESSION }
            val bytes = repository.loadPreview(session)
            val bitmap = if (bytes == null) {
                null
            } else {
                withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
            }
            statusTick += 1
            val status = if (statusTick % 2 == 0) {
                runCatching { repository.loadStatus(session) }.getOrNull()
            } else {
                _takeover.value.status
            }
            val tabs = runCatching { repository.loadTabs(session) }.getOrNull() ?: _takeover.value.tabs
            _takeover.update {
                it.copy(
                    preview = bitmap ?: it.preview,
                    status = status ?: it.status,
                    tabs = tabs ?: it.tabs,
                    busy = false,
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

    private fun clearError() {
        _takeover.update { it.copy(errorCode = null) }
    }

    private fun publishError(error: Throwable) {
        if (error is CancellationException) throw error
        _takeover.update { it.copy(errorCode = error.featureErrorCode()) }
    }

    companion object {
        const val PREVIEW_INTERVAL_MS = 500L
        private const val FINISHED_PREFS = "gerin_handover_finished"
        private const val FINISHED_KEY = "ids"
    }
}

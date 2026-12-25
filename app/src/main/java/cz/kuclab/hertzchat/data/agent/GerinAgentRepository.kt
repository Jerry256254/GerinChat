package cz.kuclab.hertzchat.data.agent

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import cz.kuclab.hertzchat.BuildConfig
import cz.kuclab.hertzchat.data.db.AgentDao
import cz.kuclab.hertzchat.data.db.AgentLinkEntity
import cz.kuclab.hertzchat.data.db.AgentMessageEntity
import cz.kuclab.hertzchat.data.db.AgentOutboxEntity
import cz.kuclab.hertzchat.data.db.AgentSyncStateEntity
import cz.kuclab.hertzchat.network.agent.AGENT_RECEIPT_REVISION
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentBootstrap
import cz.kuclab.hertzchat.network.agent.AgentChannelEvent
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentDeletedEvent
import cz.kuclab.hertzchat.network.agent.AgentDeliveryState
import cz.kuclab.hertzchat.network.agent.AgentErrorEvent
import cz.kuclab.hertzchat.network.agent.AgentInputRequiredEvent
import cz.kuclab.hertzchat.network.agent.AgentJobActivityEvent
import cz.kuclab.hertzchat.network.agent.AgentJobDraft
import cz.kuclab.hertzchat.network.agent.AgentJobDraftsEvent
import cz.kuclab.hertzchat.network.agent.AgentJobStateEvent
import cz.kuclab.hertzchat.network.agent.AgentJobStepEvent
import cz.kuclab.hertzchat.network.agent.AgentJobStreamEvent
import cz.kuclab.hertzchat.network.agent.AgentJobTypingEvent
import cz.kuclab.hertzchat.network.agent.AgentLimits
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentMessageEvent
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import cz.kuclab.hertzchat.network.agent.AgentPushContract
import cz.kuclab.hertzchat.network.agent.AgentPushPayload
import cz.kuclab.hertzchat.network.agent.AgentProgress
import cz.kuclab.hertzchat.network.agent.AgentProgressEvent
import cz.kuclab.hertzchat.network.agent.AgentSendReceipt
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.AgentStopErrorAction
import cz.kuclab.hertzchat.network.agent.AgentStoppedEvent
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.AgentUnknownEvent
import cz.kuclab.hertzchat.network.agent.advancedAgentNotificationCursor
import cz.kuclab.hertzchat.network.agent.agentCursorBelowRetention
import cz.kuclab.hertzchat.network.agent.agentReceiptPosition
import cz.kuclab.hertzchat.network.agent.agentEchoNeedsReceipt
import cz.kuclab.hertzchat.network.agent.agentReceiptToolsMatch
import cz.kuclab.hertzchat.network.agent.agentStopErrorAction
import cz.kuclab.hertzchat.network.agent.agentMessageOriginAllowed
import cz.kuclab.hertzchat.network.agent.agentRetentionFloor
import cz.kuclab.hertzchat.network.agent.agentSyncRequestAfter
import cz.kuclab.hertzchat.network.agent.isValidAgentAttachmentId
import cz.kuclab.hertzchat.network.agent.isValidAgentLinkId
import cz.kuclab.hertzchat.network.agent.isValidOutgoingAgentToolSelection
import cz.kuclab.hertzchat.network.agent.shouldApplyAgentMessageRevision
import cz.kuclab.hertzchat.network.agent.GerinAgentApi
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.features.GerinFilesApi
import cz.kuclab.hertzchat.network.agent.features.GerinHistoryApi
import cz.kuclab.hertzchat.network.agent.features.GerinHistoryContract
import cz.kuclab.hertzchat.network.agent.features.agentDeleteErrorAction
import cz.kuclab.hertzchat.network.agent.features.AgentDeleteErrorAction
import cz.kuclab.hertzchat.network.agent.features.verifyFileChecksum
import cz.kuclab.hertzchat.network.agent.isAgentMimeAllowed
import cz.kuclab.hertzchat.network.agent.isSupportedAgentDownloadMime
import cz.kuclab.hertzchat.network.agent.resolveAgentAttachmentMimeType
import cz.kuclab.hertzchat.p2p.NtfyPing
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.UnifiedPush
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.decodeAttachments
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.decodeOutgoing
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.encodeAttachments
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.encodeOutgoing
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.mergeReceiptAttachments
import cz.kuclab.hertzchat.data.agent.features.HistoryPaginationTracker
import cz.kuclab.hertzchat.data.agent.features.decodeHistoryToolsForBackfill
import cz.kuclab.hertzchat.data.agent.features.planHistoryMerge
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.toEntity
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.toModel

private const val MAX_AGENT_TEXT_CHARS = 100_000
private const val PAIRING_TTL_MS = 5L * 60L * 1000L
internal const val AGENT_FOREGROUND_POLL_INTERVAL_MS = 8_000L
private const val FOREGROUND_POLL_MAX_BACKOFF_MS = 20_000L
private const val STREAM_HEALTHY_SKIP_POLL_MS = 15_000L
private const val STREAM_MAX_BACKOFF_MS = 15_000L
private const val JOB_STREAM_TICKER_MS = 5_000L
private val REVOKED_CODES = setOf(
    "E_LINK_REVOKED",
    "E_REFRESH_REUSED",
    "E_REFRESH_TOKEN_REUSED",
    "E_TOKEN_FAMILY_REVOKED",
    "invalid_grant",
)

enum class GerinAgentStatus { NOT_PAIRED, PAIRING, CONNECTED, OFFLINE, SYNC_ERROR, REVOKED, CURSOR_EXPIRED }

data class AgentAttachmentDownload(
    val file: File,
    val mimeType: String,
    val fileName: String,
)

data class GerinAgentState(
    val status: GerinAgentStatus = GerinAgentStatus.NOT_PAIRED,
    val hasLink: Boolean = false,
    val busy: Boolean = false,
    val accountLabel: String? = null,
    val deviceName: String? = null,
    val progress: AgentProgress? = null,
    val progressDoneAtEpochMs: Long? = null,
    val progressOrphanedAtEpochMs: Long? = null,
    val agentTerminalEventReceived: Boolean = false,
    val activeJobs: List<ActiveAgentJob> = emptyList(),
    val stopInProgress: Boolean = false,
    val networkOnline: Boolean = false,
    val errorCode: String? = null,
    val limits: AgentLimits = AgentLimits(),
    val notifyEnabled: Boolean = false,
    val oldestSeq: Long? = null,
    val latestSeq: Long? = null,
    /** Live per-job stream state; ephemeral, never persisted. */
    val jobStreamJobId: String? = null,
    val jobTyping: Boolean = false,
    val jobTypingUntilEpochMs: Long = 0L,
    /** Ephemeral partial ASSISTANT answer text for a draft bubble; never persisted. */
    val agentDrafts: List<AgentJobDraft> = emptyList(),
    /** Server-provided short activity label; null means localized UI fallback. */
    val activityLabel: String? = null,
    val activityStep: String? = null,
    /** Fourteen boolean activity codes from the job stream; empty when none received. */
    val activityTools: Map<String, Boolean> = emptyMap(),
    /** History backfill and delete UI state; never a sync cursor. */
    val historyBusy: Boolean = false,
    val historyHasMore: Boolean = false,
    val historyErrorCode: String? = null,
    val deleteInProgressId: String? = null,
)

data class GerinAgentNotice(val code: String)

data class AgentPushUiState(
    val linkId: String,
    val enabled: Boolean,
    val unifiedPushRegistered: Boolean,
    val unifiedPushAttempted: Boolean,
    val ntfyTopic: String?,
    val ntfyServer: String,
)

data class AgentBackgroundSyncResult(
    val linkId: String? = null,
    val messages: List<AgentMessage> = emptyList(),
    val deletedMessages: List<AgentMessage> = emptyList(),
    val errorEvent: AgentPushPayload? = null,
)

internal class NotPairedException : Exception()

/**
 * Owns the native cloud-agent session. P2P service/settings are intentionally
 * not dependencies: this channel is the explicit clearnet exception.
 */
@Singleton
class GerinAgentRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: GerinAgentApi,
    private val filesApi: GerinFilesApi,
    private val oauthStore: GerinOAuthStore,
    private val dao: AgentDao,
    private val historyApi: GerinHistoryApi,
    private val notifier: GerinAgentNotifier,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val operationLock = Mutex()
    /** Short outbox enqueue/publication critical section; never held across network I/O. */
    private val outboxWriteLock = Mutex()
    /** Prevents an older history mapping from publishing after a newer one. */
    private val messageLoadLock = Mutex()
    private val sessionLock = Mutex()
    private val restored = AtomicBoolean(false)
    private val localRestored = AtomicBoolean(false)
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)

    private val _state = MutableStateFlow(GerinAgentState())
    val state: StateFlow<GerinAgentState> = _state.asStateFlow()
    private val _messages = MutableStateFlow<List<AgentMessage>>(emptyList())
    val messages: StateFlow<List<AgentMessage>> = _messages.asStateFlow()
    private val _authorizationUrl = MutableStateFlow<String?>(null)
    val authorizationUrl: StateFlow<String?> = _authorizationUrl.asStateFlow()
    private val _notices = MutableSharedFlow<GerinAgentNotice>(extraBufferCapacity = 32)
    val notices: SharedFlow<GerinAgentNotice> = _notices.asSharedFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshNetworkState()
        override fun onLost(network: Network) = refreshNetworkState()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
            refreshNetworkState()
    }

    init {
        refreshNetworkState()
        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }
    }

    @Volatile private var currentSession: AgentSession? = null
    @Volatile private var currentLink: AgentLinkEntity? = null
    @Volatile private var currentLimits: AgentLimits = AgentLimits()
    @Volatile private var foreground: Boolean = false
    @Volatile private var lastChannelActivityAt: Long = 0L
    private var streamJob: Job? = null
    private var pollJob: Job? = null
    private var jobReconcileCursor: Int = 0
    private val terminalJobs = AgentTerminalJobRegistry()
    private var jobStreamJob: Job? = null
    private var jobStreamTickerJob: Job? = null
    @Volatile private var jobStreamJobId: String? = null
    private var historyJob: Job? = null

    private fun queryNetworkOnline(): Boolean = runCatching {
        val manager = connectivityManager ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        val capabilities = manager.getNetworkCapabilities(network) ?: return@runCatching false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    private fun refreshNetworkState() {
        val online = queryNetworkOnline()
        _state.update {
            it.copy(
                networkOnline = online,
                status = if (!online && it.status == GerinAgentStatus.CONNECTED) {
                    GerinAgentStatus.OFFLINE
                } else {
                    it.status
                },
            )
        }
    }

    /** Loads the local timeline for Home without scheduling any network sync. */
    fun restoreLocal() {
        // A full restore may already have connected the chat; a late Home
        // initialization must not push it back to OFFLINE.
        if (restored.get()) return
        if (!localRestored.compareAndSet(false, true)) return
        scope.launch {
            try {
                restoreLocalSession()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleFailure(error)
            }
        }
    }

    fun restore() {
        if (!restored.compareAndSet(false, true)) return
        scope.launch {
            try {
                if (!restoreLocalSession()) {
                    _state.value = GerinAgentState(networkOnline = queryNetworkOnline())
                    return@launch
                }
                GerinAgentSyncWorker.schedule(context)
                GerinNtfyFallbackControl.kick(context)
                _state.update { it.copy(busy = true) }
                syncNowInternal()
                retryOutboxInternal()
                ensureStreamStarted()
                // Stale-while-revalidate: restoreLocalSession already published
                // the Room cache and cursor sync keeps it current, so a full
                // server backfill only runs when this link never completed one
                // (first open after pairing or an interrupted backfill).
                val restoredLinkId = currentLink?.linkId
                if (restoredLinkId == null || !oauthStore.isHistoryBackfilled(restoredLinkId)) {
                    backfillHistory(silentIfCached = true)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                restored.set(false) // A transient process-start failure must be retryable.
                handleFailure(error)
            }
        }
    }

    private suspend fun restoreLocalSession(): Boolean {
        val session = oauthStore.loadSession() ?: return false
        currentSession = session
        val link = ensureLink(session)
        currentLink = link
        terminalJobs.replaceForLink(link.linkId, oauthStore.loadTerminatedJobs(link.linkId))
        loadMessages(link.linkId)
        val activeJobs = oauthStore.loadActiveJobs(link.linkId)
        _state.update {
            it.copy(
                status = GerinAgentStatus.OFFLINE,
                accountLabel = link.accountLabel,
                deviceName = link.deviceName,
                notifyEnabled = link.notifyEnabled,
                activeJobs = activeJobs,
                busy = false,
            )
        }
        return true
    }

    suspend fun beginPairing(vaultRequested: Boolean = true): String? = withContext(Dispatchers.IO) {
        _state.update { it.copy(status = GerinAgentStatus.PAIRING, busy = true, errorCode = null) }
        try {
            val verifier = GerinOAuth.newCodeVerifier()
            val state = GerinOAuth.newState()
            val deviceName = GerinOAuth.sanitizeDeviceName(Build.MODEL)
            val intent = api.pairingIntent(deviceName, BuildConfig.VERSION_NAME)
            oauthStore.savePending(
                PendingAgentPairing(
                    verifier = verifier,
                    state = state,
                    pairingIntentId = intent.pairingIntentId,
                    createdAtEpochMs = System.currentTimeMillis(),
                    vaultRequested = vaultRequested,
                ),
            )
            val requestedScopes = if (vaultRequested) {
                GerinAgentContract.SCOPES + GerinAgentContract.VAULT_SCOPE
            } else {
                GerinAgentContract.SCOPES
            }
            val url = GerinOAuth.authorizationUrl(intent.pairingIntentId, verifier, state, requestedScopes)
            _authorizationUrl.value = url
            _state.update { it.copy(busy = false, deviceName = deviceName) }
            url
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            handleFailure(error, notify = true)
            null
        }
    }

    fun authorizationLaunched() {
        _authorizationUrl.value = null
    }

    fun cancelPairing() {
        scope.launch {
            oauthStore.clearPending()
            _authorizationUrl.value = null
            _state.update {
                it.copy(
                    status = when {
                        currentSession != null -> GerinAgentStatus.OFFLINE
                        currentLink?.status == "REVOKED" -> GerinAgentStatus.REVOKED
                        else -> GerinAgentStatus.NOT_PAIRED
                    },
                    hasLink = currentLink != null,
                    busy = false,
                    errorCode = null,
                )
            }
        }
    }

    private fun markPairingFailed(errorCode: String) {
        _state.update {
            it.copy(
                status = when {
                    currentSession != null -> GerinAgentStatus.OFFLINE
                    currentLink?.status == "REVOKED" -> GerinAgentStatus.REVOKED
                    else -> GerinAgentStatus.NOT_PAIRED
                },
                hasLink = currentLink != null,
                busy = false,
                errorCode = errorCode,
            )
        }
    }

    suspend fun completePairing(callback: OAuthCallback): Boolean = withContext(Dispatchers.IO) {
        if (callback is OAuthCallback.Error) {
            // Only a callback belonging to this exact pending pairing may clear
            // it. Invalid/foreign error callbacks must not log out or cancel a
            // different pairing attempt.
            val pending = runCatching { oauthStore.loadPending() }.getOrNull()
            val stateMatches = pending != null && callback.state != null &&
                GerinOAuth.constantTimeEquals(pending.state, callback.state)
            if (stateMatches) {
                oauthStore.clearPending()
                markPairingFailed(if (callback.code == "access_denied") "PAIRING_DENIED" else "PAIRING_FAILED")
            } else {
                markPairingFailed("PAIRING_FAILED")
            }
            return@withContext false
        }
        callback as OAuthCallback.Success
        try {
            val pending = oauthStore.loadPending() ?: throw OAuthCallbackException("Pairing session is missing")
            val now = System.currentTimeMillis()
            if (pending.createdAtEpochMs <= 0L || now - pending.createdAtEpochMs > PAIRING_TTL_MS ||
                pending.createdAtEpochMs > now + PAIRING_TTL_MS
            ) {
                oauthStore.clearPending()
                throw OAuthCallbackException("Pairing session expired")
            }
            if (!GerinOAuth.constantTimeEquals(pending.state, callback.state)) {
                // A stale callback must not cancel a newer pairing attempt.
                throw OAuthCallbackException("OAuth state mismatch")
            }
            val token = try {
                api.exchangeCode(callback.code, pending.verifier)
            } catch (error: AgentApiException) {
                if (error.httpStatus in 400..499) oauthStore.clearPending()
                throw error
            }
            oauthStore.clearPending()
            val bootstrap = api.bootstrap(token.accessToken)
            if (token.linkId != null && token.linkId != bootstrap.linkId ||
                token.conversationId != null && token.conversationId != bootstrap.conversationId ||
                token.baselineSeq != null && token.baselineSeq != bootstrap.baselineSeq
            ) {
                throw AgentContractException("Token and bootstrap link mismatch")
            }
            val grantedScopes = token.scopes.ifEmpty { bootstrap.scopes }
            if ("gerin.agent.read" !in grantedScopes || "gerin.agent.write" !in grantedScopes) {
                throw AgentContractException("Required agent scopes were not granted")
            }
            if (!GerinOAuth.vaultScopeConsistent(pending.vaultRequested, grantedScopes)) {
                throw AgentContractException("Vault scope consent mismatch")
            }
            val session = AgentSession(
                accessToken = token.accessToken,
                refreshToken = token.refreshToken,
                expiresAtEpochMs = now + token.expiresInSeconds * 1000L,
                linkId = bootstrap.linkId,
                conversationId = bootstrap.conversationId,
                baselineSeq = bootstrap.baselineSeq,
                scopes = grantedScopes,
            )
            val replacedLinkId = currentLink?.linkId ?: oauthStore.loadSession()?.linkId
            val preserveOptOut = replacedLinkId == session.linkId &&
                oauthStore.isPushUserDisabled(session.linkId)
            withContext(NonCancellable) {
                operationLock.withLock {
                    if (replacedLinkId != null) {
                        unregisterDistributor(replacedLinkId)
                        GerinNtfyFallbackControl.stop(context)
                        oauthStore.clearPushState(replacedLinkId)
                        if (preserveOptOut) oauthStore.setPushUserDisabled(session.linkId, true)
                    }
                    // Persist the credential first. NonCancellable keeps Room and
                    // token storage from being split by navigation-driven cancellation.
                    oauthStore.clearActiveJobs()
                    oauthStore.clearTerminatedJobs()
                    terminalJobs.clear()
                    // Re-pairing never deletes or archives local history. Pending rows
                    // from an older link must fail closed instead of being retried under
                    // a new credential and duplicating a message on the shared feed.
                    // Do this before saving the replacement credential, including when
                    // a server ever reuses the same linkId.
                    dao.failAllPendingOutboxForPairing()
                    dao.failAllOptimisticMessagesForPairing()
                    oauthStore.saveSession(session)
                    currentSession = session
                    val link = AgentLinkEntity(
                        linkId = session.linkId,
                        conversationId = session.conversationId,
                        accountLabel = bootstrap.accountLabel,
                        deviceName = bootstrap.deviceName,
                        scopes = session.scopes.joinToString(" "),
                        baselineSeq = session.baselineSeq,
                        status = "CONNECTED",
                        notifyTopic = null,
                        notifyEnabled = false,
                        createdAtEpochMs = now,
                        lastSeenAtEpochMs = now,
                        archived = false,
                    )
                    dao.upsertLink(link)
                    dao.upsertSyncState(
                        AgentSyncStateEntity(
                            linkId = session.linkId,
                            afterSeq = session.baselineSeq,
                            oldestSeq = session.baselineSeq,
                            latestSeq = session.baselineSeq,
                            lastSyncAtEpochMs = now,
                            lastErrorCode = null,
                            lastNotifiedSeq = session.baselineSeq,
                        ),
                    )
                    currentLink = link
                    currentLimits = bootstrap.limits
                    oauthStore.saveNtfyServer(link.linkId, bootstrap.notify.ntfyServer)
                    GerinAgentSyncWorker.schedule(context)
                    loadMessages(session.linkId)
                    _state.update {
                        it.copy(
                            status = GerinAgentStatus.CONNECTED,
                            hasLink = true,
                            busy = true,
                            accountLabel = bootstrap.accountLabel,
                            deviceName = bootstrap.deviceName,
                            activeJobs = emptyList(),
                            stopInProgress = false,
                            errorCode = null,
                            limits = bootstrap.limits,
                            notifyEnabled = false,
                            oldestSeq = null,
                            latestSeq = null,
                        ).withBootstrapProgress(bootstrap, session.linkId)
                    }
                }
            }
            registerNotifyTopic()
            syncNowInternal()
            retryOutboxInternal()
            ensureStreamStarted()
            backfillHistory()
            true
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            handleFailure(error, notify = true)
            false
        }
    }

    val isForeground: Boolean
        get() = foreground

    fun startForeground() {
        foreground = true
        scope.launch { markCurrentMessagesNotified() }
        ensureStreamStarted()
    }

    private fun ensureStreamStarted() {
        if (!foreground || currentSession == null) return
        if (streamJob?.isActive != true) streamJob = scope.launch { streamLoop() }
        // REST polling is independent from SSE. A stalled socket or a malformed
        // live frame must never be the only reason a finished answer never arrives.
        if (pollJob?.isActive != true) pollJob = scope.launch { foregroundPollLoop() }
        currentLink?.linkId?.let { syncJobStreamLocked(it) }
    }

    fun stopForeground() {
        foreground = false
        streamJob?.cancel()
        streamJob = null
        pollJob?.cancel()
        pollJob = null
        cancelJobStreamLocked(clearEphemeral = true)
        onAppBackgrounded()
    }

    /**
     * App or Gerin screen left the foreground. Push remains primary; a one-shot
     * sync plus a short reply watch close the gap before the 15-minute safety net.
     */
    fun onAppBackgrounded() {
        if (foreground) return
        GerinNtfyFallbackControl.kick(context)
        GerinAgentSyncWorker.scheduleNow(context)
        if (currentSession != null || currentLink != null || _state.value.activeJobs.isNotEmpty()) {
            GerinAgentReplyWatchWorker.schedule(context)
        }
    }

    /** Used by the separate identity-gated background worker. */
    suspend fun hasSession(): Boolean = currentSession != null || oauthStore.loadSession() != null

    suspend fun pushUiState(): AgentPushUiState? = withContext(Dispatchers.IO) {
        val session = currentSession ?: oauthStore.loadSession() ?: return@withContext null
        val link = currentLink?.takeIf { it.linkId == session.linkId } ?: dao.findLink(session.linkId)
        AgentPushUiState(
            linkId = session.linkId,
            enabled = link?.notifyEnabled == true,
            unifiedPushRegistered = oauthStore.loadUnifiedPushRegistration(session.linkId) != null,
            unifiedPushAttempted = oauthStore.isUnifiedPushAttempted(session.linkId),
            ntfyTopic = link?.notifyTopic,
            ntfyServer = oauthStore.loadNtfyServer(session.linkId),
        )
    }

    suspend fun markUnifiedPushAttempted(linkId: String) = withContext(Dispatchers.IO) {
        requireLinkSession(linkId)
        oauthStore.setUnifiedPushAttempted(linkId, true)
    }

    suspend fun ensureUnifiedPushInstance(linkId: String): String = withContext(Dispatchers.IO) {
        requireLinkSession(linkId)
        operationLock.withLock { oauthStore.ensureUnifiedPushInstance(linkId) }
    }

    suspend fun resetUnifiedPushAttempt(linkId: String) = withContext(Dispatchers.IO) {
        requireLinkSession(linkId)
        oauthStore.setUnifiedPushAttempted(linkId, false)
    }

    suspend fun registerUnifiedPushEndpoint(linkId: String, instance: String, endpoint: String) =
        withContext(Dispatchers.IO) {
            val canonical = AgentPushContract.validatedEndpoint(endpoint)
                ?: throw AgentContractException("Invalid UnifiedPush endpoint")
            requireLinkSession(linkId)
            operationLock.withLock {
                // A late distributor callback must never reverse the user's opt-out.
                if (oauthStore.isPushUserDisabled(linkId)) return@withLock
                require(oauthStore.loadUnifiedPushInstance(linkId) == instance) {
                    "UnifiedPush instance is not registered for this link"
                }
                val previous = oauthStore.loadUnifiedPushRegistration(linkId)
                val changed = previous == null || previous.endpoint != canonical || previous.instance != instance
                if (changed) {
                    authorized {
                        api.notifyUnifiedPush(
                            it.accessToken,
                            if (previous == null) "set" else "rotate",
                            canonical,
                        )
                    }
                }
                oauthStore.saveUnifiedPushRegistration(
                    AgentUnifiedPushRegistration(linkId, canonical, instance),
                )
                GerinNtfyFallbackControl.stop(context)
                if (currentSession?.linkId == linkId) {
                    val current = dao.findLink(linkId) ?: throw AgentContractException("Push link is missing")
                    val updated = current.copy(notifyEnabled = true, notifyTopic = null)
                    dao.upsertLink(updated)
                    currentLink = updated
                    _state.update { it.copy(notifyEnabled = true) }
                }
            }
        }

    /** Keeps ntfy as a real fallback when no distributor is available or registration is lost. */
    suspend fun registerNtfyFallback(linkId: String, disableUnified: Boolean = false) =
        withContext(Dispatchers.IO) {
            requireLinkSession(linkId)
            if (oauthStore.isPushUserDisabled(linkId)) {
                GerinNtfyFallbackControl.stop(context)
                return@withContext
            }
            var kickFallback = false
            operationLock.withLock {
                // Re-check under the same lock that serializes endpoint registration.
                if (oauthStore.isPushUserDisabled(linkId)) return@withLock
                val registration = oauthStore.loadUnifiedPushRegistration(linkId)
                val existing = currentLink?.takeIf { it.linkId == linkId } ?: dao.findLink(linkId)
                val activeTopic = existing?.notifyTopic?.takeIf { existing.notifyEnabled }
                if (registration == null && activeTopic != null) {
                    // The fallback is already active. Never rotate its topic just
                    // because a late distributor callback arrived.
                    kickFallback = true
                    return@withLock
                }
                if (!disableUnified && existing?.notifyEnabled == true && registration != null) {
                    return@withLock
                }
                if (registration != null) {
                    authorized { api.notifyUnifiedPush(it.accessToken, "disable") }
                }
                val topic = activeTopic ?: NtfyPing.newTopic()
                authorized { api.notifyTopic(it.accessToken, "set", topic) }
                oauthStore.clearUnifiedPushRegistration(linkId)
                oauthStore.setUnifiedPushAttempted(linkId, true)
                if (currentSession?.linkId == linkId) {
                    val current = dao.findLink(linkId) ?: throw AgentContractException("Push link is missing")
                    val updated = current.copy(notifyEnabled = true, notifyTopic = topic)
                    dao.upsertLink(updated)
                    currentLink = updated
                    _state.update { it.copy(notifyEnabled = true) }
                }
                if (registration != null) unregisterDistributor(linkId)
                kickFallback = true
            }
            if (kickFallback) GerinNtfyFallbackControl.kick(context)
        }

    private suspend fun requireLinkSession(linkId: String): AgentSession {
        val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it }
            ?: throw NotPairedException()
        if (session.linkId != linkId) throw NotPairedException()
        return session
    }

    private fun unregisterDistributor(linkId: String) {
        val instance = runCatching { oauthStore.loadUnifiedPushInstance(linkId) }.getOrNull()
            ?: AgentPushContract.instanceForLink(linkId)
        runCatching { UnifiedPush.unregister(context, instance) }
    }

    /**
     * Polls only the agent topic, performs the normal cursor-checked sync and
     * returns final incoming messages not yet marked as notified. No message
     * content is read from ntfy; only its latest opaque id is used.
     */
    suspend fun backgroundSync(): AgentBackgroundSyncResult = backgroundSyncResult(null, null)

    suspend fun backgroundSyncForPush(linkId: String, payload: AgentPushPayload): AgentBackgroundSyncResult =
        backgroundSyncResult(linkId, payload)

    suspend fun backgroundSyncForWake(linkId: String): AgentBackgroundSyncResult =
        backgroundSyncResult(linkId, null)

    suspend fun markPushEventHandled(linkId: String, eventId: String) = withContext(Dispatchers.IO) {
        requireLinkSession(linkId)
        oauthStore.markPushEventHandled(linkId, eventId)
    }

    private suspend fun backgroundSyncResult(
        expectedLinkId: String?,
        pushPayload: AgentPushPayload?,
    ): AgentBackgroundSyncResult {
        if (foreground) return AgentBackgroundSyncResult(linkId = expectedLinkId)
        val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it }
            ?: return AgentBackgroundSyncResult()
        if (expectedLinkId != null && session.linkId != expectedLinkId) {
            return AgentBackgroundSyncResult()
        }
        if (pushPayload != null && oauthStore.isPushEventHandled(session.linkId, pushPayload.eventId)) {
            return AgentBackgroundSyncResult(linkId = session.linkId)
        }
        val link = ensureLink(session)
        val hasOutbox = dao.retryableOutbox(link.linkId).isNotEmpty()
        if (!link.notifyEnabled && hasOutbox) {
            retryOutboxInternal()
        }
        val before = dao.findSyncState(link.linkId)
        val unifiedPush = oauthStore.loadUnifiedPushRegistration(link.linkId)
        if (unifiedPush == null && link.notifyTopic != null) {
            val latest = NtfyPing.pollLatestId(
                oauthStore.loadNtfyServer(link.linkId),
                link.notifyTopic,
                before?.notifyLastId,
            )
            if (latest != null && latest != before?.notifyLastId) {
                operationLock.withLock {
                    val current = dao.findSyncState(link.linkId) ?: return@withLock
                    dao.upsertSyncState(current.copy(notifyLastId = latest))
                }
            }
        }
        try {
            syncNowInternal(checkBootstrap = false, refreshJobs = false)
        } catch (error: AgentApiException) {
            if (error.httpStatus != 410 && error.code !in setOf("CURSOR_EXPIRED", "E_CURSOR_EXPIRED")) {
                throw error
            }
            // A push is only a wake-up. On an expired cursor, perform the
            // authenticated resync once, then fetch from the new baseline.
            resyncBackground(link.linkId)
            syncNowInternal(checkBootstrap = false, refreshJobs = false)
        }
        retryOutboxInternal()
        return operationLock.withLock {
            val sync = dao.findSyncState(link.linkId)
                ?: return@withLock AgentBackgroundSyncResult(linkId = link.linkId)
            val messages = dao.incomingAgentMessagesAfter(link.linkId, sync.lastNotifiedSeq).map { it.toModel() }
            // Cancellation is idempotent and derived from persisted tombstones.
            // It therefore survives replaced work, periodic syncs and lost push payloads.
            // Each copy keeps its own linkId so shared-conversation tags cancel correctly.
            val deleted = dao.deletedConversationMessages(link.conversationId).map { it.toModel() }
            AgentBackgroundSyncResult(
                linkId = link.linkId,
                messages = if (link.notifyEnabled) messages else emptyList(),
                deletedMessages = deleted,
                errorEvent = pushPayload?.takeIf {
                    it.type == "agent.error" && !_state.value.errorCode.isNullOrBlank()
                },
            )
        }
    }

    private suspend fun resyncBackground(linkId: String) {
        val session = requireLinkSession(linkId)
        authorized { api.resync(it.accessToken) }
        operationLock.withLock {
            val bootstrap = bootstrapInternal(session, allowBaselineAdvance = true)
            val link = currentLink ?: ensureLink(session)
            val previous = dao.findSyncState(link.linkId)
            val after = bootstrap.baselineSeq
            dao.upsertSyncState(
                AgentSyncStateEntity(
                    linkId = link.linkId,
                    afterSeq = after,
                    oldestSeq = after,
                    latestSeq = after,
                    lastSyncAtEpochMs = System.currentTimeMillis(),
                    lastErrorCode = null,
                    notifyLastId = previous?.notifyLastId,
                    lastNotifiedSeq = maxOf(previous?.lastNotifiedSeq ?: after, after),
                ),
            )
        }
        _state.update {
            it.copy(status = GerinAgentStatus.CONNECTED, busy = false, errorCode = null)
        }
    }

    suspend fun markNotified(messages: List<AgentMessage>, postedSeqs: List<Long>) {
        val linkId = messages.firstOrNull()?.linkId ?: return
        if (messages.any { it.linkId != linkId } || currentLink?.linkId != linkId) return
        operationLock.withLock {
            val sync = dao.findSyncState(linkId) ?: return@withLock
            val cursor = advancedAgentNotificationCursor(
                sync.lastNotifiedSeq,
                messages,
                postedSeqs.toSet(),
            )
            if (cursor > sync.lastNotifiedSeq) {
                dao.upsertSyncState(sync.copy(lastNotifiedSeq = cursor))
            }
        }
    }

    suspend fun markCurrentMessagesNotified() {
        val linkId = currentLink?.linkId ?: return
        operationLock.withLock { markCurrentMessagesNotifiedLocked(linkId) }
    }

    /** Caller must hold [operationLock]. */
    private suspend fun markCurrentMessagesNotifiedLocked(linkId: String) {
        if (currentLink?.linkId != linkId) return
        val sync = dao.findSyncState(linkId) ?: return
        val latest = dao.messages(linkId)
            .filter { !it.fromMe && !it.deleted && it.isFinal }
            .maxOfOrNull { it.seq } ?: return
        if (latest > sync.lastNotifiedSeq) {
            dao.upsertSyncState(sync.copy(lastNotifiedSeq = latest))
        }
    }

    fun syncNow() {
        scope.launch {
            try {
                syncNowInternal()
                retryOutboxInternal(echoedOnly = true)
                ensureStreamStarted()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleFailure(error, notify = true)
            }
        }
    }

    fun retryOutbox() {
        scope.launch {
            try {
                retryOutboxInternal()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleFailure(error, notify = true)
            }
        }
    }

    /**
     * Downloads the visible channel history without advancing any event cursor.
     * [silentIfCached] suppresses the error row and notice when the transcript
     * already shows cached messages (automatic backfill on app open); an
     * explicit user retry keeps the visible error feedback.
     */
    fun backfillHistory(silentIfCached: Boolean = false) {
        if (historyJob?.isActive == true) return
        historyJob = scope.launch {
            try {
                backfillHistoryInternal(silentIfCached)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (silentIfCached && _messages.value.isNotEmpty()) {
                    _state.update { it.copy(historyBusy = false) }
                } else {
                    _state.update { it.copy(historyBusy = false, historyErrorCode = "HISTORY_FAILED") }
                    _notices.tryEmit(GerinAgentNotice("HISTORY_FAILED"))
                }
            }
        }
    }

    /** Requests deletion; the new-seq message.deleted broadcast remains authoritative. */
    fun deleteMessage(message: AgentMessage) {
        scope.launch {
            try {
                deleteMessageInternal(message)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _notices.tryEmit(GerinAgentNotice("DELETE_FAILED"))
            } finally {
                _state.update { it.copy(deleteInProgressId = null) }
            }
        }
    }

    private suspend fun backfillHistoryInternal(silentIfCached: Boolean = false) {
        val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it }
            ?: throw NotPairedException()
        val link = ensureLink(session)
        val tracker = HistoryPaginationTracker()
        var before: String? = null
        _state.update {
            it.copy(historyBusy = true, historyHasMore = false, historyErrorCode = null)
        }
        try {
            withFreshAgentSession { valid ->
                if (GerinHistoryContract.SCOPE_READ !in valid.scopes) {
                    throw AgentContractException("History read scope is missing")
                }
                while (true) {
                    val page = historyApi.history(valid.accessToken, before = before)
                    tracker.registerPage(page, before)?.let { error ->
                        throw AgentContractException(error)
                    }
                    var rejectedTools = false
                    operationLock.withLock {
                        if (currentLink?.linkId != link.linkId) {
                            throw AgentContractException("History belongs to an inactive link")
                        }
                        val existing = dao.conversationMessagesIncludingHidden(link.conversationId).map { it.toModel() }
                        val plan = planHistoryMerge(existing, page, link.linkId)
                        plan.toInsert.forEach { insert ->
                            val decodedTools = decodeHistoryToolsForBackfill(insert.history)
                            if (decodedTools.conflict != null) {
                                rejectedTools = true
                            }
                            val local = insert.message.copy(
                                tools = decodedTools.tools,
                                contentJson = insert.history.content?.toString(),
                                spacesJson = insert.history.spaces?.toString() ?: "[]",
                            )
                            // This is a new message row only. Sync state, retention
                            // and notification cursors are deliberately untouched.
                            dao.upsertMessage(local.toEntity())
                        }
                    }
                    if (rejectedTools) {
                        _notices.tryEmit(GerinAgentNotice("HISTORY_CONFLICT"))
                    }
                    loadMessages(link.linkId)
                    _state.update {
                        it.copy(historyHasMore = page.hasMore && page.nextBefore != null)
                    }
                    if (!page.hasMore || page.nextBefore == null) break
                    before = page.nextBefore
                }
            }
            // Full pagination finished: this link's history is now cached in
            // Room, so future app opens can skip the automatic backfill and
            // show the stale cache immediately. A marker-write failure must
            // not flag the successful backfill as failed.
            runCatching { oauthStore.markHistoryBackfilled(link.linkId) }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (!silentIfCached || _messages.value.isEmpty()) {
                val code = if (error is AgentApiException) error.code else "HISTORY_FAILED"
                _state.update { it.copy(historyErrorCode = code) }
                _notices.tryEmit(GerinAgentNotice("HISTORY_FAILED"))
            }
        } finally {
            _state.update { it.copy(historyBusy = false) }
        }
    }

    private suspend fun deleteMessageInternal(message: AgentMessage) {
        val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it }
            ?: throw NotPairedException()
        val link = ensureLink(session)
        if (message.deleted || dao.findLink(message.linkId)?.conversationId != link.conversationId) {
            throw AgentContractException("Message does not belong to the active conversation")
        }
        _state.update { it.copy(deleteInProgressId = message.messageId, errorCode = null) }
        try {
            withFreshAgentSession { valid ->
                if (GerinHistoryContract.SCOPE_WRITE !in valid.scopes) {
                    throw AgentContractException("History write scope is missing")
                }
                historyApi.deleteMessage(valid.accessToken, message.messageId)
            }
            // Do not tombstone or remove the row here. The broadcast may arrive
            // through SSE or this immediate REST reconciliation.
            try {
                syncNowInternal()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                // The DELETE succeeded; a later sync can still deliver the event.
            }
        } catch (error: AgentApiException) {
            val notice = when (agentDeleteErrorAction(error)) {
                AgentDeleteErrorAction.MESSAGE_BUSY -> "MESSAGE_BUSY"
                AgentDeleteErrorAction.MESSAGE_NOT_FOUND -> "MESSAGE_NOT_FOUND"
                AgentDeleteErrorAction.FAIL -> "DELETE_FAILED"
            }
            _notices.tryEmit(GerinAgentNotice(notice))
        }
    }

    /** Stops only the rendered job. No offline stop is queued and no queue-wide cancel is implied. */
    fun stopWork(jobId: String) {
        scope.launch {
            try {
                val online = queryNetworkOnline()
                _state.update { it.copy(networkOnline = online) }
                if (!online) {
                    _state.update { it.copy(status = GerinAgentStatus.OFFLINE, busy = false) }
                    return@launch
                }
                val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it }
                    ?: throw NotPairedException()
                val link = ensureLink(session)
                var attempted = false
                operationLock.withLock {
                    // A click carries the rendered id. If a newer job became current while
                    // this coroutine waited, this stale click must not stop that newer job.
                    val active = oauthStore.loadActiveJobs(link.linkId)
                        .stopJobForClick(jobId) ?: return@withLock
                    if (_state.value.stopInProgress) return@withLock
                    val wasCurrent = oauthStore.loadActiveJobs(link.linkId).currentStopJob()?.jobId == active.jobId
                    attempted = true
                    _state.update {
                        it.copy(
                            stopInProgress = true,
                            errorCode = if (wasCurrent) null else it.errorCode,
                        )
                    }
                    try {
                        val snapshot = authorized { api.stopJob(it.accessToken, active.jobId) }
                        if (snapshot.jobId != active.jobId ||
                            snapshot.conversationId != link.conversationId ||
                            snapshot.messageId != active.messageId
                        ) {
                            throw AgentContractException("Stop response job identity mismatch")
                        }
                        removeActiveJobLocked(link.linkId, active.jobId)
                        onMainJobTerminalLocked(link.linkId, active.jobId)
                        _state.update {
                            it.copy(
                                status = GerinAgentStatus.CONNECTED,
                                busy = false,
                                errorCode = if (wasCurrent) null else it.errorCode,
                            )
                        }
                        val notice = when {
                            snapshot.alreadyTerminal && snapshot.stopped -> "STOP_ALREADY_STOPPED"
                            snapshot.alreadyTerminal -> "STOP_ALREADY_TERMINAL"
                            snapshot.stopped -> "STOP_CONFIRMED"
                            else -> "STOP_ALREADY_TERMINAL"
                        }
                        _notices.tryEmit(GerinAgentNotice(notice))
                    } catch (error: AgentApiException) {
                        when (agentStopErrorAction(error)) {
                            AgentStopErrorAction.RETRY_UNCONFIRMED -> {
                                // The job is durably chyba/E_ZRUSENO, but remote worker
                                // cancellation is unconfirmed. Keep an explicit retry.
                                upsertActiveJobLocked(
                                    active.copy(
                                        state = "chyba",
                                        code = "E_ZRUSENO",
                                        stopUnconfirmed = true,
                                    ),
                                )
                                _state.update { state ->
                                    state.copy(
                                        status = GerinAgentStatus.CONNECTED,
                                        busy = false,
                                        errorCode = if (wasCurrent) error.code else state.errorCode,
                                    ).withProgress(
                                        if (wasCurrent) null else state.progress,
                                        System.currentTimeMillis(),
                                    )
                                }
                                _notices.tryEmit(GerinAgentNotice("STOP_UNCONFIRMED"))
                            }
                            AgentStopErrorAction.JOB_NOT_FOUND -> {
                                removeActiveJobLocked(link.linkId, active.jobId)
                                onMainJobTerminalLocked(link.linkId, active.jobId)
                                _state.update {
                                    it.copy(
                                        status = GerinAgentStatus.CONNECTED,
                                        busy = false,
                                        errorCode = if (wasCurrent) null else it.errorCode,
                                    )
                                }
                                _notices.tryEmit(GerinAgentNotice("STOP_NOT_FOUND"))
                            }
                            AgentStopErrorAction.FAIL -> throw error
                        }
                    } finally {
                        _state.update { it.copy(stopInProgress = false) }
                    }
                }
                if (attempted) syncNowInternal()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleFailure(error, notify = true)
            }
        }
    }

    fun sendMessage(
        text: String,
        attachments: List<AgentOutgoingAttachment>,
        tools: List<AgentTool> = emptyList(),
        onRejected: () -> Unit = {},
        onAccepted: () -> Unit = {},
    ) {
        val cleanText = text.trim()
        // Empty text is accepted when structured tools are selected; the
        // server stores its own placeholder for that case.
        if (cleanText.isEmpty() && attachments.isEmpty() && tools.isEmpty()) {
            onRejected()
            return
        }
        val clientMessageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val optimisticLinkId = currentLink?.linkId ?: currentSession?.linkId
        val optimistic = optimisticLinkId?.let { linkId ->
            optimisticOutgoingMessage(
                linkId = linkId,
                clientMessageId = clientMessageId,
                text = cleanText,
                createdAtEpochMs = now,
                attachments = attachments,
                tools = tools,
            )
        }
        // Publish on the send tap, before Room, link lookup or the network.
        if (optimistic != null) {
            publishOptimisticOutgoing(optimistic, now)
            onAccepted()
        }
        scope.launch {
            var accepted = optimistic != null
            try {
                val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it } ?: throw NotPairedException()
                val link = ensureLink(session)
                if (cleanText.length > MAX_AGENT_TEXT_CHARS) throw AgentContractException("Message text is too long")
                if (!isValidOutgoingAgentToolSelection(tools)) throw AgentContractException("Invalid tool selection")
                validateOutgoing(attachments)
                val persisted = optimisticOutgoingMessage(
                    linkId = link.linkId,
                    clientMessageId = clientMessageId,
                    text = cleanText,
                    createdAtEpochMs = now,
                    attachments = attachments,
                    tools = tools,
                )
                if (!accepted) {
                    publishOptimisticOutgoing(persisted, now)
                    accepted = true
                    onAccepted()
                } else if (optimistic != null && optimistic.linkId != link.linkId) {
                    _messages.update { current ->
                        current.map { message ->
                            if (message.messageId == clientMessageId) persisted else message
                        }
                    }
                }
                outboxWriteLock.withLock {
                    dao.upsertMessage(persisted.toEntity())
                    dao.upsertOutbox(
                        AgentOutboxEntity(
                            clientMessageId = clientMessageId,
                            linkId = link.linkId,
                            text = cleanText,
                            attachmentsJson = encodeOutgoing(attachments),
                            state = "PENDING",
                            createdAtEpochMs = now,
                            attempts = 0,
                            lastErrorCode = null,
                            toolsJson = AgentToolCodec.encode(tools),
                        ),
                    )
                    loadMessages(link.linkId)
                }
                GerinAgentReplyWatchWorker.schedule(context)
                operationLock.withLock {
                    sendOutboxRowLocked(clientMessageId)
                }
                // Pull the answer immediately; SSE remains only a fast supplement.
                syncNowInternal()
                ensureStreamStarted()
            } catch (error: Throwable) {
                if (!accepted) {
                    onRejected()
                } else {
                    _messages.update { current ->
                        current.map { message ->
                            if (message.messageId == clientMessageId &&
                                message.deliveryState == AgentDeliveryState.SENDING
                            ) {
                                message.copy(deliveryState = AgentDeliveryState.FAILED)
                            } else {
                                message
                            }
                        }
                    }
                }
                if (error is CancellationException) throw error
                handleFailure(error, notify = true)
            }
        }
    }

    private fun optimisticOutgoingMessage(
        linkId: String,
        clientMessageId: String,
        text: String,
        createdAtEpochMs: Long,
        attachments: List<AgentOutgoingAttachment>,
        tools: List<AgentTool>,
    ): AgentMessage = AgentMessage(
        linkId = linkId,
        messageId = clientMessageId,
        clientMessageId = clientMessageId,
        sourceLinkId = linkId,
        seq = 0L,
        fromMe = true,
        text = text,
        createdAtEpochMs = createdAtEpochMs,
        deliveryState = AgentDeliveryState.SENDING,
        attachments = attachments.map {
            AgentAttachment(
                attachmentId = it.attachmentId ?: it.clientUploadId,
                fileName = it.fileName,
                mimeType = it.mimeType,
                sizeBytes = it.sizeBytes,
                localPath = it.path,
            )
        },
        tools = tools,
    )

    private fun publishOptimisticOutgoing(message: AgentMessage, now: Long) {
        _messages.update { current ->
            if (current.any { it.messageId == message.messageId }) current
            else current + message
        }
        _state.update {
            it.withProgress(AgentProgress("thinking"), now).copy(errorCode = null)
        }
    }

    suspend fun stageAttachment(uri: Uri): AgentOutgoingAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = AgentAttachmentValidator.safeDisplayName(
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            },
        )
        // Document providers frequently expose a content:// URI without an
        // extension and with application/octet-stream. Resolve the real display
        // name before enforcing the allowlist; explicit conflicting MIME still
        // wins and is rejected by the content validator rather than overridden.
        val mime = resolveAgentAttachmentMimeType(displayName, resolver.getType(uri))
        val limits = currentLimits
        if (!isAgentMimeAllowed(mime, limits.allowedMimeTypes)) {
            throw AgentContractException("Attachment MIME is not allowed")
        }
        val directory = File(context.filesDir, "agent_uploads").apply { mkdirs() }
        val file = File(directory, UUID.randomUUID().toString())
        try {
            resolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > limits.maxFileBytes) throw AgentContractException("Attachment is too large")
                        output.write(buffer, 0, read)
                    }
                }
            } ?: throw AgentContractException("Attachment could not be opened")
            val validatedMime = AgentAttachmentValidator.validate(file, mime, limits)
            AgentOutgoingAttachment(
                clientUploadId = UUID.randomUUID().toString(),
                path = file.absolutePath,
                fileName = displayName,
                mimeType = validatedMime,
                sizeBytes = file.length(),
            )
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
    }

    fun removeStagedAttachment(attachment: AgentOutgoingAttachment) {
        scope.launch { runCatching { File(attachment.path).delete() } }
    }

    suspend fun downloadAttachment(
        message: AgentMessage,
        attachment: AgentAttachment,
    ): AgentAttachmentDownload = withContext(Dispatchers.IO) {
        val session = currentSession ?: throw NotPairedException()
        val messageConversationId = dao.findLink(message.linkId)?.conversationId
        if (messageConversationId != session.conversationId || message.deleted) {
            throw AgentContractException("Attachment is not available")
        }
        if (message.attachments.none { it.attachmentId == attachment.attachmentId }) {
            throw AgentContractException("Attachment does not belong to this message")
        }
        if (!isValidAgentAttachmentId(attachment.attachmentId) ||
            attachment.sizeBytes < 0L ||
            attachment.sizeBytes > GerinAgentContract.MAX_ATTACHMENT_DOWNLOAD_BYTES
        ) {
            throw AgentContractException("Attachment id or size is not allowed")
        }

        attachment.localPath?.let { path ->
            val existing = File(path)
            if (existing.isFile) {
                val cached = runCatching {
                    val mime = AgentAttachmentValidator.validateDownload(
                        existing,
                        attachment.mimeType,
                        attachment.fileName,
                    )
                    if (attachment.sizeBytes > 0L && existing.length() != attachment.sizeBytes) {
                        throw AgentContractException("Cached attachment size mismatch")
                    }
                    if (attachment.checksum != null && !verifyFileChecksum(existing, attachment.checksum)) {
                        throw AgentContractException("Cached attachment checksum mismatch")
                    }
                    AgentAttachmentDownload(
                        existing,
                        mime,
                        AgentAttachmentValidator.safeDisplayName(attachment.fileName),
                    )
                }.getOrNull()
                if (cached != null) return@withContext cached
                existing.delete()
            }
        }

        val meta = authorized { valid ->
            filesApi.meta(valid.accessToken, attachment.attachmentId)
        }
        if (meta.id != attachment.attachmentId ||
            meta.sizeBytes < 0L ||
            meta.sizeBytes > GerinAgentContract.MAX_ATTACHMENT_DOWNLOAD_BYTES ||
            (attachment.sizeBytes > 0L && meta.sizeBytes != attachment.sizeBytes)
        ) {
            throw AgentContractException("Attachment metadata does not match the message")
        }
        val declaredMime = resolveAgentAttachmentMimeType(meta.filename, meta.mime)
        if (!isSupportedAgentDownloadMime(declaredMime)) {
            throw AgentContractException("Attachment MIME is not allowed")
        }

        val directory = File(
            context.filesDir,
            "agent_downloads/${UUID.nameUUIDFromBytes(session.linkId.toByteArray())}",
        )
        val destination = File(directory, attachment.attachmentId)
        val validatedMime = try {
            authorized { valid ->
                api.download(
                    valid.accessToken,
                    attachment.attachmentId,
                    destination,
                    GerinAgentContract.MAX_ATTACHMENT_DOWNLOAD_BYTES,
                )
            }
            val mime = AgentAttachmentValidator.validateDownload(
                destination,
                meta.mime,
                meta.filename,
            )
            if (destination.length() != meta.sizeBytes) {
                throw AgentContractException("Downloaded attachment size mismatch")
            }
            if (meta.checksum != null && !verifyFileChecksum(destination, meta.checksum)) {
                throw AgentContractException("Downloaded attachment checksum mismatch")
            }
            mime
        } catch (error: Throwable) {
            destination.delete()
            throw error
        }

        val displayName = AgentAttachmentValidator.safeDisplayName(
            meta.filename.ifBlank { attachment.fileName },
        )
        val updated = message.copy(
            attachments = message.attachments.map {
                if (it.attachmentId == attachment.attachmentId) {
                    it.copy(
                        fileName = displayName,
                        mimeType = validatedMime,
                        sizeBytes = meta.sizeBytes,
                        localPath = destination.absolutePath,
                        checksum = meta.checksum,
                    )
                } else {
                    it
                }
            },
        )
        operationLock.withLock {
            dao.upsertMessage(updated.toEntity())
            loadMessages(session.linkId)
        }
        AgentAttachmentDownload(destination, validatedMime, displayName)
    }

    fun resyncConfirmed() {
        scope.launch {
            try {
                val session = currentSession ?: throw NotPairedException()
                authorized { api.resync(it.accessToken) }
                operationLock.withLock {
                    val bootstrap = bootstrapInternal(session, allowBaselineAdvance = true)
                    val link = currentLink ?: ensureLink(session)
                    val after = bootstrap.baselineSeq
                    dao.upsertSyncState(
                        AgentSyncStateEntity(
                            linkId = link.linkId,
                            afterSeq = after,
                            oldestSeq = bootstrap.baselineSeq,
                            latestSeq = bootstrap.baselineSeq,
                            lastSyncAtEpochMs = System.currentTimeMillis(),
                            lastErrorCode = null,
                            lastNotifiedSeq = after,
                        ),
                    )
                }
                syncNowInternal()
                ensureStreamStarted()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleFailure(error, notify = true)
            }
        }
    }

    fun revoke() {
        scope.launch {
            val session = currentSession
            if (session == null) {
                operationLock.withLock { finishLocalRevocationLocked(null) }
                return@launch
            }
            _state.update { it.copy(busy = true, errorCode = null) }
            try {
                api.revoke(session.refreshToken)
                operationLock.withLock { finishLocalRevocationLocked(session.linkId) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                val definitivelyRevoked = error is AgentApiException &&
                    (error.code in REVOKED_CODES || error.code == "E_LINK_NOT_FOUND" ||
                        error.code == "E_UNAUTHENTICATED")
                if (definitivelyRevoked) {
                    operationLock.withLock { finishLocalRevocationLocked(session.linkId, error.code) }
                } else {
                    // Fail closed: an uncertain network/server result must not
                    // destroy the only credential or make the device look logged out.
                    val code = (error as? AgentApiException)?.code ?: "REVOKE_SERVER_FAILED"
                    _state.update { it.copy(busy = false, errorCode = code) }
                    _notices.tryEmit(GerinAgentNotice("REVOKE_SERVER_FAILED"))
                }
            }
        }
    }

    private suspend fun finishLocalRevocationLocked(linkId: String?, errorCode: String? = null) {
        val pushLinkId = linkId ?: currentLink?.linkId ?: currentSession?.linkId
        if (pushLinkId != null) {
            unregisterDistributor(pushLinkId)
            notifier.cancelAllForLink(pushLinkId)
            GerinNtfyFallbackControl.stop(context)
            runCatching { oauthStore.clearPushState(pushLinkId) }
        }
        runCatching { oauthStore.clearSession() }
        runCatching { oauthStore.clearPending() }
        terminalJobs.clear()
        GerinAgentSyncWorker.cancel(context)
        currentSession = null
        val link = currentLink?.takeIf { linkId == null || it.linkId == linkId } ?: currentLink
        if (link != null) {
            dao.failAllPendingOutboxForPairing()
            dao.failAllOptimisticMessagesForPairing()
            val revoked = link.copy(
                status = "REVOKED",
                notifyEnabled = false,
                notifyTopic = null,
                lastSeenAtEpochMs = System.currentTimeMillis(),
            )
            dao.upsertLink(revoked)
            currentLink = revoked
        }
        stopForeground()
        _state.update {
            it.copy(
                status = GerinAgentStatus.REVOKED,
                busy = false,
                activeJobs = emptyList(),
                stopInProgress = false,
                errorCode = errorCode,
                notifyEnabled = false,
            ).withProgress(null, System.currentTimeMillis())
        }
        if (link != null) {
            try {
                loadMessages(link.linkId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                // The credential is already definitively revoked; a local render
                // failure must not turn that into an uncertain logout result.
            }
        }
    }

    fun setNotifyEnabled(enabled: Boolean) {
        scope.launch {
            try {
                val session = currentSession ?: throw NotPairedException()
                val link = ensureLink(session)
                if (enabled) {
                    operationLock.withLock {
                        oauthStore.setPushUserDisabled(link.linkId, false)
                    }
                    registerNtfyFallback(link.linkId)
                    // Leave ntfy active as a fallback while the next foreground
                    // resume attempts the event-driven UnifiedPush transport.
                    oauthStore.setUnifiedPushAttempted(link.linkId, false)
                } else {
                    var registration: AgentUnifiedPushRegistration? = null
                    operationLock.withLock {
                        // Persist opt-out before any network call. Late callbacks and
                        // retries then fail closed even if the server is unreachable.
                        oauthStore.setPushUserDisabled(link.linkId, true)
                        registration = oauthStore.loadUnifiedPushRegistration(link.linkId)
                        if (currentSession?.linkId == link.linkId) {
                            val current = dao.findLink(link.linkId)
                            if (current != null) {
                                val updated = current.copy(notifyEnabled = false, notifyTopic = null)
                                dao.upsertLink(updated)
                                currentLink = updated
                                _state.update { it.copy(notifyEnabled = false) }
                            }
                        }
                        oauthStore.clearUnifiedPushRegistration(link.linkId)
                        oauthStore.setUnifiedPushAttempted(link.linkId, false)
                    }
                    GerinNtfyFallbackControl.stop(context)
                    notifier.cancelAllForLink(link.linkId)
                    if (registration != null) unregisterDistributor(link.linkId)
                    if (registration != null) {
                        authorized { api.notifyUnifiedPush(it.accessToken, "disable") }
                    } else {
                        authorized { api.notifyTopic(it.accessToken, "disable") }
                    }
                    if (currentLink?.linkId == link.linkId) markCurrentMessagesNotified()
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleFailure(error, notify = true)
            }
        }
    }

    private suspend fun registerNotifyTopic() {
        val session = currentSession ?: return
        val link = currentLink ?: ensureLink(session)
        try {
            registerNtfyFallback(link.linkId)
            oauthStore.setUnifiedPushAttempted(link.linkId, false)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            _notices.tryEmit(GerinAgentNotice("NOTIFY_SETUP_FAILED"))
        }
    }

    private suspend fun validateOutgoing(attachments: List<AgentOutgoingAttachment>) {
        val limits = currentLimits
        if (attachments.size > limits.maxAttachments) throw AgentContractException("Too many attachments")
        attachments.forEach { attachment ->
            val file = File(attachment.path)
            AgentAttachmentValidator.validate(file, attachment.mimeType, limits)
            if (file.length() != attachment.sizeBytes || attachment.sizeBytes < 0L) {
                throw AgentContractException("Attachment changed before sending")
            }
        }
        if (attachments.sumOf { File(it.path).length() } > limits.maxTotalBytes) {
            throw AgentContractException("Attachments are too large")
        }
    }

    private suspend fun retryOutboxInternal(echoedOnly: Boolean = false) = operationLock.withLock {
        val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it } ?: return@withLock
        val link = ensureLink(session)
        dao.retryableOutbox(link.linkId).forEach { row ->
            if (echoedOnly) {
                val echoed = dao.findByOriginClientMessageId(
                    link.conversationId,
                    link.linkId,
                    row.clientMessageId,
                )
                if (!agentEchoNeedsReceipt(row.clientMessageId, echoed?.messageId, echoed?.seq)) {
                    return@forEach
                }
            }
            try {
                sendOutboxRowLocked(row.clientMessageId)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                markOutboxFailed(row.clientMessageId, error)
            }
        }
    }

    private suspend fun sendOutboxRowLocked(clientMessageId: String) {
        val row = dao.findOutbox(clientMessageId) ?: return
        if (row.state == "FAILED" && !isRetryableAgentOutbox(row.state, row.lastErrorCode)) {
            // Terminal local isolation markers are not retryable, even if a
            // future pairing ever reuses the same linkId.
            return
        }
        val session = currentSession ?: throw NotPairedException()
        if (row.linkId != session.linkId) {
            dao.upsertOutbox(row.copy(state = "FAILED", lastErrorCode = "ACCOUNT_ISOLATED"))
            return
        }
        var attachments = decodeOutgoing(row.attachmentsJson)
        // Tools are persisted on the outbox row so every retry and process restart
        // resends the identical selection; the server idempotency check includes them.
        val tools = AgentToolCodec.decode(row.toolsJson)
        dao.upsertOutbox(row.copy(state = "SENDING", attempts = row.attempts + 1, lastErrorCode = null))
        try {
            attachments = attachments.map { draft ->
                if (draft.attachmentId != null) return@map draft
                val file = File(draft.path)
                val mime = AgentAttachmentValidator.validate(file, draft.mimeType, currentLimits)
                val receipt = authorized {
                    api.upload(it.accessToken, draft.clientUploadId, file, mime, draft.fileName)
                }
                val receiptName = receipt.fileName.takeIf { it.isNotBlank() && it != "attachment" }
                    ?: draft.fileName
                val resolvedReceiptMime = resolveAgentAttachmentMimeType(receiptName, receipt.mimeType)
                val canonicalMime = if (resolvedReceiptMime == "application/octet-stream") {
                    mime
                } else {
                    resolvedReceiptMime
                }
                val canonicalSize = receipt.sizeBytes.takeIf { it > 0L } ?: file.length()
                if (receipt.sizeBytes < 0L || canonicalMime != mime || canonicalSize != file.length()) {
                    throw AgentContractException("Upload receipt does not match the validated file")
                }
                draft.copy(
                    attachmentId = receipt.attachmentId,
                    fileName = receiptName,
                    mimeType = canonicalMime,
                    sizeBytes = canonicalSize,
                )
            }
            val currentRow = dao.findOutbox(clientMessageId) ?: return
            dao.upsertOutbox(currentRow.copy(attachmentsJson = encodeOutgoing(attachments), state = "SENDING"))
            val receipt = authorized {
                api.sendMessage(
                    it.accessToken,
                    clientMessageId,
                    row.text,
                    attachments.mapNotNull { attachment -> attachment.attachmentId },
                    tools,
                )
            }
            applySendReceipt(currentRow, attachments, receipt)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            markOutboxFailed(clientMessageId, error)
            throw error
        }
    }

    private suspend fun applySendReceipt(
        row: AgentOutboxEntity,
        outgoing: List<AgentOutgoingAttachment>,
        receipt: AgentSendReceipt,
    ) {
        if (receipt.clientMessageId != row.clientMessageId) {
            throw AgentContractException("Receipt clientMessageId does not belong to this outbox row")
        }
        // A nonempty tool echo must match the outgoing selection exactly; a
        // conflicting echo fails closed. Legacy receipts without the field stay
        // valid and keep the locally persisted selection.
        val outgoingTools = AgentToolCodec.decode(row.toolsJson)
        if (!agentReceiptToolsMatch(outgoingTools, receipt.tools)) {
            throw AgentContractException("Receipt tools do not match the outgoing selection")
        }
        val localAttachments = outgoing.map {
            AgentAttachment(
                attachmentId = it.attachmentId ?: it.clientUploadId,
                fileName = it.fileName,
                mimeType = it.mimeType,
                sizeBytes = it.sizeBytes,
                localPath = it.path,
            )
        }
        // Validate the complete canonical receipt before changing Room or deleting retry state.
        val canonicalAttachments = mergeReceiptAttachments(receipt.attachments, localAttachments)
        canonicalAttachments.forEach { remote ->
            val resolvedMime = resolveAgentAttachmentMimeType(remote.fileName, remote.mimeType)
            if (!isAgentMimeAllowed(resolvedMime, currentLimits.allowedMimeTypes) ||
                remote.sizeBytes < 0L || remote.sizeBytes > currentLimits.maxFileBytes
            ) {
                throw AgentContractException("Receipt attachment metadata is not allowed")
            }
        }
        val conversationId = dao.findLink(row.linkId)?.conversationId
            ?: currentLink?.conversationId
            ?: throw AgentContractException("Receipt has no conversation")
        val optimistic = dao.findByOriginClientMessageId(
            conversationId,
            row.linkId,
            row.clientMessageId,
        )
        val remote = dao.conversationMessageCopies(conversationId, receipt.messageId)
            .maxWithOrNull(compareBy<AgentMessageEntity> { it.seq }.thenBy { it.revision })
        if (remote != null && (!remote.fromMe || (remote.sourceLinkId ?: remote.linkId) != row.linkId)) {
            throw AgentContractException("Receipt message identity belongs to another origin")
        }
        if (remote != null) {
            val current = remote.toModel()
            val (receiptSeq, receiptRevision) = agentReceiptPosition(
                current.seq,
                current.revision,
                receipt.seq,
            )
            val localForMerge = if (current.attachments.size == receipt.attachments.size) {
                current.attachments
            } else {
                localAttachments
            }
            val updated = current.copy(
                clientMessageId = row.clientMessageId,
                sourceLinkId = row.linkId,
                // A history sentinel or optimistic row may already carry the
                // receipt messageId. Adopt the real server position instead of
                // leaving a successfully sent row at seq<=0 forever.
                seq = receiptSeq,
                revision = receiptRevision,
                createdAtEpochMs = if (current.createdAtEpochMs > 0L) {
                    current.createdAtEpochMs
                } else {
                    receipt.createdAtEpochMs
                },
                deliveryState = AgentDeliveryState.SENT,
                attachments = mergeReceiptAttachments(receipt.attachments, localForMerge),
                tools = receipt.tools.ifEmpty { current.tools.ifEmpty { outgoingTools } },
            )
            dao.upsertMessage(updated.toEntity())
        } else if (optimistic != null) {
            val optimisticModel = optimistic.toModel()
            val updated = optimisticModel.copy(
                messageId = receipt.messageId,
                sourceLinkId = row.linkId,
                seq = receipt.seq,
                createdAtEpochMs = receipt.createdAtEpochMs,
                revision = AGENT_RECEIPT_REVISION,
                deliveryState = AgentDeliveryState.SENT,
                attachments = canonicalAttachments,
                tools = receipt.tools.ifEmpty { optimisticModel.tools },
            )
            dao.upsertMessage(updated.toEntity())
        } else {
            dao.upsertMessage(
                AgentMessage(
                    linkId = row.linkId,
                    messageId = receipt.messageId,
                    clientMessageId = row.clientMessageId,
                    sourceLinkId = row.linkId,
                    seq = receipt.seq,
                    fromMe = true,
                    text = row.text,
                    createdAtEpochMs = receipt.createdAtEpochMs,
                    revision = AGENT_RECEIPT_REVISION,
                    deliveryState = AgentDeliveryState.SENT,
                    attachments = canonicalAttachments,
                    tools = receipt.tools.ifEmpty { outgoingTools },
                ).toEntity(),
            )
        }
        dao.deleteOtherMessagesByOriginClientMessageId(
            conversationId,
            row.linkId,
            row.clientMessageId,
            receipt.messageId,
        )
        val existingJobs = oauthStore.loadActiveJobs(row.linkId)
        val preservedRetry = existingJobs.firstOrNull { it.jobId == receipt.jobId }?.stopUnconfirmed == true
        val wasCurrent = existingJobs.currentStopJob()?.jobId == receipt.jobId
        val receiptJob = ActiveAgentJob(
            linkId = row.linkId,
            jobId = receipt.jobId,
            messageId = receipt.messageId,
            messageSeq = receipt.seq,
            state = receipt.state,
        )
        setActiveJobsLocked(row.linkId, existingJobs.applyReceiptJob(receiptJob))
        if (!preservedRetry) {
            if (receipt.state in GerinAgentContract.ACTIVE_JOB_STATES) {
                if (oauthStore.loadActiveJobs(row.linkId).currentStopJob()?.jobId == receipt.jobId) {
                    _state.update { state ->
                        val next = receiptProgress(state.progress, wasCurrent)
                        state.withProgress(next, System.currentTimeMillis()).copy(errorCode = null)
                    }
                }
            } else if (wasCurrent) {
                _state.update { it.withProgress(null, System.currentTimeMillis()) }
            }
        }
        // An idempotent replay can arrive for an already-terminal job; its live
        // stream must not keep running.
        if (receipt.state in GerinAgentContract.TERMINAL_JOB_STATES) {
            onMainJobTerminalLocked(row.linkId, receipt.jobId)
        }
        // A complete receipt is terminal for the outbox. Malformed receipts never reach this line.
        dao.deleteOutbox(row.clientMessageId)
        loadMessages(row.linkId)
    }

    private fun setActiveJobsLocked(linkId: String, jobs: List<ActiveAgentJob>) {
        val ordered = filterTerminatedAgentJobs(jobs, linkId, terminalJobs)
            .sortedWith(compareBy<ActiveAgentJob> { it.messageSeq }.thenBy { it.jobId })
        oauthStore.saveActiveJobs(linkId, ordered)
        if (currentSession?.linkId == linkId) {
            _state.update { it.copy(activeJobs = ordered) }
        }
        // The per-job live stream always follows the current job of this link.
        syncJobStreamLocked(linkId)
        _state.update { it.onActiveJobsChanged(
            hasCurrentJob = ordered.currentStopJob() != null,
            nowEpochMs = System.currentTimeMillis(),
        ) }
    }

    private fun upsertActiveJobLocked(job: ActiveAgentJob) {
        val jobs = oauthStore.loadActiveJobs(job.linkId).filterNot { it.jobId == job.jobId } + job
        setActiveJobsLocked(job.linkId, jobs)
    }

    /**
     * Removes exactly one job and returns whether it was the displayed Stop job.
     * Polling disappearance preserves a bounded pending-final lease; a real final,
     * stop or error is terminal and suppresses any late done event.
     */
    private fun removeActiveJobLocked(
        linkId: String,
        jobId: String,
        preserveFinalPending: Boolean = false,
    ): Boolean {
        val jobs = oauthStore.loadActiveJobs(linkId)
        if (jobs.none { it.jobId == jobId }) return false
        val wasCurrent = jobs.currentStopJob()?.jobId == jobId
        setActiveJobsLocked(linkId, jobs.filterNot { it.jobId == jobId })
        if (wasCurrent) {
            _state.update { state ->
                val now = System.currentTimeMillis()
                if (preserveFinalPending) {
                    state.reconcileAgentProgress(
                        hasCurrentJob = state.activeJobs.currentStopJob() != null,
                        nowEpochMs = now,
                    )
                } else {
                    state.markAgentTerminalEventReceived()
                }
            }
        }
        return wasCurrent
    }

    /** Starts/stops the per-job live stream so it always follows the current job. */
    @Synchronized
    private fun syncJobStreamLocked(linkId: String) {
        val session = currentSession
        if (!foreground || session == null || session.linkId != linkId) {
            cancelJobStreamLocked(clearEphemeral = true) // link loss
            return
        }
        val targetJobId = oauthStore.loadActiveJobs(linkId).currentStopJob()?.jobId
        if (targetJobId == null) {
            // Job disappearance alone must not clear typing or kill a live stream;
            // the server closes it on the terminal state and local leases expire.
            if (jobStreamJobId != null && jobStreamJob?.isActive != true) {
                jobStreamJobId = null
                _state.update { it.copy(jobStreamJobId = null) }
            }
            return
        }
        if (terminalJobs.isTerminated(linkId, targetJobId)) {
            cancelJobStreamLocked(clearEphemeral = true, keepDrafts = true)
            return
        }
        if (targetJobId == jobStreamJobId && jobStreamJob?.isActive == true) return
        // A new current job replaces the previous stream and its ephemeral state.
        cancelJobStreamLocked(clearEphemeral = true)
        jobStreamJobId = targetJobId
        _state.update { it.copy(jobStreamJobId = targetJobId) }
        jobStreamJob = scope.launch { jobStreamLoop(linkId, targetJobId) }
        jobStreamTickerJob = scope.launch {
            while (true) {
                delay(JOB_STREAM_TICKER_MS)
                _state.update { current ->
                    val next = current.enforceJobTypingLease(System.currentTimeMillis())
                    if (next == current) current else next
                }
            }
        }
    }

    @Synchronized
    private fun cancelJobStreamLocked(clearEphemeral: Boolean, keepDrafts: Boolean = false) {
        jobStreamJob?.cancel()
        jobStreamJob = null
        jobStreamTickerJob?.cancel()
        jobStreamTickerJob = null
        jobStreamJobId = null
        _state.update { state ->
            when {
                !clearEphemeral -> state.copy(jobStreamJobId = null)
                keepDrafts -> state.clearJobStreamState().copy(agentDrafts = state.agentDrafts)
                else -> state.clearJobStreamState()
            }
        }
    }

    /**
     * Final message/stop/error terminates the matching job durably. A stale
     * GET /jobs may still list it for a few hundred ms; the tombstone prevents
     * that snapshot from relaunching typing/drafts over the final message.
     */
    private fun onMainJobTerminalLocked(linkId: String, eventJobId: String?) {
        val jobs = oauthStore.loadActiveJobs(linkId)
        val targetJobId = eventJobId ?: jobStreamJobId ?: jobs.currentStopJob()?.jobId
        if (targetJobId != null) {
            terminalJobs.mark(linkId, targetJobId)
            // The in-memory tombstone remains authoritative for this process if
            // encrypted prefs are temporarily unavailable; never lose the final
            // message just because auxiliary metadata could not be written.
            runCatching {
                oauthStore.saveTerminatedJobs(linkId, terminalJobs.idsForLink(linkId))
            }
        }
        val streamedId = jobStreamJobId
        if (eventJobId == null || eventJobId == streamedId) {
            // Keep the latest draft visible until the final channel message lands.
            cancelJobStreamLocked(clearEphemeral = true, keepDrafts = true)
        }
        // Filter the terminated id from both persistent and rendered queues.
        // A different, newer job stream is deliberately left alone.
        setActiveJobsLocked(linkId, jobs)
    }

    private suspend fun jobStreamLoop(linkId: String, jobId: String) {
        var backoff = 2_000L
        while (foreground && currentSession?.linkId == linkId && jobStreamJobId == jobId) {
            // Identity is re-validated before every (re)connect: the job must still
            // be the current job of this link's main conversation.
            if (oauthStore.loadActiveJobs(linkId).currentStopJob()?.jobId != jobId) break
            try {
                val session = validSession()
                api.jobStream(session.accessToken, jobId).collect { event ->
                    onJobStreamEvent(linkId, jobId, event)
                }
                break // Server closed the stream (terminal state or the 45 min cap).
            } catch (error: CancellationException) {
                break
            } catch (error: AgentApiException) {
                if (error.httpStatus == 404) break // Job is not in this conversation.
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(STREAM_MAX_BACKOFF_MS)
            } catch (error: AgentContractException) {
                // A malformed ephemeral frame never touches main-channel state.
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(STREAM_MAX_BACKOFF_MS)
            } catch (error: Throwable) {
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(STREAM_MAX_BACKOFF_MS)
            }
        }
        // A normal server close/404 must not leave a stale live-job indicator.
        // A newer job may already have replaced this stream; never clear that one.
        if (jobStreamJobId == jobId) cancelJobStreamLocked(clearEphemeral = true, keepDrafts = true)
    }

    private fun onJobStreamEvent(linkId: String, jobId: String, event: AgentJobStreamEvent) {
        // Stale streams and stale job ids are ignored.
        if (jobStreamJobId != jobId || currentSession?.linkId != linkId) return
        when (event) {
            is AgentJobStateEvent -> {
                if (!shouldApplyJobStreamEvent(jobId, event.jobId)) return
                if (event.terminal) {
                    // The server closes the stream on hotovo/chyba; the final
                    // message and seq still arrive on the main channel.
                    onMainJobTerminalLocked(linkId, event.jobId ?: jobId)
                }
            }
            is AgentJobTypingEvent -> _state.update {
                it.withJobTyping(event.typing, System.currentTimeMillis())
            }
            is AgentJobStepEvent -> _state.update { it.copy(activityStep = event.text) }
            is AgentJobActivityEvent -> _state.update { it.copy(activityTools = event.tools) }
            is AgentJobDraftsEvent -> _state.update { it.copy(agentDrafts = event.drafts) }
        }
    }

    /** Reconciles the shared queue, falling back to per-job GETs on older servers. */
    private suspend fun refreshActiveJobsLocked(linkId: String) {
        val link = currentLink?.takeIf { it.linkId == linkId } ?: dao.findLink(linkId)
            ?: throw AgentContractException("Jobs have no active link")
        val snapshots = try {
            authorized { api.jobs(it.accessToken) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: AgentContractException) {
            // A malformed successful response must never partially reconcile state.
            throw error
        } catch (error: AgentApiException) {
            if (error.code in REVOKED_CODES || error.httpStatus == 410) throw error
            refreshActiveJobsIndividuallyLocked(linkId)
            return
        } catch (error: Exception) {
            refreshActiveJobsIndividuallyLocked(linkId)
            return
        }
        val retained = oauthStore.loadActiveJobs(linkId)
        val messageSeqs = HashMap<String, Long>()
        snapshots.forEach { snapshot ->
            messageSeqs[snapshot.messageId] = dao.conversationMessageCopies(
                link.conversationId,
                snapshot.messageId,
            ).maxOfOrNull { it.seq } ?: 0L
        }
        val reconciled = reconcileSharedAgentJobs(
            localLinkId = linkId,
            conversationId = link.conversationId,
            retained = retained,
            snapshots = snapshots,
        ) { messageId -> messageSeqs[messageId] ?: 0L }
        setActiveJobsLocked(linkId, reconciled)
        val current = reconciled.currentStopJob()
        _state.update { state ->
            state.reconcileAgentProgress(
                hasCurrentJob = current != null,
                nowEpochMs = System.currentTimeMillis(),
            )
        }
        // Job snapshots own the Stop queue, never typing. Only send receipts,
        // real progress events and bootstrap may create or restore that state.
        // Missing jobs and done survive only inside their bounded final leases.
    }

    /** Reconciles every retained job; progress done itself is never treated as terminal. */
    private suspend fun refreshActiveJobsIndividuallyLocked(linkId: String) {
        val (targets, nextCursor) = oauthStore.loadActiveJobs(linkId)
            .reconciliationTargets(jobReconcileCursor)
        jobReconcileCursor = nextCursor
        var firstContractFailure: AgentContractException? = null
        jobLoop@ for (previous in targets) {
            val active = oauthStore.loadActiveJobs(linkId).firstOrNull { it.jobId == previous.jobId }
                ?: continue
            val snapshot = try {
                authorized { api.job(it.accessToken, active.jobId) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: AgentApiException) {
                if (_state.value.status in setOf(
                        GerinAgentStatus.REVOKED,
                        GerinAgentStatus.CURSOR_EXPIRED,
                    )
                ) {
                    throw error
                }
                if (error.httpStatus == 404 && error.code == "E_JOB_NOT_FOUND") {
                    removeActiveJobLocked(linkId, active.jobId, preserveFinalPending = true)
                    _state.update {
                        it.copy(status = GerinAgentStatus.CONNECTED, busy = false, errorCode = null)
                    }
                }
                // Isolate transport failures so the rotating peer is still attempted.
                continue@jobLoop
            } catch (error: AgentContractException) {
                if (firstContractFailure == null) firstContractFailure = error
                continue@jobLoop
            } catch (error: Exception) {
                continue@jobLoop
            }
            if (snapshot.jobId != active.jobId ||
                snapshot.conversationId != currentLink?.conversationId ||
                snapshot.messageId != active.messageId
            ) {
                if (firstContractFailure == null) {
                    firstContractFailure = AgentContractException("Job snapshot identity mismatch")
                }
                continue@jobLoop
            }
            val latest = oauthStore.loadActiveJobs(linkId).firstOrNull { it.jobId == active.jobId }
                ?: continue
            if (latest.stopUnconfirmed) {
                // Durry: GET already reports chyba/E_ZRUSENO after 503, while remote
                // worker cancellation remains unconfirmed. Only a successful stop POST
                // clears this explicit retry; polling must not manufacture confirmation.
                if (snapshot.state == "chyba" && snapshot.code == "E_ZRUSENO") {
                    upsertActiveJobLocked(latest.copy(state = snapshot.state, code = snapshot.code))
                }
                if (oauthStore.loadActiveJobs(linkId).currentStopJob()?.jobId == latest.jobId) {
                    _state.update { it.withProgress(null, System.currentTimeMillis()).copy(errorCode = null) }
                }
                continue
            }
            if (snapshot.active) {
                upsertActiveJobLocked(latest.copy(state = snapshot.state, code = snapshot.code))
            } else {
                val wasCurrent = removeActiveJobLocked(
                    linkId,
                    latest.jobId,
                    preserveFinalPending = true,
                )
                if (wasCurrent) _state.update { it.copy(errorCode = null) }
            }
        }
        val hasCurrentJob = oauthStore.loadActiveJobs(linkId).currentStopJob() != null
        _state.update {
            it.reconcileAgentProgress(
                hasCurrentJob = hasCurrentJob,
                nowEpochMs = System.currentTimeMillis(),
            )
        }
        firstContractFailure?.let { throw it }
    }

    private suspend fun markOutboxFailed(clientMessageId: String, error: Throwable) {
        val row = dao.findOutbox(clientMessageId) ?: return
        val code = (error as? AgentApiException)?.code ?: "SEND_FAILED"
        dao.upsertOutbox(row.copy(state = "FAILED", lastErrorCode = code))
        dao.updateDeliveryByClientMessageId(row.linkId, clientMessageId, AgentDeliveryState.FAILED.name)
        loadMessages(row.linkId)
        if (oauthStore.loadActiveJobs(row.linkId).currentStopJob() == null) {
            _state.update { it.markAgentTerminalEventReceived() }
        }
        _notices.tryEmit(GerinAgentNotice(code))
    }

    private suspend fun syncNowInternal(
        checkBootstrap: Boolean = true,
        refreshJobs: Boolean = true,
    ) = operationLock.withLock {
        try {
        val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it } ?: throw NotPairedException()
        val link = ensureLink(session)
        // Routine foreground polls must not flip busy: that recomposes the whole
        // Gerin screen every few seconds even when the transcript is unchanged.
        if (checkBootstrap) _state.update { it.copy(busy = true, errorCode = null) }
        if (checkBootstrap) bootstrapInternal(session)
        val activeLink = currentLink ?: link
        val initialSync = dao.findSyncState(activeLink.linkId)
        var cursor = maxOf(initialSync?.afterSeq ?: activeLink.baselineSeq, activeLink.baselineSeq)
        var pages = 0
        while (true) {
            val previousCursor = cursor
            val currentSync = dao.findSyncState(activeLink.linkId)
            val floor = agentRetentionFloor(activeLink.baselineSeq, currentSync?.oldestSeq)
            if (cursor < floor) throw AgentContractException("Cursor is below the retained floor")
            // channel-v1 uses an exclusive after cursor. Never request below
            // baseline/retention: that can cause a 410 loop.
            val requestAfter = agentSyncRequestAfter(cursor, floor)
            val page = authorized { api.events(it.accessToken, activeLink.linkId, requestAfter) }
            if (page.baselineSeq != activeLink.baselineSeq) {
                throw AgentContractException("Baseline changed without an explicit resync")
            }
            // Check the request, not the post-advance cursor: a lenient server
            // must not be able to compact a gap and then return later events.
            if (agentCursorBelowRetention(requestAfter, activeLink.baselineSeq, page.oldestSeq)) {
                throw AgentContractException("Cursor is below the retained floor")
            }
            page.events.forEach { event ->
                // Equal seq is allowed for a final revision of a stored partial.
                if (event.seq < cursor) return@forEach
                applyEventLocked(event, activeLink.linkId)
                cursor = maxOf(cursor, event.seq)
                updateCursor(activeLink.linkId, cursor, page.oldestSeq, page.latestSeq, null)
            }
            // Never adopt nextSeq beyond the greatest event actually delivered:
            // doing so could skip a visible message after a malformed response.
            updateCursor(activeLink.linkId, cursor, page.oldestSeq, page.latestSeq, null)
            if (cursor < floor || agentCursorBelowRetention(cursor, activeLink.baselineSeq, page.oldestSeq)) {
                throw AgentContractException("Cursor is below the retained floor")
            }
            if (!page.hasMore) break
            if (cursor <= previousCursor) {
                throw AgentContractException("Event pagination made no progress")
            }
            pages += 1
            if (pages > 1_000) throw AgentContractException("Event backlog is too large")
        }
        dao.updateLinkStatus(activeLink.linkId, "CONNECTED", System.currentTimeMillis())
        currentLink = dao.findLink(activeLink.linkId)
        if (refreshJobs) {
            // Foreground message visibility must not wait for the supplementary jobs request.
            loadMessages(activeLink.linkId)
            clearPublishedDraftsIfFinalAnswerVisible()
            if (foreground) markCurrentMessagesNotifiedLocked(activeLink.linkId)
            refreshActiveJobsLocked(activeLink.linkId)
        }
        lastChannelActivityAt = System.currentTimeMillis()
        // Background push uses only cursor catch-up + Room. Bootstrap, jobs and
        // UI remapping are deliberately absent from the notification critical path.
        _state.update {
            it.copy(
                status = GerinAgentStatus.CONNECTED,
                busy = false,
                errorCode = null,
                oldestSeq = null,
                latestSeq = null,
            )
        }
        } catch (error: AgentContractException) {
            handleSyncContractError(error)
            throw error
        }
    }

    private suspend fun handleSyncContractError(error: AgentContractException) {
        val sync = currentLink?.let { dao.findSyncState(it.linkId) }
        val message = error.message.orEmpty()
        val cursorIssue = listOf("cursor", "baseline", "retention", "pagination")
            .any { message.contains(it, ignoreCase = true) }
        val code = when {
            message.contains("Baseline", ignoreCase = true) -> "BASELINE_CHANGED"
            message.contains("Unsupported agent event", ignoreCase = true) -> "UNSUPPORTED_EVENT"
            cursorIssue -> "CURSOR_EXPIRED"
            else -> "SYNC_ERROR"
        }
        _state.update {
            it.copy(
                status = if (cursorIssue) {
                    GerinAgentStatus.CURSOR_EXPIRED
                } else {
                    GerinAgentStatus.SYNC_ERROR
                },
                busy = false,
                errorCode = code,
                oldestSeq = sync?.oldestSeq?.takeIf { it > 0L },
                latestSeq = sync?.latestSeq,
            )
        }
    }

    private fun GerinAgentState.withBootstrapProgress(
        bootstrap: AgentBootstrap,
        linkId: String,
    ): GerinAgentState {
        val currentJob = oauthStore.loadActiveJobs(linkId).currentStopJob()
        val rearmWork = currentJob != null && !terminalJobs.isTerminated(linkId, currentJob.jobId)
        return if (shouldApplyAgentProgress(this, bootstrap.currentProgress?.phase, rearmWork)) {
            withProgress(bootstrap.currentProgress, System.currentTimeMillis())
        } else {
            this
        }
    }

    private suspend fun bootstrapInternal(
        session: AgentSession,
        allowBaselineAdvance: Boolean = false,
    ): AgentBootstrap {
        val bootstrap = authorized { api.bootstrap(it.accessToken) }
        if (bootstrap.linkId != session.linkId || bootstrap.conversationId != session.conversationId) {
            throw AgentContractException("Bootstrap identity mismatch")
        }
        val existing = dao.findLink(session.linkId)
        if (existing != null && existing.baselineSeq != bootstrap.baselineSeq && !allowBaselineAdvance) {
            throw AgentContractException("Baseline changed without an explicit resync")
        }
        val link = ensureLink(session).copy(
            conversationId = bootstrap.conversationId,
            accountLabel = bootstrap.accountLabel,
            deviceName = bootstrap.deviceName,
            scopes = bootstrap.scopes.joinToString(" "),
            baselineSeq = bootstrap.baselineSeq,
            status = "CONNECTED",
            lastSeenAtEpochMs = System.currentTimeMillis(),
            archived = false,
        )
        dao.upsertLink(link)
        currentLink = link
        currentLimits = bootstrap.limits
        oauthStore.saveNtfyServer(link.linkId, bootstrap.notify.ntfyServer)
        if (allowBaselineAdvance) {
            val updatedSession = session.copy(baselineSeq = bootstrap.baselineSeq)
            currentSession = updatedSession
            oauthStore.saveSession(updatedSession)
        }
        _state.update {
            it.copy(
                accountLabel = bootstrap.accountLabel,
                deviceName = bootstrap.deviceName,
                limits = bootstrap.limits,
                notifyEnabled = link.notifyEnabled,
            ).withBootstrapProgress(bootstrap, session.linkId)
        }
        return bootstrap
    }

    private suspend fun applyEventLocked(event: AgentChannelEvent, linkId: String) {
        if (currentLink?.linkId != linkId) throw AgentContractException("Event belongs to an inactive link")
        when (event) {
            is AgentMessageEvent -> applyMessageEvent(event, linkId)
            is AgentProgressEvent -> {
                if (event.conversationId != null && event.conversationId != currentLink?.conversationId) {
                    throw AgentContractException("Progress belongs to a different conversation")
                }
                val jobs = oauthStore.loadActiveJobs(linkId)
                val current = jobs.currentStopJob()
                val jobMatches = event.jobId == null || event.jobId == current?.jobId ||
                    (current == null && isAwaitingFinalAgentMessage(event.progress.phase))
                _state.update { state ->
                    val rearmWork = event.jobId != null && event.jobId == current?.jobId &&
                        !terminalJobs.isTerminated(linkId, event.jobId)
                    if (jobMatches && shouldApplyAgentProgress(state, event.progress.phase, rearmWork)) {
                        state.withProgress(event.progress, System.currentTimeMillis()).copy(errorCode = null)
                    } else {
                        state
                    }
                }
            }
            is AgentStoppedEvent -> {
                if (event.conversationId != currentLink?.conversationId) {
                    throw AgentContractException("Stopped event belongs to a different conversation")
                }
                onMainJobTerminalLocked(linkId, event.jobId)
                val jobs = oauthStore.loadActiveJobs(linkId)
                val active = jobs.firstOrNull { it.jobId == event.jobId }
                when {
                    active == null -> {
                        // The job may already have disappeared from GET /jobs. With no
                        // newer queue, the delivered stop still terminates orphaned work.
                        if (jobs.currentStopJob() == null) {
                            _state.update { it.markAgentTerminalEventReceived() }
                        }
                    }
                    active.stopUnconfirmed -> {
                        if (jobs.currentStopJob()?.jobId == active.jobId) {
                            _state.update { it.markAgentTerminalEventReceived() }
                        }
                    }
                    else -> {
                        val wasCurrent = removeActiveJobLocked(linkId, active.jobId)
                        if (wasCurrent) {
                            _state.update { it.copy(errorCode = null) }
                            _notices.tryEmit(GerinAgentNotice("STOP_CONFIRMED"))
                        }
                    }
                }
            }
            is AgentDeletedEvent -> {
                val conversationId = currentLink?.conversationId
                    ?: throw AgentContractException("Deletion has no active conversation")
                if (event.conversationId != null && event.conversationId != conversationId) {
                    throw AgentContractException("Deletion belongs to a different conversation")
                }
                if (event.origin !in setOf("agent", "app")) {
                    throw AgentContractException("Deletion origin is not visible to this link")
                }
                if (event.sourceLinkId != null && !isValidAgentLinkId(event.sourceLinkId)) {
                    throw AgentContractException("Invalid deletion origin link")
                }
                // appLinkId identifies the originating device, not the link that
                // happens to be observing this event. Null is the legacy own-link form.
                val sourceLinkId = event.sourceLinkId ?: if (event.origin == "app") linkId else null
                val existingCopies = dao.conversationMessageCopies(conversationId, event.messageId)
                existingCopies.forEach { row ->
                    decodeAttachments(row.attachmentsJson).forEach { attachment ->
                        attachment.localPath?.let { runCatching { File(it).delete() } }
                    }
                }
                if (existingCopies.isNotEmpty()) {
                    dao.tombstoneMessageInConversation(conversationId, event.messageId)
                } else {
                    dao.upsertMessage(
                        AgentMessage(
                            linkId = linkId,
                            messageId = event.messageId,
                            seq = event.seq,
                            fromMe = event.origin == "app",
                            sourceLinkId = sourceLinkId,
                            createdAtEpochMs = event.deletedAtEpochMs,
                            deleted = true,
                            isFinal = false, // hidden tombstone for a row not previously visible
                        ).toEntity(),
                    )
                }
            }
            is AgentErrorEvent -> {
                if (event.conversationId != null && event.conversationId != currentLink?.conversationId) {
                    throw AgentContractException("Error belongs to a different conversation")
                }
                onMainJobTerminalLocked(linkId, event.jobId)
                val jobs = oauthStore.loadActiveJobs(linkId)
                val active = event.jobId?.let { id -> jobs.firstOrNull { it.jobId == id } }
                when {
                    event.jobId != null && active == null -> {
                        if (jobs.currentStopJob() == null) {
                            _state.update {
                                it.markAgentTerminalEventReceived().copy(errorCode = event.code)
                            }
                        }
                    }
                    active != null && active.stopUnconfirmed -> {
                        if (jobs.currentStopJob()?.jobId == active.jobId) {
                            _state.update {
                                it.markAgentTerminalEventReceived().copy(errorCode = event.code)
                            }
                        }
                    }
                    active != null -> {
                        val wasCurrent = removeActiveJobLocked(linkId, active.jobId)
                        if (wasCurrent) {
                            _state.update { it.copy(errorCode = event.code) }
                        }
                    }
                    else -> _state.update {
                        it.markAgentTerminalEventReceived().copy(errorCode = event.code)
                    }
                }
            }
            is AgentInputRequiredEvent -> {
                _state.update {
                    it.withProgress(AgentProgress("waiting_for_user"), System.currentTimeMillis())
                }
                _notices.tryEmit(GerinAgentNotice("INPUT_REQUIRED_UNSUPPORTED"))
            }
            is AgentUnknownEvent -> {
                if (!event.safeToIgnore) throw AgentContractException("Unsupported agent event")
                // New ephemeral status events must not block the message channel.
            }
        }
    }

    private suspend fun applyMessageEvent(event: AgentMessageEvent, linkId: String) {
        // Origin is checked before any local clientMessageId lookup. In particular,
        // a web user message can never become visible by colliding with a local key.
        if (!agentMessageOriginAllowed(event)) {
            throw AgentContractException("Message origin is not visible to this link")
        }
        val message = event.message
        if (message.seq != event.seq || message.linkId != linkId) {
            throw AgentContractException("Message envelope identity mismatch")
        }
        val conversationId = currentLink?.conversationId
            ?: throw AgentContractException("Event has no active conversation")
        if (event.conversationId != null && event.conversationId != conversationId) {
            throw AgentContractException("Message belongs to a different conversation")
        }
        if (event.sourceLinkId != null && message.sourceLinkId != null &&
            event.sourceLinkId != message.sourceLinkId
        ) {
            throw AgentContractException("Conflicting app origin links")
        }
        val rawSourceLinkId = event.sourceLinkId ?: message.sourceLinkId
        if (rawSourceLinkId != null && !isValidAgentLinkId(rawSourceLinkId)) {
            throw AgentContractException("Invalid app origin link")
        }
        val clientMessageId = message.clientMessageId
        val localEcho = if (message.fromMe && !clientMessageId.isNullOrBlank()) {
            if (rawSourceLinkId != null) {
                dao.findByOriginClientMessageId(conversationId, rawSourceLinkId, clientMessageId)
            } else {
                // Legacy own-link echoes had no appLinkId. Foreign app messages
                // without an origin are not allowed to use this fallback.
                dao.findByClientMessageId(linkId, clientMessageId)
            }
        } else {
            null
        }
        val sourceLinkId = if (message.fromMe) {
            val legacyOwnEcho = localEcho?.takeIf {
                it.fromMe && it.linkId == linkId && (it.sourceLinkId == null || it.sourceLinkId == linkId)
            }
            rawSourceLinkId ?: legacyOwnEcho?.linkId
                ?: throw AgentContractException("App message origin link is missing")
        } else {
            null
        }
        if (message.text.length > MAX_AGENT_TEXT_CHARS) throw AgentContractException("Message text is too long")
        if (message.replyToOrigin != null && message.replyToOrigin !in setOf("web", "app")) {
            throw AgentContractException("Invalid reply origin")
        }
        if (message.attachments.map { it.attachmentId }.distinct().size != message.attachments.size) {
            throw AgentContractException("Duplicate attachment id")
        }
        message.attachments.forEach { attachment ->
            val downloadMime = resolveAgentAttachmentMimeType(
                attachment.fileName,
                attachment.mimeType,
            )
            if (!isValidAgentAttachmentId(attachment.attachmentId) ||
                !isSupportedAgentDownloadMime(downloadMime) ||
                attachment.sizeBytes < 0L ||
                attachment.sizeBytes > GerinAgentContract.MAX_ATTACHMENT_DOWNLOAD_BYTES
            ) {
                throw AgentContractException("Attachment metadata is not allowed")
            }
        }
        val existingCopies = dao.conversationMessageCopies(conversationId, message.messageId)
        if (existingCopies.any { it.deleted }) return
        val existing = existingCopies.maxWithOrNull(
            compareBy<AgentMessageEntity> { it.seq }.thenBy { it.revision },
        )
        if (!shouldApplyAgentMessageRevision(
                existingSeq = existing?.seq,
                existingRevision = existing?.revision,
                existingIsFinal = existing?.isFinal,
                incomingSeq = message.seq,
                incomingRevision = message.revision,
                incomingFinal = message.fromMe || event.final,
                existingDeleted = false,
            )
        ) {
            return
        }
        // Duplicate, stale and tombstoned deliveries must not clear a newer job's typing.
        if (!message.fromMe && event.final) {
            // Keep the live draft until the final row is published. Clearing it
            // here unmounts the bubble for a frame and looks like a reload.
            _state.update { it.copy(jobTyping = false) }
            onMainJobTerminalLocked(linkId, event.jobId)
            val jobs = oauthStore.loadActiveJobs(linkId)
            if (event.jobId == null) {
                // Real channel payloads omit jobId here. Clear once; the following
                // jobs reconciliation must never manufacture a fresh thinking state.
                _state.update { it.markAgentTerminalEventReceived() }
            } else {
                val active = jobs.firstOrNull { it.jobId == event.jobId }
                when {
                    active == null -> {
                        // A stale answer must not disturb a newer active job. With an
                        // empty queue it does finish a pending done/thinking indicator.
                        if (jobs.currentStopJob() == null) {
                            _state.update { it.markAgentTerminalEventReceived() }
                        }
                    }
                    active.stopUnconfirmed -> {
                        if (jobs.currentStopJob()?.jobId == active.jobId) {
                            _state.update { it.markAgentTerminalEventReceived() }
                        }
                    }
                    else -> {
                        val wasCurrent = removeActiveJobLocked(linkId, active.jobId)
                        if (wasCurrent) _state.update { it.copy(errorCode = null) }
                    }
                }
            }
        }
        if (message.fromMe && clientMessageId != null) {
            // Remove only aliases from the same originating app link. The same
            // clientMessageId generated on another device is a distinct message.
            val originLinkId = sourceLinkId
                ?: throw AgentContractException("App message origin link is missing")
            dao.deleteOtherMessagesByOriginClientMessageId(
                conversationId,
                originLinkId,
                clientMessageId,
                message.messageId,
            )
        }
        val localAttachments = existing?.let { decodeAttachments(it.attachmentsJson) }
            ?: localEcho?.let { decodeAttachments(it.attachmentsJson) }
        // Legacy echoes without tools keep the locally persisted selection; a
        // nonempty canonical echo wins.
        val localTools = existing?.let { AgentToolCodec.decode(it.toolsJson) }
            ?: localEcho?.let { AgentToolCodec.decode(it.toolsJson) }
            ?: emptyList()
        val mergedTools = message.tools.ifEmpty { localTools }
        val canonicalMessage = if (localAttachments != null &&
            localAttachments.size == message.attachments.size
        ) {
            // Ambiguous local association must never open the wrong file; canonical
            // metadata still wins and the message remains deliverable.
            val merged = runCatching { mergeReceiptAttachments(message.attachments, localAttachments) }
                .getOrDefault(message.attachments)
            message.copy(attachments = merged, tools = mergedTools)
        } else {
            message.copy(tools = mergedTools)
        }
        dao.upsertMessage(
            canonicalMessage.copy(
                linkId = linkId,
                sourceLinkId = sourceLinkId,
                isFinal = message.fromMe || event.final,
                deliveryState = AgentDeliveryState.SENT,
            ).toEntity(),
        )
        if (message.fromMe) {
            val active = oauthStore.loadActiveJobs(linkId)
                .firstOrNull { it.messageId == message.messageId }
            if (active != null && active.messageSeq != message.seq) {
                upsertActiveJobLocked(active.copy(messageSeq = message.seq))
            }
        }
    }

    private suspend fun updateCursor(
        linkId: String,
        afterSeq: Long,
        oldestSeq: Long?,
        latestSeq: Long,
        errorCode: String?,
    ) {
        val previous = dao.findSyncState(linkId)
        val nextAfter = maxOf(previous?.afterSeq ?: afterSeq, afterSeq)
        // Room keeps a non-null metadata column; zero represents the server's
        // explicit null oldestSeq and clears an older retention floor.
        val storedOldest = if (oldestSeq == null) {
            0L
        } else {
            maxOf(previous?.oldestSeq ?: oldestSeq, oldestSeq)
        }
        dao.upsertSyncState(
            AgentSyncStateEntity(
                linkId = linkId,
                afterSeq = nextAfter,
                oldestSeq = storedOldest,
                latestSeq = maxOf(previous?.latestSeq ?: latestSeq, latestSeq, nextAfter),
                lastSyncAtEpochMs = System.currentTimeMillis(),
                lastErrorCode = errorCode,
                notifyLastId = previous?.notifyLastId,
                lastNotifiedSeq = previous?.lastNotifiedSeq ?: 0L,
            ),
        )
    }

    private suspend fun ensureLink(session: AgentSession): AgentLinkEntity {
        _state.update { it.copy(hasLink = true) }
        val existing = dao.findLink(session.linkId)
        if (existing != null) {
            if (existing.archived) {
                val active = existing.copy(archived = false)
                dao.upsertLink(active)
                currentLink = active
                return active
            }
            currentLink = existing
            return existing
        }
        val now = System.currentTimeMillis()
        val link = AgentLinkEntity(
            linkId = session.linkId,
            conversationId = session.conversationId,
            accountLabel = null,
            deviceName = null,
            scopes = session.scopes.joinToString(" "),
            baselineSeq = session.baselineSeq,
            status = "OFFLINE",
            notifyTopic = null,
            notifyEnabled = false,
            createdAtEpochMs = now,
            lastSeenAtEpochMs = now,
        )
        dao.upsertLink(link)
        dao.upsertSyncState(
            AgentSyncStateEntity(
                linkId = link.linkId,
                afterSeq = session.baselineSeq,
                oldestSeq = session.baselineSeq,
                latestSeq = session.baselineSeq,
                lastSyncAtEpochMs = now,
                lastErrorCode = null,
                lastNotifiedSeq = session.baselineSeq,
            ),
        )
        currentLink = link
        return link
    }

    private suspend fun loadMessages(linkId: String) = messageLoadLock.withLock {
        // Room suspends its query, but JSON decoding and full-history mapping
        // must also stay off the main thread when called by UI-facing code.
        val mapped = withContext(Dispatchers.IO) {
            val link = dao.findLink(linkId) ?: return@withContext emptyList()
            val messages = dedupeConversationMessages(
                dao.conversationMessages(link.conversationId).map { it.toModel() },
                preferredLinkId = linkId,
            )
            val retryableClientIds = dao.outbox(linkId)
                .filter { isRetryableAgentOutbox(it.state, it.lastErrorCode) }
                .mapTo(HashSet()) { it.clientMessageId }
            messages.map { message ->
                message.copy(
                    retryAvailable = message.fromMe &&
                        (message.sourceLinkId ?: message.linkId) == linkId &&
                        message.clientMessageId in retryableClientIds,
                )
            }
        }
        val persistedIds = mapped.mapNotNull { it.clientMessageId ?: it.messageId }.toHashSet()
        val pendingLocal = _messages.value.filter { local ->
            local.deliveryState == AgentDeliveryState.SENDING &&
                local.fromMe &&
                (local.clientMessageId ?: local.messageId) !in persistedIds
        }
        val next = mapped + pendingLocal
        if (next != _messages.value) _messages.value = next
    }

    private fun agentEventChangesConversation(event: AgentChannelEvent): Boolean = when (event) {
        is AgentDeletedEvent -> true
        is AgentMessageEvent -> event.final || event.message.isFinal || event.message.fromMe
        else -> false
    }

    private fun clearPublishedDraftsIfFinalAnswerVisible() {
        val current = _messages.value
        val lastUser = current.indexOfLast { it.fromMe }
        val hasFinal = lastUser >= 0 &&
            current.drop(lastUser + 1).any { !it.fromMe && it.isFinal && !it.deleted }
        if (hasFinal && _state.value.agentDrafts.isNotEmpty()) {
            _state.update { it.copy(agentDrafts = emptyList()) }
        }
    }

    private suspend fun validSession(): AgentSession = sessionLock.withLock {
        val session = currentSession ?: oauthStore.loadSession()?.also { currentSession = it } ?: throw NotPairedException()
        if (!GerinOAuth.accessTokenExpiring(session.expiresAtEpochMs, System.currentTimeMillis())) return@withLock session
        refreshLocked(session)
    }

    private suspend fun refreshSession(session: AgentSession): AgentSession = sessionLock.withLock {
        refreshLocked(currentSession ?: session)
    }

    private suspend fun refreshLocked(session: AgentSession): AgentSession {
        val response = api.refresh(session.refreshToken)
        if (response.linkId != null && response.linkId != session.linkId ||
            response.conversationId != null && response.conversationId != session.conversationId
        ) {
            throw AgentContractException("Refresh changed the agent link")
        }
        val refreshed = session.copy(
            accessToken = response.accessToken,
            refreshToken = response.refreshToken,
            expiresAtEpochMs = System.currentTimeMillis() + response.expiresInSeconds * 1000L,
            scopes = response.scopes.ifEmpty { session.scopes },
        )
        oauthStore.saveSession(refreshed)
        currentSession = refreshed
        return refreshed
    }

    /** Teardown after a native device-management DELETE confirmed the current link revoke. */
    internal suspend fun completeCurrentLinkRevocation(expectedLinkId: String? = null) {
        operationLock.withLock {
            val activeLinkId = currentSession?.linkId
            if (expectedLinkId != null && activeLinkId != expectedLinkId) return@withLock
            finishLocalRevocationLocked(activeLinkId ?: currentLink?.linkId, "E_LINK_REVOKED")
        }
    }

    /**
     * Shared session access for native feature repositories. Refresh locking is
     * shared with chat, but feature errors never mark the whole chat offline.
     */
    internal suspend fun <T> withFreshAgentSession(block: suspend (AgentSession) -> T): T {
        val session = validSession()
        return try {
            block(session)
        } catch (error: AgentApiException) {
            if (error.httpStatus == 401 && error.code !in REVOKED_CODES) {
                val refreshed = refreshSession(session)
                block(refreshed)
            } else {
                throw error
            }
        }
    }

    private suspend fun <T> authorized(block: suspend (AgentSession) -> T): T {
        try {
            val session = validSession()
            return try {
                block(session)
            } catch (error: AgentApiException) {
                if (error.httpStatus == 401 && error.code !in REVOKED_CODES) {
                    val refreshed = refreshSession(session)
                    block(refreshed)
                } else {
                    throw error
                }
            }
        } catch (error: AgentApiException) {
            handleApiError(error)
            throw error
        }
    }

    private suspend fun handleApiError(error: AgentApiException) {
        when {
            error.httpStatus == 410 || error.code == "CURSOR_EXPIRED" -> _state.update {
                it.copy(
                    status = GerinAgentStatus.CURSOR_EXPIRED,
                    busy = false,
                    errorCode = error.code,
                    oldestSeq = error.oldestSeq,
                    latestSeq = error.latestSeq,
                )
            }
            error.code in REVOKED_CODES -> {
                // Do not acquire operationLock here: sync callers already hold it.
                finishLocalRevocationLocked(
                    currentSession?.linkId ?: currentLink?.linkId,
                    error.code,
                )
            }
            else -> _state.update {
                it.copy(status = GerinAgentStatus.OFFLINE, busy = false, errorCode = error.code)
            }
        }
    }

    private suspend fun handleFailure(error: Throwable, notify: Boolean = false) {
        if (error is AgentContractException && _state.value.status in setOf(
                GerinAgentStatus.CURSOR_EXPIRED,
                GerinAgentStatus.SYNC_ERROR,
            )
        ) {
            return
        }
        when (error) {
            is AgentApiException -> handleApiError(error)
            is NotPairedException -> _state.update {
                it.copy(
                    status = GerinAgentStatus.NOT_PAIRED,
                    hasLink = currentLink != null,
                    busy = false,
                    errorCode = "NOT_PAIRED",
                )
            }
            is OAuthCallbackException -> markPairingFailed("PAIRING_FAILED")
            else -> _state.update {
                it.copy(status = GerinAgentStatus.OFFLINE, busy = false, errorCode = "CONTRACT_OR_NETWORK_ERROR")
            }
        }
        if (notify) {
            val code = (error as? AgentApiException)?.code
                ?: if (error is NotPairedException) "NOT_PAIRED" else "AGENT_REQUEST_FAILED"
            _notices.tryEmit(GerinAgentNotice(code))
        }
    }

    private suspend fun foregroundPollLoop() {
        var delayMs = AGENT_FOREGROUND_POLL_INTERVAL_MS
        while (foreground && currentSession != null) {
            delay(delayMs)
            if (!foreground || currentSession == null) break
            try {
                val streamFresh = streamJob?.isActive == true &&
                    System.currentTimeMillis() - lastChannelActivityAt < STREAM_HEALTHY_SKIP_POLL_MS
                if (!streamFresh) {
                    syncNowInternal(checkBootstrap = false)
                    retryOutboxInternal(echoedOnly = true)
                }
                delayMs = AGENT_FOREGROUND_POLL_INTERVAL_MS
            } catch (error: CancellationException) {
                break
            } catch (error: AgentApiException) {
                // authorized() has already mapped the error to the UI state.
                delayMs = (delayMs * 2L).coerceAtMost(FOREGROUND_POLL_MAX_BACKOFF_MS)
            } catch (error: AgentContractException) {
                // syncNowInternal() has already mapped the contract error.
                delayMs = (delayMs * 2L).coerceAtMost(FOREGROUND_POLL_MAX_BACKOFF_MS)
            } catch (error: Throwable) {
                handleFailure(error)
                delayMs = (delayMs * 2L).coerceAtMost(FOREGROUND_POLL_MAX_BACKOFF_MS)
            }
            if (_state.value.status in setOf(
                    GerinAgentStatus.REVOKED,
                    GerinAgentStatus.CURSOR_EXPIRED,
                )
            ) {
                break
            }
        }
    }

    private suspend fun streamLoop() {
        var backoff = 2_000L
        while (foreground && currentSession != null) {
            try {
                syncNowInternal()
                retryOutboxInternal(echoedOnly = true)
                val session = validSession()
                val link = ensureLink(session)
                val sync = dao.findSyncState(link.linkId)
                val cursor = maxOf(sync?.afterSeq ?: link.baselineSeq, link.baselineSeq)
                val floor = agentRetentionFloor(link.baselineSeq, sync?.oldestSeq)
                if (cursor < floor) throw AgentContractException("Cursor is below the retained floor")
                val requestAfter = agentSyncRequestAfter(cursor, floor)
                api.stream(session.accessToken, link.linkId, after = requestAfter).collect { event ->
                    operationLock.withLock {
                        val currentSync = dao.findSyncState(link.linkId)
                        val currentCursor = maxOf(currentSync?.afterSeq ?: link.baselineSeq, link.baselineSeq)
                        val currentFloor = agentRetentionFloor(link.baselineSeq, currentSync?.oldestSeq)
                        if (currentCursor < currentFloor || event.seq < currentFloor) {
                            throw AgentContractException("Event is below the retained floor")
                        }
                        if (event.seq >= currentCursor) {
                            applyEventLocked(event, link.linkId)
                            // Publish and checkpoint first. A slow supplementary jobs
                            // request must not delay the answer or force an SSE replay.
                            updateCursor(
                                link.linkId,
                                maxOf(currentCursor, event.seq),
                                currentSync?.oldestSeq ?: link.baselineSeq,
                                event.seq,
                                null,
                            )
                            // Draft, typing and progress frames must not reload
                            // the whole SQLCipher conversation on every token.
                            if (agentEventChangesConversation(event)) {
                                loadMessages(link.linkId)
                            }
                            lastChannelActivityAt = System.currentTimeMillis()
                            if (event is AgentMessageEvent && event.final && !event.message.fromMe) {
                                clearPublishedDraftsIfFinalAnswerVisible()
                            }
                            // Only a genuinely visible thread suppresses alerts.
                            // Pausing no longer marks unseen background answers.
                            if (foreground) markCurrentMessagesNotifiedLocked(link.linkId)
                            val reconcileJob = when (event) {
                                is AgentStoppedEvent, is AgentErrorEvent -> true
                                is AgentMessageEvent -> event.final && !event.message.fromMe
                                is AgentProgressEvent -> event.progress.phase == "done"
                                else -> false
                            }
                            if (reconcileJob) refreshActiveJobsLocked(link.linkId)
                        }
                    }
                }
                backoff = 2_000L
            } catch (error: CancellationException) {
                break
            } catch (error: AgentApiException) {
                handleApiError(error)
                if (_state.value.status in setOf(GerinAgentStatus.REVOKED, GerinAgentStatus.CURSOR_EXPIRED)) break
            } catch (error: AgentContractException) {
                handleSyncContractError(error)
                if (_state.value.status in setOf(
                        GerinAgentStatus.REVOKED,
                        GerinAgentStatus.CURSOR_EXPIRED,
                    )
                ) {
                    break
                }
            } catch (error: Throwable) {
                handleFailure(error)
            }
            if (!foreground || currentSession == null) break
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(STREAM_MAX_BACKOFF_MS)
        }
    }
}

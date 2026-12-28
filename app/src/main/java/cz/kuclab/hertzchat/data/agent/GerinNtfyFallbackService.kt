package cz.kuclab.hertzchat.data.agent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.p2p.NtfyPing
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel

private const val NTFY_CHANNEL_ID = "gerin_agent_ntfy_fallback"
private const val NTFY_NOTIFICATION_ID = 41
internal fun ntfyFallbackStreamKey(linkId: String, topic: String): String = linkId + "\u0000" + topic

internal object GerinNtfyFallbackControl {
    /** Re-reads push state and restarts the stream when its topic changed. */
    fun kick(context: Context) {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, GerinNtfyFallbackService::class.java),
            )
        }
    }

    fun stop(context: Context) {
        // Never start a foreground service just to stop it: doing so can flash
        // an ongoing notification and is rejected from background on Android 12+.
        runCatching {
            context.stopService(Intent(context, GerinNtfyFallbackService::class.java))
        }
    }
}

/** Only runs for links actively using ntfy because UnifiedPush is unavailable. */
@AndroidEntryPoint
class GerinNtfyFallbackService : Service() {
    @Inject lateinit var identityKeyManager: IdentityKeyManager
    @Inject lateinit var repositoryProvider: Provider<GerinAgentRepository>
    @Inject lateinit var work: GerinPushWorkEnqueuer

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var streamJob: Job? = null
    private var runningStreamKey: String? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(
            NTFY_NOTIFICATION_ID,
            NotificationCompat.Builder(this, NTFY_CHANNEL_ID)
                .setContentTitle(getString(R.string.settings_section_assistant))
                .setContentText(getString(R.string.gerin_ntfy_fallback_text))
                .setSmallIcon(R.drawable.ic_gerin_notification)
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .build(),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch {
            val state = pushState()
            if (state == null || !state.enabled || state.unifiedPushRegistered || state.ntfyTopic == null) {
                stopSelf()
                return@launch
            }
            val streamKey = ntfyFallbackStreamKey(state.linkId, state.ntfyTopic)
            if (runningStreamKey == streamKey && streamJob?.isActive == true) return@launch
            runningStreamKey = streamKey
            streamJob?.cancel()
            streamJob = scope.launch { streamLoop(state.linkId) }
        }
        return START_STICKY
    }

    private suspend fun streamLoop(linkId: String) {
        var backoffMs = 2_000L
        while (currentCoroutineContext().isActive) {
            val state = pushState()
            if (state == null || state.linkId != linkId || !state.enabled ||
                state.unifiedPushRegistered || state.ntfyTopic == null
            ) {
                stopSelf()
                return
            }
            try {
                NtfyPing.streamMessages(state.ntfyServer, state.ntfyTopic).collect { event ->
                    val opaque = NtfyPing.payloadFromStreamData(event.data).orEmpty()
                    work.wake(linkId, opaque)
                    backoffMs = 2_000L
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Reconnect with bounded backoff; the periodic worker remains a safety net.
            }
            delay(backoffMs)
            backoffMs = (backoffMs * 2L).coerceAtMost(60_000L)
        }
    }

    private suspend fun pushState(): AgentPushUiState? {
        if (!identityKeyManager.hasIdentity) return null
        return try {
            repositoryProvider.get().pushUiState()
        } catch (error: IllegalStateException) {
            null
        }
    }

    override fun onDestroy() {
        runningStreamKey = null
        streamJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val existing = manager.getNotificationChannel(NTFY_CHANNEL_ID)
        if (existing?.importance == NotificationManager.IMPORTANCE_NONE) return
        if (existing != null) manager.deleteNotificationChannel(NTFY_CHANNEL_ID)
        manager.createNotificationChannel(
            NotificationChannel(
                NTFY_CHANNEL_ID,
                getString(R.string.gerin_ntfy_fallback_channel),
                NotificationManager.IMPORTANCE_NONE,
            ).apply { setShowBadge(false) },
        )
    }
}

@Singleton
class GerinNtfyFallbackStarter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: GerinAgentRepository,
) {
    suspend fun startIfReady() {
        val state = try {
            repository.pushUiState()
        } catch (error: IllegalStateException) {
            null
        }
        sync(state)
    }

    fun sync(state: AgentPushUiState?) {
        if (state != null && state.enabled && !state.unifiedPushRegistered && state.ntfyTopic != null) {
            start()
        } else {
            stop()
        }
    }

    fun start() = GerinNtfyFallbackControl.kick(context)

    fun stop() = GerinNtfyFallbackControl.stop(context)
}

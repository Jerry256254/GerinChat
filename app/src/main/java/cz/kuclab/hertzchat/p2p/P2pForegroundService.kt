package cz.kuclab.hertzchat.p2p

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.repository.P2pChatService
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val CHANNEL_ID = "hertzchat_p2p"
private const val NOTIFICATION_ID = 1
private const val RETRY_WORK_NAME = "hertzchat_retry_wake"

/** Keeps the embedded I2P router alive only while a valid identity exists. */
@AndroidEntryPoint
class P2pForegroundService : Service() {

    @Inject lateinit var identityKeyManager: IdentityKeyManager
    @Inject lateinit var p2pChatServiceProvider: Provider<P2pChatService>
    @Inject lateinit var messageNotifierProvider: Provider<MessageNotifier>
    @Inject lateinit var settingsRepository: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var p2pChatService: P2pChatService? = null

    companion object {
        /** Process-local liveness used to keep periodic work from duplicating a live router. */
        @Volatile var isRunning: Boolean = false
            private set
    }

    override fun onCreate() {
        super.onCreate()
        // startForegroundService() requires this call even when the identity gate
        // rejects the start. Calling stopSelf() first can otherwise crash the app
        // with RemoteServiceException instead of cleanly ignoring a stale start.
        createChannelIfNeeded()
        startForeground(NOTIFICATION_ID, buildNotification())
        // Providers are intentional: field-injecting the service/notifier directly would
        // open the DB and protocol store before this identity gate could run.
        if (!identityKeyManager.hasIdentity) {
            stopSelf()
            return
        }
        val p2p = p2pChatServiceProvider.get().also { p2pChatService = it }
        val notifier = messageNotifierProvider.get()
        isRunning = true
        notifier.start(scope, p2p)
        // React to the reachability toggle live; turning it off also stops I2P.
        scope.launch {
            settingsRepository.settings.map { it.discoverable }.distinctUntilChanged().collect { discoverable ->
                if (discoverable) {
                    scheduleRetryWakeWorker()
                    p2p.start()
                } else {
                    WorkManager.getInstance(applicationContext).cancelUniqueWork(RETRY_WORK_NAME)
                    p2p.stop()
                    stopSelf()
                }
            }
        }
    }

    private fun scheduleRetryWakeWorker() {
        val request = PeriodicWorkRequestBuilder<RetryWakeWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(applicationContext)
            .enqueueUniquePeriodicWork(RETRY_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
        if (p2pChatService == null) START_NOT_STICKY else START_STICKY

    override fun onDestroy() {
        isRunning = false
        p2pChatService?.stop()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.service_foreground_title))
            .setContentText(getString(R.string.service_foreground_text))
            .setSmallIcon(cz.kuclab.hertzchat.R.drawable.ic_gerin_notification)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing?.importance == NotificationManager.IMPORTANCE_NONE) return
        if (existing != null) manager.deleteNotificationChannel(CHANNEL_ID)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.service_channel_p2p),
                NotificationManager.IMPORTANCE_NONE,
            ).apply { setShowBadge(false) },
        )
    }
}

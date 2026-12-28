package cz.kuclab.hertzchat.p2p

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

private const val TAG = "ServiceStatusChannel"

internal interface StatusChannelStore {
    fun exists(id: String): Boolean
    fun create(id: String, name: String, importance: Int)
}

/**
 * Creates the channel of an ongoing service notice once and then leaves it alone.
 *
 * Android rejects deleting a channel that a foreground service uses, including while
 * the system restarts that service. Deleting would not help anyway: a channel recreated
 * under the same id gets its old settings back, and Android raises a foreground service
 * channel from NONE or MIN to LOW unless the user has set its importance.
 */
internal fun ensureStatusChannel(
    store: StatusChannelStore,
    id: String,
    name: String,
    onError: (RuntimeException) -> Unit = {},
) {
    try {
        if (!store.exists(id)) store.create(id, name, NotificationManager.IMPORTANCE_MIN)
    } catch (error: RuntimeException) {
        onError(error)
    }
}

internal fun Service.ensureStatusChannel(id: String, name: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    ensureStatusChannel(
        SystemStatusChannelStore(getSystemService(NotificationManager::class.java)),
        id,
        name,
    ) { Log.w(TAG, "Cannot prepare channel $id", it) }
}

/**
 * Returns false when Android refuses foreground mode. Since Android 12 that can happen
 * when the system restarts the service while the app is in the background.
 */
internal fun Service.startForegroundOrStop(notificationId: Int, notification: Notification): Boolean =
    try {
        startForeground(notificationId, notification)
        true
    } catch (error: IllegalStateException) {
        Log.w(TAG, "Foreground start refused for ${javaClass.simpleName}", error)
        stopSelf()
        false
    }

@RequiresApi(Build.VERSION_CODES.O)
private class SystemStatusChannelStore(private val manager: NotificationManager) : StatusChannelStore {
    override fun exists(id: String): Boolean = manager.getNotificationChannel(id) != null

    override fun create(id: String, name: String, importance: Int) {
        manager.createNotificationChannel(
            NotificationChannel(id, name, importance).apply { setShowBadge(false) },
        )
    }
}

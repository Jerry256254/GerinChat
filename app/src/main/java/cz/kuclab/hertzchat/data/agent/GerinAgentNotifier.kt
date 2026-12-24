package cz.kuclab.hertzchat.data.agent

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import cz.kuclab.hertzchat.MainActivity
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import cz.kuclab.hertzchat.network.agent.AgentMessage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

private const val AGENT_CHANNEL_ID = "gerin_agent_messages"

internal fun agentMessageNotificationTag(linkId: String, messageId: String): String =
    "gerin_agent:$linkId:$messageId"

internal fun legacyAgentMessageNotificationTag(linkId: String, seq: Long, messageId: String): String =
    "gerin_agent:$linkId:$seq:$messageId"

internal fun isAgentNotificationTagForLink(tag: String?, linkId: String): Boolean =
    tag != null && (tag.startsWith("gerin_agent:$linkId:") || tag.startsWith("gerin_agent_error:$linkId:"))

/** Posts only locally persisted, final incoming agent messages. */
@Singleton
class GerinAgentNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
) {
    suspend fun notify(messages: List<AgentMessage>): List<Long> {
        if (messages.isEmpty() || !notificationsAllowed()) return emptyList()
        createChannel()
        val manager = context.getSystemService(NotificationManager::class.java)
        val posted = mutableListOf<Long>()
        messages.filter { it.isFinal && !it.fromMe && !it.deleted }.forEach { message ->
            val preview = message.text.ifBlank { context.getString(R.string.service_preview_file) }
            val notification = NotificationCompat.Builder(context, AGENT_CHANNEL_ID)
                .setContentTitle(context.getString(R.string.settings_section_assistant))
                .setContentText(preview)
                .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
                .setSmallIcon(R.drawable.ic_gerin_notification)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setWhen(message.createdAtEpochMs)
                .setAutoCancel(true)
                .setContentIntent(contentIntent(message.messageId))
                .build()
            runCatching {
                // Stable per message: revisions update the same alert and a
                // message.deleted event can cancel exactly this notification.
                manager.notify(agentMessageNotificationTag(message.linkId, message.messageId), 0, notification)
                posted += message.seq
            }
        }
        return posted
    }

    /** Removes both the stable tag and the tag used by older app versions. */
    fun cancel(message: AgentMessage) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(agentMessageNotificationTag(message.linkId, message.messageId), 0)
        manager.cancel(legacyAgentMessageNotificationTag(message.linkId, message.seq, message.messageId), 0)
    }

    /** Cancels every visible alert belonging to one link, including legacy tags. */
    fun cancelAllForLink(linkId: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications
            .filter { notification -> isAgentNotificationTagForLink(notification.tag, linkId) }
            .forEach { notification -> manager.cancel(notification.tag, notification.id) }
    }

    suspend fun notifyError(linkId: String, eventId: String): Boolean {
        if (!notificationsAllowed()) return false
        createChannel()
        val preview = context.getString(R.string.gerin_agent_error_notification)
        val notification = NotificationCompat.Builder(context, AGENT_CHANNEL_ID)
            .setContentTitle(context.getString(R.string.settings_section_assistant))
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setSmallIcon(R.drawable.ic_gerin_notification)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(eventId))
            .build()
        return runCatching {
            context.getSystemService(NotificationManager::class.java)
                .notify("gerin_agent_error:$linkId:$eventId", 0, notification)
            true
        }.getOrDefault(false)
    }

    private suspend fun notificationsAllowed(): Boolean {
        if (!settingsRepository.settings.first().notificationsEnabled) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun contentIntent(id: String): PendingIntent {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_GERIN_AGENT
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(AGENT_CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                AGENT_CHANNEL_ID,
                context.getString(R.string.gerin_agent_notification_channel),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
    }

    companion object {
        const val ACTION_OPEN_GERIN_AGENT = "cz.kuclab.gerinchat.action.OPEN_GERIN_AGENT"
    }
}

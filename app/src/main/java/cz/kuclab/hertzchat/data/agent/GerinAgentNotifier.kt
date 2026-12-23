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

/** Posts only locally persisted, final incoming agent messages. */
@Singleton
class GerinAgentNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
) {
    suspend fun notify(messages: List<AgentMessage>): List<Long> {
        if (messages.isEmpty() || !settingsRepository.settings.first().notificationsEnabled) return emptyList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }
        createChannel()
        val manager = context.getSystemService(NotificationManager::class.java)
        val posted = mutableListOf<Long>()
        messages.filter { it.isFinal && !it.fromMe && !it.deleted }.forEach { message ->
            val preview = message.text.ifBlank { context.getString(R.string.service_preview_file) }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_GERIN_AGENT
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                message.messageId.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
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
                .setContentIntent(pendingIntent)
                .build()
            runCatching {
                // Full seq + messageId avoids hash collisions and distinguishes
                // any same-seq revisions without truncating either identifier.
                manager.notify("gerin_agent:${message.linkId}:${message.seq}:${message.messageId}", 0, notification)
                posted += message.seq
            }
        }
        return posted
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

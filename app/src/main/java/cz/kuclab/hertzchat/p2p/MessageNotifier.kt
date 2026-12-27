package cz.kuclab.hertzchat.p2p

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
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.db.ContactDao
import cz.kuclab.hertzchat.data.db.GroupDao
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.repository.ChatServiceEvent
import cz.kuclab.hertzchat.data.repository.P2pChatService
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import cz.kuclab.hertzchat.ui.navigation.NotificationTarget
import cz.kuclab.hertzchat.ui.navigation.putNotificationTarget
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val MESSAGE_CHANNEL_ID = "hertzchat_messages"
private const val FRIEND_REQUEST_TAG = "friend_requests"
private const val ACTION_OPEN_MESSAGE = "cz.kuclab.gerinchat.action.OPEN_MESSAGE"
private const val ACTION_OPEN_REQUEST = "cz.kuclab.gerinchat.action.OPEN_REQUEST"

internal fun notificationBelongsToThread(tag: String?, threadId: String): Boolean =
    tag == threadId

/** Turns incoming messages / friend requests into an actual heads-up notification - the foreground service alone is deliberately silent. */
@Singleton
class MessageNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contactDao: ContactDao,
    private val groupDao: GroupDao,
    private val identityKeyManager: IdentityKeyManager,
    private val settingsRepository: SettingsRepository,
    private val activeChatTracker: ActiveChatTracker,
) {
    fun start(scope: CoroutineScope, p2pChatService: P2pChatService) {
        createChannelIfNeeded()
        scope.launch {
            p2pChatService.events.collect { event ->
                if (!settingsRepository.settings.first().notificationsEnabled) return@collect
                when (event) {
                    is ChatServiceEvent.MessageReceived -> notifyMessage(event.threadId, event.message)
                    is ChatServiceEvent.FriendRequestReceived -> notifyFriendRequest(event.request.nickname)
                }
            }
        }
    }

    private suspend fun notifyMessage(threadId: String, message: MessageEntity) {
        if (message.fromMe) return
        if (activeChatTracker.isThreadVisible(threadId)) return
        val group = groupDao.find(threadId)
        val senderLabel = when {
            group != null -> message.senderContactId?.let { contactDao.find(it)?.nickname }
                ?: context.getString(R.string.service_unknown_sender)
            else -> contactDao.find(threadId)?.nickname ?: return
        }
        val preview = when (message.type) {
            MessageType.TEXT -> message.text.orEmpty()
            MessageType.IMAGE -> context.getString(R.string.service_preview_image)
            MessageType.VIDEO -> context.getString(R.string.service_preview_video)
            MessageType.VOICE -> context.getString(R.string.service_preview_voice)
            MessageType.FILE -> context.getString(R.string.service_preview_file)
        }

        val mentionedMe = message.mentionedContactIds?.split(",")?.contains(identityKeyManager.contactId()) == true
        val title = when {
            mentionedMe && group != null -> context.getString(R.string.service_mentioned_you, senderLabel, group.name)
            group != null -> "$senderLabel · ${group.name}"
            else -> senderLabel
        }
        // All items in a batch update one notification instead of stacking N alerts.
        // The thread is part of both tag and id, so equal batch/message hashes in two
        // conversations can never cancel or overwrite each other.
        show(
            id = notificationId(threadId, message),
            tag = threadId,
            title = title,
            text = preview,
            target = NotificationTarget(threadId, group != null, message.messageId),
        )
    }

    /**
     * Opening a contact or group, including from any one of its alerts, clears
     * every notification for that thread. The user does not tap each one.
     */
    fun dismissThread(threadId: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications
            .filter { notification -> notificationBelongsToThread(notification.tag, threadId) }
            .forEach { notification -> manager.cancel(notification.tag, notification.id) }
    }

    /** Kept for callers that still pass the rows that became visible. */
    fun dismissMessages(threadId: String, messages: List<MessageEntity>) {
        dismissThread(threadId)
        val manager = context.getSystemService(NotificationManager::class.java)
        messages.asSequence()
            .filter { !it.fromMe }
            .map { notificationId(threadId, it) }
            .distinct()
            .forEach { id -> manager.cancel(threadId, id) }
    }

    private fun notificationId(threadId: String, message: MessageEntity): Int {
        val logicalId = message.batchId?.let { "batch:$it" } ?: message.messageId
        return 31 * threadId.hashCode() + logicalId.hashCode()
    }

    private fun notifyFriendRequest(nickname: String) {
        show(
            id = "friend_request_$nickname".hashCode(),
            tag = FRIEND_REQUEST_TAG,
            title = context.getString(R.string.service_friend_request_title),
            text = context.getString(R.string.service_friend_request_text, nickname),
            target = null,
        )
    }

    private fun show(id: Int, tag: String, title: String, text: String, target: NotificationTarget?) {
        if (ActivityCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            return
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = if (target == null) ACTION_OPEN_REQUEST else ACTION_OPEN_MESSAGE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (target != null) putNotificationTarget(target)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, id, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, MESSAGE_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(cz.kuclab.hertzchat.R.drawable.ic_gerin_notification)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(tag, id, notification)
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(MESSAGE_CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                MESSAGE_CHANNEL_ID,
                context.getString(R.string.service_channel_messages),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
    }
}

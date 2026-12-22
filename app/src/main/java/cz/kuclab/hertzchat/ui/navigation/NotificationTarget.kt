package cz.kuclab.hertzchat.ui.navigation

import android.content.Intent

/** Destination carried by a message notification, including the exact logical message when available. */
class NotificationTarget(
    val threadId: String,
    val isGroup: Boolean,
    val messageId: String?,
)

private const val EXTRA_THREAD_ID = "cz.kuclab.gerinchat.extra.THREAD_ID"
private const val EXTRA_IS_GROUP = "cz.kuclab.gerinchat.extra.IS_GROUP"
private const val EXTRA_MESSAGE_ID = "cz.kuclab.gerinchat.extra.MESSAGE_ID"

fun Intent.putNotificationTarget(target: NotificationTarget): Intent = apply {
    putExtra(EXTRA_THREAD_ID, target.threadId)
    putExtra(EXTRA_IS_GROUP, target.isGroup)
    putExtra(EXTRA_MESSAGE_ID, target.messageId)
}

fun Intent.toNotificationTarget(): NotificationTarget? {
    val threadId = getStringExtra(EXTRA_THREAD_ID) ?: return null
    return NotificationTarget(
        threadId = threadId,
        isGroup = getBooleanExtra(EXTRA_IS_GROUP, false),
        messageId = getStringExtra(EXTRA_MESSAGE_ID),
    )
}

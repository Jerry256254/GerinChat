package cz.kuclab.hertzchat.ui.file

import cz.kuclab.hertzchat.data.db.MessageEntity

/**
 * Hands the already-loaded chat row to the file viewer so the first frame does
 * not wait on a second database read. The viewer still refreshes from Room.
 */
object FileViewerLaunch {
    @Volatile
    private var pending: MessageEntity? = null

    fun offer(message: MessageEntity) {
        pending = message
    }

    fun take(messageId: String): MessageEntity? {
        val current = pending ?: return null
        if (current.messageId != messageId) return null
        pending = null
        return current
    }
}

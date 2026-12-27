package cz.kuclab.hertzchat.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import cz.kuclab.hertzchat.data.db.LogicalMessageGroup
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.groupLogicalMessages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keeps the previous timeline visible while changed history is grouped off main. */
@Composable
fun rememberDisplayMessageGroups(messages: List<MessageEntity>): List<LogicalMessageGroup> {
    val groups = remember {
        mutableStateOf(
            cachedDisplayMessageGroups(messages)
                ?: cheapDisplayMessageGroups(messages),
        )
    }
    LaunchedEffect(messages) {
        val snapshot = messages
        val mapped = withContext(Dispatchers.Default) {
            groupLogicalMessages(snapshot).asReversed()
        }
        rememberCachedDisplayMessageGroups(snapshot, mapped)
        groups.value = mapped
    }
    return groups.value.ifEmpty {
        cachedDisplayMessageGroups(messages) ?: cheapDisplayMessageGroups(messages)
    }
}

/** One row per message so the first chat frame never groups history on the UI thread. */
internal fun cheapDisplayMessageGroups(messages: List<MessageEntity>): List<LogicalMessageGroup> =
    messages.asReversed().map { message ->
        LogicalMessageGroup(key = message.messageId, items = listOf(message))
    }

@Volatile
private var lastDisplayMessages: List<MessageEntity>? = null

@Volatile
private var lastDisplayGroups: List<LogicalMessageGroup>? = null

private fun cachedDisplayMessageGroups(messages: List<MessageEntity>): List<LogicalMessageGroup>? {
    val cachedMessages = lastDisplayMessages ?: return null
    val cachedGroups = lastDisplayGroups ?: return null
    return if (cachedMessages == messages) cachedGroups else null
}

private fun rememberCachedDisplayMessageGroups(
    messages: List<MessageEntity>,
    groups: List<LogicalMessageGroup>,
) {
    lastDisplayMessages = messages
    lastDisplayGroups = groups
}

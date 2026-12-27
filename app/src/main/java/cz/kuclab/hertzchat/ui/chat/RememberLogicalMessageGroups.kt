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
                ?: groupLogicalMessages(messages).asReversed(),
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
        cachedDisplayMessageGroups(messages) ?: groups.value
    }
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

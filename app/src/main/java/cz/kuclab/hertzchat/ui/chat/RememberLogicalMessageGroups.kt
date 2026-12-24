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
    val groups = remember { mutableStateOf(groupLogicalMessages(messages).asReversed()) }
    LaunchedEffect(messages) {
        val snapshot = messages
        val mapped = withContext(Dispatchers.IO) {
            groupLogicalMessages(snapshot).asReversed()
        }
        groups.value = mapped
    }
    return groups.value
}

package cz.kuclab.hertzchat.data.db

/** One row in the thread UI: a normal message or all items sharing a batchId. */
data class LogicalMessageGroup(
    val key: String,
    val items: List<MessageEntity>,
    val first: MessageEntity = items.first(),
    val newest: MessageEntity = items.maxWithOrNull(
        compareBy<MessageEntity> { it.timestamp }.thenBy { it.seq },
    ) ?: first,
    val oldest: MessageEntity = items.minWithOrNull(
        compareBy<MessageEntity> { it.timestamp }.thenBy { it.seq },
    ) ?: first,
)

/** Groups batch items without changing the order of ordinary messages. Pure and JVM-testable. */
fun hasPendingOutgoingMessages(groups: List<LogicalMessageGroup>): Boolean =
    groups.any { group ->
        group.items.any { item ->
            item.fromMe && (
                item.deliveryState == DeliveryState.PENDING ||
                    item.deliveryState == DeliveryState.SENDING
                )
        }
    }

fun groupLogicalMessages(messages: List<MessageEntity>): List<LogicalMessageGroup> =
    messages.groupBy { it.batchId ?: it.messageId }.values.map { items ->
        val sorted = items.sortedWith(
            compareBy<MessageEntity> { it.batchIndex }
                .thenBy { it.timestamp }
                .thenBy { it.seq },
        )
        val first = sorted.first()
        LogicalMessageGroup(
            key = first.batchId?.let { "batch:$it" } ?: first.messageId,
            items = sorted,
        )
    }.sortedWith(
        compareBy<LogicalMessageGroup> { it.oldest.timestamp }
            .thenBy { it.oldest.seq }
            .thenBy { it.key },
    )

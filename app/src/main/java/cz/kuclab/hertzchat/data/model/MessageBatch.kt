package cz.kuclab.hertzchat.data.model

/** Position of one item in a logical multi-attachment message. Older peers ignore these optional wire fields. */
data class MessageBatch(
    val id: String,
    val index: Int,
    val total: Int,
    val sentAt: Long,
) {
    init {
        require(id.isNotBlank())
        require(total >= 2)
        require(index in 0 until total)
        require(sentAt > 0)
    }
}

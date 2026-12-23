package cz.kuclab.hertzchat.ui.chatlist

import cz.kuclab.hertzchat.network.agent.AgentMessage

/**
 * The permanent Gerin assistant contact.
 *
 * It is not a row in the contacts database - no Signal session, no message
 * thread, no blocking - so it gets a stable namespaced id that can never
 * collide with a real contact or group id, and its pin state lives in private
 * SharedPreferences instead of a DAO row. The row opens the native Gerin agent
 * channel. No WebView route is used for the agent conversation.
 */
const val GERIN_CONTACT_ID = "assistant:gerin"

/** Private SharedPreferences holding the manual pin/move state of the Gerin row. */
internal const val GERIN_PREFS_NAME = "gerin_chat_list_row"
internal const val GERIN_PREF_PINNED = "pinned"
internal const val GERIN_PREF_PIN_ORDER = "pinOrder"

/** Pin state of the permanent Gerin row; unpinned by default. */
internal data class GerinPinState(
    val pinned: Boolean = false,
    val pinOrder: Int = 0,
)

/** Real local Gerin preview used by the same row layout and recency sort as other chats. */
internal data class GerinPreview(
    val text: String,
    val timestamp: Long,
)

/** True for the namespaced id of the permanent Gerin contact - never blockable. */
internal fun isGerinContactId(contactId: String): Boolean = contactId == GERIN_CONTACT_ID

/** Builds the permanent row with a real local preview, never an assistant badge substitute. */
internal fun gerinChatListItem(
    nickname: String,
    subtitle: String?,
    pinState: GerinPinState = GerinPinState(),
    lastMessageAt: Long? = null,
): ChatListItem = ChatListItem(
    contactId = GERIN_CONTACT_ID,
    nickname = nickname,
    avatarPath = null,
    pinned = pinState.pinned,
    pinOrder = pinState.pinOrder,
    lastMessagePreview = subtitle,
    lastMessageAt = lastMessageAt,
    kind = ChatListItemKind.GERIN,
)

private val GERIN_PREVIEW_IMAGE_MIMES = setOf("image/jpeg", "image/png", "image/webp")

/** Latest visible local message formatted by the same labels as ordinary chat previews. */
internal fun latestGerinPreview(
    messages: List<AgentMessage>,
    labels: ChatListPreviewLabels,
): GerinPreview? {
    val latest = messages.asSequence()
        .filter {
            it.isFinal && !it.deleted && (it.text.isNotBlank() || it.attachments.isNotEmpty())
        }
        .maxWithOrNull(
            compareBy<AgentMessage>({ it.createdAtEpochMs }, { it.seq }, { it.messageId }),
        ) ?: return null
    val text = latest.text.lines().firstOrNull().orEmpty()
    val attachments = latest.attachments
    val body = when {
        text.isNotBlank() && attachments.isNotEmpty() ->
            String.format(labels.textPlusAttachmentsFormat, text, attachments.size)
        text.isNotBlank() -> text
        attachments.size > 1 && attachments.all {
            it.localPath != null && it.mimeType in GERIN_PREVIEW_IMAGE_MIMES
        } ->
            String.format(labels.photosCountFormat, attachments.size)
        attachments.size > 1 -> String.format(labels.attachmentsCountFormat, attachments.size)
        attachments.size == 1 -> attachments.single().let { attachment ->
            if (attachment.localPath != null && attachment.mimeType in GERIN_PREVIEW_IMAGE_MIMES) {
                labels.photo
            } else {
                attachment.fileName.ifBlank { labels.file }
            }
        }
        else -> ""
    }
    val preview = if (latest.fromMe && body.isNotBlank()) {
        String.format(labels.fromMeFormat, body)
    } else {
        body
    }
    return GerinPreview(preview, latest.createdAtEpochMs)
}

/**
 * Real threads only - the permanent Gerin row must not count as a chat for the
 * empty state, otherwise a user without any real thread would never see it.
 */
internal fun hasRealChatThreads(items: List<ChatListItem>): Boolean =
    items.any { it.kind != ChatListItemKind.GERIN }

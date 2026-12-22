package cz.kuclab.hertzchat.ui.chatlist

/**
 * The permanent Gerin assistant contact.
 *
 * It is not a row in the contacts database - no Signal session, no message
 * thread, no blocking - so it gets a stable namespaced id that can never
 * collide with a real contact or group id, and its pin state lives in private
 * SharedPreferences instead of a DAO row. The row opens the native Gerin agent
 * channel; the separate WebView route remains available for web functions.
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

/** True for the namespaced id of the permanent Gerin contact - never blockable. */
internal fun isGerinContactId(contactId: String): Boolean = contactId == GERIN_CONTACT_ID

/**
 * Builds the chat-list row for the permanent Gerin assistant contact. The
 * subtitle takes the place of a last-message preview: Gerin has no P2P message
 * thread and the row opens the native agent channel. There is no avatarPath -
 * the mascot drawable is rendered by GerinContactAvatar. Pure so
 * [GerinChatListItemTest] can pin the contract.
 */
internal fun gerinChatListItem(
    nickname: String,
    subtitle: String,
    pinState: GerinPinState = GerinPinState(),
): ChatListItem = ChatListItem(
    contactId = GERIN_CONTACT_ID,
    nickname = nickname,
    avatarPath = null,
    pinned = pinState.pinned,
    pinOrder = pinState.pinOrder,
    lastMessagePreview = subtitle,
    lastMessageAt = null,
    kind = ChatListItemKind.GERIN,
)

/**
 * Real threads only - the permanent Gerin row must not count as a chat for the
 * empty state, otherwise a user without any real thread would never see it.
 */
internal fun hasRealChatThreads(items: List<ChatListItem>): Boolean =
    items.any { it.kind != ChatListItemKind.GERIN }

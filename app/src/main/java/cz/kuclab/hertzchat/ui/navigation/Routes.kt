package cz.kuclab.hertzchat.ui.navigation

import android.net.Uri

object Routes {
    const val ONBOARDING = "onboarding"
    const val CHAT_LIST = "chat_list"
    const val CHAT = "chat/{contactId}?messageId={messageId}"
    const val GROUP_CHAT = "group_chat/{groupId}?messageId={messageId}"
    const val CONTACTS = "contacts"
    const val SETTINGS = "settings"
    const val PROFILE = "profile"
    const val QR_EXPORT = "migration/export"
    const val QR_IMPORT = "migration/import"
    const val ASSISTANT_CHAT = "assistant_chat" // Explicit Gerin web/WebView route.
    const val GERIN_AGENT = "gerin_agent" // Native OAuth/HTTPS agent channel.
    const val FILE_VIEWER = "file_viewer/{messageId}"

    fun chat(contactId: String, messageId: String? = null): String =
        "chat/${Uri.encode(contactId)}" + messageId?.let { "?messageId=${Uri.encode(it)}" }.orEmpty()

    fun groupChat(groupId: String, messageId: String? = null): String =
        "group_chat/${Uri.encode(groupId)}" + messageId?.let { "?messageId=${Uri.encode(it)}" }.orEmpty()

    fun fileViewer(messageId: String) = "file_viewer/${Uri.encode(messageId)}"
}

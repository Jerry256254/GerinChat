package cz.kuclab.hertzchat.ui.assistant

const val GERIN_URL = "https://heygerin.com/app/"

enum class GerinNavigation { STAY, EXTERNAL, BLOCK }

private val GOOGLE_AUTH_HOSTS = setOf(
    "accounts.google.com",
    "content.googleapis.com",
    "www.googleapis.com",
    "googleusercontent.com",
)

fun isGerinHost(host: String?): Boolean {
    val value = host?.lowercase()?.trim().orEmpty()
    return value == "heygerin.com" || value.endsWith(".heygerin.com")
}

fun isGoogleAuthHost(host: String?): Boolean = host?.lowercase()?.trim()?.let { it in GOOGLE_AUTH_HOSTS } == true

/** HTTPS origin allowed to request uploads, permissions or trusted in-app JS dialogs. */
fun isTrustedGerinOrigin(scheme: String?, host: String?, allowGoogleAuth: Boolean = false): Boolean {
    if (!scheme.equals("https", ignoreCase = true)) return false
    return isGerinHost(host) || (allowGoogleAuth && isGoogleAuthHost(host))
}

/** Pure navigation policy shared by normal links and target=_blank popups. */
fun gerinNavigationPolicy(scheme: String?, host: String?): GerinNavigation {
    if (!scheme.equals("https", ignoreCase = true)) return GerinNavigation.BLOCK
    return if (isGerinHost(host) || isGoogleAuthHost(host)) GerinNavigation.STAY else GerinNavigation.EXTERNAL
}

/** MIME types accepted by a web file input; extensions and malformed values are ignored. */
fun gerinMimeTypes(acceptTypes: Array<out String>): List<String> =
    acceptTypes.mapNotNull { raw ->
        raw.substringBefore(';').trim().lowercase()
            .takeIf { it.contains('/') && !it.any { char -> char.isWhitespace() } }
    }.distinct()

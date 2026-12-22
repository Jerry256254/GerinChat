package cz.kuclab.hertzchat.data.agent

import android.net.Uri
import cz.kuclab.hertzchat.network.agent.GerinAgentContract

/** True only for the exact verified App Link destination, before reading its code. */
fun isGerinOAuthCallback(uri: Uri?): Boolean =
    uri != null &&
        uri.scheme.equals("https", ignoreCase = true) &&
        uri.host.equals("heygerin.com", ignoreCase = true) &&
        uri.encodedPath == GerinAgentContract.CALLBACK_PATH

/** Rejects duplicate query fields as well as unexpected/token-bearing fields. */
fun parseGerinOAuthCallback(uri: Uri?): OAuthCallback {
    if (!isGerinOAuthCallback(uri)) throw OAuthCallbackException("Invalid OAuth callback")
    uri!!
    val query = LinkedHashMap<String, String>()
    val names = runCatching { uri.queryParameterNames }.getOrElse {
        throw OAuthCallbackException("Malformed OAuth callback query")
    }
    names.forEach { name ->
        val values = runCatching { uri.getQueryParameters(name) }.getOrElse {
            throw OAuthCallbackException("Malformed OAuth callback field")
        }
        if (values.size != 1) throw OAuthCallbackException("Duplicate OAuth callback field")
        query[name] = values[0]
    }
    return GerinOAuth.parseCallback(
        scheme = uri.scheme,
        host = uri.host,
        path = uri.encodedPath,
        query = query,
        fragment = uri.fragment,
    )
}

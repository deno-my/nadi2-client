package com.nadi2.client.data.links

import io.ktor.http.URLProtocol
import io.ktor.http.Url

/**
 * The link a server emails to verify an address, opened in the app instead of the browser. Only
 * [token] is kept, null where the link has lost it: anything else in it could send the answer
 * elsewhere. The token is a secret, so it is in no text of this class.
 */
class EmailLink(val token: String?) {
    companion object {
        private const val PATH = "/api/auth/verify-email"
        private const val MAX_LINK = 4_000

        /** Whether [raw] is a web address, which only the system hands to the app, and only for the domains it is entitled to. */
        fun isWeb(raw: String): Boolean = raw.startsWith("https://", ignoreCase = true)

        /** Reads [raw]; null unless it is this link of [server], the root the app talks to. A token never goes to another server. */
        fun of(raw: String, server: String): EmailLink? {
            if (!isWeb(raw) || raw.length > MAX_LINK || raw.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
            val url = runCatching { Url(raw) }.getOrNull() ?: return null
            val own = runCatching { Url(server) }.getOrNull() ?: return null
            if (url.protocol != URLProtocol.HTTPS || own.protocol != URLProtocol.HTTPS || url.user != null) return null
            if (!url.host.equals(own.host, ignoreCase = true) || url.port != own.port) return null
            if (url.encodedPath.trimEnd('/') != PATH) return null
            return EmailLink(url.parameters["token"]?.takeIf { it.isNotBlank() })
        }
    }
}

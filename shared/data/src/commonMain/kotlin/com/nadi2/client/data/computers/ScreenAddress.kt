package com.nadi2.client.data.computers

import com.nadi2.client.core.Nadi2Config
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlin.time.Instant

/**
 * Where a live screen is. The address carries its own permission: whoever has it sees the screen, or
 * controls it, for an hour. So it is never written down: [toString] says nothing of it, and only the
 * view that loads it may ask for [open].
 */
class ScreenAddress private constructor(private val url: String) {
    /** The address itself, for the web view alone. It must not be logged, shown or kept. */
    fun open(): String = url

    /** The server's own check of the address, which answers with a status and nothing else. */
    internal fun probe(): String = url.substringBefore('#').let { "$it${if ('?' in it) '&' else '?'}$PROBE=1" }

    private val origin: String get() = originOf(Url(url))

    /** Whether [other] is on the screen's own server, all the web view may load as its main page. */
    fun holds(other: String): Boolean = runCatching { originOf(Url(other)) == origin }.getOrDefault(false)

    /** Whether [other] shows the same screen the same way, under a permission that was only renewed. */
    fun sameScreen(other: ScreenAddress): Boolean = key() == other.key()

    /** [next], or this one while it shows the same screen and is good for a while yet, so that the page is not loaded again. */
    fun keptOver(next: ScreenAddress, now: Instant): ScreenAddress {
        if (!sameScreen(next)) return next
        val ends = expires() ?: return this
        val nextEnds = next.expires() ?: return this
        return if (nextEnds > ends && ends - now.toEpochMilliseconds() <= RENEW_LEFT_MS) next else this
    }

    private fun key(): String {
        val at = Url(url)
        SESSION.find(at.encodedPath)?.let { return "$origin/${it.groupValues[1]}${it.groupValues[4]}" }
        return "$origin${at.encodedPath}?${at.parameters["view_only"].orEmpty()}"
    }

    private fun expires(): Long? = SESSION.find(Url(url).encodedPath)?.groupValues?.get(2)?.toLongOrNull()

    override fun equals(other: Any?): Boolean = other is ScreenAddress && other.url == url

    override fun hashCode(): Int = url.hashCode()

    override fun toString(): String = "ScreenAddress"

    companion object {
        private fun originOf(at: Url) = "${at.protocol.name}://${at.host}:${at.port}"

        private const val PROBE = "nadi2_probe"
        private const val SESSION_PATH = "/novnc/session/"
        private val SESSION = Regex("^/novnc/session/(view|control)/(\\d+)?([^/]*)(/.*)?$")

        /** An address lives an hour and is read again after fifty minutes; this leaves a margin. */
        private const val RENEW_LEFT_MS = 15 * 60_000L

        /**
         * The screen at [url] as this device reaches it, or null where the app cannot show it.
         * A server behind one https address also serves its screens there, even when it names an address
         * only it can reach. Plain http is only for a server on this device or on its own network.
         */
        fun of(url: String?, server: Nadi2Config): ScreenAddress? {
            if (url.isNullOrBlank()) return null
            val at = runCatching { Url(url) }.getOrNull() ?: return null
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return null
            val api = Url(server.baseUrl)
            val http = at.protocol == URLProtocol.HTTP
            val rest = url.substringAfter("://").let { it.substring(it.indexOfFirst { c -> c == '/' || c == '?' || c == '#' }.takeIf { i -> i >= 0 } ?: it.length) }
            if (api.protocol == URLProtocol.HTTPS && at.encodedPath.startsWith(SESSION_PATH) && (http || isPrivate(at.host))) {
                return ScreenAddress(origin(api, api.host, api.port) + rest)
            }
            val host = if (isThisDevice(at.host) && !isThisDevice(api.host)) api.host else at.host
            if (http && !isPrivate(host)) return null
            return ScreenAddress(origin(at, host, at.port) + rest)
        }

        private fun origin(like: Url, host: String, port: Int): String =
            "${like.protocol.name}://$host${if (port == like.protocol.defaultPort) "" else ":$port"}"

        private fun isThisDevice(host: String): Boolean = host.lowercase().trim('[', ']').let { it == "localhost" || it == "::1" || it.startsWith("127.") }

        private fun isPrivate(host: String): Boolean {
            val name = host.lowercase().trim('[', ']')
            if (isThisDevice(name) || name.endsWith(".local") || name.startsWith("fe80:") || name.startsWith("fc") && ':' in name || name.startsWith("fd") && ':' in name) return true
            val parts = name.split('.').map { it.toIntOrNull() ?: return false }
            if (parts.size != 4) return false
            val (a, b) = parts
            return a == 10 || a == 192 && b == 168 || a == 172 && b in 16..31 || a == 169 && b == 254 || a == 100 && b in 64..127
        }
    }
}

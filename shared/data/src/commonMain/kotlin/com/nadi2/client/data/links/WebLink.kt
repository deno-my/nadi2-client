package com.nadi2.client.data.links

/**
 * A web address in the parts the question before opening it shows: [host] is where it leads,
 * whatever comes [before] it, such as `https://bank.example@`.
 */
data class WebLink(val before: String, val host: String, val after: String) {
    val url: String get() = before + host + after

    /** [host] without its port. */
    val hostName: String get() = if (host.startsWith("[")) host.substringBefore(']') + "]" else host.substringBefore(':')
}

/** What a link in a chat leads to. */
sealed interface LinkTarget {
    /** Elsewhere on the web. */
    data class Outside(val link: WebLink) : LinkTarget

    /** The server's own pages, or the mail and phone apps: these open without a question. */
    data class Direct(val url: String) : LinkTarget

    companion object {
        /** Reads [raw] as a browser does. [server] is the root the app talks to. Null for anything that must not open. */
        fun of(raw: String, server: String): LinkTarget? {
            val value = raw.filterNot { it == '\t' || it == '\n' || it == '\r' }.trim()
            val scheme = SCHEME.find(value)?.groupValues?.get(1)?.lowercase()
            return when {
                scheme == "mailto" || scheme == "tel" -> Direct(value)
                scheme == "http" || scheme == "https" -> webLink(scheme, value.substring(scheme.length + 1))?.let { it.orDirect(server) }
                scheme != null -> null
                value.length > 1 && value[0] in SLASHES && value[1] in SLASHES -> webLink("https", value)?.orDirect(server)
                value.startsWith("/") -> Direct(server.trimEnd('/') + value)
                else -> null
            }
        }

        private fun WebLink.orDirect(server: String): LinkTarget {
            val home = webLink(server.substringBefore(':').lowercase(), server.substringAfter(':'))
            val same = home != null && home.host == host && before == home.before
            return if (same) Direct(url) else Outside(this)
        }

        /** [rest] is what follows the scheme's colon. A browser takes any slashes there, and a backslash for a slash. */
        private fun webLink(scheme: String, rest: String): WebLink? {
            val path = rest.indexOfAny(charArrayOf('?', '#')).let { if (it < 0) rest.length else it }
            val straight = rest.substring(0, path).replace('\\', '/') + rest.substring(path)
            val address = straight.trimStart('/')
            val end = address.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) address.length else it }
            val authority = address.substring(0, end)
            val at = authority.lastIndexOf('@')
            val host = asciiHost(authority.substring(at + 1), defaultPort = if (scheme == "https") ":443" else ":80") ?: return null
            return WebLink("$scheme://${authority.substring(0, at + 1)}", host, address.substring(end).ifEmpty { "/" })
        }

        private val SLASHES = setOf('/', '\\')
        private val SCHEME = Regex("""^([a-z][a-z\d+.-]*):""", RegexOption.IGNORE_CASE)
    }
}

private val HOST_REFUSED = Regex("""[\s%<>^|"`{}\\]""")

/**
 * The host as the network has it: small letters, and letters outside ASCII as `xn--` names, so
 * a look-alike such as a Cyrillic "а" does not pass for the real one. Null when it is no host.
 */
internal fun asciiHost(written: String, defaultPort: String = ""): String? {
    val host = written.lowercase().replace('。', '.').replace('．', '.').replace('｡', '.').removeSuffix(defaultPort)
    if (host.isEmpty() || host.startsWith(".") || host.startsWith(":") || HOST_REFUSED.containsMatchIn(host)) return null
    if (host.all { it.code < 0x80 }) return host
    return host.split('.').joinToString(".") { label -> if (label.all { it.code < 0x80 }) label else "xn--${punycode(label)}" }
}

/** RFC 3492. */
private fun punycode(label: String): String {
    val points = buildList {
        var i = 0
        while (i < label.length) {
            val c = label[i]
            if (c.isHighSurrogate() && i + 1 < label.length && label[i + 1].isLowSurrogate()) {
                add(0x10000 + ((c.code - 0xD800) shl 10) + (label[i + 1].code - 0xDC00))
                i += 2
            } else {
                add(c.code)
                i++
            }
        }
    }
    val out = StringBuilder()
    points.filter { it < 0x80 }.forEach { out.append(it.toChar()) }
    val basic = out.length
    if (basic > 0) out.append('-')
    var n = 0x80
    var delta = 0
    var bias = 72
    var handled = basic
    while (handled < points.size) {
        val next = points.filter { it >= n }.min()
        delta += (next - n) * (handled + 1)
        n = next
        for (point in points) {
            if (point < n) delta++
            if (point != n) continue
            var q = delta
            var k = 36
            while (true) {
                val t = (k - bias).coerceIn(1, 26)
                if (q < t) break
                out.append(digit(t + (q - t) % (36 - t)))
                q = (q - t) / (36 - t)
                k += 36
            }
            out.append(digit(q))
            bias = adapt(delta, handled + 1, first = handled == basic)
            delta = 0
            handled++
        }
        delta++
        n++
    }
    return out.toString()
}

private fun digit(value: Int): Char = if (value < 26) 'a' + value else '0' + (value - 26)

private fun adapt(delta: Int, points: Int, first: Boolean): Int {
    var d = if (first) delta / 700 else delta / 2
    d += d / points
    var k = 0
    while (d > 455) {
        d /= 35
        k += 36
    }
    return k + 36 * d / (d + 38)
}

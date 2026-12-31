package com.nadi2.client.data.appcards

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * The addresses a connected app's card may reach, narrowed from what the app declared. Only public
 * names over https (or wss to connect): no numbers for addresses, no names of a home or office
 * network, and never the app's own server.
 */
data class AppCardDomains(val connect: List<String> = emptyList(), val resource: List<String> = emptyList()) {
    /** As the card is told what it was given. */
    val granted: JsonObject
        get() = JsonObject(
            listOf("connectDomains" to connect, "resourceDomains" to resource).filter { it.second.isNotEmpty() }
                .associate { (key, values) -> key to JsonArray(values.map(::JsonPrimitive)) },
        )

    /** The policy the card's document runs under: its own code, these addresses, nothing else. */
    val policy: String
        get() {
            fun with(base: String) = (listOf(base) + resource).joinToString(" ")
            return listOf(
                "default-src 'none'",
                "script-src ${with("'unsafe-inline'")}",
                "style-src ${with("'unsafe-inline'")}",
                "img-src ${with("data: blob:")}",
                "font-src ${with("data:")}",
                "media-src ${with("data: blob:")}",
                "connect-src ${connect.joinToString(" ").ifEmpty { "'none'" }}",
                "frame-src 'none'",
                "object-src 'none'",
                "form-action 'none'",
                "base-uri 'none'",
            ).joinToString("; ")
        }

    companion object {
        private const val MAX_DOMAINS = 32
        private const val MAX_LENGTH = 256
        private val SOURCE = Regex("""(https|wss)://(\*\.)?([^/:]+)(?::(\d{1,5}))?/?""")
        private val LABEL = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")

        /** A last part that makes a browser read the whole name as a number for an address, such as `127.0.0.1` or `10.0x1`. */
        private val NUMBER = Regex("[0-9]+|0x[0-9a-f]*")
        private val INSIDE = listOf(".localhost", ".local", ".internal")
        private const val CLOUD_METADATA = "metadata.goog"

        /** What [declared] asks for and may have. [ownHosts] are the hosts of the app's own server. */
        fun of(declared: JsonObject?, ownHosts: List<String> = emptyList()): AppCardDomains {
            val own = ownHosts.map { it.lowercase() }
            return AppCardDomains(sources(declared?.get("connectDomains"), connect = true, own), sources(declared?.get("resourceDomains"), connect = false, own))
        }

        private fun sources(values: JsonElement?, connect: Boolean, own: List<String>): List<String> =
            (values as? JsonArray).orEmpty().asSequence()
                .mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.contentOrNull }
                .mapNotNull { source(it, connect, own) }
                .distinct().take(MAX_DOMAINS).toList()

        private fun source(value: String, connect: Boolean, own: List<String>): String? {
            if (value.length > MAX_LENGTH) return null
            val (scheme, wildcard, host, port) = SOURCE.matchEntire(value.trim().lowercase())?.destructured ?: return null
            if (scheme == "wss" && !connect) return null
            if (port.isNotEmpty() && port.toInt() !in 1..65_535) return null
            val labels = host.split('.')
            if (labels.size < 2 || !labels.all(LABEL::matches) || NUMBER.matches(labels.last())) return null
            if (INSIDE.any(host::endsWith) || host == CLOUD_METADATA) return null
            if (own.any { it == host || wildcard.isNotEmpty() && it.endsWith(".$host") }) return null
            return "$scheme://$wildcard$host" + if (port.isEmpty()) "" else ":$port"
        }
    }
}

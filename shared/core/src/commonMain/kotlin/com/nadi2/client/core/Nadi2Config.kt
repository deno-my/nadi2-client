package com.nadi2.client.core

/**
 * Where the client sends its requests.
 *
 * @property baseUrl Root URL of the Nadi2 server, without a trailing slash. It must use `https://`.
 * Plain `http://` is accepted only for `localhost`, `127.0.0.1` and `10.0.2.2` (the Android emulator's
 * name for the host machine), so development servers work.
 */
data class Nadi2Config(
    val baseUrl: String = DEFAULT_BASE_URL,
) {
    init {
        require(isAllowedBaseUrl(baseUrl)) {
            "baseUrl must start with https:// (http:// is allowed only for $DEV_HOSTS_TEXT), got \"$baseUrl\""
        }
    }

    /** Base URL of the versioned REST API. */
    val restApiUrl: String get() = "${baseUrl.trimEnd('/')}/api/v1"

    /** URL of the public OpenAPI description of the REST API. */
    val openApiSpecUrl: String get() = "$restApiUrl/openapi.json"

    /** Base URL of the App API the graphical apps use for spaces, bots and chats. */
    val appApiUrl: String get() = "${baseUrl.trimEnd('/')}/api/app"

    /** Base URL of the sign-in routes. They are not part of the App API description. */
    val authUrl: String get() = "${baseUrl.trimEnd('/')}/api/auth"

    /** A bot's chat in the web app, for what the app cannot do itself. */
    fun webChatUrl(botId: String): String = "${baseUrl.trimEnd('/')}/app/$botId"

    companion object {
        const val DEFAULT_BASE_URL: String = "https://nadi.bot"

        /** The address before [DEFAULT_BASE_URL]. Only webhooks use it now: no app signs in or asks anything there. */
        const val FORMER_BASE_URL: String = "https://nadi2.com"

        /** Every address [DEFAULT_BASE_URL] took the place of, for what a device still keeps under one of them. */
        val FORMER_BASE_URLS: List<String> = listOf(FORMER_BASE_URL, "https://www.nadi2.com")

        /** The host alone decides, however the address is written. */
        private val FORMER_ADDRESS = Regex("""(https?://)?([^/?#@\\]*@)?(www\.)?nadi2\.com\.?(:\d*)?([/?#\\].*)?""", RegexOption.IGNORE_CASE)

        /** A Nadi2 server running on this machine for development. */
        const val DEV_BASE_URL: String = "http://127.0.0.1:3100"

        private val DEV_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")
        private val DEV_HOSTS_TEXT = DEV_HOSTS.joinToString(", ")

        private fun isAllowedBaseUrl(url: String): Boolean {
            if (url.startsWith("https://", ignoreCase = true)) {
                return url.length > "https://".length
            }
            if (!url.startsWith("http://", ignoreCase = true)) return false
            val authority = url.substring("http://".length).takeWhile { it != '/' && it != '?' && it != '#' }
            val host = authority.substringBefore(':')
            val port = authority.substringAfter(':', "")
            return host.lowercase() in DEV_HOSTS && port.all { it.isDigit() }
        }

        /** Whether [url] is at the address before [DEFAULT_BASE_URL], with or without `www`. */
        fun isFormerAddress(url: String): Boolean = FORMER_ADDRESS.matches(url.trim())

        /**
         * Builds a config from an address that was typed, saved or set for the app, trimming spaces and any
         * trailing slash. The former address gives way to [DEFAULT_BASE_URL].
         */
        fun fromUserInput(input: String): Nadi2Config = if (isFormerAddress(input)) Nadi2Config() else Nadi2Config(input.trim().trimEnd('/'))
    }
}

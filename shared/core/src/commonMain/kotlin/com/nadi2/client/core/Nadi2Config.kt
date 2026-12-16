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

        /** The address before [DEFAULT_BASE_URL]. People signed in there stay so until they sign out. */
        const val FORMER_BASE_URL: String = "https://nadi2.com"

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

        /** Builds a config from user input, trimming spaces and any trailing slash. */
        fun fromUserInput(input: String): Nadi2Config = Nadi2Config(input.trim().trimEnd('/'))
    }
}

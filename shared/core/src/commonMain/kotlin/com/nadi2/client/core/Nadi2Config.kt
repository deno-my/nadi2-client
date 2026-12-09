package com.nadi2.client.core

/**
 * Where the client sends its requests.
 *
 * @property baseUrl Root URL of the Nadi2 server, without a trailing slash.
 */
data class Nadi2Config(
    val baseUrl: String = DEFAULT_BASE_URL,
) {
    init {
        require(baseUrl.startsWith("https://") || baseUrl.startsWith("http://")) {
            "baseUrl must start with http:// or https://, got \"$baseUrl\""
        }
    }

    /** Base URL of the versioned REST API. */
    val restApiUrl: String get() = "${baseUrl.trimEnd('/')}/api/v1"

    /** URL of the public OpenAPI description of the REST API. */
    val openApiSpecUrl: String get() = "$restApiUrl/openapi.json"

    companion object {
        const val DEFAULT_BASE_URL: String = "https://nadi2.com"

        /** Builds a config from user input, trimming spaces and any trailing slash. */
        fun fromUserInput(input: String): Nadi2Config = Nadi2Config(input.trim().trimEnd('/'))
    }
}

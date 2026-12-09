package com.nadi2.client.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** The Ktor engine for the current platform: OkHttp, Darwin or the browser fetch API. */
internal expect fun defaultHttpClientEngine(): HttpClientEngine

/** JSON settings shared by every request and response. */
val Nadi2Json: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * Creates the HttpClient used by [Nadi2Api].
 *
 * @param engine Pass a MockEngine in tests. Defaults to the platform engine.
 * @param apiKey Read on every request, so a key set later is picked up.
 */
fun createNadi2HttpClient(
    engine: HttpClientEngine = defaultHttpClientEngine(),
    apiKey: () -> String? = { null },
): HttpClient = HttpClient(engine) {
    expectSuccess = false
    install(ContentNegotiation) {
        json(Nadi2Json)
    }
    defaultRequest {
        apiKey()?.takeIf { it.isNotBlank() }?.let { key ->
            header(HttpHeaders.Authorization, "Bearer $key")
        }
    }
}

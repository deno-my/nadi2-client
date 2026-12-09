package com.nadi2.client.api

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Hand-written stub of the Nadi2 REST client.
 *
 * This class will be replaced by a client generated from the public OpenAPI
 * description at https://nadi2.com/api/v1/openapi.json. Until then it only
 * covers what the app shells need to prove the wiring works.
 */
class Nadi2Api(
    val config: Nadi2Config = Nadi2Config(),
    engine: HttpClientEngine? = null,
) {
    private var apiKey: String? = null

    private val client: HttpClient =
        if (engine != null) createNadi2HttpClient(engine) { apiKey } else createNadi2HttpClient { apiKey }

    /** Sets the API key sent as a Bearer token. Pass null to stop sending one. */
    fun setApiKey(key: String?) {
        apiKey = key?.trim()?.ifEmpty { null }
    }

    val hasApiKey: Boolean get() = apiKey != null

    /**
     * Fetches the public OpenAPI description and returns its info.version
     * field. Needs no API key, which makes it a handy reachability check.
     */
    suspend fun fetchApiVersion(): Nadi2Result<String> = request(config.openApiSpecUrl) { response ->
        val root = Nadi2Json.parseToJsonElement(response.bodyAsText()) as JsonObject
        val version = root["info"]?.jsonObject?.get("version")?.jsonPrimitive?.content
        if (version != null) {
            Nadi2Result.Success(version)
        } else {
            Nadi2Result.Failure(Nadi2Error.Unexpected("OpenAPI document has no info.version"))
        }
    }

    fun close() = client.close()

    private suspend fun <T> request(
        url: String,
        onSuccess: suspend (HttpResponse) -> Nadi2Result<T>,
    ): Nadi2Result<T> = try {
        val response = client.get(url)
        when {
            response.status.isSuccess() -> onSuccess(response)
            response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden ->
                Nadi2Result.Failure(Nadi2Error.Unauthorized())
            else -> Nadi2Result.Failure(Nadi2Error.Http(response.status.value, response.status.description))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Nadi2Result.Failure(Nadi2Error.Network(e.message ?: e::class.simpleName ?: "Network error"))
    }
}

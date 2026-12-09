package com.nadi2.client.api

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class Nadi2ApiTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun fetchesVersionFromOpenApiSpec() = runTest {
        var requestedUrl: String? = null
        var authHeader: String? = "unset"
        val engine = MockEngine { request ->
            requestedUrl = request.url.toString()
            authHeader = request.headers[HttpHeaders.Authorization]
            respond("""{"openapi":"3.1.0","info":{"title":"Nadi2","version":"1.2.3"}}""", HttpStatusCode.OK, jsonHeaders)
        }
        val api = Nadi2Api(Nadi2Config("https://example.test"), engine)

        val result = api.fetchApiVersion()

        assertEquals(Nadi2Result.Success("1.2.3"), result)
        assertEquals("https://example.test/api/v1/openapi.json", requestedUrl)
        assertNull(authHeader)
    }

    @Test
    fun sendsApiKeyAsBearerToken() = runTest {
        var authHeader: String? = null
        val engine = MockEngine { request ->
            authHeader = request.headers[HttpHeaders.Authorization]
            respond("""{"info":{"version":"1"}}""", HttpStatusCode.OK, jsonHeaders)
        }
        val api = Nadi2Api(engine = engine)
        api.setApiKey("test-key")

        api.fetchApiVersion()

        assertEquals("Bearer test-key", authHeader)
    }

    @Test
    fun mapsUnauthorizedStatus() = runTest {
        val engine = MockEngine { respond("", HttpStatusCode.Unauthorized) }
        val result = Nadi2Api(engine = engine).fetchApiVersion()

        val failure = assertIs<Nadi2Result.Failure>(result)
        assertIs<Nadi2Error.Unauthorized>(failure.error)
    }
}

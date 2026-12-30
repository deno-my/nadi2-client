package com.nadi2.client.data.models

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppApiProviderRepositoryTest {
    private val asked = mutableListOf<String>()
    private val bodies = mutableListOf<JsonObject>()
    private val routes = mutableMapOf<String, Pair<HttpStatusCode, String>>()

    private val repository = repository(ofSpace = null)

    private fun repository(ofSpace: Boolean?) = AppApiProviderRepository(
        AppApiTransport(
            Nadi2Config("https://example.test"),
            { "t" },
            engine = MockEngine { request ->
                val route = "${request.method.value} ${request.url.encodedPath.removePrefix("/api/app")}"
                asked += route
                (request.body as? OutgoingContent.ByteArrayContent)?.let { bodies += Json.parseToJsonElement(it.bytes().decodeToString()).jsonObject }
                val (status, body) = routes[route] ?: (HttpStatusCode.NotFound to """{"code":"NOT_FOUND","status":404,"message":"Not found"}""")
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ),
        surface = "desktop",
        ofSpace = ofSpace,
    )

    private fun answer(route: String, body: String, status: HttpStatusCode = HttpStatusCode.OK) {
        routes[route] = status to body
    }

    @Test
    fun theCatalogHasWhatIsConnectedAndWhatCanBe() = runTest {
        answer("GET /billing/status", """{"access":true,"balanceUsd":12.4}""")
        answer(
            "GET /models",
            """[
            {"provider":"anthropic","id":"sonnet","label":"Sonnet","billing":"b","managed":true,"providerName":"Nadi Bot Credit","ownKeyProviderName":"Anthropic"},
            {"provider":"openrouter","id":"a/b","label":"A: B","billing":"b","providerName":"OpenRouter","dataRetentionControl":true},
            {"provider":"openai-codex","id":"gpt","label":"GPT","billing":"b","auth":"oauth","subscriptionName":"ChatGPT subscription"},
            {"provider":"some-cli","id":"x","label":"X","billing":"b","auth":"cli"},
            {"provider":"openai-compatible","id":"c","label":"Custom","billing":"b","placeholder":true}
            ]""",
        )
        answer(
            "GET /models/credentials",
            """[
            {"id":"c1","provider":"openrouter","label":"Work","hasKey":true,"isDefault":false},
            {"id":"c2","provider":"openai-codex","label":"aina@example.com","hasKey":false,"isDefault":false,"authKind":"oauth","reconnectRequired":true}
            ]""",
        )
        val catalog = assertIs<Nadi2Result.Success<ProviderCatalog>>(repository.load()).value
        assertEquals(12.4, catalog.credit?.balanceUsd)
        assertEquals(listOf("ChatGPT subscription", "OpenRouter (Work)"), catalog.connections.map { it.name })
        assertTrue(catalog.connection("c2")!!.needsSignIn)
        // A command-line tool is not connected from here.
        assertFalse(catalog.offers.any { it.provider == "some-cli" })
        assertEquals("openai-compatible", catalog.customServer?.provider)
        val chatGpt = catalog.offers.single { it.provider == "openai-codex" }
        assertTrue(chatGpt.signsIn && !chatGpt.takesKey)
    }

    @Test
    fun aNewKeyIsAddedAndDoesNotMoveTheMainModel() = runTest {
        answer("POST /models/credentials", """{"id":"c9"}""")
        val result = repository.connect(ConnectRequest("openrouter", connectionId = null, apiKey = FAKE_KEY, modelId = "a/b"))
        assertEquals("c9", assertIs<Nadi2Result.Success<String>>(result).value)
        val body = bodies.single()
        // Said as null: left out, the server would change the newest connection instead.
        assertEquals(JsonNull, body["credentialId"])
        assertEquals(JsonPrimitive(false), body["makeDefault"])
        assertEquals(JsonPrimitive("desktop"), body["surface"])
    }

    @Test
    fun aNewConnectionSaysWhoseMainModelItCanBecome() = runTest {
        answer("POST /models/credentials", """{"id":"c9"}""")
        answer("POST /models/sign-in", """{"loginId":"l1","verificationUri":"https://example.test/device"}""")
        for ((ofSpace, scope) in listOf(null to null, false to "account", true to "space")) {
            bodies.clear()
            val repository = repository(ofSpace)
            repository.connect(ConnectRequest("openrouter", connectionId = null, apiKey = FAKE_KEY, makeDefault = true))
            repository.beginSignIn("openai-codex", null, null, null, makeDefault = true)
            assertEquals(listOf(scope, scope), bodies.map { (it["scope"] as? JsonPrimitive)?.content })
        }
    }

    @Test
    fun aRefusalDoesNotRepeatTheKey() = runTest {
        answer("POST /models/credentials", """{"code":"BAD_REQUEST","status":400,"message":"Incorrect key: $FAKE_KEY"}""", HttpStatusCode.BadRequest)
        val request = ConnectRequest("openrouter", connectionId = null, apiKey = FAKE_KEY)
        val failure = assertIs<Nadi2Result.Failure>(repository.connect(request))
        assertEquals("Incorrect key: •••", failure.error.message)
        assertFalse(FAKE_KEY in request.toString())
    }

    @Test
    fun aSignInOpensOnlyAWebPage() = runTest {
        answer("POST /models/sign-in", """{"loginId":"l1","type":"device-code","verificationUri":"https://example.test/device","userCode":"AB-CD","expiresInSeconds":600}""")
        val started = assertIs<Nadi2Result.Success<ProviderSignIn>>(repository.beginSignIn("openai-codex", null, null, null, false)).value
        assertEquals("AB-CD", started.userCode)
        assertEquals(600, started.expiresInSeconds)
        assertEquals("example.test/device", started.place)
        answer("POST /models/sign-in", """{"loginId":"l1","verificationUri":"file:///etc/hosts"}""")
        assertIs<Nadi2Result.Failure>(repository.beginSignIn("openai-codex", null, null, null, false))
    }

    @Test
    fun theStatesOfASignIn() = runTest {
        answer("GET /models/sign-in/l1", """{"status":"pending"}""")
        assertEquals(SignInStatus.Pending, (repository.signInStatus("l1") as Nadi2Result.Success).value)
        answer("GET /models/sign-in/l1", """{"status":"ready"}""")
        assertEquals(SignInStatus.Ready, (repository.signInStatus("l1") as Nadi2Result.Success).value)
        answer("GET /models/sign-in/l1", """{"status":"error","error":"Denied"}""")
        assertEquals("Denied", assertIs<SignInStatus.Failed>((repository.signInStatus("l1") as Nadi2Result.Success).value).message)
    }

    @Test
    fun disconnectingNamesTheConnectionAndItsProvider() = runTest {
        answer("POST /models/credentials/c1/remove", """{"ok":true}""")
        assertIs<Nadi2Result.Success<Unit>>(repository.disconnect(ProviderConnection("c1", "openrouter", "OpenRouter", null, ConnectionKind.API_KEY)))
        assertEquals(listOf("POST /models/credentials/c1/remove"), asked)
        assertEquals(JsonPrimitive("openrouter"), bodies.single()["provider"])
    }

    @Test
    fun emptyLimitsPutAModelBackOnItsDefaults() = runTest {
        answer("POST /models/credentials/c1/model-settings", """{"ok":true}""")
        repository.saveLimits("c1", "a/b", ModelLimits())
        assertEquals(JsonObject(emptyMap()), bodies.single()["settings"])
        assertNull(bodies.single()["credentialId"])
    }

    private companion object {
        const val FAKE_KEY = "fake-key-for-tests"
    }
}

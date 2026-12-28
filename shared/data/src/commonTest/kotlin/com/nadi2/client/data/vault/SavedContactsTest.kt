package com.nadi2.client.data.vault

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SavedContactsTest {
    private val items = """[{"name":"shop-card","title":"Shop","auth":{"type":"card"}},{"name":"home","title":"Home","auth":{"type":"contact"}},{"name":"old one","title":"Old","auth":{"type":"contact"}}]"""

    /** The names read from a server where the space's settings answer [own], and what the vault was asked. */
    private suspend fun read(own: Pair<Int, String>, vault: Pair<Int, String> = 200 to items): Pair<List<String>, String?> {
        var asked: String? = null
        val transport = AppApiTransport(
            Nadi2Config("https://example.test"), token = { "t" }, spaceId = { "s2" },
            engine = MockEngine { request ->
                val (status, body) = if (request.url.encodedPath.endsWith("/space-settings")) own else vault.also { asked = request.url.parameters["scope"] }
                respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
            },
        )
        return savedContacts(transport).map { it.name } to asked
    }

    @Test
    fun theyAreOfTheVaultTheChatsSpaceUses() = runTest {
        assertEquals(listOf("home") to "account", read(200 to "[]"))
        assertEquals(listOf("home") to "account", read(200 to """["models"]"""))
        assertEquals(listOf("home") to "space", read(200 to """["credentials"]"""))
    }

    @Test
    fun withoutAnAnswerThereAreNone() = runTest {
        val refused = """{"code":"X","status":500,"message":"No"}"""
        assertEquals(emptyList<String>() to "account", read(200 to "[]", vault = 500 to refused))
        // It is not known whose vault to ask.
        assertEquals(emptyList<String>() to null, read(500 to refused))
        // An older server, where a space has no vault of its own.
        assertEquals(listOf("home") to "account", read(404 to """{"code":"NOT_FOUND","status":404,"message":"Not found"}"""))
    }
}

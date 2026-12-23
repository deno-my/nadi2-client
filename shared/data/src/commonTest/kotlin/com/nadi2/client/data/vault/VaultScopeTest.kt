package com.nadi2.client.data.vault

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest

class VaultScopeTest {
    private val asked = mutableListOf<String>()

    private fun vault(spaceBots: (() -> List<VaultBot>)?) = AppApiVault(
        AppApiTransport(
            Nadi2Config("https://example.test"), { "t" }, spaceId = { "work" },
            engine = MockEngine { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                asked += "${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                val answer = if (request.url.encodedPath.endsWith("email-addresses")) """{"addresses":[]}""" else if (request.url.encodedPath.endsWith("/remove")) """{"ok":true}""" else "[]"
                respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ),
        spaceBots,
    )

    private suspend fun VaultApi.useAll() {
        items()
        remove("bank")
        uses("bank")
        botAddresses()
    }

    @Test
    fun aSpacesOwnVaultNeverTouchesTheAccounts() = runTest {
        val own = vault { listOf(VaultBot("b1", "Writer")) }
        own.useAll()
        assertEquals(listOf("GET /vault?scope=space", """POST /vault/bank/remove {"scope":"space"}""", "GET /vault/bank/activity?scope=space"), asked)
        // Its bots are the space's: the server lists only those that use the account's vault.
        assertEquals(listOf("b1"), assertIs<Nadi2Result.Success<List<VaultBot>>>(own.bots()).value.map { it.id })
    }

    @Test
    fun theAccountsVaultCoversEverySpace() = runTest {
        vault(null).useAll()
        assertEquals(listOf("GET /vault?scope=account&everySpace=true", """POST /vault/bank/remove {"scope":"account"}""", "GET /vault/bank/activity?scope=account", "GET /bots/email-addresses"), asked)
    }
}

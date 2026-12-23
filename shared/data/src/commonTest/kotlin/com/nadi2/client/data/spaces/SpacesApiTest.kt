package com.nadi2.client.data.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class SpacesApiTest {
    private val sent = mutableListOf<String>()
    private var answer = "{}"

    private val api = AppApiSpaces { space ->
        AppApiTransport(
            Nadi2Config("https://example.test"), token = { "t" }, spaceId = { space },
            engine = MockEngine { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                sent += "${request.headers["x-nadi2-space-id"]}: ${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        )
    }

    @Test
    fun aSpaceIsRenamedAndDeletedFromItself() = runTest {
        api.rename("s2", " Shop ")
        answer = """{"ok":true,"activeSpaceId":"s1"}"""
        assertEquals("s1", api.remove("s2").getOrNull())
        assertEquals(listOf("""s2: POST /spaces/s2 {"name":"Shop"}""", "s2: POST /spaces/s2/remove {}"), sent)
    }

    @Test
    fun whatASpaceMayUseIsSentByKindAndId() = runTest {
        answer = """[{"kind":"skill","id":"k1","name":"House style","availability":{"allSpaces":true},"later":1},{"kind":"mcpServer","id":"m1","name":"Stock","availability":{"allSpaces":false,"spaceIds":["s1"]}}]"""
        val items = api.items("s2").getOrNull()!!
        assertEquals(listOf(true, false), items.map { it.availability.allSpaces })
        answer = """{"ok":true}"""
        api.allow("s2", items.take(1))
        assertEquals("""s2: POST /space-items {"spaceId":"s2","items":[{"kind":"skill","id":"k1"}]}""", sent.last())
    }
}

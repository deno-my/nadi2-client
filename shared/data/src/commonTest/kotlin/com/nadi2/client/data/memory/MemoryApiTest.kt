package com.nadi2.client.data.memory

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MemoryApiTest {
    private val asked = mutableListOf<String>()

    private fun transport(status: HttpStatusCode, answer: String) = AppApiTransport(
        Nadi2Config("https://example.test"), { "t" },
        engine = MockEngine { request ->
            val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
            asked += "${request.method.value} ${request.url.encodedPathAndQuery} $body".trim()
            respond(answer, status, headersOf(HttpHeaders.ContentType, "application/json"))
        },
    )

    private fun api(status: HttpStatusCode, answer: String) = AppApiMemory(transport(status, answer))

    @Test
    fun aBotsNotesAreReadAndSavedOverWhatWasRead() = runTest {
        val note = """{"id":"n1","scope":"bot","botId":"b1","path":"MEMORY.md","content":"Likes tea","revision":3,"updatedAt":"2026-12-10T08:15:00Z"}"""
        val read = assertIs<Nadi2Result.Success<List<MemoryDocument>>>(api(HttpStatusCode.OK, "[$note]").documents(MemoryOwner.BOT, "b1")).value
        api(HttpStatusCode.OK, note).save(read.single(), "Likes coffee")
        api(HttpStatusCode.OK, """{"ok":true}""").remove("n1")
        assertEquals(
            listOf("GET /api/app/memory?scope=bot&botId=b1", """POST /api/app/memory/n1 {"content":"Likes coffee","expectedRevision":3}""", "POST /api/app/memory/n1/remove {}"),
            asked,
        )
    }

    @Test
    fun aNoteChangedMeanwhileIsAConflict() = runTest {
        val refused = api(HttpStatusCode.Conflict, """{"code":"CONFLICT","status":409,"message":"Memory changed"}""").save(MemoryDocument("n1", "MEMORY.md", "a", 1), "b")
        assertEquals(409, assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(refused).error).status)
    }

    @Test
    fun whatNoLongerReachesTheBotIsRoundedUp() {
        assertEquals(0, MemoryBudget(listOf(MemoryBudget.Use(500, 500))).lostKilobytes)
        assertEquals(1, MemoryBudget(listOf(MemoryBudget.Use(501, 500))).lostKilobytes)
        assertEquals(3, MemoryBudget(listOf(MemoryBudget.Use(1_024, 0)), omitted = listOf(MemoryBudget.Use(1_025))).lostKilobytes)
    }

    @Test
    fun aNoteWithOnlyTheNameItWasMadeWithIsEmpty() {
        fun note(content: String, path: String = "MEMORY.md") = MemoryDocument("n", path, content, 1)
        assertTrue(note("# Writer\n\n").isEmpty)
        assertTrue(note(" \n").isEmpty)
        assertFalse(note("# Writer").isEmpty)
        assertFalse(note("# Writer\n\n", path = "tone.md").isEmpty)
        assertEquals("Likes tea", note("# Writer\n\nLikes tea\nand scones").preview)
        assertNull(note("# Writer").preview)
        assertEquals("a".repeat(160) + "\u2026", note("a".repeat(200)).preview)
    }

    @Test
    fun aProviderIsConnectedForTheWholeAccount() = runTest {
        assertNull(assertIs<Nadi2Result.Success<MemoryProviderConfig?>>(AppApiMemoryProvider(transport(HttpStatusCode.OK, "null")).connected()).value)
        val config = """{"provider":"p","settings":{"url":"https://a.test"},"defaultMemoryScope":"shared","updatedAt":"2026-12-10T08:15:00Z"}"""
        val connected = AppApiMemoryProvider(transport(HttpStatusCode.OK, config)).connect("p", ProviderSubmission(mapOf("url" to "https://a.test"), mapOf("key" to "k")), "shared")
        assertEquals("shared", assertIs<Nadi2Result.Success<MemoryProviderConfig?>>(connected).value?.defaultMemoryScope)
        assertIs<Nadi2Result.Success<Unit>>(AppApiMemoryProvider(transport(HttpStatusCode.OK, """{"ok":true}""")).disconnect())
        assertEquals(
            listOf(
                "GET /api/app/memory-provider?scope=account",
                """POST /api/app/memory-provider {"scope":"account","provider":"p","defaultMemoryScope":"shared","settings":{"url":"https://a.test"},"credentials":{"key":"k"}}""",
                """POST /api/app/memory-provider/disconnect {"scope":"account"}""",
            ),
            asked,
        )
    }
}

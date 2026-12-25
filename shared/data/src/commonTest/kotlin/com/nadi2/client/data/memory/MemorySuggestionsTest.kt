package com.nadi2.client.data.memory

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.FakeThreadServer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MemorySuggestionsTest {
    @Test
    fun suggestionsAreReadAndDecided() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/memory-suggestions", """{"canReview":true,"suggestions":[{"id":"s1","botId":"b1","content":"Office closes at 5","mine":false,"createdAt":"2026-12-20T10:00:00.000Z"}]}""")
        val api = MemorySuggestionsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine))
        val read = (api.list("b1") as Nadi2Result.Success).value
        assertTrue(read.canReview)
        assertEquals("Office closes at 5", read.suggestions.single().content)

        api.approve("b1", "s1")
        api.approve("b1", "s1", "Office closes at 6")
        api.reject("b1", "s1")
        assertEquals(listOf("""{"decision":"approve"}""", """{"decision":"approve","content":"Office closes at 6"}""", """{"decision":"reject"}"""), server.bodies)
        assertEquals(3, server.paths("/api/app/bots/b1/memory-suggestions/s1").size)
    }
}

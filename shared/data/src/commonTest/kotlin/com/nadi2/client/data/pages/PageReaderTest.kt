package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PageReaderTest {
    @Test
    fun readsThePageByItsId() = runTest {
        var asked = ""
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = MockEngine {
            asked = it.url.encodedPath
            respond("""{"id":"p1","title":"Plan","html":"<h1>Plan</h1>","updatedAt":"2026-12-14T09:41:00Z","version":2}""")
        })
        val page = (readPage(transport, "p1") as Nadi2Result.Success).value
        assertEquals("/api/app/pages/p1", asked)
        assertEquals(SavedPage("p1", "Plan", "<h1>Plan</h1>", "2026-12-14T09:41:00Z", version = 2), page)
    }
}

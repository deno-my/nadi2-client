package com.nadi2.client.data.storage

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class StorageUsageTest {
    @Test
    fun readsWhatEachBotKeeps() = runTest {
        var asked = ""
        val transport = AppApiTransport(
            Nadi2Config("https://example.test"), token = { "t" }, spaceId = { "s1" },
            engine = MockEngine { request ->
                asked = request.url.encodedPathAndQuery
                respond(
                    """{"files":{"bytes":100,"count":3},"computers":{"bytes":50,"count":1},
                    "bots":[{"bot":{"id":"b1","name":"Writer"},"owner":"bot","space":{"id":"s1","name":"Shop"},"fileBytes":60,"computer":{"kind":"own","bytes":null},"totalBytes":60},
                      {"bot":null,"owner":"deleted-bots","space":{"id":"s1","name":"Shop"},"fileBytes":40,"computer":{"kind":"none"},"totalBytes":40}],
                    "computerList":[{"id":"c1","scope":"team","botName":null,"personName":null,"spaceName":"Shop","bytes":50,"savedAt":"2026-12-25T01:00:00.000Z"}],
                    "largestFiles":[{"id":"f1","kind":"artifact","name":null,"botName":"Writer","spaceName":"Shop","bytes":60}]}""",
                    HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"),
                )
            },
        )
        val usage = transport.storageUsage("o1").getOrNull()!!
        assertEquals("/api/app/storage-usage?organizationId=o1", asked)
        assertEquals(150, usage.totalBytes)
        assertNull(usage.bots[0].computer.bytes)
        assertEquals(StorageUsage.DELETED_BOTS, usage.bots[1].owner)
        assertNull(usage.largestFiles.single().name)
        assertFalse(usage.severalSpaces)
        assertTrue(usage.copy(largestFiles = usage.largestFiles.map { it.copy(spaceName = "Studio") }).severalSpaces)
    }
}

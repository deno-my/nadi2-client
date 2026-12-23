package com.nadi2.client.data.audit

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant

class ActivityLogApiTest {
    private val asked = mutableListOf<Map<String, String>>()

    private fun api(answer: String) = AppApiActivityLog(
        AppApiTransport(
            Nadi2Config("https://example.test"), { "t" },
            engine = MockEngine { request ->
                asked += mapOf("path" to request.url.encodedPath) + request.url.parameters.entries().associate { it.key to it.value.first() }
                respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ),
        now = { Instant.parse("2026-01-10T02:00:00Z") }, zone = { TimeZone.of("Asia/Kuala_Lumpur") },
    )

    private fun event(targetType: String? = null, targetName: String? = null, targetLabel: String? = null, metadata: Map<String, JsonPrimitive> = emptyMap()) =
        AuditEvent("e", "2026-01-10T02:00:00Z", actorType = AuditActorType.USER, action = "tool.call", targetType = targetType, targetName = targetName, targetLabel = targetLabel, metadata = JsonObject(metadata))

    @Test
    fun theLogIsReadByPageAndNarrowed() = runTest {
        val row = """{"id":"e1","createdAt":"2026-01-09T01:00:00Z","organizationId":"o","spaceId":null,"spaceName":null,"actorType":"bot","actorId":"b1","actorLabel":"Writer","actorName":null,"targetName":null,"action":"tool.call","targetType":"tool","targetId":null,"targetLabel":"Gmail","outcome":"denied","runId":"r1","threadId":null,"ip":null,"userAgent":null,"metadata":{"count":2,"ok":true}}"""
        val page = assertIs<Nadi2Result.Success<AuditPage>>(api("""{"events":[$row],"nextCursor":"n","choices":{"actors":[{"type":"bot","id":"b1","name":"Writer"}],"actions":["tool.call"]}}""").events(AuditFilter("b1", "tool.call", AuditRange.LAST_MONTH), "c")).value
        val event = page.events.single()
        assertEquals("Writer" to "Gmail", event.actor to event.target)
        assertEquals(AuditOutcome.DENIED, event.outcome)
        assertEquals(listOf("actorId" to "b1", "targetType" to "tool", "runId" to "r1", "count" to "2", "ok" to "true"), event.details)
        assertEquals("n", page.nextCursor)
        assertEquals(
            mapOf("path" to "/api/app/audit-events", "limit" to "50", "from" to "2025-11-30T16:00:00Z", "to" to "2025-12-31T16:00:00Z", "actorId" to "b1", "action" to "tool.call", "cursor" to "c"),
            asked.single(),
        )
    }

    @Test
    fun rangesAreWholeMonthsOfThePersonsOwnTime() = runTest {
        val api = api("""{"events":[],"nextCursor":null,"choices":null}""")
        for (range in AuditRange.entries) api.events(AuditFilter(range = range))
        assertEquals(listOf("2025-12-31T16:00:00Z", "2025-11-30T16:00:00Z", "2025-10-31T16:00:00Z", null), asked.map { it["from"] })
        assertEquals(listOf(null, "2025-12-31T16:00:00Z", null, null), asked.map { it["to"] })
    }

    @Test
    fun theExportIsKeptAsItCame() = runTest {
        val lines = "{\"id\":\"e1\"}\n{\"id\":\"e2\"}\n"
        assertContentEquals(lines.encodeToByteArray(), assertIs<Nadi2Result.Success<ByteArray>>(api(lines).export()).value)
        assertEquals(mapOf("path" to "/api/app/audit-events/export"), asked.single())
    }

    @Test
    fun aTargetIsAlwaysInWords() {
        assertEquals("Aina", event("user", targetName = "Aina", targetLabel = "admin").target)
        assertEquals("a@b.example", event("user", targetName = " ", targetLabel = "a@b.example").target)
        assertEquals("Gmail", event("connection", metadata = mapOf("provider" to JsonPrimitive("Gmail"))).target)
        assertNull(event("connection", metadata = mapOf("name" to JsonPrimitive(4))).target)
        // What a field of its own shows is not said again.
        assertEquals(listOf("targetType" to "connection", "size" to "4"), event("connection", metadata = mapOf("name" to JsonPrimitive("Work"), "size" to JsonPrimitive(4), "none" to JsonNull)).details)
    }
}

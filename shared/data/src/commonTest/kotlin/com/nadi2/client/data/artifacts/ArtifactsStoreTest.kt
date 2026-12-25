package com.nadi2.client.data.artifacts

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class ArtifactsStoreTest {
    private fun row(id: String, name: String, at: String = "2026-12-18T10:00:00.000Z", bot: String? = "b1", latest: String = "${id}_v1", count: Int = 1) =
        """{"id":"$id","botId":${bot?.let { "\"$it\"" } ?: "null"},"groupId":null,"runId":null,"name":"$name","description":"About $name",""" +
            """"mimeType":"text/markdown","size":12,"version":$count,"createdAt":"$at","versionCount":$count,"latestId":"$latest"}"""

    private fun page(rows: List<String>, next: String? = null) = """{"items":[${rows.joinToString(",")}],"nextCursor":${next?.let { "\"$it\"" } ?: "null"}}"""

    /** Answers `GET /artifacts` with [pages], by the cursor sent. */
    private fun FakeThreadServer.pages(pages: Map<String?, String>) {
        routes["/api/app/artifacts"] = { request ->
            respond(pages.getValue(request.url.parameters["cursor"]), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
    }

    // Wednesday 16 December 2026, noon in Kuala Lumpur.
    private val now = Instant.parse("2026-12-16T04:00:00Z")
    private val zone = TimeZone.of("Asia/Kuala_Lumpur")

    private fun store(server: FakeThreadServer, filters: ArtifactFilters = ArtifactFilters(), weekStart: DayOfWeek = DayOfWeek.MONDAY) = ArtifactsStore(
        ArtifactsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)),
        filters,
        now = { now },
        zone = { zone },
        weekStart = { weekStart },
    )

    @Test
    fun pagesLoadWithTheCursorAndTheSameFilters() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("a1", "Plan"), row("a2", "Invoice")), next = "c2"), "c2" to page(listOf(row("a3", "Notes")))))
        val store = store(server, ArtifactFilters(botId = "b1", madeByBots = true))
        store.refresh()
        assertEquals(listOf("Plan", "Invoice"), store.state.value.shown.map { it.name })
        assertTrue(store.state.value.more)

        store.loadMore()
        assertEquals(listOf("Plan", "Invoice", "Notes"), store.state.value.shown.map { it.name })
        assertFalse(store.state.value.more)
        val sent = server.paths("/api/app/artifacts").map { it.url.parameters }
        assertEquals(listOf(null, "c2"), sent.map { it["cursor"] })
        assertTrue(sent.all { it["botId"] == "b1" && it["madeByBots"] == "true" && it["limit"] == "60" })
    }

    @Test
    fun searchKeepsLoadingUntilSomethingMatches() = runTest {
        val server = FakeThreadServer(this)
        server.pages(
            mapOf(
                null to page(listOf(row("a1", "Plan")), next = "c2"),
                "c2" to page(listOf(row("a2", "Invoice")), next = "c3"),
                "c3" to page(listOf(row("a3", "Visa checklist")), next = "c4"),
                "c4" to page(listOf(row("a4", "Visa photo"))),
            ),
        )
        val store = store(server)
        store.refresh()
        store.filter(ArtifactFilters(query = "visa"))
        // It stopped at the first page with a match.
        assertEquals(listOf("Visa checklist"), store.state.value.shown.map { it.name })
        assertEquals(3, server.paths("/api/app/artifacts").size)
        assertTrue(store.state.value.more)

        store.filter(ArtifactFilters(query = "nothing like it"))
        assertEquals(emptyList(), store.state.value.shown)
        assertFalse(store.state.value.more)
        assertEquals(4, server.paths("/api/app/artifacts").size)
    }

    @Test
    fun anotherBotReadsTheListAgain() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("a1", "Plan")))))
        val store = store(server)
        store.refresh()
        store.filter(ArtifactFilters(botId = "b2"))
        val sent = server.paths("/api/app/artifacts").map { it.url.parameters["botId"] }
        assertEquals(listOf(null, "b2"), sent)
    }

    @Test
    fun thisWeekStartsOnTheLocalesFirstDay() = runTest {
        // Sunday 13 and Monday 14 December, in Kuala Lumpur.
        val rows = listOf(row("sun", "Sunday file", at = "2026-12-13T02:00:00Z"), row("mon", "Monday file", at = "2026-12-14T02:00:00Z"), row("old", "Last week", at = "2026-12-12T02:00:00Z"))
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(rows)))

        val monday = store(server, ArtifactFilters(dates = ArtifactDates.WEEK), DayOfWeek.MONDAY)
        monday.refresh()
        assertEquals(listOf("mon"), monday.state.value.shown.map { it.id })

        val sunday = store(server, ArtifactFilters(dates = ArtifactDates.WEEK), DayOfWeek.SUNDAY)
        sunday.refresh()
        assertEquals(listOf("sun", "mon"), sunday.state.value.shown.map { it.id })
    }

    @Test
    fun todayAndThisMonthFollowTheCalendar() {
        val at = { iso: String -> Instant.parse(iso) }
        // Just after midnight on 16 December in Kuala Lumpur is still the 15th in UTC.
        assertTrue(ArtifactDates.TODAY.includes(at("2026-12-15T16:30:00Z"), now, zone, DayOfWeek.MONDAY))
        assertFalse(ArtifactDates.TODAY.includes(at("2026-12-15T15:30:00Z"), now, zone, DayOfWeek.MONDAY))
        assertTrue(ArtifactDates.MONTH.includes(at("2026-11-30T16:30:00Z"), now, zone, DayOfWeek.MONDAY))
        assertFalse(ArtifactDates.MONTH.includes(at("2026-11-30T15:30:00Z"), now, zone, DayOfWeek.MONDAY))
    }

    @Test
    fun aRowOpensItsNewestVersion() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("fam1", "Plan", latest = "v3id", count = 3)))))
        val store = store(server)
        store.refresh()
        val artifact = store.state.value.shown.single()
        assertEquals("v3id", artifact.openId)
        assertEquals("fam1", artifact.id)

        val bytes = mutableListOf<Byte>()
        server.routes["/api/app/files/v3id"] = { respond(byteArrayOf(1, 2), HttpStatusCode.OK) }
        store.api.download(artifact.openId) { chunk, count -> bytes += chunk.take(count) }
        val download = server.paths("/api/app/files/v3id").single()
        assertEquals(null, download.url.parameters["botId"])
        assertEquals(null, download.url.parameters["groupId"])
        assertEquals(listOf<Byte>(1, 2), bytes)
    }

    @Test
    fun deleteRemovesTheRow() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("fam1", "Plan"), row("fam2", "Invoice")))))
        val store = store(server)
        store.refresh()
        assertTrue(store.remove("fam1"))
        assertEquals(listOf("fam2"), store.state.value.shown.map { it.id })
        assertEquals(1, server.paths("/api/app/artifacts/fam1/remove").size)
    }

    @Test
    fun aRefusedDeleteKeepsTheRowAndSaysWhy() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("fam1", "Plan")))))
        server.json("/api/app/artifacts/fam1/remove", """{"code":"FORBIDDEN","status":403,"message":"You cannot change this bot's files."}""", HttpStatusCode.Forbidden)
        val store = store(server)
        store.refresh()
        assertFalse(store.remove("fam1"))
        assertEquals(listOf("fam1"), store.state.value.shown.map { it.id })
        // The app says why in the person's language, and Delete leaves the file.
        assertTrue(store.state.value.removeRefused)
        assertEquals(null, store.state.value.notice)
        assertFalse(store.state.value.shown.single().canRemove)
        store.dismissNotice()
        assertFalse(store.state.value.removeRefused)
    }

    @Test
    fun anotherFailedDeleteShowsTheServersWords() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("fam1", "Plan")))))
        server.json("/api/app/artifacts/fam1/remove", """{"code":"INTERNAL_SERVER_ERROR","status":500,"message":"Something went wrong."}""", HttpStatusCode.InternalServerError)
        val store = store(server)
        store.refresh()
        assertFalse(store.remove("fam1"))
        assertEquals("Something went wrong.", store.state.value.notice)
        assertFalse(store.state.value.removeRefused)
        assertTrue(store.state.value.shown.single().canRemove)
    }

    @Test
    fun severalFilesGoWithOneRequestAndTheReadOnlyOnesStay() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("a1", "Plan"), row("a2", "Invoice"), row("a3", "Notes")))))
        server.json("/api/app/artifacts/remove", """{"readOnlyIds":["a2"]}""")
        val store = store(server)
        store.refresh()
        assertTrue(store.removeMany(setOf("a1", "a2")))
        assertEquals("""{"artifactIds":["a1","a2"]}""", server.bodies.last())
        assertEquals(listOf("a2", "a3"), store.state.value.shown.map { it.id })
        assertEquals(listOf(false, true), store.state.value.shown.map { it.canRemove })
        assertTrue(store.state.value.someKept)
        store.dismissNotice()
        assertFalse(store.state.value.someKept)
    }

    @Test
    fun deletingAllThatShowsLoadsWhatComesAfter() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("a1", "Plan")), next = "c2"), "c2" to page(listOf(row("a3", "Notes")))))
        server.json("/api/app/artifacts/remove", """{"readOnlyIds":[]}""")
        val store = store(server)
        store.refresh()
        assertTrue(store.removeMany(setOf("a1")))
        assertEquals(listOf("a3"), store.state.value.shown.map { it.id })
        assertFalse(store.state.value.someKept)
    }

    @Test
    fun afterARefusedDeleteTheListIsReadAgain() = runTest {
        val server = FakeThreadServer(this)
        server.pages(mapOf(null to page(listOf(row("a1", "Plan")))))
        server.json("/api/app/artifacts/remove", """{"code":"X","status":500,"message":"Try later"}""", HttpStatusCode.InternalServerError)
        val store = store(server)
        store.refresh()
        assertFalse(store.removeMany(setOf("a1")))
        assertEquals(2, server.paths("/api/app/artifacts").size)
        assertTrue(store.state.value.notice != null)
        assertFalse(store.removeMany((1..101).map { "x$it" }.toSet()), "the server takes 100 at a time")
        assertEquals(1, server.paths("/api/app/artifacts/remove").size)
    }
}

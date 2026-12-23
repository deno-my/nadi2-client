package com.nadi2.client.data.siri

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.bots.AppApiBotRepositoryTest
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SiriRoutinesTest {
    private val config = Nadi2Config("https://example.test")

    private fun routine(id: String, name: String, active: Boolean = true) =
        """{"id":"$id","botId":"b","name":"$name","prompt":"Do it.","crons":["0 7 * * *"],"timezone":"UTC","active":$active,"notify":true,""" +
            """"webhookEnabled":false,"githubEnabled":false,"nextRunAt":null,"createdAt":"2026-12-01T00:00:00.000Z"}"""

    private suspend fun TestScope.siri(server: FakeThreadServer, space: String? = "s2", signedIn: Boolean = true): SiriRoutines {
        val tokens = SessionTokenStore(InMemorySecureStore())
        if (signedIn) tokens.saveToken(config, "t")
        return SiriRoutines(SiriSession(tokens, config, { space }, engine = server.engine))
    }

    @Test
    fun listsTheShownSpacesRoutinesInOneCallWithTheirSpaceInTheId() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots", "[${AppApiBotRepositoryTest.bot("b1", "Nadi")},${AppApiBotRepositoryTest.bot("b2", "Ledger")}]")
        server.json(
            "/api/app/routines",
            """[{"botId":"b1","routines":[${routine("r2", "Weekly review", active = false)},${routine("r1", "Morning briefing")}]},""" +
                """{"botId":"b2","routines":[${routine("r3", "Invoices")}]}]""",
        )
        val routines = siri(server).routines()
        assertEquals(
            listOf(
                SiriRoutine("s2/r3", "Invoices", "Ledger", true),
                SiriRoutine("s2/r1", "Morning briefing", "Nadi", true),
                SiriRoutine("s2/r2", "Weekly review", "Nadi", false),
            ),
            routines,
        )
        val asked = server.paths("/api/app/routines").single()
        assertEquals("b1,b2", asked.url.parameters["botIds"])
        assertEquals("s2", asked.headers["x-nadi2-space-id"])
        // A shortcut's routine is looked for in its own Space, whichever the app shows.
        assertEquals(listOf("s7/r1"), siri(server).routines(listOf("s7/r1")).map { it.id })
        assertEquals("s7", server.paths("/api/app/routines").last().headers["x-nadi2-space-id"])
    }

    @Test
    fun withNoShownSpaceItUsesTheAccountsSpace() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/me", """{"userId":"u1","email":"a@example.test","name":"Aina","spaceId":"s1","needsModel":false,"ticketBoardEnabled":false,""" +
                """"canChooseHostComputer":false,"sandboxProvider":"docker","avatarStyle":"organic","billingEnabled":false}""")
        server.json("/api/app/bots", "[${AppApiBotRepositoryTest.bot("b1", "Nadi")}]")
        server.json("/api/app/routines", """[{"botId":"b1","routines":[${routine("r1", "Morning briefing")}]}]""")
        assertEquals(listOf("s1/r1"), siri(server, space = null).routines().map { it.id })
    }

    @Test
    fun runsInTheRoutinesOwnSpaceWithANonce() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/routines/r1/run", """{"runId":"run1","groupId":null}""")
        server.json("/api/app/ai-consent", """{"scope":"x","version":"1","recipients":[]}""")
        assertEquals(SiriOutcome.Started, siri(server, space = "elsewhere").run("s1/r1"))
        val ran = server.paths("/api/app/routines/r1/run").single()
        assertEquals("s1", ran.headers["x-nadi2-space-id"])
        assertTrue(server.bodies.last().contains("\"clientNonce\":\"siri:"), server.bodies.last())
    }

    @Test
    fun saysWhyARunWasRefused() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/ai-consent", """{"scope":"x","version":"1","recipients":[]}""")
        server.json(
            "/api/app/routines/r1/run",
            """{"defined":false,"code":"PAYMENT_REQUIRED","status":402,"message":"Add credit to keep using Nadi Bot."}""",
            HttpStatusCode.PaymentRequired,
        )
        assertEquals(SiriOutcome.Refused("Add credit to keep using Nadi Bot."), siri(server).run("s1/r1"))
        server.json("/api/app/routines/r1/run", """{"defined":false,"code":"UNAUTHORIZED","status":401,"message":"Unauthorized"}""", HttpStatusCode.Unauthorized)
        server.json("/api/app/me", "{}")
        assertEquals(SiriOutcome.Gone, siri(server).run("s1/r1"), "the Space was left")
        server.json("/api/app/me", "{}", HttpStatusCode.Unauthorized)
        assertEquals(SiriOutcome.SignedOut, siri(server).run("s1/r1"))
        assertEquals(SiriOutcome.SignedOut, siri(server, signedIn = false).run("s1/r1"))
        server.json("/api/app/routines/r1/run", """{"defined":false,"code":"NOT_FOUND","status":404,"message":"Resource not found"}""", HttpStatusCode.NotFound)
        assertEquals(SiriOutcome.Gone, siri(server).run("s1/r1"))
        assertEquals(emptyList(), siri(server, signedIn = false).routines())
    }
}

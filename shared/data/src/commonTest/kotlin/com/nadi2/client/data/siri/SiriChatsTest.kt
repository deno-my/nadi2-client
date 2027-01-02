package com.nadi2.client.data.siri

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.bots.AppApiBotRepositoryTest
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SiriChatsTest {
    private val config = Nadi2Config("https://example.test")

    private suspend fun TestScope.siri(server: FakeThreadServer, last: String? = "s2/b2", signedIn: Boolean = true): SiriChats {
        val tokens = SessionTokenStore(InMemorySecureStore())
        if (signedIn) tokens.saveToken(config, "t")
        return SiriChats(SiriSession(tokens, config, { "s1" }, engine = server.engine), { last })
    }

    private fun TestScope.server(recipients: String = "") = FakeThreadServer(this).apply {
        json("/api/app/ai-consent", """{"scope":"x","version":"1","recipients":[$recipients]}""")
        json("/api/app/thread/send", """{"taskId":"t","runId":"r1","seq":3}""")
    }

    private fun reply(text: String, run: String = "completed", active: String = "") = FakeThreadServer.thread(
        listOf(FakeThreadServer.message("m1", 3, "user", "Hi"), FakeThreadServer.message("m2", 4, "bot", text, "b1").replace("\"createdAt\"", "\"runId\":\"r1\",\"createdAt\"")),
        extra = ""","run":{"id":"r1","botId":"b1","threadId":"t1","taskId":"t","status":"$run","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z"},"activeRuns":[$active]""",
    )

    @Test
    fun aSessionOfTheFormerAddressIsNotUsed() = runTest {
        val server = server()
        val old = Nadi2Config("https://nadi2.com")
        val tokens = SessionTokenStore(InMemorySecureStore()).also { it.saveLastServer(old); it.saveToken(old, "t") }
        assertEquals(SiriOutcome.SignedOut, SiriChats(SiriSession(tokens, config, { "s1" }, engine = server.engine), { "s2/b2" }).message("s1/b1", "Hi"))
        assertEquals(emptyList(), server.bodies)
    }

    @Test
    fun aMessageGoesToTheChosenBotInItsSpaceOrTheChatOpenedLast() = runTest {
        val server = server()
        assertEquals(SiriOutcome.Started, siri(server).message("s1/b1", " Buy milk "))
        assertTrue("\"botId\":\"b1\"" in server.bodies.last() && "\"text\":\"Buy milk\"" in server.bodies.last(), server.bodies.last())
        assertEquals("s1", server.paths("/api/app/thread/send").last().headers["x-nadi2-space-id"])
        assertEquals(SiriOutcome.Started, siri(server).message(null, "Hi"))
        assertTrue("\"botId\":\"b2\"" in server.bodies.last())
        assertEquals("s2", server.paths("/api/app/thread/send").last().headers["x-nadi2-space-id"])
        assertEquals(SiriOutcome.NoChat, siri(server, last = null).message(null, "Hi"))
        assertEquals(SiriOutcome.SignedOut, siri(server, signedIn = false).message("s1/b1", "Hi"))
        assertEquals(2, server.paths("/api/app/thread/send").size)
    }

    @Test
    fun aFileIsStoredFirstAndSentWithTheMessage() = runTest {
        val server = server()
        server.json("/api/app/files", """{"id":"f1","name":"plan.pdf","mimeType":"application/pdf","size":3}""")
        assertEquals(SiriOutcome.Started, siri(server).message("s1/b1", "Read this", SiriFile("plan.pdf", "application/pdf", byteArrayOf(1, 2, 3))))
        assertTrue("\"artifactIds\":[\"f1\"]" in server.bodies.last(), server.bodies.last())
        server.json("/api/app/files", """{"defined":false,"code":"BAD_REQUEST","status":400,"message":"That file is too large."}""", HttpStatusCode.BadRequest)
        assertEquals(SiriOutcome.Refused("That file is too large."), siri(server).message("s1/b1", "Read this", SiriFile("plan.pdf", null, byteArrayOf(1))))
        assertEquals(1, server.paths("/api/app/thread/send").size)
    }

    @Test
    fun nothingIsSentToAServiceThePersonHasNotAnsweredFor() = runTest {
        fun service(answers: String) = """{"key":"k","name":"Model","use":"model"$answers}"""
        for (open in listOf(service(""), service(""","optional":true"""))) {
            val server = server(open)
            assertEquals(SiriOutcome.NeedsConsent, siri(server).ask("s1/b1", "Hi"))
            assertEquals(emptyList(), server.paths("/api/app/thread/send"))
            // Nothing is answered for them either.
            assertEquals(listOf("/api/app/ai-consent"), server.requests.map { it.url.encodedPath })
        }
        for (answered in listOf(service(""","allowed":true"""), service(""","optional":true,"declined":true"""))) {
            assertEquals(SiriOutcome.Started, siri(server(answered)).message("s1/b1", "Hi"))
        }
    }

    @Test
    fun askingWaitsForThatRunsReply() = runTest {
        val server = server()
        server.past = listOf(FakeThreadServer.event(4, "run.completed", "{}", "other"), FakeThreadServer.event(5, "run.completed", "{}"))
        server.json("/api/app/thread", reply("Kuala Lumpur"))
        assertEquals(SiriOutcome.Reply("Kuala Lumpur"), siri(server).ask("s1/b1", "Capital?"))
        assertEquals("3", server.paths("/api/app/thread/events").first().url.parameters["cursor"])
        server.json("/api/app/thread", reply("", run = "failed"))
        assertEquals(SiriOutcome.Failed, siri(server).ask("s1/b1", "Capital?"))
        server.past = listOf(FakeThreadServer.event(5, "run.waiting_input", "{}"))
        server.json("/api/app/thread", reply("", run = "waiting_input", active = """{"id":"r1","botId":"b1","threadId":"t1","taskId":"t","status":"waiting_input","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z"}"""))
        assertEquals(SiriOutcome.NeedsYou, siri(server).ask("s1/b1", "Capital?"))
    }

    @Test
    fun aLongReplyIsLeftToTheApp() = runTest {
        val server = server()
        val asked = currentTime
        assertEquals(SiriOutcome.ReplyLater, siri(server).ask("s1/b1", "Write a book"))
        assertEquals(28_000, currentTime - asked)
        // The message went out, so a lost connection is no reason to say it did not.
        server.streamUp = false
        assertEquals(SiriOutcome.ReplyLater, siri(server).ask("s1/b1", "Hi"))
    }

    @Test
    fun theBotsOfTheShownSpaceAndThoseOfAShortcutInTheirs() = runTest {
        val server = server()
        server.json("/api/app/bots", "[${AppApiBotRepositoryTest.bot("b1", "Nadi")},${AppApiBotRepositoryTest.bot("b2", "Ledger")}]")
        assertEquals(listOf(SiriBot("s1/b1", "Nadi"), SiriBot("s1/b2", "Ledger")), siri(server).bots())
        assertEquals(listOf(SiriBot("s9/b2", "Ledger")), siri(server).bots(listOf("s9/b2")))
        assertEquals("s9", server.paths("/api/app/bots").last().headers["x-nadi2-space-id"])
        assertEquals(emptyList(), siri(server, signedIn = false).bots())
    }

    @Test
    fun aSpaceThePersonHasLeftIsGoneAndDoesNotSignThemOut() = runTest {
        val server = server()
        val refused = """{"defined":false,"code":"UNAUTHORIZED","status":401,"message":"Unauthorized"}"""
        server.json("/api/app/thread/send", refused, HttpStatusCode.Unauthorized)
        server.json("/api/app/me", "{}")
        assertEquals(SiriOutcome.Gone, siri(server).message("s9/b1", "Hi"))
        server.json("/api/app/me", refused, HttpStatusCode.Unauthorized)
        assertEquals(SiriOutcome.SignedOut, siri(server).message("s1/b1", "Hi"))
    }
}

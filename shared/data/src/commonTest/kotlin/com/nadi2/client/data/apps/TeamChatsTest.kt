package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.AskPicks
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.LoginValue
import com.nadi2.client.data.thread.MessagePart
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TeamChatsTest {
    private val launch = """{"id":"c1","spaceId":"s","botId":"b1","provider":"slack","connected":true,"owned":true,"displayName":"#launch","participantNames":["Aina","Ben"],"teamChatAmbientEnabled":null,"teamChatRules":"",
        "automatedSenderPolicies":{"u1":{"name":"Deploys","mode":"rollup","rollupHours":4}},"automatedSenders":[{"id":"u2","name":"Alerts"},{"id":"u1","name":"Deploys"}],"threadId":"t","preview":"","unread":false,"updatedAt":"2026-12-20T10:00:00.000Z"}"""

    private fun FakeThreadServer.chats() = json(
        "/api/app/spaces",
        """{"current":{"id":"s","name":"Team","bots":[{"id":"b1","name":"Writer","teamChatAmbientEnabled":true,"teamChatRules":"Be brief"}],"externalConversations":[$launch]},"spaces":[]}""",
    )

    private fun api(server: FakeThreadServer) = TeamChatsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine))

    @Test
    fun aChatFollowsItsBotUntilItIsSet() = runTest {
        val server = FakeThreadServer(this).apply { chats() }
        val store = TeamChatsStore(api(server))
        store.refresh()
        val chat = store.state.value.chatsOf("slack").single()
        assertEquals(RepliesTo.SAME_AS_BOT, chat.policy.repliesTo)
        assertNull(chat.policy.instructions)
        assertEquals("Be brief", store.state.value.bot("b1")?.teamChatRules)
        assertEquals(listOf("Alerts", "Deploys"), chat.senders().map { it.name })
        assertEquals(SenderMode.IGNORE, chat.policy.of(AutomatedSender("u2", "Alerts")).mode)
    }

    @Test
    fun aSenderKeepsItsHoursWithinWhatTheServerTakes() {
        val sender = AutomatedSender("u1", "Deploys")
        val grouped = TeamChatPolicy().with(sender, SenderMode.GROUP)
        assertEquals(6, grouped.of(sender).rollupHours)
        assertEquals(720, grouped.withHours(sender, 5_000.0).of(sender).rollupHours)
        assertEquals(1, grouped.withHours(sender, 0.0).of(sender).rollupHours)
        assertEquals(12, grouped.withHours(sender, 12.0).with(sender, SenderMode.GROUP).of(sender).rollupHours)
        assertNull(grouped.with(sender, SenderMode.ACT).of(sender).rollupHours)
    }

    @Test
    fun savingSendsWhatItWasReadAs() = runTest {
        val server = FakeThreadServer(this).apply { chats() }
        val store = TeamChatsStore(api(server))
        store.refresh()
        val chat = store.state.value.chats.single()
        val policy = chat.policy.copy(repliesTo = RepliesTo.MENTIONS, instructions = "Only launches").with(AutomatedSender("u2", "Alerts"), SenderMode.PERSON)
        assertTrue(store.save(chat, policy, botId = "b1"))
        assertEquals(
            Json.parseToJsonElement(
                """{"teamChatAmbientEnabled":false,"teamChatRules":"Only launches","automatedSenderPolicies":{"u1":{"name":"Deploys","mode":"rollup","rollupHours":4},"u2":{"name":"Alerts","mode":"user"}},
                "previousPolicy":{"teamChatAmbientEnabled":null,"teamChatRules":"","automatedSenderPolicies":{"u1":{"name":"Deploys","mode":"rollup","rollupHours":4}}}}""",
            ),
            Json.parseToJsonElement(server.bodies.last()),
            "the bot it has already is not sent",
        )
        store.save(chat, policy, botId = "b2")
        assertTrue(""""botId":"b2"""" in server.bodies.last())

        server.json("/api/app/channels/conversations/c1", """{"code":"CONFLICT","status":409,"message":"This conversation changed. Reload its settings."}""", HttpStatusCode.Conflict)
        assertFalse(store.save(chat, policy, null))
        assertEquals(false, store.state.value.failed?.removing)
        assertFalse(store.state.value.busy)

        assertTrue(store.remove(chat))
        assertEquals(1, server.paths("/api/app/channels/conversations/c1/remove").size)
        assertNull(store.state.value.failed)
    }

    private val ask = """{"id":"m1","threadId":"t","seq":1,"role":"bot","botId":"b1","runId":"r1","createdAt":"2026-12-20T10:00:00.000Z","blocks":[{"kind":"ask","text":"Post it now?","status":"pending","actions":[{"id":"yes","label":"Yes"},{"id":"no","label":"No"}]}]}"""

    @Test
    fun aQuestionIsAnsweredWithItsRun() = runTest {
        val server = FakeThreadServer(this).apply { chats() }
        server.json("/api/app/channels/conversations/c1/asks", """{"title":"#launch","messages":[$ask]}""")
        val store = TeamChatAsksStore(api(server), "c1")
        store.refresh()
        val asks = store.state.value.asks!!
        assertEquals("#launch", asks.title)
        assertEquals("Post it now?", (asks.messages.single().parts.single() as MessagePart.Ask).text)
        assertEquals(mapOf("c1" to 1), api(server).waiting(listOf(TeamChat("c1", "b1", owned = true), TeamChat("c2", "b1"))))

        server.json("/api/app/channels/conversations/c1/answer", """{"code":"X","status":400,"message":"Not now"}""", HttpStatusCode.BadRequest)
        assertFalse(store.answer("m1", "yes"))
        assertEquals(CardError.Refused("Not now"), store.state.value.sends["m1"]?.error)

        server.json("/api/app/channels/conversations/c1/answer", """{"ok":true}""")
        server.json("/api/app/channels/conversations/c1/asks", """{"title":"#launch","messages":[]}""")
        assertTrue(store.answer("m1", "yes"))
        assertEquals("""{"runId":"r1","messageId":"m1","answer":"yes"}""", server.bodies.last())
        assertEquals(emptyList(), store.state.value.asks?.messages)
    }

    @Test
    fun aQuestionIsDismissedAndALoginSentOnce() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/channels/conversations/c1/asks", """{"title":"","messages":[$ask]}""")
        val store = TeamChatAsksStore(api(server), "c1")
        store.refresh()
        store.answer("m1", AskPicks(listOf("yes"), "Both"))
        assertEquals("""{"runId":"r1","messageId":"m1","answer":{"selectedIds":["yes"],"otherAnswer":"Both"}}""", server.bodies.last())
        store.dismiss("m1")
        assertEquals("""{"runId":"r1","messageId":"m1","answer":"","dismiss":true}""", server.bodies.last())
        store.answerLogin("m1", listOf(LoginValue("Password", "x", hidden = true)), remember = false)
        assertEquals("""{"runId":"r1","messageId":"m1","answer":"","fields":[{"label":"Password","value":"x","hidden":true}],"remember":false}""", server.bodies.last())
    }

    @Test
    fun aChatThatIsGoneSaysSo() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/channels/conversations/c1/asks", """{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound)
        val store = TeamChatAsksStore(api(server), "c1")
        store.refresh()
        assertTrue(store.state.value.gone)
        server.json("/api/app/channels/conversations/c1/asks", "", HttpStatusCode.BadGateway)
        store.refresh()
        assertFalse(store.state.value.gone)
        assertTrue(store.state.value.failed)
    }
}

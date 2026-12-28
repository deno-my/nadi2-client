package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

class ChatChannelsStoreTest {
    private val channels = "/api/app/channels"
    private val start = Instant.parse("2026-12-24T10:00:00Z")

    private fun link(bot: String, name: String) = """{"id":"i1","provider":"telegram","name":"@aina","botId":"$bot","botName":"$name","canChangeBot":true}"""

    private fun channels(links: String = "", workspaces: String = "") = """{"channels":[
        {"provider":"slack","name":"Slack","logo":"/apps/logos/channel:slack?v=1","linked":${workspaces.isNotEmpty()},"connect":"workspace","directMessages":false},
        {"provider":"telegram","name":"Telegram","logo":null,"linked":${links.isNotEmpty()},"connect":"code","directMessages":false}],
        "workspaces":[$workspaces],"links":[$links],"linkableBots":[{"id":"b1","name":"Nadi"},{"id":"b2","name":"Writer"}],"workspaceBots":[{"id":"b1","name":"Nadi"}]}"""

    private fun TestScope.store(server: FakeThreadServer, loopback: LoopbackReturn? = null) = ChatChannelsStore(
        ChatChannelsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), loopback,
        clock = object : Clock {
            override fun now() = start + testScheduler.currentTime.milliseconds
        },
    )

    private val code = """{"code":"K7QM-4XPD","expiresAt":"2026-12-24T10:10:00Z","shared":true,"address":"@example_bot","url":"https://t.me/example_bot?start=K7QM-4XPD"}"""

    @Test
    fun aServerWithoutTheRouteOffersNoChannels() = runTest {
        val server = FakeThreadServer(this)
        server.json(channels, """{"message":"Not found","code":"NOT_FOUND","status":404}""", HttpStatusCode.NotFound)
        val store = store(server)
        store.refresh()
        assertTrue(store.state.value.channels.channels.isEmpty())
    }

    @Test
    fun aCodeShowsUntilItWasSent() = runTest {
        val server = FakeThreadServer(this)
        server.json(channels, channels())
        server.json("$channels/link", code)
        val store = store(server)
        store.refresh()
        var linked: Boolean? = null
        launch { linked = store.link("telegram", "b2") }
        runCurrent()
        assertEquals("""{"provider":"telegram","botId":"b2"}""", server.bodies.last())
        advanceTimeBy(4_000)
        assertEquals("K7QM-4XPD", store.state.value.linking?.code?.code)
        server.json(channels, channels(links = link("b2", "Writer")))
        store.recheck()
        runCurrent()
        assertEquals(true, linked)
        assertNull(store.state.value.linking)
        assertEquals("@aina", store.state.value.channels.linksOf("telegram").single().name)
        assertEquals(AppMark.CONNECTED, store.state.value.mark("telegram"))
        assertEquals("Telegram", store.state.value.channels.linkedTo("b2")?.name)
    }

    @Test
    fun aCodeIsPutAwayWhenItExpires() = runTest {
        val server = FakeThreadServer(this)
        server.json(channels, channels())
        server.json("$channels/link", code)
        val store = store(server)
        var linked: Boolean? = null
        launch { linked = store.link("telegram", "b2") }
        advanceTimeBy(601_000 + 3_000)
        runCurrent()
        assertEquals(false, linked)
        assertNull(store.state.value.linking)
    }

    @Test
    fun aCodeIsPutAwayWhenThePersonStops() = runTest {
        val server = FakeThreadServer(this)
        server.json(channels, channels())
        server.json("$channels/link", code)
        val store = store(server)
        var linked: Boolean? = null
        launch { linked = store.link("telegram", "b2") }
        runCurrent()
        assertEquals("b2", store.state.value.linking?.botId)
        store.stopLinking()
        assertNull(store.state.value.linking)
        // Well before the code's ten minutes are over.
        advanceTimeBy(3_100)
        runCurrent()
        assertEquals(false, linked)
    }

    @Test
    fun aRefusedCodeSaysWhy() = runTest {
        val server = FakeThreadServer(this)
        server.json("$channels/link", """{"message":"This bot already has a chat app.","code":"CONFLICT","status":409}""", HttpStatusCode.Conflict)
        val store = store(server)
        assertFalse(store.link("telegram", "b1"))
        assertEquals(AppsNotice.Refused("This bot already has a chat app."), store.state.value.notice)
        assertFalse(store.state.value.busy)
    }

    @Test
    fun anotherBotAndUnlinkingReadTheChannelsAgain() = runTest {
        val server = FakeThreadServer(this)
        server.json(channels, channels(links = link("b2", "Writer")))
        val store = store(server)
        store.refresh()
        val account = store.state.value.channels.links.single()
        assertTrue(store.setLinkBot(account, "b2"))
        assertEquals(1, server.requests.size)
        server.json(channels, channels(links = link("b1", "Nadi")))
        assertTrue(store.setLinkBot(account, "b1"))
        assertEquals("Nadi", store.state.value.channels.links.single().botName)
        server.json(channels, channels())
        assertTrue(store.unlink(account))
        assertEquals(1, server.paths("$channels/links/i1/remove").size)
        assertEquals(AppMark.NONE, store.state.value.mark("telegram"))
    }

    private val studio = """{"id":"w1","provider":"slack","name":"Rahman Studio","botId":"b1","botName":"Nadi","bots":[{"id":"b1","name":"Nadi"}],"directMessages":true}"""

    private fun slackServer(scope: TestScope) = FakeThreadServer(scope).apply {
        json(channels, channels(workspaces = studio))
        json("$channels/slack/install", """{"url":"https://slack.example/install","state":"s1"}""")
        json("$channels/slack/install/complete", """{"ok":true}""")
    }

    @Test
    fun aSlackWorkspaceIsAddedWithTheCodeTheBrowserCameBackWith() = runTest {
        val server = slackServer(this)
        val store = store(server) { start ->
            assertEquals("https://slack.example/install", start(50_000)?.url)
            "http://127.0.0.1:50000/messaging-install/callback?state=s1&code=c1"
        }
        assertTrue(store.addsWorkspaces)
        assertEquals(ConnectOutcome.Connected(null), store.installSlack("b1"))
        assertEquals(listOf("""{"botId":"b1","loopbackPort":50000}""", """{"state":"s1","code":"c1"}"""), server.bodies)
        assertEquals("Rahman Studio", store.state.value.channels.workspacesOf("slack").single().name)
        assertFalse(store.state.value.installing)
    }

    @Test
    fun aDeclinedOrForeignReturnAddsNoWorkspace() = runTest {
        val server = slackServer(this)
        suspend fun returned(query: String) = store(server) { it(50_000); "http://127.0.0.1:50000/messaging-install/callback?$query" }.installSlack("b1")
        assertEquals(ConnectOutcome.Cancelled, returned("state=s1&code=${ChatChannelsStore.INSTALL_DENIED}"))
        assertEquals(ConnectOutcome.Cancelled, returned("state=other&code=c1"))
        assertEquals(ConnectOutcome.Failed(AppMessages.COULD_NOT_CONNECT), returned("state=s1&code=${ChatChannelsStore.INSTALL_FAILED}"))
        assertTrue(server.paths("$channels/slack/install/complete").isEmpty())
        // A phone has no way back from the browser, so nothing is asked of the server.
        val phone = store(server)
        assertFalse(phone.addsWorkspaces)
        val asked = server.requests.size
        phone.installSlack("b1")
        assertEquals(asked, server.requests.size)
    }

    @Test
    fun aWorkspaceTheServerRefusesSaysItCouldNotConnect() = runTest {
        val server = slackServer(this)
        server.json("$channels/slack/install/complete", """{"message":"Bad Request","code":"BAD_REQUEST","status":400}""", HttpStatusCode.BadRequest)
        val store = store(server) { it(50_000); "http://127.0.0.1:50000/messaging-install/callback?state=s1&code=c1" }
        assertEquals(ConnectOutcome.Failed(AppMessages.COULD_NOT_CONNECT), store.installSlack("b1"))
        assertEquals(AppsNotice.Refused(AppMessages.COULD_NOT_CONNECT), store.state.value.notice)
    }

    @Test
    fun aWorkspaceIsRemoved() = runTest {
        val server = slackServer(this)
        val store = store(server)
        store.refresh()
        server.json(channels, channels())
        assertTrue(store.removeWorkspace(store.state.value.channels.workspaces.single()))
        assertEquals(1, server.paths("$channels/workspaces/w1/remove").size)
        assertTrue(store.state.value.channels.workspaces.isEmpty())
    }
}

package com.nadi2.client.data.notify

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class ChatAlertsTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private val spaces = """
        {"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},
         "spaces":[{"id":"home","name":"Home","isDefault":true,"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[
           {"id":"b1","spaceId":"home","name":"Writer","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00.000Z"}
         ]}]}
    """.trimIndent()

    private fun TestScope.store(events: String = "", markStatus: HttpStatusCode = HttpStatusCode.OK, marks: MutableList<String> = mutableListOf()): ChatListStore {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                when (val path = request.url.encodedPath) {
                    "/api/app/spaces" -> respond(spaces, HttpStatusCode.OK, json)
                    "/api/app/notifications/events" -> respond(ByteReadChannel(events), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                    "/api/app/thread/read", "/api/app/thread/unread" -> {
                        marks += "$path ${(request.body as io.ktor.http.content.TextContent).text}"
                        if (markStatus == HttpStatusCode.OK) respond("""{"ok":true}""", markStatus, json)
                        else respond("""{"code":"INTERNAL","status":500,"message":"Boom"}""", markStatus, json)
                    }
                    else -> respond("", HttpStatusCode.NotFound)
                }
            }
        }
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
        return ChatListStore({ transport }, backgroundScope, refreshDebounceMillis = 10)
    }

    @Test
    fun alertSignalsBecomeChatAlerts() = runTest {
        val events = "data: {\"type\":\"alert\",\"alert\":{\"kind\":\"completion\",\"title\":\"Writer\",\"body\":\"Done.\",\"spaceId\":\"home\",\"botId\":\"b1\",\"threadId\":\"t1\"}}\n\n" +
            "data: {\"type\":\"alert\",\"alert\":{\"kind\":\"something-new\",\"title\":\"X\",\"body\":\"Y\",\"spaceId\":\"home\",\"botId\":\"b1\",\"threadId\":\"t1\"}}\n\n" +
            "data: {\"type\":\"roster\"}\n\n"
        val store = store(events)
        val seen = mutableListOf<ChatAlert>()
        backgroundScope.launch { store.alerts.collect { seen += it } }
        runCurrent()
        store.start()
        runCurrent()
        assertEquals(listOf(ChatAlert(ChatAlert.Kind.REPLY, "Writer", "Done.", "b1", spaceId = "home", threadId = "t1")), seen)
        store.stop()
    }

    @Test
    fun markingUnreadShowsAtOnceAndAsksTheServer() = runTest {
        val marks = mutableListOf<String>()
        val store = store(marks = marks)
        store.refresh()
        val row = store.state.value.list.spaces[0].rows[0]
        assertIs<Nadi2Result.Success<Unit>>(store.setUnread(row, unread = true))
        assertEquals(true, store.state.value.list.spaces[0].rows[0].unread)
        assertIs<Nadi2Result.Success<Unit>>(store.setUnread(row, unread = false))
        assertEquals(false, store.state.value.list.spaces[0].rows[0].unread)
        assertEquals(listOf("/api/app/thread/unread {\"botId\":\"b1\"}", "/api/app/thread/read {\"botId\":\"b1\"}"), marks)
    }

    @Test
    fun aRefusedMarkGoesBack() = runTest {
        val store = store(markStatus = HttpStatusCode.InternalServerError)
        store.refresh()
        val row = store.state.value.list.spaces[0].rows[0]
        assertIs<Nadi2Result.Failure>(store.setUnread(row, unread = true))
        assertEquals(false, store.state.value.list.spaces[0].rows[0].unread)
    }

    @Test
    fun notifiesOnlyWhileTheAppIsInTheBackground() = runTest {
        val active = MutableStateFlow(true)
        val shown = mutableListOf<ChatAlert>()
        val alerts = MutableSharedFlow<ChatAlert>()
        backgroundScope.launch { AppNotifications(active, { alert, _ -> shown += alert }).deliver(alerts) }
        runCurrent()
        val reply = ChatAlert(ChatAlert.Kind.REPLY, "Writer", "Done.", "b1")
        alerts.emit(reply)
        assertEquals(emptyList(), shown, "in front: the list already shows it")
        active.value = false
        alerts.emit(reply.copy(body = "Later."))
        assertEquals(listOf(reply.copy(body = "Later.")), shown)
    }

    @Test
    fun whatIsPostedInFrontNeverNamesTheOpenChat() = runTest {
        val reply = ChatAlert(ChatAlert.Kind.REPLY, "Writer", "Done.", "b1")
        val question = ChatAlert(ChatAlert.Kind.HELP, "Ops", "Which one?", "b2")
        suspend fun shown(inFront: NewsInFront, open: String?): List<String> {
            val shown = mutableListOf<String>()
            val alerts = MutableSharedFlow<ChatAlert>()
            val job = backgroundScope.launch {
                AppNotifications(MutableStateFlow(true), { alert, _ -> shown += alert.botId }, inFront).deliver(alerts, isOpen = { it.botId == open })
            }
            runCurrent()
            alerts.emit(reply)
            alerts.emit(question)
            job.cancel()
            return shown
        }
        assertEquals(listOf("b1", "b2"), shown(NewsInFront.OTHER_CHATS, open = null))
        assertEquals(listOf("b2"), shown(NewsInFront.OTHER_CHATS, open = "b1"))
        assertEquals(listOf("b2"), shown(NewsInFront.NEEDS_ATTENTION, open = null))
        assertEquals(emptyList(), shown(NewsInFront.NEEDS_ATTENTION, open = "b2"))
    }

    @Test
    fun aRepeatHasTheTagOfTheOneBefore() {
        val reply = ChatAlert(ChatAlert.Kind.REPLY, "Writer", "Done.", "b1", threadId = "t1")
        assertEquals(reply.tag, reply.copy(body = "Again.").tag)
        assertEquals(false, reply.tag == reply.copy(kind = ChatAlert.Kind.HELP).tag)
        assertEquals(false, reply.tag == reply.copy(threadId = "t2").tag)
    }

    @Test
    fun aPushMayHaveChangedTheBadgeSoItIsWrittenAgainAfterALoad() = runTest {
        val shown = mutableListOf<Int>()
        val notifier = object : SystemNotifier {
            override fun show(alert: ChatAlert, sound: Boolean) = Unit
            override fun badge(unread: Int) { shown += unread }
        }
        val active = MutableStateFlow(true)
        val unread = MutableStateFlow(2)
        var loads = 0
        val push = PushDevice("apns")
        backgroundScope.launch { AppNotifications(active, notifier, push = push).showUnread(unread) { loads++; assertEquals(listOf(2), shown) } }
        runCurrent()
        active.value = false
        runCurrent()
        assertEquals(0, loads)
        active.value = true
        runCurrent()
        assertEquals(1, loads)
        assertEquals(listOf(2, 2), shown)
    }

    @Test
    fun readsTheServersAlertKinds() {
        assertEquals(ChatAlert.Kind.REPLY, ChatAlert.kindOf("completion"))
        assertEquals(ChatAlert.Kind.FAILURE, ChatAlert.kindOf("failure"))
        assertEquals(ChatAlert.Kind.HELP, ChatAlert.kindOf("help"))
        assertEquals(ChatAlert.Kind.TAKEOVER, ChatAlert.kindOf("takeover"))
        assertNull(ChatAlert.kindOf("other"))
    }

    @Test
    fun onlyAnAlertThatNeedsAttentionIsHeardAndOnlyWithTheSwitchOn() = runTest {
        var on = true
        val heard = mutableListOf<ChatAlert.Kind>()
        val alerts = MutableSharedFlow<ChatAlert>()
        backgroundScope.launch { AppNotifications(MutableStateFlow(false), { alert, sound -> if (sound) heard += alert.kind }).deliver(alerts) { on } }
        runCurrent()
        for (kind in ChatAlert.Kind.entries) alerts.emit(ChatAlert(kind, "Writer", "Done.", "b1"))
        assertEquals(ChatAlert.Kind.entries - ChatAlert.Kind.REPLY, heard)
        on = false
        alerts.emit(ChatAlert(ChatAlert.Kind.HELP, "Writer", "Which one?", "b1"))
        assertEquals(3, heard.size)
    }

    @Test
    fun theIconsBadgeFollowsTheUnreadChatsAndGoesWithTheSession() = runTest {
        val shown = mutableListOf<Int>()
        val notifier = object : SystemNotifier {
            override fun show(alert: ChatAlert, sound: Boolean) = Unit
            override fun badge(unread: Int) { shown += unread }
        }
        val unread = MutableStateFlow(3)
        val job = launch { AppNotifications(MutableStateFlow(true), notifier).showUnread(unread) }
        runCurrent()
        unread.value = 2
        runCurrent()
        job.cancel()
        runCurrent()
        assertEquals(listOf(3, 2, 0), shown)
    }
}

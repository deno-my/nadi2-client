package com.nadi2.client.desktop.fake

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * In-memory stand-in for the Nadi2 server: sign-in options, the account, the spaces list with
 * made-up bots and groups (the same chats the design mockups show), and an open event stream. It
 * runs on a Ktor MockEngine, so nothing goes over the network and no real account is used. Shared
 * by the screenshot harness and the demo run; both live in the desktop app's test source set and
 * are not part of the shipped app.
 *
 * [empty] serves an account with no chats yet. [offline] refuses the event stream, so the app
 * shows itself offline.
 */
class FakeNadi2Server(var empty: Boolean = false, var offline: Boolean = false) {
    val capabilitiesServed = AtomicInteger()
    val spacesServed = AtomicInteger()
    val live = AtomicInteger()
    val eventsAsked = AtomicInteger()

    fun reset() {
        capabilitiesServed.set(0)
        spacesServed.set(0)
        live.set(0)
        eventsAsked.set(0)
    }

    /** A session manager on this server, either signed in with the made-up token or signed out. */
    fun session(signedIn: Boolean): SessionManager {
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { _, _ -> null }, defaultConfig = CONFIG, engine = engine())
        runBlocking {
            if (signedIn) {
                tokens.saveToken(CONFIG, TOKEN)
                tokens.saveLastServer(CONFIG)
            }
            session.restore()
        }
        return session
    }

    fun engine() = MockEngine.create {
        addHandler { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when (request.url.encodedPath) {
                "/api/auth/capabilities" -> {
                    capabilitiesServed.incrementAndGet()
                    respond(
                        """{"providers":[{"id":"nadi2","name":"Nadi2"}],"passwordAuth":false,"emailCode":true}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }
                "/api/app/spaces" -> {
                    spacesServed.incrementAndGet()
                    respond(if (empty) emptySpacesJson() else spacesJson(), HttpStatusCode.OK, json)
                }
                "/api/app/me" -> respond(ME_JSON, HttpStatusCode.OK, json)
                "/api/app/notifications/events" -> {
                    eventsAsked.incrementAndGet()
                    if (offline) return@addHandler respond("", HttpStatusCode.ServiceUnavailable)
                    // An event stream that stays open, so the list shows as live (no "Reconnecting…").
                    val channel = ByteChannel()
                    channel.writeStringUtf8("data: {\"type\":\"heartbeat\"}\n\n")
                    channel.flush()
                    live.incrementAndGet()
                    respond(
                        channel,
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "text/event-stream"),
                    )
                }
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
    }

    companion object {
        /** A made-up server address. The MockEngine answers for it; nothing resolves or connects. */
        val CONFIG = Nadi2Config("https://example.test")
        const val TOKEN = "fake-token-for-screenshots"
    }
}

// ---- made-up data ----

/**
 * The made-up account. The bot ids below are chosen so that each bot gets the same drawn body as
 * in the design mockups (the body is picked from a hash of the id).
 */
private const val ME_JSON = """{"userId":"u1","email":"aina@example.com","name":"Aina Rahman","spaceId":"personal",
    "needsModel":false,"ticketBoardEnabled":false,"canChooseHostComputer":false,"sandboxProvider":"none",
    "avatarStyle":"organic","billingEnabled":false}"""

/** The made-up bots: ids and colours, shared with the harness's specimen screens. */
object FakeBots {
    const val NADI = "bot-nadi-225"
    const val WRITER = "bot-writer-13"
    const val TRAVEL = "bot-travel-154"
    const val RESEARCHER = "bot-researcher-688"

    const val NADI_COLOR = "#FF781C"
    const val WRITER_COLOR = "#A27952"
    const val TRAVEL_COLOR = "#A97EFE"
    const val RESEARCHER_COLOR = "#2A92FE"
}

private fun emptySpacesJson(): String {
    val personal = """{"id":"personal","name":"Personal","isDefault":true,"hasContent":false,"bots":[],"groups":[],
        "externalConversations":[],"botSections":[]}"""
    return """{"current":{"id":"personal","name":"Personal","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[$personal]}"""
}

private fun spacesJson(): String {
    val now = Clock.System.now()
    fun at(ago: kotlin.time.Duration) = (now - ago).toString()

    fun bot(id: String, space: String, name: String, color: String, preview: String, ago: kotlin.time.Duration, pinned: Boolean = false, unread: Boolean = false) =
        """{"id":"$id","spaceId":"$space","name":"$name","title":"","color":"$color","notifyOnFinish":false,"pinned":$pinned,
            "sectionId":null,"unread":$unread,"parentBotId":null,"preview":"$preview","status":"idle","updatedAt":"${at(ago)}"}"""

    fun member(id: String, name: String, color: String) = """{"botId":"$id","name":"$name","color":"$color"}"""

    fun group(id: String, space: String, name: String, members: String, preview: String, ago: kotlin.time.Duration, pinned: Boolean = false) =
        """{"id":"$id","spaceId":"$space","name":"$name","pinned":$pinned,"sectionId":null,"members":[$members],
            "preview":"$preview","unread":false,"updatedAt":"${at(ago)}"}"""

    val nadi = FakeBots.NADI_COLOR
    val writer = FakeBots.WRITER_COLOR
    val travel = FakeBots.TRAVEL_COLOR
    val researcher = FakeBots.RESEARCHER_COLOR
    val personalBots = listOf(
        bot(FakeBots.NADI, "personal", "Nadi", nadi, "I saved your weekly plan as a page.", 12.minutes, pinned = true, unread = true),
        bot(FakeBots.WRITER, "personal", "Writer", writer, "Here is a short thank you note for the team.", 1.hours + 30.minutes, unread = true),
        bot(FakeBots.RESEARCHER, "personal", "Researcher", researcher, "I found three good sources on sleep and memory.", 1.days + 2.hours),
        bot(FakeBots.TRAVEL, "personal", "Travel planner", travel, "Your Penang day plan is ready.", 4.days + 3.hours),
    )
    val family = group(
        "family", "personal", "Family",
        "${member(FakeBots.TRAVEL, "Travel planner", travel)},${member(FakeBots.WRITER, "Writer", writer)}",
        "Travel planner: Dinner is at 7:30 on Saturday", 1.days + 1.hours, pinned = true,
    )
    val launch = group(
        "launch", "work", "Launch team",
        "${member(FakeBots.WRITER, "Writer", writer)},${member(FakeBots.RESEARCHER, "Researcher", researcher)}",
        "Writer: The first draft is in the doc.", 10.days,
    )
    val personal = """{"id":"personal","name":"Personal","isDefault":true,"hasContent":true,"bots":[${personalBots.joinToString(",")}],
        "groups":[$family],"externalConversations":[],"botSections":[]}"""
    val work = """{"id":"work","name":"Work","isDefault":false,"hasContent":true,"bots":[],
        "groups":[$launch],"externalConversations":[],"botSections":[]}"""
    return """{"current":{"id":"personal","name":"Personal","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[$personal,$work]}"""
}

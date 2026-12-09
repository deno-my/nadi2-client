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
 * In-memory stand-in for the Nadi2 server: sign-in options, the spaces list with made-up bots and
 * a group, and an open event stream. It runs on a Ktor MockEngine, so nothing goes over the
 * network and no real account is used. Shared by the screenshot harness and the demo run; both
 * live in the desktop app's test source set and are not part of the shipped app.
 */
class FakeNadi2Server {
    val capabilitiesServed = AtomicInteger()
    val spacesServed = AtomicInteger()
    val live = AtomicInteger()

    fun reset() {
        capabilitiesServed.set(0)
        spacesServed.set(0)
        live.set(0)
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
                        """{"providers":[{"id":"google","name":"Google"},{"id":"apple","name":"Apple"}],"passwordAuth":false,"emailCode":true}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }
                "/api/app/spaces" -> {
                    spacesServed.incrementAndGet()
                    respond(spacesJson(), HttpStatusCode.OK, json)
                }
                "/api/app/notifications/events" -> {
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

private fun spacesJson(): String {
    val now = Clock.System.now()
    fun at(ago: kotlin.time.Duration) = (now - ago).toString()

    fun bot(id: String, name: String, color: String, preview: String, ago: kotlin.time.Duration, pinned: Boolean = false, unread: Boolean = false) =
        """{"id":"$id","spaceId":"home","name":"$name","title":"","color":"$color","notifyOnFinish":false,"pinned":$pinned,
            "sectionId":null,"unread":$unread,"parentBotId":null,"preview":"$preview","status":"idle","updatedAt":"${at(ago)}"}"""

    fun member(id: String, name: String, color: String) = """{"botId":"$id","name":"$name","color":"$color"}"""

    val bots = listOf(
        bot("nadi", "Nadi", "#3EC5A8", "Morning! Here is your plan for today.", 12.minutes, pinned = true, unread = true),
        bot("writer", "Writer", "#F5A03C", "Draft two of the newsletter is ready.", 1.hours + 5.minutes, pinned = true),
        bot("travel", "Travel planner", "#5B8DEF", "Trains to Penang leave at 08:30 and 10:15.", 5.hours, unread = true),
        bot("researcher", "Researcher", "#B46BE0", "Found three papers on battery recycling.", 1.days + 2.hours),
        bot("fitness", "Fitness coach", "#E5626A", "Nice run. Rest day tomorrow?", 2.days + 3.hours),
        bot("recipes", "Recipe helper", "#6FBF5C", "Swap the cream for coconut milk.", 3.days + 1.hours),
        bot("budget", "Budget", "#E0B43C", "You are 12% under budget this month.", 9.days),
    )
    val family = """{"id":"family","spaceId":"home","name":"Family","pinned":false,"sectionId":null,
        "members":[${member("nadi", "Nadi", "#3EC5A8")},${member("travel", "Travel planner", "#5B8DEF")},${member("recipes", "Recipe helper", "#6FBF5C")}],
        "preview":"Dinner at seven on Saturday?","unread":false,"updatedAt":"${at(26.hours)}"}"""
    val home = """{"id":"home","name":"Home","isDefault":true,"hasContent":true,"bots":[${bots.joinToString(",")}],
        "groups":[$family],"externalConversations":[],"botSections":[]}"""
    return """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[$home]}"""
}

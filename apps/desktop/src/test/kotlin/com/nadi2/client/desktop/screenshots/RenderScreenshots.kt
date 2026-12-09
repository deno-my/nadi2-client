package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.ui.ChatListPane
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.SignInScreen
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Renders the shared screens offscreen and writes PNGs. Everything runs against a fake in-memory
 * server (a Ktor MockEngine), so no network and no real account is involved. Test scope only.
 *
 * Usage: `./gradlew :apps:desktop:renderScreenshots`, or run main with the output folder as argument.
 */
fun main(args: Array<String>) {
    System.setProperty("java.awt.headless", "true")
    val out = File(args.firstOrNull() ?: "build/screenshots").also { it.mkdirs() }
    val density = Density(2f)

    // 1. Sign-in, light, phone.
    render(out, "signin-light.png", 390, 844, density, dark = false, ready = { server.capabilitiesServed.get() > 0 }) {
        val session = restoredSession(signedIn = false)
        SignInScreen(session, session.config, browserSignInAvailable = true)
    }

    // 2 and 3. The chat list on its own, narrow, light and dark.
    for (dark in listOf(false, true)) {
        val name = if (dark) "chatlist-phone-dark.png" else "chatlist-phone-light.png"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = ChatListStore(Nadi2AppApi(AppApiTransport(FAKE_CONFIG, { FAKE_TOKEN }, engine = server.engine())), scope)
        store.start()
        render(out, name, 390, 844, density, dark = dark, ready = { server.live.get() > 0 && server.spacesServed.get() > 0 }) {
            ChatListPane(store, openMenu = {}, wide = false)
        }
        store.stop()
        scope.cancel()
    }

    // 4. The menu shell open on a phone: the real home screen, with the menu button pressed.
    render(
        out, "menu-phone-light.png", 390, 844, density, dark = false,
        ready = { server.live.get() > 0 && server.spacesServed.get() > 0 },
        interact = { scene ->
            val button = Offset(
                (Nadi2Spacing.xs + Nadi2Layout.touchTarget / 2).value * density.density,
                ((Nadi2Layout.touchTarget + Nadi2Spacing.sm) / 2).value * density.density,
            )
            scene.click(button)
            scene.settle(millis = 700)
        },
    ) { HomeContent() }

    // 5. The wide layout: sidebar list next to the empty chat area.
    render(out, "home-mac-light.png", 1280, 800, density, dark = false, ready = { server.live.get() > 0 && server.spacesServed.get() > 0 }) {
        HomeContent()
    }

    println("Wrote screenshots to ${out.absolutePath}")
}

private val FAKE_CONFIG = Nadi2Config("https://example.test")
private const val FAKE_TOKEN = "fake-token-for-screenshots"

/** The fake server of the run. Each shot resets its counters before it renders. */
private val server = FakeServer()

@androidx.compose.runtime.Composable
private fun HomeContent() {
    val session = androidx.compose.runtime.remember { restoredSession(signedIn = true) }
    val signedIn = session.state.value as SessionState.SignedIn
    HomeScreen(session, signedIn)
}

/** A session manager on the fake server, either signed in with a made-up token or signed out. */
private fun restoredSession(signedIn: Boolean): SessionManager {
    val tokens = SessionTokenStore(InMemorySecureStore())
    val session = SessionManager(tokens, browser = { _, _ -> null }, defaultConfig = FAKE_CONFIG, engine = server.engine())
    runBlocking {
        if (signedIn) {
            tokens.saveToken(FAKE_CONFIG, FAKE_TOKEN)
            tokens.saveLastServer(FAKE_CONFIG)
        }
        session.restore()
    }
    return session
}

private fun render(
    out: File,
    name: String,
    widthDp: Int,
    heightDp: Int,
    density: Density,
    dark: Boolean,
    ready: () -> Boolean,
    interact: (ImageComposeScene) -> Unit = {},
    content: @androidx.compose.runtime.Composable () -> Unit,
) {
    server.reset()
    val scene = ImageComposeScene(
        width = (widthDp * density.density).toInt(),
        height = (heightDp * density.density).toInt(),
        density = density,
    ) {
        Nadi2Theme(darkTheme = dark) {
            Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) { content() }
        }
    }
    try {
        // Wait for the fake server to answer, then give the UI a moment to settle.
        scene.settle(millis = 200)
        val deadline = System.currentTimeMillis() + 15_000
        while (!ready()) {
            check(System.currentTimeMillis() < deadline) { "$name: the fake server was not asked in time" }
            scene.settle(millis = 50)
        }
        scene.settle(millis = 600)
        interact(scene)
        val image = scene.render(scene.clock)
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        File(out, name).writeBytes(bytes)
        println("  $name  ${image.width}x${image.height}px  ${bytes.size / 1024} KiB")
    } finally {
        scene.close()
    }
}

// The scene is driven by hand: each render gets the current time, so animations advance in real time.
private val ImageComposeScene.clock: Long get() = System.nanoTime()

private fun ImageComposeScene.settle(millis: Long) {
    val end = System.currentTimeMillis() + millis
    while (System.currentTimeMillis() < end) {
        render(clock)
        Thread.sleep(16)
    }
}

private fun ImageComposeScene.click(at: Offset) {
    val primary = PointerButtons(isPrimaryPressed = true)
    sendPointerEvent(PointerEventType.Move, at)
    render(clock)
    sendPointerEvent(PointerEventType.Press, at, buttons = primary)
    render(clock)
    sendPointerEvent(PointerEventType.Release, at)
    render(clock)
}

/** In-memory stand-in for the Nadi2 server: sign-in options, the spaces list and an open event stream. */
private class FakeServer {
    val capabilitiesServed = AtomicInteger()
    val spacesServed = AtomicInteger()
    val live = AtomicInteger()

    fun reset() {
        capabilitiesServed.set(0)
        spacesServed.set(0)
        live.set(0)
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

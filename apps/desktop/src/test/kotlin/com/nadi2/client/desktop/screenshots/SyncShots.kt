package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeTables
import com.nadi2.client.desktop.fake.FakeTexts
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.computers.LocalScreenDrawing

/** One picture of [syncShots]; [window] is its size in points where it is not the device's. */
internal class SyncShot(val name: String, val malay: Boolean, val window: Pair<Int, Int>?, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/** Erasing a bot's computer (1), a CSV or TSV file as a table (2), Markdown and text files (4), and on a Mac the chat beside a computer in the full window (3). */
internal fun syncShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (HomeStart, Destination) -> Unit, shot: (SyncShot) -> Unit) {
    fun picture(
        name: String, state: String = "running", erase: String = "erased", asks: Boolean = false, listed: Boolean = false, malay: Boolean = false, window: Pair<Int, Int>? = null, thread: String = hotelChat(asks),
        start: HomeStart = HomeStart(chatWithBot = FakeBots.TRAVEL), destination: Destination = Destination.CHATS, interact: (ImageComposeScene) -> Unit,
    ) = shot(
        SyncShot(
            "sync-$name", malay, window,
            setup = {
                server.computers.shown = true
                server.computers.state = state
                server.computers.erase = erase
                server.computers.asks = asks
                server.thread = thread
                FakeTables.listed = listed
            },
            interact = { scene ->
                scene.settle(millis = 1_500)
                interact(scene)
                scene.settle(millis = 1_200)
            },
        ) {
            CompositionLocalProvider(LocalScreenDrawing provides { frame, modifier -> Drawn(frame, if (asks) ScreenPage.SIGN_IN else ScreenPage.HOTELS, modifier) }) { home(start, destination) }
        },
    )

    fun table(name: String, file: FakeTables.Table, malay: Boolean = false) = picture(name, malay = malay, thread = fileChat(file.block)) { scene ->
        scene.press(file.name)
        scene.settle(millis = 1_500)
    }

    fun text(name: String, file: FakeTexts.Text, malay: Boolean = false, interact: (ImageComposeScene) -> Unit = {}) = picture(name, malay = malay, thread = fileChat(file.block)) { scene ->
        scene.press(file.name)
        scene.settle(millis = 1_500)
        interact(scene)
    }

    /** The computer as it is opened, and with [asked] its question; [sure] answers that. */
    fun erase(name: String, state: String = "running", erase: String = "erased", asked: Boolean = false, sure: Boolean = false, malay: Boolean = false) = picture(
        name, state, erase, malay = malay, start = HomeStart(chatWithBot = FakeBots.TRAVEL, profileOfBot = if (phone) FakeBots.TRAVEL else null),
    ) { scene ->
        fun say(en: String, ms: String) = if (malay) ms else en
        if (phone) scene.press(say("Bot’s computer", "Komputer bot")) else scene.pressNamed(say("Bot’s computer", "Komputer bot"))
        scene.settle(millis = 1_300)
        if (phone) scene.reveal(say("Erase computer", "Padam komputer")) else scene.pressNamed(say("More for this computer", "Lagi untuk komputer ini"))
        if (asked || sure) {
            scene.press(if (phone) say("Erase computer", "Padam komputer") else say("Erase computer…", "Padam komputer…"))
            scene.settle(millis = 600)
        }
        if (sure) scene.press(say("Erase", "Padam"))
        scene.settle(millis = 1_500)
    }

    erase("1a-erase")
    table("2a-file", FakeTables.ferries)
    text("4a-markdown", FakeTexts.plan)
    text("4b-text", FakeTexts.packing)
    if (dark) {
        erase("1b-erase-asleep", state = "suspended")
        erase("1c-erase-error", state = "error")
        erase("1d-erase-question", asked = true)
        erase("1d-erase-question-malay", asked = true, malay = true)
        erase("1e-erasing", erase = "slow", sure = true)
        erase("1f-erase-refused", erase = "busy", sure = true)
        erase("1g-erase-unfinished", erase = "failed", sure = true)
        table("2b-wide-file", FakeTables.hotels)
        table("2c-long-file", FakeTables.bookings)
        table("2c-long-file-malay", FakeTables.bookings, malay = true)
        table("2d-unreadable-file", FakeTables.broken)
        if (!phone) picture("2e-artifacts-page", listed = true, destination = Destination.ARTIFACTS) { it.press(FakeTables.hotels.name) }
    }
    if (dark) {
        text("4c-long-text", FakeTexts.log) { it.reveal("Showing the start of the file. Open it in another app to see it all.") }
        text("4d-not-text-malay", FakeTexts.old, malay = true)
        text("4e-empty", FakeTexts.empty)
        text("4f-not-loaded", FakeTexts.gone)
    }
    if (phone) return

    fun full(name: String, asks: Boolean = false, malay: Boolean = false, interact: (ImageComposeScene) -> Unit) = picture(name, asks = asks, malay = malay, window = 1470 to 923) { scene ->
        if (asks) {
            scene.press("Take control")
        } else {
            scene.pressNamed(if (malay) "Komputer bot" else "Bot’s computer")
            scene.settle(millis = 1_300)
            scene.pressNamed(if (malay) "Tetingkap penuh" else "Full window")
        }
        scene.settle(millis = 900)
        interact(scene)
    }
    full("3b-chat-shown") { it.pressNamed("Show chat") }
    if (!dark) return
    full("3a-chat-hidden") { scene ->
        scene.sendPointerEvent(PointerEventType.Move, scene.nodes().last { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == "Show chat" } }.boundsInRoot.center)
    }
    full("3c-chat-shown-in-control", asks = true) { it.pressNamed("Show chat") }
    full("3d-chat-shown-malay", malay = true) { it.pressNamed("Tunjuk chat") }
}

private fun hotelChat(asks: Boolean) = CardScreen(
    FakeBots.TRAVEL, "Find a hotel in George Town for two nights, under RM 400 a night.",
    listOf(
        said("Sure. I am opening a hotel site on my computer to compare the prices."),
        if (asks) """{"kind":"computer","text":"Sign in to Penang Hotels, then press I’m done.","state":"Needs you"}"""
        else said("I found three that are close to the jetty:\n\n- **Armenian Street House**, RM 320 a night\n- **The Shophouse Rooms**, RM 285 a night\n- **Jetty View Hotel**, RM 390 a night\n\nShall I hold a room for 19 to 21 December?"),
    ),
    status = if (asks) "waiting_takeover" else null,
).json()

private fun fileChat(file: String) = CardScreen(FakeBots.TRAVEL, "Can you put that in a file for me?", listOf(said("Here it is."), file), status = null).json()

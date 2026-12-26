package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.computers.LocalScreenDrawing

/** One picture of [computerPanelShots], in a window of [window] points. */
internal class ComputerPanelShot(val name: String, val malay: Boolean, val window: Pair<Int, Int>, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/** The open computer in the windows of a laptop and a large screen: its one bar, the full window, and the chat list that makes room for it. */
internal fun computerPanelShots(server: FakeNadi2Server, dark: Boolean, home: @Composable (HomeStart) -> Unit, shot: (ComputerPanelShot) -> Unit) {
    fun picture(name: String, window: Pair<Int, Int> = 1470 to 923, malay: Boolean = false, asks: Boolean = false, opens: Boolean = true, interact: (ImageComposeScene) -> Unit = {}) = shot(
        ComputerPanelShot(
            "computer-$name", malay, window,
            setup = {
                server.computers.shown = true
                server.computers.asks = asks
                server.thread = thread(malay, asks)
            },
            interact = { scene ->
                scene.settle(millis = 1_200)
                if (opens) scene.pressNamed(if (malay) "Komputer bot" else "Bot’s computer")
                scene.settle(millis = 1_300)
                interact(scene)
                scene.settle(millis = 900)
            },
        ) {
            CompositionLocalProvider(LocalScreenDrawing provides { frame, modifier -> Drawn(frame, if (asks) ScreenPage.SIGN_IN else ScreenPage.HOTELS, modifier) }) { home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
        },
    )
    picture("1-window")
    if (!dark) return
    picture("2-full-window") { it.pressNamed("Full window") }
    picture("3-in-control") { it.press("Take control") }
    picture("4-bot-asked", asks = true) { it.press("Take control") }
    picture("5-list-brought-back") { it.pressNamed("Expand sidebar") }
    picture("6-wide-window", window = 1920 to 1050)
    picture("7-taken-in-the-chat", asks = true, opens = false) { it.press("Take control") }
    picture("8-malay-list-brought-back", malay = true, asks = true) {
        it.press("Ambil alih kawalan")
        it.settle(millis = 700)
        it.pressNamed("Kembangkan bar sisi")
    }
    picture("9-narrow-menu", window = 860 to 700) {
        it.pressNamed("Expand sidebar")
        it.settle(millis = 700)
        it.widenList()
        it.pressNamed("More for this computer")
    }
}

/** Drags the line beside the chat list as far as it goes. */
private fun ImageComposeScene.widenList() {
    val line = nodes().last { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith("Resize the sidebar") } }.boundsInRoot.center
    val primary = PointerButtons(isPrimaryPressed = true)
    sendPointerEvent(PointerEventType.Move, line)
    sendPointerEvent(PointerEventType.Press, line, buttons = primary)
    for (i in 1..10) {
        sendPointerEvent(PointerEventType.Move, line + Offset(30f * i, 0f), buttons = primary)
        settle(millis = 20)
    }
    sendPointerEvent(PointerEventType.Release, line + Offset(300f, 0f))
    settle(millis = 400)
}

private fun thread(ms: Boolean, asks: Boolean) = CardScreen(
    FakeBots.TRAVEL, if (ms) "Cari hotel di George Town untuk dua malam, bawah RM 400 semalam." else "Find a hotel in George Town for two nights, under RM 400 a night.",
    listOf(
        said(if (ms) "Baik. Saya buka laman hotel pada komputer saya dan bandingkan harganya." else "Sure. I am opening a hotel site on my computer to compare the prices."),
        if (asks) """{"kind":"computer","text":"${if (ms) "Log masuk ke Penang Hotels, kemudian tekan Saya sudah selesai." else "Sign in to Penang Hotels, then press I’m done."}","state":"Needs you"}"""
        else said("I found three that are close to the jetty:\n\n- **Armenian Street House**, RM 320 a night. Four minutes’ walk to the jetty, and breakfast is included.\n- **The Shophouse Rooms**, RM 285 a night. It has a courtyard and lends bicycles for free.\n- **Jetty View Hotel**, RM 390 a night. Sea view, and a pool on the roof.\n\nArmenian Street House is my pick: it is the closest, and the breakfast makes it the cheapest for two. Shall I hold a room for 19 to 21 December?"),
    ),
    status = if (asks) "waiting_takeover" else null,
).json()

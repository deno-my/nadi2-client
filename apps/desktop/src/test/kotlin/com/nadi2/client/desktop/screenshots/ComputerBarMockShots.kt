package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.computers.ComputerBarMock
import com.nadi2.client.ui.computers.ComputerBarMockSheet
import com.nadi2.client.ui.computers.LocalComputerBarMock
import com.nadi2.client.ui.computers.LocalScreenDrawing
import com.nadi2.client.ui.theme.Nadi2Theme

/** One picture of [computerBarMockShots]; a [sheet] is drawn without the window around it. */
internal class ComputerBarMockShot(val name: String, val malay: Boolean, val window: Pair<Int, Int>, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val sheet: Boolean = false, val content: @Composable () -> Unit)

/** Mockups of the computer panel with one bar at its top, and of the chat list that makes room for it. Each prints where its parts are. */
internal fun computerBarMockShots(server: FakeNadi2Server, dark: Boolean, home: @Composable (HomeStart, listOpen: Boolean) -> Unit, shot: (ComputerBarMockShot) -> Unit) {
    fun picture(name: String, mock: ComputerBarMock?, listOpen: Boolean, window: Pair<Int, Int> = 1470 to 923, malay: Boolean = false, asks: Boolean = false, interact: (ImageComposeScene) -> Unit = {}) {
        val page = if (asks) ScreenPage.SIGN_IN else ScreenPage.HOTELS
        shot(
            ComputerBarMockShot(
                "mock-$name", malay, window,
                setup = {
                    server.computers.shown = true
                    server.computers.asks = asks
                    server.thread = thread(malay, asks)
                },
                interact = { scene ->
                    scene.settle(millis = 1_200)
                    scene.pressNamed(if (malay) "Komputer bot" else "Bot’s computer")
                    scene.settle(millis = 1_300)
                    interact(scene)
                    scene.settle(millis = 900)
                    scene.tell(name, window)
                },
            ) {
                CompositionLocalProvider(LocalComputerBarMock provides mock, LocalScreenDrawing provides { frame, modifier -> Drawn(frame, page, modifier) }) { home(HomeStart(chatWithBot = FakeBots.TRAVEL), listOpen) }
            },
        )
    }

    val roomy = ComputerBarMock(chatWidth = 560.dp)
    val tight = ComputerBarMock(chatWidth = 380.dp)
    val take = { scene: ImageComposeScene -> scene.press("Take control") }
    val full = { scene: ImageComposeScene -> scene.pressNamed("Full window") }
    picture("2-after", roomy, listOpen = false)
    if (!dark) return
    picture("1-before", null, listOpen = true)
    picture("1b-before-full-screen", null, listOpen = true, interact = full)
    picture("3-after-list-open", tight, listOpen = true)
    picture("4-after-in-control", roomy, listOpen = false, interact = take)
    picture("4b-after-bot-asked", roomy, listOpen = false, asks = true, interact = take)
    picture("5-after-full-screen", roomy, listOpen = false, interact = full)
    picture("5b-full-screen-bar-at-top", ComputerBarMock(chatWidth = 560.dp, fullAtTop = true), listOpen = false, interact = full)
    picture("7-after-wide", roomy, listOpen = true, window = 1920 to 1050)
    picture("7b-at-the-limit", roomy, listOpen = true, window = 1762 to 1050)
    picture("8-malay-list-open", tight, listOpen = true, malay = true, asks = true) { it.press("Ambil alih kawalan") }
    for (malay in listOf(false, true)) shot(
        ComputerBarMockShot(if (malay) "mock-9-texts-malay" else "mock-9-texts", malay, 800 to 1190, {}, { it.settle(millis = 600) }, sheet = true) {
            Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.rail)) { ComputerBarMockSheet("Travel planner", listOf(320.dp, 360.dp, 420.dp, 480.dp, 560.dp, 728.dp)) }
        },
    )
}

/** Prints, in points, where the panes and the bar's buttons are. */
private fun ImageComposeScene.tell(name: String, window: Pair<Int, Int>) {
    fun named(vararg names: String): Rect? = nodes().lastOrNull { n ->
        (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(n.config.getOrNull(SemanticsProperties.PaneTitle))).any { it in names }
    }?.boundsInRoot?.let { Rect(it.left / 2, it.top / 2, it.right / 2, it.bottom / 2) }
    val pane = nodes().lastOrNull { n -> n.config.getOrNull(SemanticsProperties.PaneTitle).orEmpty().let { "computer" in it || "Komputer" in it } }?.boundsInRoot
    println("  $name window=$window list divider=${named("Resize the sidebar. Double-click to reset its width.")?.center?.x} computer=${pane?.let { "${it.left / 2}..${it.right / 2} (${it.width / 2})" }} screen=${named("What the computer shows")}")
    for (button in listOf("Take control", "Hand back control", "Skip", "I’m done", "Save screenshot", "More for this computer", "Full window", "Beside the chat", "Close the computer")) {
        named(button)?.let { println("    $button: x ${it.left}..${it.right}, y ${it.top}..${it.bottom}, from the right edge ${window.first - it.right}") }
    }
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

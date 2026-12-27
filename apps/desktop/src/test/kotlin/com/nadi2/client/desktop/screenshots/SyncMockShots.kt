package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.TableFile
import com.nadi2.client.ui.TableFileMock
import com.nadi2.client.ui.computers.EraseMenuMock
import com.nadi2.client.ui.computers.ErasePhoneMock
import com.nadi2.client.ui.computers.EraseQuestionMock
import com.nadi2.client.ui.computers.EraseStep
import com.nadi2.client.ui.computers.EraseStepMacMock
import com.nadi2.client.ui.computers.FullComputerChatMock
import com.nadi2.client.ui.computers.LocalScreenDrawing

/** One picture of [syncMockShots]. */
internal class SyncMockShot(val name: String, val window: Pair<Int, Int>?, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/**
 * Mockups over the app's own screens: erasing a bot's computer (1), a CSV or TSV file as a table (2),
 * and on a Mac the chat beside a computer in the full window (3). All in dark, one of each in light too.
 */
internal fun syncMockShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (HomeStart) -> Unit, shot: (SyncMockShot) -> Unit) {
    val travel = ChatRow(FakeBots.TRAVEL, ChatRow.Kind.BOT, "Travel planner", "", null, FakeBots.TRAVEL_COLOR, emptyList(), pinned = false, unread = false)
    // Where in the app's own screen the mockup goes, once that is open.
    var place by mutableStateOf<Rect?>(null)

    fun picture(name: String, state: String = "running", asks: Boolean = false, window: Pair<Int, Int>? = null, thread: String = hotelChat(asks), interact: (ImageComposeScene) -> Unit = {}, content: @Composable () -> Unit) = shot(
        SyncMockShot(
            "sync-mock-$name", window,
            setup = {
                place = null
                server.computers.shown = true
                server.computers.state = state
                server.computers.asks = asks
                server.thread = thread
            },
            interact = { scene ->
                scene.settle(millis = 1_500)
                interact(scene)
                scene.settle(millis = 1_200)
            },
        ) {
            CompositionLocalProvider(LocalScreenDrawing provides { frame, modifier -> Drawn(frame, if (asks) ScreenPage.SIGN_IN else ScreenPage.HOTELS, modifier) }, content = content)
        },
    )

    fun table(name: String, file: TableFile) = picture(name, thread = fileChat(file)) {
        Box {
            home(HomeStart(chatWithBot = FakeBots.TRAVEL))
            TableFileMock(file)
        }
    }

    fun tables() {
        table("2a-file", TableFile.NORMAL)
        if (!dark) return
        table("2b-wide-file", TableFile.WIDE)
        table("2c-long-file", TableFile.LONG)
        table("2d-unreadable-file", TableFile.UNREADABLE)
    }

    if (phone) {
        fun erase(name: String, state: String = "running", step: EraseStep? = null, asks: Boolean = false) = picture(name, state) { ErasePhoneMock(remember { server.session(signedIn = true) }, travel, step, asks) }
        erase("1a-erase")
        tables()
        if (!dark) return
        erase("1b-erase-asleep", state = "suspended")
        erase("1c-erase-error", state = "error")
        erase("1d-erase-question", asks = true)
        erase("1e-erasing", step = EraseStep.ERASING)
        erase("1f-erase-refused", step = EraseStep.BUSY)
        erase("1g-erase-unfinished", state = "error", step = EraseStep.UNFINISHED)
        return
    }

    fun beside(name: String, state: String = "running", interact: (ImageComposeScene) -> Unit = {}, over: @Composable (Rect) -> Unit) = picture(
        name, state,
        interact = { scene ->
            scene.pressNamed("Bot’s computer")
            scene.settle(millis = 1_300)
            interact(scene)
            scene.settle(millis = 600)
        },
    ) {
        Box {
            home(HomeStart(chatWithBot = FakeBots.TRAVEL))
            place?.let { over(it) }
        }
    }
    fun menu(name: String, state: String = "running") = beside(name, state, interact = { scene ->
        // Under the open menu the button has no name to find it by.
        val button = scene.nodes().last { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == "More for this computer" } }.boundsInRoot
        scene.pressNamed("More for this computer")
        place = button
    }) { EraseMenuMock(it, awake = state == "running") }
    val overPane = { scene: ImageComposeScene -> place = scene.nodes().first { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Travel planner’s computer" }.boundsInRoot }
    fun step(name: String, step: EraseStep, state: String = "running") = beside(name, state, overPane) { EraseStepMacMock(remember { server.session(signedIn = true) }, travel, step, it) }
    fun full(name: String, chat: Boolean, asks: Boolean = false, interact: (ImageComposeScene) -> Unit = {}) =
        picture(name, asks = asks, window = 1470 to 923, interact = interact) { FullComputerChatMock(remember { server.session(signedIn = true) }, travel, chat, control = asks) }

    menu("1a-erase")
    tables()
    full("3b-chat-shown", chat = true)
    if (!dark) return
    menu("1b-erase-asleep", state = "suspended")
    menu("1c-erase-error", state = "error")
    beside("1d-erase-question", interact = overPane) { EraseQuestionMock() }
    step("1e-erasing", EraseStep.ERASING)
    step("1f-erase-refused", EraseStep.BUSY)
    step("1g-erase-unfinished", EraseStep.UNFINISHED, state = "error")
    full("3a-chat-hidden", chat = false) { scene ->
        scene.sendPointerEvent(PointerEventType.Move, scene.nodes().first { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == "Show chat" } }.boundsInRoot.center)
    }
    full("3c-chat-shown-in-control", chat = true, asks = true)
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

private fun fileChat(file: TableFile) = CardScreen(
    FakeBots.TRAVEL, "Can you put that in a file for me?",
    listOf(said("Here it is."), """{"kind":"file","artifactId":"f5","name":"${file.file}","mimeType":"${if (file.file.endsWith("tsv")) "text/tab-separated-values" else "text/csv"}","size":${file.size}}"""), status = null,
).json()

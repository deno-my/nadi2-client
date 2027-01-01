package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.desktop.fake.FakeBoards
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.boards.LocalBoardsClock
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** One picture of Boards: what the server has, and what is pressed before it is taken. [window] is a computer's window. */
internal class BoardsShot(val name: String, val malay: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val window: Pair<Int, Int>, val content: @Composable () -> Unit)

/** Boards from the real app, on the 12th of January 2027. */
internal fun boardsShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (Destination) -> Unit, shot: (BoardsShot) -> Unit) {
    val now = LocalDateTime(2027, 1, 12, 10, 0).toInstant(TimeZone.currentSystemDefault())

    fun picture(
        name: String, light: Boolean = false, malay: Boolean = false, destination: Destination = Destination.BOARDS,
        boards: () -> FakeBoards = { FakeBoards(malay) }, window: Pair<Int, Int> = 1360 to 820, interact: (ImageComposeScene) -> Unit = {},
    ) {
        if (!dark && !light) return
        shot(
            BoardsShot(
                "boards-${if (phone) "phone" else "mac"}-$name", malay, setup = { server.boards = boards() },
                interact = { scene ->
                    scene.settle(millis = 1_000)
                    interact(scene)
                    scene.settle(millis = 700)
                },
                window = window,
            ) { CompositionLocalProvider(LocalBoardsClock provides { now }) { home(destination) } },
        )
    }
    if (phone) {
        phonePictures(server) { name, light, malay, destination, boards, interact -> picture(name, light, malay, destination, boards, interact = interact) }
    } else {
        macPictures(server) { name, light, malay, destination, boards, interact -> picture(name, light, malay, destination, boards, interact = interact) }
        listPictures { name, interact -> picture(name, light = true, window = 1470 to 922, interact = interact) }
    }
}

/** The list of boards hides with the button, and by itself beside an open item. */
private fun listPictures(picture: (String, (ImageComposeScene) -> Unit) -> Unit) {
    picture("list-1-shown") {}
    picture("list-2-hidden") { it.pressNamed("Collapse sidebar") }
    picture("list-3-item-open") { it.tap("Aina Rashid") }
    picture("list-4-item-list-brought-back") {
        it.tap("Aina Rashid")
        it.settle(millis = 700)
        it.pressNamed("Expand sidebar")
    }
}

private typealias Picture = (String, Boolean, Boolean, Destination, () -> FakeBoards, (ImageComposeScene) -> Unit) -> Unit

private fun macPictures(server: FakeNadi2Server, picture: Picture) {
    fun mac(name: String, light: Boolean = false, malay: Boolean = false, boards: () -> FakeBoards = { FakeBoards(malay) }, interact: (ImageComposeScene) -> Unit = {}) = picture(name, light, malay, Destination.BOARDS, boards, interact)
    fun ImageComposeScene.open(board: String) = tapNamed("$board,")

    mac("1-first-visit", light = true, boards = { FakeBoards(empty = true) })
    mac("2-board", light = true) { it.carry("Kavitha Nair", to = "Siti Zulaikha") }
    mac("2b-blank-board", light = true, boards = { FakeBoards().withBlankBoard() })
    mac("3-table") { it.open("Expenses") }
    mac("4-calendar") {
        it.open("Tasks")
        it.tap("Calendar")
    }
    mac("5-item-open") { it.tap("Aina Rashid") }
    mac("6-edit-columns") {
        it.tapNamed("More")
        it.tap("Edit columns")
        it.tap("Add column")
        it.typeInto("Column name", "Birthday")
        it.tapNamed("Type of Birthday")
    }
    mac("7-ask-a-bot") { it.tap("Ask a bot") }
    mac("8-board-menu") { it.tapNamed("More") }
    mac("9-item-menu") {
        it.tap("Aina Rashid")
        it.tapNamed("More")
    }
    mac("10-new-item") {
        it.tapNamed("New item in Talking")
        it.typeInto("Name", "Rahim Yusof")
    }
    mac("11-not-saved") {
        it.tap("Aina Rashid")
        server.boards.refusesItems = true
        it.typeInto("Phone", "012-000 0199")
        it.tapNamed("Status,")
        it.tap("Won")
    }
    mac("12-columns-changed") {
        it.tapNamed("More")
        it.tap("Edit columns")
        it.tap("Add column")
        it.typeInto("Column name", "Birthday")
        server.boards.changeColumnsElsewhere("customers")
        it.tap("Save")
    }
    mac("13-list") {
        it.open("Tasks")
        it.tap("List")
    }
    mac("14-unavailable", boards = { FakeBoards(missing = true) })
    mac("15-malay", malay = true)
    mac("15-malay-item", malay = true) { it.tap("Aina Rashid") }
}

private fun phonePictures(server: FakeNadi2Server, picture: Picture) {
    fun phone(name: String, light: Boolean = false, malay: Boolean = false, destination: Destination = Destination.BOARDS, boards: () -> FakeBoards = { FakeBoards(malay) }, interact: (ImageComposeScene) -> Unit = {}) =
        picture(name, light, malay, destination, boards, interact)

    phone("1-menu", destination = Destination.CHATS)
    phone("2-boards", light = true)
    phone("2b-new-menu", light = true) { it.tapNamed("New") }
    phone("2c-blank-board", light = true, boards = { FakeBoards().withBlankBoard() })
    phone("3-first-visit", light = true, boards = { FakeBoards(empty = true) })
    phone("4-board", light = true) { it.tap("Customers") }
    phone("4b-move-to") {
        it.tap("Customers")
        it.openMenuAt(it.awaited("Kavitha Nair").boundsInRoot.center, touch = true)
    }
    phone("5-list-view") {
        it.tap("Tasks")
        it.tap("List")
    }
    phone("6-item") {
        it.tap("Customers")
        it.tap("Talking, 2 items")
        it.tap("Aina Rashid")
    }
    phone("7-new-item") {
        it.tap("Customers")
        it.tap("New item")
        it.typeInto("Name", "Rahim Yusof")
    }
    phone("8-calendar") {
        it.tap("Tasks")
        it.tap("Calendar")
        it.tapNamed("14 Jan")
    }
    phone("9-table") {
        it.tap("Expenses")
        it.tap("Table")
    }
    phone("10-board-menu") {
        it.tap("Customers")
        it.tapNamed("More")
    }
    phone("11-item-menu") {
        it.tap("Customers")
        it.tap("Kavitha Nair")
        it.tapNamed("More")
    }
    phone("12-edit-columns") {
        it.tap("Customers")
        it.tapNamed("More")
        it.tap("Edit columns")
    }
    phone("13-ask-a-bot") {
        it.tap("Customers")
        it.tap("Ask a bot")
    }
    phone("14-not-saved") {
        it.tap("Customers")
        it.tap("Kavitha Nair")
        server.boards.refusesItems = true
        it.tapNamed("Status,")
        it.tap("Won")
    }
    phone("15-unavailable", boards = { FakeBoards(missing = true) })
    phone("16-malay", malay = true) { it.tap("Pelanggan") }
}

private fun ImageComposeScene.saying(text: String): SemanticsNode = nodes().last { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(text) } }

/** Goes on once [there] answers, as the first picture of a run starts the whole app cold. */
private fun <T : Any> ImageComposeScene.await(there: () -> T?): T {
    repeat(100) {
        there()?.let { return it }
        settle(millis = 100)
    }
    error("What is pressed next did not show.")
}

private fun ImageComposeScene.awaited(text: String): SemanticsNode = await { runCatching { saying(text) }.getOrNull() }

internal fun ImageComposeScene.tap(text: String) = await { runCatching { press(text) }.getOrNull() }

private fun ImageComposeScene.tapNamed(name: String) = await { runCatching { pressNamed(name) }.getOrNull() }

/** Holds the card [name] over the column of the card [to]. */
private fun ImageComposeScene.carry(name: String, to: String) {
    val held = PointerButtons(isPrimaryPressed = true)
    val from = awaited(name).boundsInRoot.center
    val over = saying(to).boundsInRoot.center + Offset(-90f, 260f)
    sendPointerEvent(PointerEventType.Move, from)
    settle(millis = 60)
    sendPointerEvent(PointerEventType.Press, from, buttons = held)
    settle(millis = 60)
    for (i in 1..12) {
        sendPointerEvent(PointerEventType.Move, from + (over - from) * (i / 12f), buttons = held)
        settle(millis = 20)
    }
}

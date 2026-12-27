package com.nadi2.client.ui.boards

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTextExactly
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.SPACE_KEY
import com.nadi2.client.ui.files.CACHE_DIR_PROPERTY
import com.nadi2.client.ui.theme.contrastRatio
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Boards from the real home on a computer and a phone, against a server that keeps what is changed. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class BoardsUiTest {
    private val folder: File = Files.createTempDirectory("nadi2-boards-test").toFile()
    private val cacheDir: String? = System.getProperty(CACHE_DIR_PROPERTY)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        System.setProperty(CACHE_DIR_PROPERTY, folder.path)
    }

    @AfterTest
    fun tearDown() {
        if (cacheDir == null) System.clearProperty(CACHE_DIR_PROPERTY) else System.setProperty(CACHE_DIR_PROPERTY, cacheDir)
        folder.deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun ComposeUiTest.count(matcher: SemanticsMatcher) = onAllNodes(matcher).fetchSemanticsNodes().size

    private fun ComposeUiTest.awaits(what: String, there: () -> Boolean) = waitUntil(what, timeoutMillis = 8_000) { there() }

    private fun ComposeUiTest.sees(text: String) = awaits("“$text” shows") { count(hasText(text) or hasContentDescription(text)) > 0 }

    private fun ComposeUiTest.press(matcher: SemanticsMatcher, what: String) {
        awaits("$what can be pressed") { count(matcher and hasClickAction()) > 0 }
        onAllNodes(matcher and hasClickAction()).onLast().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.press(text: String) = press(hasText(text), text)

    private fun ComposeUiTest.pressNamed(name: String) = press(hasContentDescription(name, substring = true), name)

    private fun ComposeUiTest.type(label: String, text: String) {
        awaits("the field $label") { count(hasContentDescription(label) and hasSetTextAction()) > 0 }
        onAllNodes(hasContentDescription(label) and hasSetTextAction()).onLast().performTextReplacement(text)
        waitForIdle()
    }

    private fun ComposeUiTest.enter(label: String) {
        onAllNodes(hasContentDescription(label) and hasSetTextAction()).onLast().performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
    }

    private fun inColumn(status: String, name: String) = hasText(name) and hasAnyAncestor(hasTestTag(KANBAN_COLUMN_TAG + status))

    // On a computer.

    @Test
    fun theFirstVisitMakesABoardWithItsColumns() {
        val server = BoardsServer()
        boardsApp(server) {
            for (ready in listOf("Tasks", "Customers", "Expenses", "Content plan", "Blank board", "Ask a bot")) sees(ready)
            press("Tasks")
            sees("To do, 0 items")
            assertEquals(listOf("Task", "Status", "Due date", "Priority"), server.fields("made-1").map { it.jsonObject.getValue("name").jsonPrimitive.content }.take(4))
        }
    }

    @Test
    fun aCardIsDraggedToAnotherStatus() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            awaits("Farid is a lead") { count(inColumn("lead", "Farid")) > 0 }
            val from = onNode(inColumn("lead", "Farid")).fetchSemanticsNode().boundsInRoot.center
            val to = onNode(hasTestTag(KANBAN_COLUMN_TAG + "won")).fetchSemanticsNode().boundsInRoot.center
            onNode(inColumn("lead", "Farid")).performMouseInput {
                moveTo(center)
                press()
                for (step in 1..8) moveTo(center + (to - from) * (step / 8f))
                release()
            }
            awaits("Farid is won") { count(inColumn("won", "Farid")) > 0 && server.values("customers", "farid")?.get("status")?.jsonPrimitive?.content == "won" }
            assertEquals("""{"recordId":"farid","values":{"status":"won"}}""", server.sent.last { it.path.endsWith("records") }.body)
        }
    }

    @Test
    fun anItemWithoutAStatusStandsInAColumnOfItsOwn() = boardsApp(BoardsServer().shop()) {
        awaits("Siti shows") { count(inColumn("none", "Siti")) > 0 }
        sees("No status, 1 item")
    }

    @Test
    fun aNameAndEnterAddAnItemToTheColumn() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            pressNamed("New item in Won")
            type("Name", "Rahim")
            enter("Name")
            awaits("Rahim is won") { count(inColumn("won", "Rahim")) > 0 && server.sent.any { "Rahim" in it.body } }
            assertEquals("""{"status":"won","name":"Rahim"}""".parsed(), server.sent.last { "Rahim" in it.body }.body.parsed().jsonObject["values"])
        }
    }

    private fun String.parsed() = kotlinx.serialization.json.Json.parseToJsonElement(this)

    @Test
    fun theLastRowOfATableAddsAnItem() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            press("Table")
            val row = hasText("Type a name and press Enter to add an item") or hasContentDescription("Type a name and press Enter to add an item")
            awaits("the last row") { count(row and hasSetTextAction()) > 0 }
            onAllNodes(row and hasSetTextAction()).onLast().performTextInput("Priya")
            onAllNodes(hasText("Priya") and hasSetTextAction()).onLast().performKeyInput { pressKey(Key.Enter) }
            awaits("Priya is saved") { server.sent.any { """"values":{"name":"Priya"}""" in it.body } }
            sees("Priya")
        }
    }

    @Test
    fun aFailedSaveKeepsWhatWasTypedAndIsTriedAgain() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            press("Aina")
            server.refuses = 503
            type("Phone", "012-000 0199")
            enter("Phone")
            sees("Not saved")
            sees("1 item is not saved.")
            assertEquals("012-000 0101", server.values("customers", "aina")?.get("phone")?.jsonPrimitive?.content)
            assertTrue(count(hasText("012-000 0199")) > 0)
            server.refuses = null
            press("Try again")
            awaits("it is saved") { server.values("customers", "aina")?.get("phone")?.jsonPrimitive?.content == "012-000 0199" }
            awaits("nothing is left to save") { count(hasText("Not saved")) == 0 }
        }
    }

    private fun BoardsServer.saves(board: String = "customers") = sent.filter { it.path == "collections/$board/records" }

    @Test
    fun aFieldLeftAsItWasSavesNothingAndShowsWhatABotWrote() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            press("Aina")
            val phone = hasContentDescription("Phone") and hasSetTextAction()
            awaits("the field shows") { count(phone and hasText("012-000 0101")) > 0 }
            onNode(phone).requestFocus()
            server.write("customers", "aina", "phone" to "012-555 0000")
            server.tell()
            awaits("the new number shows in the field") { count(phone and hasText("012-555 0000")) > 0 }
            enter("Phone")
            // Written by a bot as the field is left, before the app has heard of it.
            onNode(phone).requestFocus()
            server.write("customers", "aina", "phone" to "012-555 1111")
            enter("Phone")
            server.tell()
            awaits("the newest number shows") { count(phone and hasText("012-555 1111")) > 0 }
            assertEquals(emptyList(), server.saves().map { it.body })

            // What the person did type is theirs.
            onNode(phone).requestFocus()
            type("Phone", "012-777")
            server.write("customers", "aina", "phone" to "012-555 2222", "name" to "Aina R")
            server.tell()
            sees("Aina R")
            assertEquals(1, count(phone and hasText("012-777")))
            enter("Phone")
            awaits("it is saved") { server.values("customers", "aina")?.get("phone")?.jsonPrimitive?.content == "012-777" }
            // Put back to what the field began with, it is a change again.
            type("Phone", "012-000 0101")
            enter("Phone")
            awaits("it is put back") { server.values("customers", "aina")?.get("phone")?.jsonPrimitive?.content == "012-000 0101" }
        }
    }

    private fun linked() = BoardsServer().shop()
        .board("orders", "Orders", fields = """[{"id":"name","name":"Name","type":"text","primary":true},{"id":"of","name":"Customer","type":"relation","targetCollectionId":"customers"},{"id":"status","name":"Status","type":"select","options":[{"id":"new","label":"New"}]},{"id":"with","name":"Together with","type":"relation","targetCollectionId":"customers"}]""")
        .item("orders", "cake", "name" to "Cake", "status" to "new")

    private fun link(column: String, id: String, title: String) = """{"fieldId":"$column","direction":"outgoing","recordId":"$id","collectionId":"customers","collectionName":"Customers","title":"$title"}"""

    @Test
    fun linksThatWereNotReadCannotBeChanged() {
        val server = linked()
        server.links["cake"] = { null }
        boardsApp(server) {
            press("Orders")
            press("Cake")
            sees("Could not load the linked items.")
            assertEquals(0, count(hasText("Empty") and hasClickAction()), "not read is not empty")
            server.links["cake"] = { "[${link("of", "aina", "Aina")},${link("with", "siti", "Siti")}]" }
            press("Try again")
            press(hasTextExactly("Aina"), "the customers")
            press("Farid")
            press("Done")
            awaits("both are saved") { server.saves("orders").isNotEmpty() }
            val sent = server.saves("orders").single().body
            assertTrue("""{"of":["aina","farid"]}""" in sent, sent)
            // The other column has its own still, also before the links are read again.
            assertTrue(count(hasText("Siti")) > 0)
        }
    }

    /** The fill just inside the top edge of what [node] finds, in its middle. */
    private fun ComposeUiTest.fillOf(node: SemanticsMatcher): Color = onAllNodes(node).onFirst().captureToImage().toPixelMap().let { it[it.width / 2, 5] }

    @Test
    fun aCardStandsOutFromItsColumnInLightAndDark() {
        for (dark in listOf(false, true)) boardsApp(BoardsServer().shop(), dark = dark) {
            sees("Farid")
            val (card, column) = fillOf(inColumn("lead", "Farid") and hasClickAction()) to fillOf(hasTestTag(KANBAN_COLUMN_TAG + "lead"))
            assertTrue(contrastRatio(card, column) > 1.1, "dark $dark: $card on $column")
            if (dark) assertTrue(card.red > column.red, "a card is lighter than its column")
        }
    }

    @Test
    fun theSearchFieldOfTheItemsToLinkShowsOnTheDialog() {
        for (dark in listOf(false, true)) boardsApp(linked(), dark = dark) {
            press("Orders")
            press("Cake")
            press(hasText("Empty") and hasClickAction(), "the customers")
            sees("Done")
            val field = onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog())).onFirst().fetchSemanticsNode().boundsInRoot
            val dialog = onAllNodes(isDialog()).onFirst().captureToImage().toPixelMap()
            val x = field.right.toInt() - 2
            val (fill, around) = dialog[x, field.center.y.toInt()] to dialog[x, field.top.toInt() - 14]
            assertTrue(contrastRatio(fill, around) > 1.1, "dark $dark: $fill on $around")
        }
    }

    @Test
    fun theCopyOnTheDeviceIsOnlyRead() {
        val server = BoardsServer().shop().item("customers", "router", "name" to "Router", "status" to "lead", "phone" to "Password: tr1cky-One")
        val disk = MemoryOfflineDisk()
        val preferences = InMemoryLocalPreferences()
        boardsApp(server, preferences = preferences, offlineDisk = disk) {
            sees("Router")
            awaits("the items are kept") { "Router" in disk.text() }
        }
        assertFalse("tr1cky-One" in disk.text())
        server.keepsItems = true
        boardsApp(server, preferences = preferences, offlineDisk = disk) {
            press("Router")
            sees("Password: ••••••••")
            assertEquals(0, count(hasContentDescription("Phone") and hasSetTextAction()))
            assertEquals(0, count(hasContentDescription("Name") and hasSetTextAction()))
            assertEquals(0, count(hasContentDescription("Status,", substring = true) and hasClickAction()))
            assertEquals(0, count(hasContentDescription("New item in", substring = true)))
            // Dragged as in life, it stays where it was.
            val card = onAllNodes(inColumn("lead", "Router")).onFirst().fetchSemanticsNode().boundsInRoot.center
            val to = onNode(hasTestTag(KANBAN_COLUMN_TAG + "won")).fetchSemanticsNode().boundsInRoot.center
            onAllNodes(inColumn("lead", "Router")).onFirst().performMouseInput {
                val from = center
                moveTo(from)
                press()
                for (step in 1..6) moveTo(from + (to - card) * (step / 6f))
                release()
            }
            waitForIdle()
            assertEquals(1, count(inColumn("lead", "Router")))
            onAllNodes(inColumn("lead", "Router")).onFirst().performMouseInput { rightClick() }
            sees("Open")
            assertEquals(0, count(hasText("Delete item")))
            assertEquals(0, count(hasText("Move to")))
            onAllNodes(hasText("Open")).onLast().performClick()
            server.keepsItems = false
            press("Try again")
            awaits("the real words can be changed") { count(hasContentDescription("Phone") and hasSetTextAction() and hasText("Password: tr1cky-One")) > 0 }
            assertEquals(emptyList(), server.saves().map { it.body })
        }
    }

    @Test
    fun aStatusCalledNoneStandsBesideTheItemsWithoutOne() {
        val server = BoardsServer().board("plan", "Plan", fields = """[{"id":"name","name":"Name","type":"text","primary":true},{"id":"status","name":"Status","type":"select","options":[{"id":"none","label":"None yet"}]}]""")
            .item("plan", "a", "name" to "Paint", "status" to "none").item("plan", "b", "name" to "Tiles")
        boardsApp(server, phone = true) {
            press("Plan")
            sees("Paint")
            sees("Tiles")
        }
    }

    @Test
    fun aRenamedColumnKeepsItsIdAndTheItemsTheirValues() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            pressNamed("More")
            press("Edit columns")
            awaits("the columns show") { count(hasText("Phone") and hasSetTextAction()) > 0 }
            onAllNodes(hasText("Phone") and hasSetTextAction()).onLast().performTextReplacement("Mobile")
            press("Save")
            awaits("the column is renamed") { server.fields("customers").any { it.jsonObject.getValue("name").jsonPrimitive.content == "Mobile" } }
            assertEquals("phone", server.fields("customers").first { it.jsonObject.getValue("name").jsonPrimitive.content == "Mobile" }.jsonObject.getValue("id").jsonPrimitive.content)
        }
    }

    @Test
    fun columnsChangedElsewhereAreNotWrittenOver() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            pressNamed("More")
            press("Edit columns")
            awaits("the columns show") { count(hasText("Phone") and hasSetTextAction()) > 0 }
            onAllNodes(hasText("Phone") and hasSetTextAction()).onLast().performTextReplacement("Mobile")
            server.changeFields("customers", """[{"id":"name","name":"Name","type":"text","primary":true},{"id":"birthday","name":"Birthday","type":"date"}]""")
            press("Save")
            sees("Load the new columns")
            assertEquals(2, server.fields("customers").size)
            press("Load the new columns")
            awaits("the new column shows") { count(hasText("Birthday") and hasSetTextAction()) > 0 }
        }
    }

    @Test
    fun columnsAreReorderedByDraggingAndWithTheKeyboard() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            pressNamed("More")
            press("Edit columns")
            awaits("the grips show") { count(hasContentDescription("Move Phone")) > 0 }
            assertEquals(0, count(hasContentDescription("Delete Name")), "the name stays, and nothing says otherwise")
            onNodeWithContentDescription("Move Phone").performMouseInput {
                moveTo(center)
                press()
                for (step in 1..8) moveBy(Offset(0f, 6f))
                release()
            }
            waitForIdle()
            onNodeWithContentDescription("Move Status").requestFocus()
            onNodeWithContentDescription("Move Status").performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle()
            press("Save")
            awaits("the order is saved") { server.fields("customers").map { it.jsonObject.getValue("id").jsonPrimitive.content } == listOf("name", "next", "status", "phone") }
        }
    }

    /** A column with choices is tall, and is held at its top. It moves when it reaches its neighbour, not half its own height later. */
    @Test
    fun aColumnWithChoicesMovesAsSoonAsItReachesTheNext() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            pressNamed("More")
            press("Edit columns")
            awaits("the grips show") { count(hasContentDescription("Move Status")) > 0 }
            fun order() = listOf("Status", "Phone").sortedBy { onNodeWithContentDescription("Move $it").fetchSemanticsNode().positionInRoot.y }
            onNodeWithContentDescription("Move Status").performMouseInput {
                moveTo(center)
                press()
                for (step in 1..9) moveBy(Offset(0f, 4f))
                release()
            }
            waitForIdle()
            assertEquals(listOf("Phone", "Status"), order())
            onNodeWithContentDescription("Move Status").performMouseInput {
                moveTo(center)
                press()
                for (step in 1..9) moveBy(Offset(0f, -4f))
                release()
            }
            waitForIdle()
            assertEquals(listOf("Status", "Phone"), order())
        }
    }

    @Test
    fun deletingAColumnAsksFirst() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            pressNamed("More")
            press("Edit columns")
            pressNamed("Delete Phone")
            sees("Delete the column “Phone”?")
            press("Delete column")
            awaits("the column is gone") { count(hasText("Phone") and hasSetTextAction()) == 0 }
            assertEquals(4, server.fields("customers").size, "nothing is saved yet")
            press("Save")
            awaits("it is saved") { server.fields("customers").size == 3 }
        }
    }

    @Test
    fun deletingABoardAsksFirst() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            pressNamed("More")
            press("Delete board")
            sees("Delete “Customers”?")
            assertTrue(server.has("customers"))
            press("Delete board")
            awaits("the board is gone") { !server.has("customers") }
            sees("Your boards will be listed here.")
        }
    }

    @Test
    fun aServerWithoutBoardsSaysSo() = boardsApp(BoardsServer(missing = true)) {
        sees("Boards isn't available yet")
        assertEquals(0, count(hasContentDescription("New board")))
    }

    @Test
    fun boardsBelongToTheirSpace() {
        val server = BoardsServer().shop()
        boardsApp(server, preferences = InMemoryLocalPreferences(mapOf(SPACE_KEY to "work"))) {
            sees("Clients at work")
            press("Omar")
            assertEquals(0, count(hasText("Customers")))
            type("Phone", "012-000 0100")
            enter("Phone")
            awaits("it is saved at work") { server.values("clients", "omar")?.get("phone") != null }
            assertEquals(setOf<String?>("work"), server.readIn.toSet())
            assertEquals(1, server.sent.count { "012-000 0100" in it.body }, "Enter and leaving the field save once")
        }
    }

    @Test
    fun aPersonWhoMayNotChangeABoardOnlyReadsIt() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            press("Aina")
            server.refuses = 403
            type("Phone", "1")
            enter("Phone")
            sees("You can read this board, but not change it.")
            assertEquals(0, count(hasText("New item")))
            assertEquals(0, count(hasContentDescription("New item in", substring = true)))
            assertEquals(0, count(hasContentDescription("Phone") and hasSetTextAction()))
        }
    }

    @Test
    fun aQuestionIsFilledInAndNotSent() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            press("Ask a bot")
            press("Who should I follow up with this week?")
            awaits("the chat has the question") { count(hasText("In my board “Customers”: Who should I follow up with this week?") and hasSetTextAction()) > 0 }
            assertTrue(server.sent.none { "send" in it.path })
        }
    }

    @Test
    fun fiveHundredItemsAreSaidToBeTheLatest() {
        val server = BoardsServer().board("log", "Log", fields = """[{"id":"name","name":"Name","type":"text","primary":true}]""")
        for (n in 1..510) server.item("log", "i$n", "name" to "Item $n")
        boardsApp(server) { sees("Only the latest 500 items are shown.") }
    }

    @Test
    fun whatABotAddsShowsWithoutLookingAgain() {
        val server = BoardsServer().shop()
        boardsApp(server) {
            sees("Aina")
            server.item("customers", "tan", "name" to "Tan", "status" to "won")
            server.tell()
            awaits("Tan shows") { count(inColumn("won", "Tan")) > 0 }
        }
    }

    @Test
    fun theLastViewIsRemembered() {
        val preferences = InMemoryLocalPreferences()
        val server = BoardsServer().shop()
        boardsApp(server, preferences = preferences) {
            press("List")
            awaits("the Kanban is gone") { count(hasTestTag(KANBAN_COLUMN_TAG + "lead")) == 0 }
        }
        boardsApp(server, preferences = preferences) {
            sees("Aina")
            assertEquals(0, count(hasTestTag(KANBAN_COLUMN_TAG + "lead")))
        }
    }

    @Test
    fun aPinnedBoardMovesToTheTop() {
        val server = BoardsServer().shop().board("tasks", "Tasks")
        boardsApp(server) {
            assertEquals(0, count(hasText("Pinned")))
            pressNamed("More")
            press("Pin")
            sees("Pinned")
            assertEquals("""{"collectionId":"customers"}""", server.sent.single { it.path == "sidebar-pins" }.body)
        }
    }

    // On a phone.

    @Test
    fun aPhoneGoesFromTheMenuToAnItemAndBack() = boardsApp(BoardsServer().shop(), phone = true, destination = Destination.SETTINGS) {
        press("Boards")
        press("Customers")
        press(hasContentDescription("Talking, 1 item"), "Talking")
        press("Aina")
        sees("Call")
        press("Customers")
        sees("Talking, 1 item")
        press("Boards")
        sees("3 items")
    }

    @Test
    fun aSwipeLeadsToTheNextStatus() = boardsApp(BoardsServer().shop(), phone = true) {
        press("Customers")
        sees("Farid")
        val talking = hasContentDescription("Talking, 1 item")
        fun chosen() = onNode(talking).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)
        assertEquals(false, chosen())
        onNode(hasText("Farid") and hasClickAction()).performTouchInput { swipeLeft(startX = centerX, endX = centerX - 280f, durationMillis = 120) }
        awaits("Talking is chosen") { chosen() == true }
    }

    @Test
    fun aLongPressMovesACard() {
        val server = BoardsServer().shop()
        boardsApp(server, phone = true) {
            press("Customers")
            awaits("Farid shows") { count(hasText("Farid") and hasClickAction()) > 0 }
            onAllNodes(hasText("Farid") and hasClickAction()).onFirst().performTouchInput { longClick() }
            sees("Move to")
            press("Won")
            awaits("Farid is won") { server.values("customers", "farid")?.get("status")?.jsonPrimitive?.content == "won" }
        }
    }

    @Test
    fun aPhoneAddsAnItemWithItsName() {
        val server = BoardsServer().shop()
        boardsApp(server, phone = true) {
            press("Customers")
            press("New item")
            onNode(hasText("Add") and hasClickAction()).assertIsNotEnabled()
            type("Name", "Rahim")
            press("Add")
            // With the status that shows.
            awaits("Rahim is saved") { server.sent.any { "Rahim" in it.body && "\"lead\"" in it.body } }
            sees("Rahim")
        }
    }

    @Test
    fun theNamesOfAPhonesTableStayAsTheOthersScroll() = boardsApp(BoardsServer().shop(), phone = true) {
        press("Customers")
        press("Table")
        awaits("Aina shows") { count(hasContentDescription("Aina", substring = true) and hasClickAction()) > 0 }
        val head = hasText("Name")
        val phone = hasText("Phone")
        val name = onAllNodes(head).onLast().fetchSemanticsNode().boundsInRoot.left
        val before = onAllNodes(phone).onLast().fetchSemanticsNode().positionInRoot.x
        onAllNodes(phone).onLast().performTouchInput { swipeLeft(startX = centerX, endX = centerX - 150f, durationMillis = 120) }
        awaits("the columns move") { onAllNodes(phone).onLast().fetchSemanticsNode().positionInRoot.x < before - 40 }
        assertEquals(name, onAllNodes(head).onLast().fetchSemanticsNode().boundsInRoot.left)
    }

    @Test
    fun aDateSavedOnABoardAlsoPlacesTheItemOnTheCalendar() {
        val server = BoardsServer().shop()
        boardsApp(server, phone = true) {
            press("Customers")
            press("Farid")
            pressNamed("Next follow-up")
            pressNamed("14 Jan")
            awaits("the day is saved") { server.values("customers", "farid")?.get("next")?.jsonPrimitive?.content == "2027-01-14" }
            val body = kotlinx.serialization.json.Json.parseToJsonElement(server.sent.last { "2027-01-14" in it.body }.body).jsonObject
            assertTrue("startsAt" in body && body["allDay"]?.jsonPrimitive?.content == "true", "$body")
        }
    }

    @Test
    fun anItemMadeTodaySaysSoInPlainWords() {
        val server = BoardsServer().apply { madeAt = LocalDateTime(2027, 1, 12, 9, 0).toInstant(TimeZone.currentSystemDefault()).toString() }.shop()
        boardsApp(server) {
            press("Aina")
            sees("Added by you today")
        }
    }

    @Test
    fun theLineBesideAnItemIsNamedForTheItem() = boardsApp(BoardsServer().shop()) {
        press("Aina")
        sees("Resize the item. Double-click to reset its width.")
        assertEquals(0, count(hasContentDescription("bot profile", substring = true)))
    }

    /** The longest month of each size, with the way back to today beside or below it. */
    @Test
    fun theMonthADayIsPickedFromIsNeverCut() {
        for (phone in listOf(false, true)) boardsApp(BoardsServer().shop().item("customers", "devi", "name" to "Devi", "status" to "lead", "next" to "2026-09-10"), phone) {
            if (phone) press("Customers")
            press("Devi")
            pressNamed("Next follow-up")
            sees("September 2026")
            for ((text, node) in listOf("September 2026" to hasText("September 2026"), "Today" to (hasTextExactly("Today") and hasClickAction()))) {
                val found = mutableListOf<TextLayoutResult>()
                onAllNodes(node).onLast().fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(found)
                val line = found.single()
                assertTrue(line.getLineEnd(0, visibleEnd = true) == text.length && line.getLineRight(0) <= line.size.width + 1, "“$text” is cut, phone: $phone: ${line.size}")
            }
            press("Today")
            sees("January 2027")
        }
    }

    @Test
    fun returnOnAPhonesKeyboardMakesTheBlankBoard() {
        val server = BoardsServer()
        boardsApp(server, phone = true) {
            press("Blank board")
            type("Board name", "Ideas")
            onAllNodes(hasContentDescription("Board name") and hasSetTextAction()).onLast().performImeAction()
            awaits("the board is made") { server.has("made-1") }
        }
    }

    @Test
    fun aPhonesFirstVisitOffersTheReadyBoards() {
        val server = BoardsServer()
        boardsApp(server, phone = true) {
            sees("Track tasks, customers or anything else with your bots.")
            press("Expenses")
            awaits("the board is made") { server.has("made-1") }
            assertFalse(server.sent.any { it.path.endsWith("records") })
            sees("No items yet")
        }
    }
}

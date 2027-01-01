package com.nadi2.client.ui.boards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.boards.BoardChoice
import com.nadi2.client.data.boards.BoardColumn
import com.nadi2.client.data.boards.BoardsApi
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.data.boards.ItemChange
import com.nadi2.client.data.boards.NewBoard
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue

/**
 * A board beside a chat against a real server that runs on this computer, in the whole app, with boards in two
 * Spaces and a bot's own call that changes one. Skipped unless NADI2_TEST_SERVER and NADI2_TEST_BOARD_CALLS are
 * set; see docs/development.md.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RealBoardDockTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val locale = Locale.getDefault()

    @BeforeTest
    fun setUp() {
        assumeTrue("NADI2_TEST_SERVER is not set", !address.isNullOrBlank() && System.getenv("NADI2_TEST_BOARD_CALLS") == "true")
        check(URI(address!!).host == "127.0.0.1") { "Only a server on this computer" }
        Dispatchers.setMain(Dispatchers.Unconfined)
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        Locale.setDefault(locale)
        Dispatchers.resetMain()
    }

    private fun <T> Nadi2Result<T>.value(): T = when (this) {
        is Nadi2Result.Success -> value
        is Nadi2Result.Failure -> error("The server refused: $error")
    }

    private val inPanel = hasAnyAncestor(hasTestTag(DOCKED_BOARD_TAG))

    private fun ComposeUiTest.count(matcher: SemanticsMatcher) = onAllNodes(matcher).fetchSemanticsNodes().size
    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = runCatching { waitUntil(what, 20_000) { check() } }.onFailure { shot("failed") }.getOrThrow()
    private fun ComposeUiTest.see(matcher: SemanticsMatcher, what: String) = until("$what shows") { count(matcher) > 0 }

    private fun ComposeUiTest.press(matcher: SemanticsMatcher, what: String) {
        see(matcher and hasClickAction(), what)
        onAllNodes(matcher and hasClickAction()).onLast().performClick()
    }

    private fun ComposeUiTest.shot(name: String) {
        val folder = System.getenv("NADI2_TEST_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        val image = Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap())
        File(folder).mkdirs()
        File(folder, "$name.png").writeBytes(image.encodeToData()!!.bytes)
    }

    private val columns = listOf(
        BoardColumn("name", "Name", ColumnType.TEXT, required = true, primary = true),
        BoardColumn("status", "Status", ColumnType.CHOICE, listOf("Idea", "Draft", "Planned", "Posted").map { BoardChoice(it.lowercase(), it) }),
    )

    @Test
    fun aBotsOwnCallIsFoundFollowedAndShownBesideTheChat() {
        val session = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config(address!!))
        val store = ChatListStore({ space -> session.appTransport { space } }, scope)
        val api = { space: String -> BoardsApi(session.appTransport { space }) }
        lateinit var home: String
        lateinit var work: String
        lateinit var planner: String
        lateinit var posts: String
        lateinit var clip: String
        runBlocking {
            session.signUp("Aina", "aina-${UUID.randomUUID()}@example.test", "test-${UUID.randomUUID()}").value()
            store.refresh()
            home = store.state.value.list.spaces.single { it.isDefault }.spaceId
            work = store.createSpace("Work", home).value()
            planner = AppApiBotRepository(session.appTransport { home }).create(NewBot("Planner", "#A97EFE")).value().id
            AppApiBotRepository(session.appTransport { work }).create(NewBot("Clerk", "#2A92FE")).value()
            fun item(name: String, status: String) = ItemChange(JsonObject(mapOf("name" to JsonPrimitive(name), "status" to JsonPrimitive(status))))
            posts = api(home).create(NewBoard("Posts", "megaphone", columns, opensOnKanban = true)).value().id
            clip = api(home).save(posts, null, item("Launch clip", "idea")).value().id
            repeat(12) { api(home).save(posts, null, item("Draft ${it + 1}", "draft")).value() }
            repeat(12) { api(home).save(posts, null, item("Posted ${it + 1}", "posted")).value() }
            val tasks = api(home).create(NewBoard("Tasks", "list-checks", columns, opensOnKanban = true)).value().id
            api(home).save(tasks, null, item("Call the printer", "idea")).value()
            val clients = api(work).create(NewBoard("Clients", "users", columns, opensOnKanban = true)).value().id
            api(work).save(clients, null, item("Client at work", "idea")).value()
        }
        val preferences = InMemoryLocalPreferences()
        runDesktopComposeUiTest(1180, 760) {
            setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = true) { Box(Modifier.requiredSize(1180.dp, 760.dp)) { HomeScreen(session, session.state.value as SessionState.SignedIn, preferences = preferences, start = HomeStart(chatWithBot = planner)) } } }
            val box = hasSetTextAction() and hasContentDescription("Message Planner")
            fun botSaves(record: String) {
                see(box, "the message box")
                onNode(box).performTextReplacement("board-call {\"collection_id\":\"$posts\",\"records\":[$record]}")
                press(hasContentDescription("Send"), "Send")
            }

            // The bot moves the clip: the chat says so, and opens the board.
            botSaves("""{"record_id":"$clip","values":{"name":"Launch clip","status":"draft"}}""")
            see(hasText("1 item changed"), "the line about the board")
            assertEquals(0, count(hasTestTag(DOCKED_BOARD_TAG)), "nothing opens by itself")
            shot("1-row")
            press(hasContentDescription("Open the board Posts"), "Open board")
            see(hasText("Launch clip") and inPanel, "the board")
            shot("2-docked")

            // It adds one to the column that is out of sight.
            val added = hasText("New from the bot") and hasClickAction() and hasAnyAncestor(hasTestTag(KANBAN_COLUMN_TAG + "posted"))
            botSaves("""{"values":{"name":"New from the bot","status":"posted"}}""")
            see(added, "the new card")
            until("all of the new card is in sight") {
                val card = onAllNodes(added).onLast().fetchSemanticsNode()
                card.boundsInRoot.width >= card.size.width - 1 && card.boundsInRoot.height >= card.size.height - 1
            }
            shot("3-followed")

            // Someone deletes the board.
            runBlocking { api(home).archive(posts).value() }
            see(hasText("This board can't be opened"), "what happened to it")
            shot("4-gone")
            press(hasText("Boards") and inPanel, "the way to the others")
            see(hasText("Tasks") and hasAnyAncestor(hasTestTag(DOCK_PICKER_TAG)), "the other board")
            assertEquals(0, count(hasText("Clients")), "no board of the other Space")
            press(hasText("Tasks") and hasAnyAncestor(hasTestTag(DOCK_PICKER_TAG)), "Tasks")
            see(hasText("Call the printer") and inPanel, "the other board")

            press(hasText("Work"), "the other Space")
            until("the first Space's board is gone") { count(hasText("Call the printer")) == 0 }
            press(hasText("Personal") or hasText("Home"), "the first Space")
            see(hasText("Call the printer") and inPanel, "the board the chat had")
            press(hasText("Call the printer") and inPanel, "a card")
            press(hasContentDescription("Full size"), "Full size")
            see(hasContentDescription("Close item"), "the same card on the Boards screen")
            shot("5-full-size")
        }
    }
}

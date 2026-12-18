package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "Delete Writer?" by itself, and from each place of the home that asks it. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class DeleteBotUiTest {
    private val sent = mutableListOf<Boolean>()
    private var dismissed = 0
    private var gone: Set<String>? = null

    private fun ComposeUiTest.ask(
        groups: CompletableDeferred<Nadi2Result<List<String>>>,
        answer: CompletableDeferred<Nadi2Result<Set<String>>> = CompletableDeferred(Nadi2Result.Success(setOf("g1"))),
    ) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
            DeleteBotDialog("Writer", groups::await, { sent += it; answer.await() }, { gone = it }, { dismissed++ })
        }
    }

    private fun groups(vararg names: String) = CompletableDeferred<Nadi2Result<List<String>>>(Nadi2Result.Success(names.toList()))

    @Test
    fun deleteWaitsForTheGroupsAndKeepsMemoriesUnlessAsked() = runComposeUiTest {
        val groups = CompletableDeferred<Nadi2Result<List<String>>>()
        ask(groups)
        onNodeWithText("Delete Writer?").assertExists()
        onNodeWithText("Delete").assertIsNotEnabled()
        groups.complete(Nadi2Result.Success(listOf("Family", "Launch team")))
        waitForIdle()
        onNodeWithText("Family, Launch team", substring = true).assertExists()
        onNodeWithText("Also delete its memories").assertIsOff()
        onNodeWithText("Delete").assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(listOf(false), sent)
        assertEquals(setOf("g1"), gone)
    }

    @Test
    fun theCheckboxDeletesMemoriesToo() = runComposeUiTest {
        ask(groups())
        onNodeWithText("group", substring = true).assertDoesNotExist()
        onNodeWithText("Also delete its memories").performClick()
        onNodeWithText("Delete").performClick()
        waitForIdle()
        assertEquals(listOf(true), sent)
    }

    @Test
    fun cancelDeletesNothing() = runComposeUiTest {
        ask(groups("Family"))
        onNodeWithText("The group Family", substring = true).assertExists()
        onNodeWithText("Cancel").performClick()
        assertEquals(1, dismissed)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun aGroupListThatFailsWarnsInGeneralAndDoesNotBlockDelete() = runComposeUiTest {
        ask(CompletableDeferred(Nadi2Result.Failure(Nadi2Error.Network("offline"))))
        onNodeWithText("fewer than two active bots", substring = true).assertExists()
        onNodeWithText("Delete").assertIsEnabled()
    }

    @Test
    fun nothingCanBePressedWhileItDeletesAndARefusalIsExplained() = runComposeUiTest {
        val answer = CompletableDeferred<Nadi2Result<Set<String>>>()
        ask(groups(), answer)
        onNodeWithText("Delete").performClick()
        onNodeWithText("Delete").assertIsNotEnabled()
        onNodeWithText("Cancel").assertIsNotEnabled()
        answer.complete(Nadi2Result.Failure(Nadi2Error.Http(403, "Only the owner can delete this bot")))
        waitForIdle()
        onNodeWithText("Only the owner can delete this bot").assertExists()
        onNodeWithText("Delete").assertIsEnabled()
        assertEquals(null, gone)
    }

    // ---- the home ----

    /** For the view models, which work on the main dispatcher. */
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val calls = CopyOnWriteArrayList<String>()
    private val left = CopyOnWriteArrayList(listOf("writer", "coach"))

    private fun bot(id: String) = """{"id":"$id","spaceId":"home","name":"${id.replaceFirstChar(Char::uppercase)}","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,
        "sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}"""

    private val archivedBot = """{"id":"old","spaceId":"home","name":"Old research","title":"","description":"","instructions":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,
        "sectionId":null,"archivedAt":null,"unread":false,"parentBotId":null,"memoryScope":null,"threadId":"t","preview":"Done","status":"idle","computerMode":"team",
        "updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,
        "teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}"""

    private fun ComposeUiTest.home(form: Nadi2FormFactor, removeStatus: HttpStatusCode = HttpStatusCode.OK, openBot: String? = null) {
        var archived = true
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/api/app")
            when {
                path == "/spaces" -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,
                        "hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[${left.joinToString(",") { bot(it) }}]}]}""",
                    HttpStatusCode.OK, json,
                )
                path == "/bots/archived" -> respond(if (archived) "[$archivedBot]" else "[]", HttpStatusCode.OK, json)
                // Delete is in the chat list's menu only on a server that can delete a bot.
                path == "/openapi.json" -> respond("""{"paths":{"/bots/{botId}/remove":{"post":{}}}}""", HttpStatusCode.OK, json)
                path.endsWith("/remove-preview") -> respond("[]", HttpStatusCode.OK, json)
                path.endsWith("/remove") -> {
                    calls += "$path ${(request.body as TextContent).text}"
                    path.split("/")[2].let { if (it == "old") archived = false else left -= it }
                    respond(if (removeStatus == HttpStatusCode.OK) """{"ok":true}""" else """{"code":"NOT_FOUND","status":404,"message":"Not found"}""", removeStatus, json)
                }
                path == "/thread" -> respond("""{"threadId":"t","botId":"writer","cursor":0,"olderCursor":null,"messages":[]}""", HttpStatusCode.OK, json)
                path.endsWith("/events") -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                else -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            }
        }
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        runBlocking {
            tokens.saveToken(config, "t")
            tokens.saveLastServer(config)
            session.restore()
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                Box(if (form == Nadi2FormFactor.DESKTOP) Modifier.requiredSize(1000.dp, 700.dp) else Modifier.requiredSize(390.dp, 700.dp)) {
                    HomeScreen(session, session.state.value as SessionState.SignedIn, start = HomeStart(chatWithBot = openBot))
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { shows("Writer") }
    }

    /** Words on screen, or a field named so, such as "Message Writer". */
    private fun ComposeUiTest.shows(text: String) = onAllNodes(hasText(text) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.confirm(name: String) {
        waitUntil { shows("Delete $name?") }
        waitForIdle()
        onAllNodesWithText("Delete").onLast().performClick()
        waitUntil(timeoutMillis = 5_000) { !shows("Delete $name?") }
    }

    @Test
    fun deletingTheOpenChatOnAComputerClosesIt() = runComposeUiTest {
        home(Nadi2FormFactor.DESKTOP, openBot = "writer")
        waitUntil(timeoutMillis = 5_000) { shows("Message Writer") }
        onAllNodesWithText("Writer").onLast().performMouseInput { rightClick() }
        onNodeWithText("Delete").performClick()
        confirm("Writer")
        assertEquals(listOf("""/bots/writer/remove {"deleteMemories":false}"""), calls)
        waitUntil(timeoutMillis = 5_000) { !shows("Writer") && !shows("Message Writer") }
        assertTrue(shows("Coach"))
    }

    @Test
    fun aBotAlreadyGoneLeavesTheListOnAPhone() = runComposeUiTest {
        home(Nadi2FormFactor.TOUCH, removeStatus = HttpStatusCode.NotFound)
        // The menu behind the list names it too.
        onAllNodesWithText("Writer").onFirst().performTouchInput { longClick() }
        onNodeWithText("Delete").performClick()
        confirm("Writer")
        waitUntil(timeoutMillis = 5_000) { !shows("Writer") }
        assertTrue(shows("Coach"))
    }

    @Test
    fun anArchivedChatCanBeDeletedFromItsBanner() = runComposeUiTest {
        home(Nadi2FormFactor.DESKTOP)
        waitUntil(timeoutMillis = 5_000) { shows("Archived") }
        onNodeWithText("Archived").performClick()
        waitUntil(timeoutMillis = 5_000) { shows("Old research") }
        onNodeWithText("Old research").performClick()
        onNodeWithText("Delete").performClick()
        confirm("Old research")
        assertEquals(1, calls.size)
        waitUntil(timeoutMillis = 5_000) { shows("No archived chats") && !shows("Old research") && !shows("Restore") }
    }
}

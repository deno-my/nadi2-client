package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The places the home keeps open for later features: nothing shows in one until a feature fills it. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class FeaturesUiTest {
    private val done = mutableListOf<String>()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val filled = Features(
        chat = listOf(object : ChatFeature {
            @Composable
            override fun messageActions(chat: ChatPlace, message: ChatMessage) = listOf(PlaceAction("Skip it", Nadi2Icons.X) { done += "message ${message.id} ${chat.row.id}" })

            @Composable
            override fun composerActions(chat: ChatPlace) = listOf(PlaceAction("Add a thing", Nadi2Icons.X) { done += "composer" })

            @Composable
            override fun onComposer(chat: ChatPlace): @Composable () -> Unit = { Text("A call goes on") }

            @Composable
            override fun chatActions(row: ChatRow) = listOf(PlaceAction("Call", Nadi2Icons.X) { done += "chat ${row.id}" })
        }),
        list = listOf(ListFeature("pages") { space -> Text("Pages of $space") }),
        settings = mapOf(SettingsPage.STORAGE to object : SettingsArea {
            override fun open() = Unit
            override fun back() = false

            @Composable
            override fun pages() = listOf(SettingsAreaPage("storage", "Cloud storage") { Text("Three files") })
        }),
    )

    /** The app's home, on a server with every route there is a name for. */
    private fun home(features: Features, form: Nadi2FormFactor, chat: String? = "a", test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            when (val path = request.url.encodedPath.removePrefix("/api/app")) {
                "/openapi.json" -> respond(
                    ServerRoute.entries.groupBy({ it.path }, { it.method.lowercase() }).entries.joinToString(",", """{"openapi":"3.1.0","paths":{""", "}}") { (route, methods) -> methods.joinToString(",", "\"$route\":{", "}") { "\"$it\":{}" } },
                    HttpStatusCode.OK, json,
                )
                "/spaces" -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[{"id":"a","spaceId":"home","name":"Writer","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-24T01:00:00Z"}]}]}""",
                    HttpStatusCode.OK, json,
                )
                "/thread" -> respond(
                    """{"threadId":"t","botId":"a","cursor":5,"olderCursor":null,"messages":[{"id":"m1","threadId":"t","seq":1,"role":"bot","botId":"a","runId":"r","createdAt":"2026-12-24T01:10:00.000Z","blocks":[{"kind":"text","text":"Here is the plan"}]}],"activeRuns":[]}""",
                    HttpStatusCode.OK, json,
                )
                else -> if (path.endsWith("/events")) respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                else respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            }
        }
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        val signedIn = runBlocking {
            tokens.saveToken(config, "t")
            session.restore()
            session.state.value as SessionState.SignedIn
        }
        setContent {
            CompositionLocalProvider(LocalFeatures provides features) {
                Nadi2Theme(darkTheme = false, formFactor = form) {
                    Box(if (form == Nadi2FormFactor.DESKTOP) Modifier.requiredSize(1000.dp, 700.dp) else Modifier.requiredSize(390.dp, 700.dp)) {
                        HomeScreen(session, signedIn, start = HomeStart(chatWithBot = chat))
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { shows(if (chat == null) "Writer" else "Here is the plan") }
        test()
    }

    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.shown() = LISTED.filter { shows(it) } + onAllNodesWithContentDescription("Call").fetchSemanticsNodes().map { "Call" }

    @Test
    fun theChatShowsWhatAFeatureAdds() {
        home(filled, Nadi2FormFactor.DESKTOP) {
            waitUntil(timeoutMillis = 5_000) { shows("A call goes on") }
            assertEquals(listOf("A call goes on", "Pages of home", "Call"), shown())
            onNodeWithContentDescription("Call").performClick()
            onNodeWithText("Here is the plan").performMouseInput { rightClick() }
            onNodeWithText("Skip it").performClick()
            onNodeWithContentDescription("Attach").performClick()
            onNodeWithText("Add a thing").performClick()
            assertEquals(listOf("chat a", "message m1 a", "composer"), done)
        }
        home(filled, Nadi2FormFactor.TOUCH) { assertEquals(listOf("A call goes on", "Call"), shown()) }
    }

    @Test
    fun settingsShowsASectionOnlyOnceItIsThere() {
        for (form in Nadi2FormFactor.entries) {
            home(filled, form, chat = null) {
                openSettings(form)
                assertEquals(listOf("Cloud storage"), WAITING.filter { shows(it) }, "$form")
                onNodeWithText("Cloud storage").performScrollTo().performClick()
                waitUntil(timeoutMillis = 5_000) { shows("Three files") }
            }
            home(Features(), form, chat = null) {
                openSettings(form)
                assertEquals(emptyList(), WAITING.filter { shows(it) }, "$form")
            }
        }
    }

    @Test
    fun aPlaceNothingFillsIsNotDrawn() {
        for (form in Nadi2FormFactor.entries) home(Features(), form) {
            assertEquals(emptyList(), shown(), "$form")
            if (form == Nadi2FormFactor.DESKTOP) {
                onNodeWithText("Here is the plan").performMouseInput { rightClick() }
                onNodeWithText("Copy").assertExists()
                onNodeWithText("Skip it").assertDoesNotExist()
            }
        }
    }

    private fun ComposeUiTest.openSettings(form: Nadi2FormFactor) {
        val name = if (form == Nadi2FormFactor.TOUCH) "Your account, " else "Settings"
        val button = { onAllNodesWithContentDescription(name, substring = true) }
        waitUntil(timeoutMillis = 5_000) { button().fetchSemanticsNodes().isNotEmpty() }
        button().onFirst().performClick()
        waitUntil(timeoutMillis = 10_000) { shows("Voice") }
    }

    private companion object {
        val LISTED = listOf("A call goes on", "Pages of home")
        val WAITING = listOf("People and sharing", "Cloud storage", "Import bots")
    }
}

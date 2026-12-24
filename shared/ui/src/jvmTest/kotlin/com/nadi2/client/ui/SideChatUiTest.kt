package com.nadi2.client.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.OutgoingText
import com.nadi2.client.data.thread.ReplyQuote
import com.nadi2.client.data.thread.SideChatsStore
import com.nadi2.client.data.thread.Skill
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

@OptIn(ExperimentalTestApi::class)
class SideChatUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val started = CopyOnWriteArrayList<String>()
    private var answer = HttpStatusCode.OK to """{"id":"side-9"}"""
    private val chats = """[{"id":"side-1","messageId":"m2","question":"How far is it?"}]"""
    private val host = SideChatHost(
        SideChatsStore(
            ChatApi(
                AppApiTransport(
                    Nadi2Config("https://example.test"), { "t" },
                    engine = MockEngine { request ->
                        val json = headersOf(HttpHeaders.ContentType, "application/json")
                        if (request.method == HttpMethod.Get) return@MockEngine respond(chats, HttpStatusCode.OK, json)
                        started += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                        respond(answer.second, answer.first, json)
                    },
                ),
            ),
            FakeChat.BOT,
        ),
    )
    private val talk = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Plan a day"), FakeChat.message("m2", 2, "bot", "Here it is")))

    @AfterTest
    fun stop() = scope.cancel()

    private fun chat(fake: FakeChat = talk, draft: ChatDraft = ChatDraft(), block: ComposeUiTest.(ChatDraft) -> Unit) = runComposeUiTest {
        val store = fake.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { ChatScreen(store, row.header(), wide = true, onBack = {}, draft = draft, sideChats = host) }
        }
        waitUntil(timeoutMillis = 5_000) { !store.state.value.loading }
        block(draft)
    }

    private fun ComposeUiTest.send(text: String) {
        onNode(hasSetTextAction()).performTextInput(text)
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
    }

    @Test
    fun btwStartsOneAtTheNewestMessageAndAsksThere() = chat(draft = ChatDraft().apply { skills += Skill("1", "maps") }) { draft ->
        send("/btw is it far?")
        waitUntil(timeoutMillis = 5_000) { host.open != null }
        assertEquals(OpenSideChat("side-9", OutgoingText("/maps\nis it far?")), host.open)
        assertTrue(""""messageId":"m2"""" in started.single())
        waitUntil(timeoutMillis = 5_000) { draft.text.text.isEmpty() }
        assertEquals(emptyList(), talk.sent.toList())
    }

    @Test
    fun btwAloneOrItsLineInTheMenuOpensAnEmptyOne() = chat { draft ->
        onNode(hasSetTextAction()).performTextInput("/btw")
        onNode(hasText("Side chat") and hasAnyAncestor(hasTestTag(COMPOSER_PICKER_TAG))).performClick()
        waitUntil(timeoutMillis = 5_000) { host.open != null }
        assertEquals(OpenSideChat("side-9"), host.open)
        assertEquals("", draft.text.text.toString())
    }

    @Test
    fun theLineUnderAMessageOpensItsSideChat() = chat {
        waitUntil(timeoutMillis = 5_000) { host.store.chats.value.isNotEmpty() }
        onNodeWithText("How far is it?").performClick()
        assertEquals("side-1", host.open?.id)
    }

    @Test
    fun itSaysWhyOneDoesNotStart() {
        chat(FakeChat()) {
            send("/btw hello")
            onNodeWithText("Send a message before starting a side chat.").assertExists()
        }
        chat(draft = ChatDraft().apply { quote = ReplyQuote("m2", "Here it is") }) { draft ->
            send("/btw hello")
            onNodeWithText("Open Side chat first to attach files or reply.").assertExists()
            assertEquals("/btw hello", draft.text.text.toString())
        }
        answer = HttpStatusCode.BadRequest to """{"defined":true,"code":"BAD_REQUEST","status":400,"message":"That message is gone."}"""
        chat { draft ->
            send("/btw hello")
            waitUntil(timeoutMillis = 5_000) { started.isNotEmpty() }
            waitForIdle()
            onNodeWithText("That message is gone.").assertExists()
            assertEquals("/btw hello", draft.text.text.toString())
            assertNull(host.open)
        }
    }

    @Test
    fun compactGoesToTheServerAsItIsTyped() = chat {
        send("/compact")
        waitUntil(timeoutMillis = 5_000) { talk.sent.isNotEmpty() }
        assertEquals("\"/compact\"", talk.sent.single()["text"].toString())
        assertEquals(emptyList(), started.toList())
    }
}

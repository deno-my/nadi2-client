package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Who wrote each message of a group, as it is drawn and as a screen reader says it. */
@OptIn(ExperimentalTestApi::class)
class GroupNamesUiTest {
    private val me = HttpStatusCode.OK to
        """{"ticketBoardEnabled":false,"userId":"me","email":"a@example.test","name":"A","spaceId":"s","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}"""
    private val members = ""","members":[{"botId":"${FakeChat.BOT}","name":"Finance","color":"#2A92FE","avatarSet":""}]"""

    private val viewer = ImageViewerHost()
    private val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(80, 60, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
    private val files = ChatFiles(ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk -> onChunk(png, png.size); Nadi2Result.Success("image/png") }))

    private fun by(id: String, seq: Int, who: String, text: String, name: String = who.replaceFirstChar(Char::uppercase)) =
        FakeChat.message(id, seq, "user", text, """"author":{"id":"$who","name":"$name"},""")

    private fun bot(id: String, seq: Int, text: String) = FakeChat.message(id, seq, "bot", text, """"botId":"${FakeChat.BOT}",""")

    private fun group(chat: FakeChat, form: Nadi2FormFactor, block: ComposeUiTest.(ThreadStore) -> Unit) = runComposeUiTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = chat.groupStore(scope).also { it.start() }
        val pins = chat.groupPinsStore()
        setContent {
            CompositionLocalProvider(LocalImageViewerHost provides viewer, LocalChatFiles provides files) {
                Nadi2Theme(darkTheme = false, formFactor = form) { ChatScreen(store, ChatHeader("Office", botColor = null, group = true, avatar = {}), wide = form == Nadi2FormFactor.DESKTOP, onBack = {}, pins = pins) }
            }
        }
        waitUntil(timeoutMillis = 5_000) { store.state.value.live }
        try { block(store) } finally { scope.cancel() }
    }

    private fun ComposeUiTest.await(text: String) {
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeUiTest.at(text: String): DpRect = onNodeWithText(text).getUnclippedBoundsInRoot()
    private fun ComposeUiTest.photos(): List<DpRect> = onAllNodesWithTag("sender-photo", useUnmergedTree = true).run { fetchSemanticsNodes().indices.map { get(it).getUnclippedBoundsInRoot() } }.sortedBy { it.top.value }

    /** Another person is on the left under their name, and the reader on the right without one. */
    @Test
    fun anotherPersonIsNamedOnTheLeft() {
        for (form in Nadi2FormFactor.entries) {
            val chat = FakeChat(listOf(by("a1", 1, "aina", "Hi everyone!"), by("a2", 2, "aina", "First day here"), bot("f1", 3, "Ask me about budgets"), by("m1", 4, "me", "Welcome!")), threadExtra = members)
            chat.answers["/api/app/me"] = me
            group(chat, form) { store ->
                waitUntil(timeoutMillis = 5_000) { store.state.value.userId == "me" }
                await("Welcome!")
                val width = onRoot().getUnclippedBoundsInRoot().right
                onAllNodesWithText("Aina").fetchSemanticsNodes().let { assertEquals(1, it.size, "$form: the name once") }
                assertEquals(at("Aina").left, at("Hi everyone!").left, "$form: lined up with the words")
                assertEquals(at("Hi everyone!").left, at("First day here").left, "$form")
                assertEquals(at("Ask me about budgets").left, at("First day here").left, "$form: as a bot's")
                assertTrue(at("Welcome!").left > width / 2, "$form: one's own on the right")
                // One photo for each run, beside the last message and no lower than its bubble.
                val photos = photos()
                assertEquals(2, photos.size, "$form")
                for ((photo, words) in photos.zip(listOf("First day here", "Ask me about budgets"))) {
                    assertEquals(32.dp, photo.bottom - photo.top, "$form")
                    assertTrue(photo.right < at(words).left && photo.top < at(words).bottom && photo.bottom > at(words).bottom, "$form: $words")
                }
                // The name is said with each message and the photo is not said at all.
                onAllNodesWithContentDescription("Aina").fetchSemanticsNodes().let { assertEquals(1, it.size, "$form: with the second message") }
                onAllNodesWithText("A").fetchSemanticsNodes().let { assertEquals(0, it.size, "$form") }
            }
        }
    }

    @Test
    fun aPersonWithoutANameIsAMember() {
        val chat = FakeChat(listOf(by("a1", 1, "aina", "Hi everyone!", name = " ")), threadExtra = members)
        chat.answers["/api/app/me"] = me
        group(chat, Nadi2FormFactor.DESKTOP) { await("Member") }
    }

    private fun picture(id: String, seq: Int, by: String) =
        """{"id":"$id","threadId":"t","seq":$seq,$by,"blocks":[{"kind":"image","artifactId":"$id","mimeType":"image/png","name":"$id.png"}],"createdAt":"2026-12-09T10:0$seq:00.000Z"}"""

    private val pictures = listOf(
        picture("mine", 1, """"role":"user","author":{"id":"me","name":"Sara"}"""),
        picture("ainas", 2, """"role":"user","author":{"id":"aina","name":"Aina"}"""),
        picture("bots", 3, """"role":"bot","botId":"${FakeChat.BOT}""""),
        picture("nameless", 4, """"role":"user","author":{"id":"daniel","name":" "}"""),
    )

    /** Opens a picture in the viewer, where the caption of [picture] starts with [who]. */
    private fun viewerSays(picture: String, who: String) {
        val chat = FakeChat(pictures, threadExtra = members)
        chat.answers["/api/app/me"] = me
        group(chat, Nadi2FormFactor.DESKTOP) { store ->
            waitUntil(timeoutMillis = 5_000) { store.state.value.userId == "me" }
            waitForIdle()
            val open = hasContentDescription("$picture.png") and hasClickAction()
            waitUntil(timeoutMillis = 10_000) { onAllNodes(open).fetchSemanticsNodes().isNotEmpty() }
            onNode(open).performClick()
            waitForIdle()
            val caption = viewer.request!!.images.single { it.artifactId == picture }.caption!!
            assertEquals(who, caption.substringBefore(","), caption)
        }
    }

    @Test
    fun theViewerSaysYouForTheReadersOwnPicture() = viewerSays("mine", "You")

    @Test
    fun theViewerNamesAnotherPerson() = viewerSays("ainas", "Aina")

    @Test
    fun theViewerNamesABot() = viewerSays("bots", "Finance")

    @Test
    fun theViewerSaysMemberForAPersonWithoutAName() = viewerSays("nameless", "Member")

    /** The pinned list of a phone: someone else is never "You", also without a name. */
    @Test
    fun aPinOfAPersonWithoutANameIsNotYours() {
        val chat = FakeChat(listOf(by("a1", 1, "aina", "Hi everyone!", name = " "), by("m1", 2, "me", "Welcome!", name = " ")), threadExtra = members, pins = """[{"messageId":"a1","text":"The first pin"},{"messageId":"m1","text":"The second pin"}]""")
        chat.answers["/api/app/me"] = me
        group(chat, Nadi2FormFactor.TOUCH) { store ->
            waitUntil(timeoutMillis = 5_000) { store.state.value.userId == "me" && onAllNodesWithContentDescription("Pinned messages").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("Pinned messages").performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("The first pin", substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(1, onAllNodesWithText("Member, ", substring = true).fetchSemanticsNodes().size)
            assertEquals(1, onAllNodesWithText("You, ", substring = true).fetchSemanticsNodes().size)
        }
    }

    /** While messages are selected each is one line to a screen reader, which starts with the name. */
    @Test
    fun selectingSaysWhoWroteEach() {
        val chat = FakeChat(listOf(by("a1", 1, "aina", "Hi everyone!"), bot("f1", 2, "Ask me about budgets"), by("m1", 3, "me", "Welcome!")), threadExtra = members)
        chat.answers["/api/app/me"] = me
        group(chat, Nadi2FormFactor.TOUCH) {
            await("Aina")
            onNodeWithText("Hi everyone!").performTouchInput { longClick() }
            await("Select messages")
            onNodeWithText("Select messages").performClick()
            await("1 selected")
            for (said in listOf("Aina, Hi everyone!", "Finance, Ask me about budgets", "Welcome!")) assertEquals(1, onAllNodesWithContentDescription(said).fetchSemanticsNodes().size, said)
        }
    }

    @Test
    fun messagesMoveOnceTheReaderIsKnown() {
        val chat = FakeChat(listOf(by("a1", 1, "aina", "Hi everyone!"), by("m1", 2, "me", "Welcome!")), threadExtra = members)
        val known = CompletableDeferred<Unit>()
        chat.answering["/api/app/me"] = { known.await(); me }
        group(chat, Nadi2FormFactor.DESKTOP) {
            await("Welcome!")
            val own = at("Welcome!")
            assertEquals(own.right, at("Hi everyone!").right)
            onAllNodesWithText("Aina").fetchSemanticsNodes().let { assertEquals(0, it.size) }
            known.complete(Unit)
            await("Aina")
            assertTrue(at("Hi everyone!").right < own.left)
            assertEquals(own.right, at("Welcome!").right)
        }
    }

    /** Sent, taken by the server and given back as a copy with an author: it is on the right all the time. */
    @Test
    fun oneJustSentStaysOnTheRight() {
        val chat = FakeChat(listOf(by("a1", 1, "aina", "Hi everyone!")), threadExtra = members)
        chat.answers["/api/app/me"] = me
        chat.holdSends()
        group(chat, Nadi2FormFactor.DESKTOP) { store ->
            await("Aina")
            onNode(hasSetTextAction()).performTextInput("Welcome!")
            onNodeWithContentDescription("Send").performClick()
            waitUntil(timeoutMillis = 5_000) { store.state.value.messages.size == 2 }
            waitForIdle()
            val middle = onRoot().getUnclippedBoundsInRoot().right / 2
            assertTrue(at("Welcome!").left > middle, "being sent")
            val right = at("Welcome!").right
            chat.releaseSends()
            waitUntil(timeoutMillis = 5_000) { !store.state.value.messages.last().beingSent }
            waitForIdle()
            assertEquals(right, at("Welcome!").right, "taken")
            chat.event(21, "thread.message.created", """{"seq":21,"role":"user","messageId":"m9","author":{"id":"me","name":"A"},"blocks":[{"kind":"text","text":"Welcome!"}]}""")
            waitUntil(timeoutMillis = 5_000) { store.state.value.messages.any { it.id == "m9" } }
            waitForIdle()
            assertEquals(right, at("Welcome!").right, "saved")
        }
    }

    /** The photo is beside the reply as it is written at the end of a run, and saving it moves nothing. */
    @Test
    fun savingAReplyMovesNeitherItNorThePhoto() {
        for (form in Nadi2FormFactor.entries) {
            val chat = FakeChat(listOf(by("a1", 1, "aina", "How much is left?"), bot("f1", 2, "I looked at last month")), threadExtra = members)
            chat.answers["/api/app/me"] = me
            group(chat, form) { store ->
                await("Aina")
                val before = photos()
                assertEquals(2, before.size, "$form")
                val words = "There is room for two more trips. ".repeat(8).trim()
                chat.event(10, "run.started", "{}")
                chat.event(11, "thread.progress", """{"delta":"$words","streaming":true}""")
                await(words)
                fun places() = photos() + listOf("How much is left?", "Finance", "I looked at last month", words).map { at(it) }
                val written = places()
                assertEquals(2, photos().size, "$form: it moved down")
                assertTrue(photos().last().bottom > at(words).bottom && photos().last().top > at("I looked at last month").bottom, "$form")
                chat.event(12, "thread.message.created", """{"role":"bot","messageId":"f2","blocks":[{"kind":"text","text":"$words"}]}""")
                waitUntil(timeoutMillis = 5_000) { store.state.value.messages.size == 3 }
                waitForIdle()
                assertEquals(written, places(), "$form")
                chat.event(13, "run.completed", "{}")
                waitUntil(timeoutMillis = 5_000) { store.state.value.runs.isEmpty() }
                waitForIdle()
                assertEquals(written, places(), "$form")
            }
        }
    }
}

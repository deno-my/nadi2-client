package com.nadi2.client.ui

import androidx.compose.foundation.text.input.selectAll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.height
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.MentionApp
import com.nadi2.client.ui.bots.BotColor
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.quotes.Passage
import com.nadi2.client.ui.quotes.citeInto
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.contrastRatio
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.jsonPrimitive

/** Naming a bot with `@` in the message box, and its name in the message sent. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class BotMentionsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val nadi = ChatMember(FakeChat.BOT, "Nadi", "#2A92FE")
    private val planner = ChatMember("p", "Travel planner", "#A97EFE")
    private val writer = ChatMember("w1", "Writer", "#A27952")
    private val twin = ChatMember("w2", "Writer", "#00C972")
    private val bots = listOf(nadi, planner, writer)
    private val offers = ComposerOffers(apps = listOf(MentionApp("o", "Outlook", connected = true, connectionId = "c-1"), MentionApp("t", "Travel desk", connected = false)))
    private val opened = mutableListOf<String>()

    private val locale = Locale.getDefault()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun stop() {
        scope.cancel()
        Locale.setDefault(locale)
        Dispatchers.resetMain()
    }

    private fun chat(
        fake: FakeChat = FakeChat(),
        known: List<ChatMember> = bots,
        header: ChatHeader = row.header(),
        form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP,
        dark: Boolean = false,
        block: ComposeUiTest.(ChatDraft) -> Unit,
    ) = runComposeUiTest {
        val draft = ChatDraft()
        val store = fake.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = dark, formFactor = form) {
                ChatScreen(store, header, wide = form == Nadi2FormFactor.DESKTOP, onBack = {}, draft = draft, offers = offers, knownBots = known, onOpenBot = { opened += it })
            }
        }
        block(draft)
    }

    private fun ComposeUiTest.type(text: String) = onNode(hasSetTextAction()).performTextInput(text)

    private fun ComposeUiTest.press(key: Key) = onNode(hasSetTextAction()).performKeyInput { pressKey(key) }

    private val inMenu = hasAnyAncestor(hasTestTag(COMPOSER_PICKER_TAG))

    /** The names in the menu, from the top. */
    private fun ComposeUiTest.listed(vararg names: String): List<String> =
        names.flatMap { name -> onAllNodes(hasText(name) and inMenu).fetchSemanticsNodes().map { name to it.positionInRoot.y } }.sortedBy { it.second }.map { it.first }

    private fun ComposeUiTest.sent(fake: FakeChat, count: Int = 1) = waitUntil(timeoutMillis = 10_000) { fake.sent.size >= count }

    private fun FakeChat.mentions(at: Int = 0) = sent[at]["mentions"]?.toString()

    private fun FakeChat.text(at: Int = 0) = sent[at].getValue("text").jsonPrimitive.content

    @Test
    fun theBotsOfTheSpaceComeFirstThisOneTooAndThenTheApps() = chat {
        type("@")
        assertEquals(listOf("Nadi", "Travel planner", "Writer", "Outlook", "Travel desk"), listed("Outlook", "Travel desk", "Writer", "Travel planner", "Nadi"))
        assertEquals(3, onAllNodes(hasText("Bot") and inMenu).fetchSemanticsNodes().size)
    }

    @Test
    fun aBotsRowIsAsHighAsAnApps() {
        for (form in Nadi2FormFactor.entries) chat(form = form) {
            type("@")
            val app = onNode(hasText("Outlook") and inMenu).getBoundsInRoot()
            onNode(hasText("Writer") and inMenu).assertHeightIsEqualTo(app.height)
        }
    }

    @Test
    fun typingFiltersBotsAndAppsAndTheKeysPick() {
        val fake = FakeChat()
        chat(fake) { draft ->
            type("Ask @trav")
            assertEquals(listOf("Travel planner", "Travel desk"), listed("Nadi", "Writer", "Outlook", "Travel desk", "Travel planner"))
            press(Key.DirectionDown)
            onNode(hasText("Travel desk") and inMenu).assertIsSelected()
            press(Key.DirectionUp)
            press(Key.Tab)
            assertEquals("Ask @Travel planner ", draft.text.text.toString())
            onNodeWithTag(COMPOSER_PICKER_TAG).assertDoesNotExist()
            type("for a plan")
            press(Key.Enter)
            sent(fake)
            assertEquals("Ask @Travel planner for a plan", fake.text())
            assertEquals("""[{"kind":"bot","id":"p"}]""", fake.mentions())
            assertEquals(emptyList(), draft.bots.tags)
        }
    }

    @Test
    fun escapeClosesTheMenuAndANameOnlyTypedTagsNobody() {
        val fake = FakeChat()
        chat(fake) {
            type("@Wri")
            press(Key.Escape)
            onNodeWithTag(COMPOSER_PICKER_TAG).assertDoesNotExist()
            type("ter hello")
            press(Key.Enter)
            sent(fake)
            assertEquals("@Writer hello", fake.text())
            assertNull(fake.mentions())
        }
    }

    @Test
    fun ofTwoBotsWithOneNameThePickedOneIsSent() {
        val fake = FakeChat()
        chat(fake, known = bots + twin) { draft ->
            type("@wri")
            press(Key.DirectionDown)
            press(Key.Enter)
            assertEquals("@Writer ", draft.text.text.toString())
            press(Key.Enter)
            sent(fake)
            assertEquals("""[{"kind":"bot","id":"w2"}]""", fake.mentions())
        }
    }

    @Test
    fun aBotAndAnAppAreBothSentAndOnlyTheBotsNameStays() {
        val fake = FakeChat()
        chat(fake) {
            type("@out")
            press(Key.Enter)
            type("@wri")
            onNode(hasText("Writer") and inMenu).performClick()
            type("any mail?")
            press(Key.Enter)
            sent(fake)
            assertEquals("@Writer any mail?", fake.text())
            assertEquals("""[{"kind":"connector","id":"c-1"},{"kind":"bot","id":"w1"}]""", fake.mentions())
        }
    }

    @Test
    fun deletingTheNameUntagsTheBot() {
        val fake = FakeChat()
        chat(fake) { draft ->
            type("@wri")
            press(Key.Enter)
            assertEquals(listOf("w1"), draft.bots.tags.map { it.bot.botId })
            press(Key.Backspace)
            press(Key.Backspace)
            waitForIdle()
            assertEquals("@Write", draft.text.text.toString())
            assertEquals(emptyList(), draft.bots.tags)
            draft.text.edit { selectAll() }
            type("Hello")
            press(Key.Enter)
            sent(fake)
            assertNull(fake.mentions())
        }
    }

    /** The colour each of [picked]'s names has in the message box, and the box's own colour, as drawn. */
    private fun namesInTheBox(picked: List<ChatMember>, form: Nadi2FormFactor, dark: Boolean): Pair<List<Color>, Color> {
        var drawn = emptyList<Color>() to Color.Unspecified
        chat(known = picked, form = form, dark = dark) { draft ->
            for (bot in picked) {
                type("@${bot.name}")
                onNode(hasText(bot.name) and inMenu).performClick()
            }
            waitForIdle()
            assertEquals(picked, draft.bots.tags.map { it.bot })
            val box = onNode(hasSetTextAction())
            val layouts = mutableListOf<TextLayoutResult>()
            box.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val spans = layouts.single().layoutInput.text.spanStyles
            val colors = draft.bots.tags.map { tag -> spans.single { it.start == tag.start && it.end == tag.end }.item.color }
            drawn = colors to box.captureToImage().toPixelMap()[0, 0]
        }
        return drawn
    }

    /** One bot of each colour, of some from before, and of some a person could pick. */
    private val ofEveryColour = (BotColor.entries.map { it.hex } + listOf("#FFFFFF", "#A97EFE", "#FF3E51", "#94A3B8", "#1B2A6B", "#101014", "#FFFF00")).mapIndexed { i, hex -> ChatMember("c$i", "Bot${'a' + i}", hex) }

    @Test
    fun aNameInEveryBotsColourIsEasyToReadInTheBox() {
        for (form in Nadi2FormFactor.entries) for (dark in listOf(true, false)) {
            val (names, box) = namesInTheBox(ofEveryColour, form, dark)
            assertEquals((if (dark) DarkColors else LightColors).composerFill, box)
            val faint = ofEveryColour.zip(names).filter { (_, name) -> contrastRatio(name, box) < 4.5 }
            assertEquals(emptyList(), faint.map { (bot, name) -> "$form ${bot.color} ${contrastRatio(name, box)}" })
        }
    }

    @Test
    fun aBotsColourThatReadsAsItIsStays() {
        fun own(bot: ChatMember) = botLook(bot.color, bot.botId).color
        for (dark in listOf(true, false)) {
            val (names, box) = namesInTheBox(ofEveryColour, Nadi2FormFactor.DESKTOP, dark)
            for ((bot, name) in ofEveryColour.zip(names)) if (contrastRatio(own(bot), box) >= 4.5) assertEquals(own(bot), name, bot.color)
        }
    }

    @Test
    fun textPutBeforeTheNameKeepsTheTag() = chat { draft ->
        type("@tra")
        press(Key.Enter)
        onNode(hasSetTextAction()).performTextInputSelection(TextRange(0))
        type("Ask ")
        waitForIdle()
        assertEquals("Ask @Travel planner ", draft.text.text.toString())
        assertEquals(listOf(4 to 19), draft.bots.tags.map { it.start to it.end })
    }

    @Test
    fun aMessageThatWasNotSentKeepsItsTagWhenSentAgain() {
        val fake = FakeChat().apply { sends = false }
        chat(fake) {
            type("@wri")
            press(Key.Enter)
            type("hello")
            press(Key.Enter)
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Not sent", substring = true).fetchSemanticsNodes().isNotEmpty() }
            fake.sends = true
            val tried = fake.sent.size
            onAllNodesWithText("Not sent", substring = true)[0].performClick()
            sent(fake, tried + 1)
            for (i in fake.sent.indices) assertEquals("@Writer hello" to """[{"kind":"bot","id":"w1"}]""", fake.text(i) to fake.mentions(i))
        }
    }

    @Test
    fun theTagIsStillThereWhenTheChatIsOpenedAgain() = runComposeUiTest {
        val fake = FakeChat()
        val draft = ChatDraft()
        val store = fake.store(scope).also { it.start() }
        var visit by mutableStateOf(1)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                key(visit) { if (visit != 2) ChatScreen(store, row.header(), wide = true, onBack = {}, draft = draft, knownBots = bots + twin) }
            }
        }
        type("@wri")
        press(Key.DirectionDown)
        press(Key.Enter)
        visit = 2
        waitForIdle()
        visit = 3
        type("hello")
        press(Key.Enter)
        sent(fake)
        assertEquals("""[{"kind":"bot","id":"w2"}]""", fake.mentions())
    }

    @Test
    fun aBotNamedInACommentOnAQuoteIsSentAndTheCommentStaysAsWritten() {
        val fake = FakeChat(listOf(FakeChat.message("m1", 1, "bot", "Leave at eight")))
        chat(fake) { draft ->
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Leave at eight").fetchSemanticsNodes().isNotEmpty() }
            runOnIdle { assertTrue(citeInto(draft.text, draft.cites, Passage("Leave at eight", "m1"))) }
            type("too early? @wri")
            press(Key.Enter)
            press(Key.Enter)
            sent(fake)
            assertEquals("""[{"kind":"bot","id":"w1"}]""", fake.mentions())
            assertTrue(""""comment":"too early? @Writer"""" in fake.sent[0]["replyQuotes"].toString())
        }
    }

    @Test
    fun aSentNameOpensItsBot() {
        for (form in Nadi2FormFactor.entries) {
            opened.clear()
            chat(FakeChat(listOf(FakeChat.message("m1", 1, "user", "Ask @Travel planner about it, not `@Writer`"))), form = form) {
                waitUntil(timeoutMillis = 10_000) { shows("@Travel planner") }
                onNodeWithContentDescription("@Travel planner").performClick()
                assertEquals(listOf("p"), opened)
                onNodeWithContentDescription("@Writer").assertDoesNotExist()
                // The message itself is as it was written.
                onNodeWithText("Ask @Travel planner about it, not `@Writer`").assertExists()
            }
        }
    }

    @Test
    fun aSentNameTwoBotsShareIsOnlyText() = chat(FakeChat(listOf(FakeChat.message("m1", 1, "user", "Ask @Writer or @Travel planner"))), known = bots + twin) {
        waitUntil(timeoutMillis = 10_000) { shows("@Travel planner") }
        onNodeWithContentDescription("@Writer").assertDoesNotExist()
    }

    private val trip = ChatHeader(title = "Trip", botColor = null, group = true, members = listOf(writer, planner), avatar = {})

    @Test
    fun aGroupListsEveryoneAndThenOnlyItsOwnBots() = chat(header = trip) {
        type("@")
        assertEquals(listOf("Everyone", "Writer", "Travel planner", "Outlook", "Travel desk"), listed("Nadi", "Writer", "Travel planner", "Everyone", "Outlook", "Travel desk"))
        onNode(hasText("All 2 bots") and inMenu).assertExists()
        type("n")
        assertEquals(listOf("Travel planner"), listed("Nadi", "Writer", "Travel planner").distinct())
    }

    @Test
    fun aBotsOwnChatHasNoRowForEveryone() = chat {
        type("@")
        assertEquals(emptyList(), listed("Everyone"))
        type("everyone")
        onNodeWithTag(COMPOSER_PICKER_TAG).assertDoesNotExist()
    }

    /** The server finds the word in the text, in English whatever the app's language is, and has no mention of its own for it. */
    @Test
    fun pickingEveryoneSendsTheWordTheServerReadsAsAllBots() {
        for ((language, label) in listOf("en" to "Everyone", "ms" to "Semua")) {
            Locale.setDefault(Locale.forLanguageTag(language))
            val fake = FakeChat()
            chat(fake, header = trip) { draft ->
                type("@${label.take(2)}")
                assertEquals(listOf(label), listed(label))
                press(Key.Enter)
                assertEquals("@everyone ", draft.text.text.toString())
                onNodeWithTag(COMPOSER_PICKER_TAG).assertDoesNotExist()
                type("when do we leave?")
                press(Key.Enter)
                sent(fake)
                assertEquals("@everyone when do we leave?", fake.text())
                assertEquals(null, fake.mentions()?.takeIf { it != "[]" })
            }
        }
    }

    @Test
    fun everyoneTypedInFullIsDoneAndGoesWithReturn() {
        val fake = FakeChat()
        chat(fake, header = trip) {
            type("@everyone")
            onNodeWithTag(COMPOSER_PICKER_TAG).assertDoesNotExist()
            press(Key.Enter)
            sent(fake)
            assertEquals("@everyone", fake.text())
        }
    }

    /** "all" wakes them too, but only the whole word: the start of a bot's name must not light the row over that bot. */
    @Test
    fun theOtherWordForEveryoneIsFoundOnlyInFull() {
        val aina = ChatMember("a1", "Aina", "#2A92FE")
        chat(header = trip.copy(members = listOf(aina, writer))) {
            type("@a")
            assertEquals(listOf("Aina"), listed("Everyone", "Aina"))
            type("ll")
            assertEquals(listOf("Everyone"), listed("Everyone", "Aina"))
        }
        chat(header = trip.copy(members = listOf(ChatMember("a2", "All", "#2A92FE"), writer))) {
            type("@all")
            assertEquals(listOf("All"), listed("Everyone", "All"))
        }
    }

    @Test
    fun everyoneIsColouredInTheBoxAsAPickedNameIs() {
        for (dark in listOf(false, true)) for (group in listOf(true, false)) chat(header = if (group) trip else row.header(), dark = dark) {
            type("@everyone")
            waitForIdle()
            val link = (if (dark) DarkColors else DesktopLightColors).link
            val pixels = onNode(hasSetTextAction()).captureToImage().toPixelMap()
            val blue = (0 until pixels.height).sumOf { y -> (0 until pixels.width).count { x -> pixels[x, y] == link } }
            assertEquals(group, blue > 10, "dark $dark: $blue pixels")
        }
    }

    @Test
    fun theBotsOfAnotherSpaceAndArchivedOnesAreNotListed() {
        val home = FakeHome()
        val here = FakeHome.spaces(bots = listOf(FakeHome.bot("a", "Writer"), FakeHome.bot("b", "Researcher")))
        val other = """,{"id":"work","name":"Work","isDefault":false,"hasContent":true,"hasGuests":false,"groups":[],"externalConversations":[],"botSections":[],"bots":[${FakeHome.bot("c", "Stranger").replace("\"spaceId\":\"home\"", "\"spaceId\":\"work\"")}]}]}"""
        home.answer("/spaces", here.removeSuffix("]}") + other)
        home.answer("/bots/archived", "[${FakeHome.bot("d", "Retired")}]")
        home.open(Nadi2FormFactor.DESKTOP) {
            onNodeWithContentDescription("Message Writer").performTextInput("@")
            waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("Researcher") and inMenu).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(listOf("Writer", "Researcher"), listed("Writer", "Researcher", "Stranger", "Retired").sortedDescending())
        }
    }

    @Test
    fun theAppsAreThoseConnectedInTheChatsOwnSpace() {
        fun accounts(id: String, name: String) =
            """{"accounts":[{"id":"$id","appId":"outlook","name":"$name","status":"connected","allBots":true,"botIds":[],"kind":"microsoft"}]}"""
        val fake = FakeHome()
        fake.answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        // What the server says when no space is named: the apps of the first one.
        fake.answer("/apps/accounts", accounts("c-first", "First mail"))
        fake.answer("home:/apps/accounts", accounts("c-here", "Mail here"))
        for (form in Nadi2FormFactor.entries) fake.open(form) {
            onNodeWithContentDescription("Message Writer").performTextInput("@mail")
            waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("mail", substring = true, ignoreCase = true) and inMenu).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(listOf("Mail here"), listed("Mail here", "First mail"))
        }
    }
}

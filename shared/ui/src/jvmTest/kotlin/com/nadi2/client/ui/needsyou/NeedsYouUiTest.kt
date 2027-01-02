package com.nadi2.client.ui.needsyou

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.spaces.chooseSpace
import com.nadi2.client.ui.spaces.saidOfEachSpace
import com.nadi2.client.ui.spaces.saidOfSpaces
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.util.Locale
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

/** What waits for the person, in every place that says so: the list, the page, the open chat and the dots. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class, InternalComposeUiApi::class)
class NeedsYouUiTest {
    @BeforeTest
    fun mainThread() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun noMainThread() = Dispatchers.resetMain()

    private val email = """{"kind":"ask","text":"Allow Gmail send email?","status":"pending","approvalEffectId":"e","detail":"To: aina@example.com","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]}"""
    private val question = """{"kind":"ask","text":"Which hotel first?","status":"pending","actions":[{"id":"x","label":"Areca"},{"id":"y","label":"Seven"}]}"""
    private val secret = """{"kind":"ask","text":"Password for the hotel","input":"secret","purpose":"password","status":"pending"}"""

    private class Card(val id: String, val seq: Int, val block: String, val bot: String = "a", val botName: String = "Writer", val status: String = "waiting_input", val user: String = "me") {
        val message get() = """{"id":"$id","threadId":"t","seq":$seq,"role":"bot","botId":"$bot","runId":"r-$id","createdAt":"2026-12-24T01:0$seq:00.000Z","blocks":[$block]}"""
        val run get() = """{"id":"r-$id","userId":"$user","botId":"$bot","threadId":"t","taskId":"k","status":"$status","trigger":"user","createdAt":"2026-12-24T01:00:00.000Z"}"""
        val item get() = """{"kind":"question","messageId":"$id","threadId":"t","runId":"r-$id","botId":"$bot","botName":"$botName","groupId":null,"groupName":null,"sideThreadId":null,"externalConversationId":null,"waitingSince":"2026-12-24T01:0$seq:00.000Z","message":$message}"""
    }

    private fun FakeHome.list(vararg cards: Card, space: String = "home") = answer("$space:/waiting-cards", """{"cards":[${cards.joinToString(",") { it.item }}],"total":${cards.size}}""")

    /** The chat of bot "a": [older] is not loaded at first, and enough comes after the [cards] to push them out of view. */
    private fun FakeHome.chat(vararg cards: Card, older: Card? = null, after: Int = 30) {
        val lines = (0 until after).map { FakeHome.message("n$it", 0, if (it % 2 == 0) "bot" else "user", """{"kind":"text","text":"Line number $it"}""").replace("\"seq\":0", "\"seq\":${it + 20}").replace("T01:10:00", "T02:${10 + it}:00") }
        val runs = (cards.toList() + listOfNotNull(older)).joinToString(",") { it.run }
        answer("/thread", """{"threadId":"t","botId":"a","userId":"me","cursor":5,"olderCursor":${if (older == null) "null" else "5"},"messages":[${(cards.map { it.message } + lines).joinToString(",")}],"activeRuns":[$runs]}""")
        if (older != null) answer("/thread/messages", """{"threadId":"t","messages":[${older.message}],"olderCursor":null}""")
        answer("/thread/answer", """{"ok":true}""")
    }

    private fun home(without: Set<ServerRoute> = emptySet(), waiting: Boolean = true, unread: Boolean = false, name: String = "Writer") = FakeHome(without).apply {
        val writer = FakeHome.bot("a", name).let { if (waiting) it.replace("\"idle\"", "\"waiting_input\"") else it }.let { if (unread) it.replace("\"unread\":false", "\"unread\":true") else it }
        answer("/spaces", FakeHome.spaces(listOf(writer, FakeHome.bot("b", "Researcher"))))
        answer("/thread/answer", """{"ok":true}""")
        answer("/me", """{"ticketBoardEnabled":false,"userId":"me","email":"a@example.test","name":"Aina","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}""")
    }

    private fun ComposeUiTest.dots() = onAllNodesWithTag(NEEDS_YOU_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun ComposeUiTest.rings() = onAllNodesWithTag(NEEDS_YOU_RING_TAG, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun ComposeUiTest.has(text: String) = onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = waitUntil(what, 10_000) { check() }
    private fun ComposeUiTest.seen(text: String) = runCatching { onNodeWithText(text).assertIsDisplayed() }.isSuccess
    private fun ComposeUiTest.press(name: String) = onAllNodes(hasContentDescription(name)).onFirst().performClick()

    @Test
    fun theButtonCountsAndThePageAnswers() {
        val first = Card("c1", 1, email)
        val second = Card("c2", 2, question, bot = "b", botName = "Researcher")
        val third = Card("c3", 3, secret)
        val server = home().apply { list(second.let { first }, second, third) }
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Needs you, 3 cards")
            assertEquals(1, dots())
            press("Needs you, 3 cards")
            waitFor("Allow once")
            assertTrue(has("To: aina@example.com"), "a permission shows all it covers")
            val tops = listOf("Allow once", "Which hotel first?", "Password for the hotel").map { onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
            assertEquals(tops.sorted(), tops, "the oldest is first")
            assertTrue(shows("You can only answer this in the chat."))
            assertFalse(has("Or type"), "there is no message box here")

            server.list(second, third)
            onNodeWithText("Allow once").performClick()
            waitFor("Answered just now")
            waitFor("Needs you, 2 cards")
            assertTrue(""""answer":"allow"""" in server.sentTo("/thread/answer").single())
            waitGone("Answered just now")

            server.list(third)
            onNodeWithText("Seven").performClick()
            waitFor("Needs you, 1 card")
            assertTrue(""""botId":"b"""" in server.sentTo("/thread/answer").last())
        }
    }

    private val typed = """{"kind":"ask","text":"What name is it under?","status":"pending"}"""

    /** Every kind of question there is, by its words. */
    private val questions = mapOf(
        "Which hotel first?" to question,
        "Which days?" to """{"kind":"ask","text":"Which days?","status":"pending","multiSelect":true,"actions":[{"id":"x","label":"Friday"},{"id":"y","label":"Saturday"}]}""",
        "What name is it under?" to typed,
    )

    private fun ComposeUiTest.closes() = onAllNodes(hasContentDescription("Dismiss")).fetchSemanticsNodes()

    @Test
    fun everyOpenQuestionIsClosedInItsChatAndOnThePage() {
        for ((words, block) in questions) for (form in Nadi2FormFactor.entries) for (onPage in listOf(false, true)) {
            val card = Card("c1", 1, block)
            val server = home().apply { chat(card, after = 0); list(card) }
            server.open(form, chat = if (onPage) null else "a", shown = if (onPage) "Writer" else words) {
                if (onPage) {
                    waitFor("Needs you, 1 card")
                    press("Needs you, 1 card")
                }
                until("the X of $words") { closes().size == 1 }
                val size = if (form == Nadi2FormFactor.DESKTOP) 28f else 44f
                closes().single().boundsInRoot.let { assertEquals(size to size, it.width to it.height) }
                if (onPage) assertEquals(block == typed, shows("Open in chat") && shows("You can only answer this in the chat."), "the way to the chat stays")
                server.list()
                press("Dismiss")
                until("it was sent") { server.sentTo("/thread/answer").isNotEmpty() }
                waitForIdle()
                val sent = server.sentTo("/thread/answer").single()
                assertTrue(""""answer":"","dismiss":true""" in sent, sent)
            }
        }
    }

    @Test
    fun aQuestionClosedOnThePageSaysDismissedAndGoes() {
        val before = Locale.getDefault()
        val languages = listOf(
            listOf("en", "Needs you, 2 cards", "Needs you, 1 card", "Dismiss", "Dismissed", "Answered just now"),
            listOf("ms", "Perlukan anda, 2 kad", "Perlukan anda, 1 kad", "Tutup", "Ditutup", "Baru sahaja dijawab"),
        )
        try {
            for ((language, two, one, close, closed, answered) in languages.map { Said(it) }) for (block in questions.values) {
                Locale.setDefault(Locale.forLanguageTag(language))
                val other = Card("c2", 2, email)
                val server = home().apply { list(Card("c1", 1, block), other) }
                server.open(Nadi2FormFactor.DESKTOP, chat = null) {
                    waitFor(two)
                    press(two)
                    until("the X") { onAllNodes(hasContentDescription(close)).fetchSemanticsNodes().size == 1 }
                    server.list(other)
                    press(close)
                    waitFor(one)
                    // Over the card, and on it.
                    until("both say so") { onAllNodesWithText(closed).fetchSemanticsNodes().size == 2 }
                    assertFalse(shows(answered))
                    waitGone(closed)
                    assertFalse(questions.keys.any { shows(it) })
                    assertTrue(shows(one))
                }
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    private data class Said(val language: String, val two: String, val one: String, val close: String, val closed: String, val answered: String) {
        constructor(words: List<String>) : this(words[0], words[1], words[2], words[3], words[4], words[5])
    }

    @Test
    fun aCloseThatFailedLeavesTheCard() {
        for (block in questions.values) for (offline in listOf(false, true)) {
            val card = Card("c1", 1, block)
            val server = home().apply { list(card); answer("/thread/answer", """{"code":"CONFLICT","status":409,"message":"Conflict"}""", 409) }
            server.open(Nadi2FormFactor.DESKTOP, chat = null) {
                waitFor("Needs you, 1 card")
                press("Needs you, 1 card")
                until("the X") { closes().size == 1 }
                if (offline) server.up = false
                press("Dismiss")
                waitFor(if (offline) "Not sent. Check your connection and try again." else "This can no longer be answered.")
                until("it can be pressed again") { closes().size == 1 }
                assertTrue(shows("Needs you, 1 card"))
                assertFalse(shows("Dismissed"))
            }
        }
    }

    @Test
    fun aCloseTheServerRefusesInTheChatSaysSoAndTheQuestionCanStillBeAnswered() {
        for ((words, block) in questions) for (form in Nadi2FormFactor.entries) {
            val card = Card("c1", 1, block)
            val server = home().apply { chat(card, after = 0); list(card); answer("/thread/answer", """{"code":"CONFLICT","status":409,"message":"Conflict"}""", 409) }
            server.open(form, chat = "a", shown = words) {
                until("the X of $words") { closes().size == 1 }
                press("Dismiss")
                waitFor("This can no longer be answered.")
                until("it can be pressed again") { closes().size == 1 }
                waitForIdle()
                assertTrue(shows(words))
                assertFalse(shows("Sending") || shows("Dismissed"))

                server.answer("/thread/answer", """{"ok":true}""")
                if (words == "Which hotel first?") {
                    onNodeWithText("Seven").performClick()
                    until("the answer was sent") { server.sentTo("/thread/answer").size == 2 }
                    assertTrue(""""answer":"y"""" in server.sentTo("/thread/answer").last())
                } else {
                    press("Dismiss")
                    until("the close was sent again") { server.sentTo("/thread/answer").size == 2 }
                    assertTrue(""""dismiss":true""" in server.sentTo("/thread/answer").last())
                }
                waitGone("This can no longer be answered.")
            }
        }
    }

    @Test
    fun noOtherCardHasTheX() {
        val permission = email.dropLast(1)
        val others = listOf(
            "Allow Gmail send email?" to email,
            "Update instructions" to """$permission,"instructionUpdate":{"botId":"a","before":"Old","after":"New","reason":""}}""",
            "Hello there" to """$permission,"outgoingDraft":{"source":"Gmail","values":{"kind":"email","to":"t@example.com","subject":"Hi","body":"Hello there"},"keys":{"to":"to","body":"body"}}}""",
            "Password for the hotel" to secret,
            "Which repository?" to """{"kind":"tool_question","question":{"source":"GitHub","message":"Which repository?","fields":[{"name":"repo","label":"Repository","type":"text","required":true}]},"status":"pending"}""",
        )
        for ((words, block) in others) for (onPage in listOf(false, true)) {
            // The reply goes on while a tool's form waits.
            val card = Card("c1", 1, block, status = if ("tool_question" in block) "running" else "waiting_input")
            home().apply { chat(card, after = 0); list(card) }.open(Nadi2FormFactor.DESKTOP, chat = if (onPage) null else "a", shown = "Writer") {
                if (onPage) {
                    waitFor("Needs you, 1 card")
                    press("Needs you, 1 card")
                }
                until("$words shows, on the page: $onPage") { has(words) }
                waitForIdle()
                assertEquals(0, closes().size, words)
            }
        }
    }

    private fun ComposeUiTest.buttonIsOver(chat: String, count: String) {
        val button = onAllNodes(hasContentDescription(count))
        assertEquals(1, button.fetchSemanticsNodes().size, "it is there once")
        button.onFirst().assertIsDisplayed()
        val pinned = onNode(hasText(chat) and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
        assertTrue(button.onFirst().fetchSemanticsNode().boundsInRoot.bottom <= pinned.fetchSemanticsNode().boundsInRoot.top, "it is over the pinned chats")
    }

    /** A Mac's window, a narrow one, an iPhone and a wide window that is not a computer's. */
    private val windows = listOf(
        Nadi2FormFactor.DESKTOP to DpSize(1000.dp, 700.dp), Nadi2FormFactor.DESKTOP to DpSize(480.dp, 700.dp),
        Nadi2FormFactor.TOUCH to DpSize(390.dp, 700.dp), Nadi2FormFactor.TOUCH to DpSize(1000.dp, 700.dp),
    )

    @Test
    fun theButtonIsOverThePinnedChatsAlsoWhenItComesLater() {
        val card = Card("c1", 1, question)
        val pinned = FakeHome.bot("a", "Writer").replace("\"pinned\":false", "\"pinned\":true")
        val researcher = FakeHome.bot("b", "Researcher")
        for ((form, size) in windows) {
            val there = home().apply { answer("/spaces", FakeHome.spaces(listOf(pinned.replace("\"idle\"", "\"waiting_input\""), researcher))); list(card) }
            there.open(form, chat = null, size = size, touchSize = size) {
                waitFor("Needs you, 1 card")
                buttonIsOver("Writer", "Needs you, 1 card")
            }
            // Longer than the window: such a list keeps its place when something comes in over it.
            val later = home().apply { answer("/spaces", FakeHome.spaces(listOf(pinned, researcher) + (1..20).map { FakeHome.bot("more$it", "Helper $it") })); list() }
            later.open(form, chat = null, size = size, touchSize = size) {
                until("the first read") { "/waiting-cards" in later.asked }
                waitForIdle()
                assertFalse(has("Needs you"))
                later.list(card, Card("c2", 2, question, bot = "b", botName = "Researcher"))
                later.tell("runs")
                waitFor("Needs you, 2 cards")
                buttonIsOver("Writer", "Needs you, 2 cards")
            }
        }
    }

    @Test
    fun aRowSaysItUntilItIsAnsweredElsewhere() {
        val server = home(unread = true).apply { list(Card("c1", 1, question)) }
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Needs you, 1 card")
            assertFalse(shows("hi Writer"))
            assertTrue(shows("hi Researcher"))
            // Answered on another device.
            server.list()
            server.answer("/spaces", FakeHome.spaces(listOf(FakeHome.bot("a", "Writer"), FakeHome.bot("b", "Researcher"))))
            server.tell("runs")
            waitFor("hi Writer")
            waitGone("Needs you, 1 card")
            assertEquals(0, dots())
            assertFalse(shows("Needs you"))
        }
    }

    @Test
    fun theNoticeLeadsToEachCardAndGoesOn() {
        val cards = arrayOf(Card("c1", 1, email), Card("c2", 2, question))
        val server = home().apply { chat(*cards); list(*cards) }
        server.open(Nadi2FormFactor.DESKTOP, shown = "Line number 29") {
            until("the notice") { has("Needs you: Allow Gmail send email?") }
            assertTrue(shows("1 of 2"))
            assertFalse(seen("Allow once"))
            onNodeWithText("Needs you: Allow Gmail send email?").performClick()
            until("the card is in view") { seen("Allow once") }
            until("its ring") { rings() == 1 }
            until("the ring is brief") { rings() == 0 }

            onNodeWithText("Next").performClick()
            until("the second one") { has("Needs you: Which hotel first?") && shows("2 of 2") && seen("Areca") }
            onNodeWithText("Next").performClick()
            until("round to the first") { has("Needs you: Allow Gmail send email?") && shows("1 of 2") }

            // Answered: the notice goes on to the other one, and then leaves.
            server.chat(cards[1])
            server.list(cards[1])
            onNodeWithText("Allow once").performClick()
            until("the other one") { has("Needs you: Which hotel first?") && !shows("1 of 2") }
            server.chat()
            server.list()
            onNodeWithText("Areca").performClick()
            until("nothing waits") { !has("Needs you:") }
        }
    }

    @Test
    fun aCardOlderThanTheLoadedMessagesIsReached() {
        val old = Card("c1", 1, question)
        val server = home().apply { chat(older = old); list(old) }
        server.open(Nadi2FormFactor.DESKTOP, shown = "Line number 29") {
            until("the notice") { has("Needs you: Which hotel first?") }
            onNodeWithText("Needs you: Which hotel first?").performClick()
            until("the card") { seen("Areca") }
            assertFalse(shows("1 of 1"))
        }
    }

    @Test
    fun openInChatLeadsToTheCard() {
        val card = Card("c1", 1, secret)
        for (form in Nadi2FormFactor.entries) {
            val server = home().apply { chat(card); list(card) }
            server.open(form, chat = null) {
                waitFor("Needs you, 1 card")
                press("Needs you, 1 card")
                waitFor("Open in chat")
                onNodeWithText("Open in chat").performClick()
                until("the card in its chat") { rings() == 1 }
                if (form == Nadi2FormFactor.TOUCH) {
                    press("Back")
                    waitFor("You can only answer this in the chat.")
                    press("Back")
                    waitFor("hi Researcher")
                }
            }
        }
    }

    private fun typed(type: String, title: String, end: String = "") =
        """{"kind":"ask","text":"$title","input":"secret","purpose":"password","credential":{"name":"x","origin":"","auth":{"type":"$type"}}$end}"""

    private fun ComposeUiTest.type(label: String, text: String) = onNode(hasSetTextAction() and hasContentDescription(label)).performScrollTo().performTextInput(text)

    @Test
    fun aPaymentCardAndAContactWaitUntilTheirFormIsSent() {
        val kinds = listOf(
            Triple("card", "Card", listOf("Card number" to "4242 4242 4242 4242", "Expiry" to "08/30")),
            Triple("contact", "Contact", listOf("Full name" to "Aina Rahman")),
        )
        for ((type, label, fields) in kinds) for (form in Nadi2FormFactor.entries) {
            val asked = "Details for the hotel"
            val card = Card("c1", 1, typed(type, asked))
            val server = home().apply { answer("/vault", "[]"); chat(card, after = 0); list(card) }
            server.open(form, chat = null) {
                waitFor("Needs you, 1 card")
                if (form == Nadi2FormFactor.DESKTOP) assertEquals(1, dots())
                press("Needs you, 1 card")
                waitFor(asked)
                assertTrue(shows(label), "the page says what is asked for")
                onNodeWithText("Open in chat").performClick()
                until("the notice and the card") { has("Needs you: $asked") && seen("Continue") }
                onNodeWithText("Continue").performClick()
                waitFor(fields.first().first)
                for ((name, value) in fields) type(name, value)

                server.chat(Card("c1", 1, typed(type, asked, ""","status":"answered","answer":"" """)), after = 0)
                // A server names no run that is over.
                server.answer("/thread", server.answers.getValue("/thread")("").second.replace(Regex(""""activeRuns":\[.*]"""), """"activeRuns":[]"""))
                server.answer("/spaces", FakeHome.spaces(listOf(FakeHome.bot("a", "Writer"), FakeHome.bot("b", "Researcher"))))
                server.list()
                onNodeWithText("Save").performClick()
                waitGone(fields.first().first)
                until("nothing waits in the chat") { !has("Needs you:") }
                if (form == Nadi2FormFactor.TOUCH) {
                    press("Back")
                    until("nothing waits on the page") { !shows("Open in chat") }
                    press("Back")
                    waitFor("hi Researcher")
                }
                until("nothing waits in the list") { !has("Needs you") && dots() == 0 }
                assertEquals(1, server.sentTo("/thread/answer").size)
            }
        }
    }

    @Test
    fun aFormOpensForTheAskThatWaitsAmongSeveral() {
        val sent = typed("card", "Card for the hotel", ""","status":"answered","answer":"" """)
        for (form in Nadi2FormFactor.entries) {
            home().apply { chat(Card("c1", 1, "$sent,${typed("contact", "Guest for the hotel")},$email"), after = 0) }.open(form, shown = "Guest for the hotel") {
                until("the notice") { has("Needs you: Guest for the hotel") }
                waitFor("Answer the card above first")
                assertFalse(shows("Allow once") || shows("Always allow..."), "a permission after it waits its turn")
                onNodeWithText("Continue").performClick()
                waitFor("Full name")
                assertFalse(shows("Card number"))
            }
        }
    }

    @Test
    fun aCardOpenedFromThePageGetsItsRingWhileTheChatSlidesIn() {
        val card = Card("c1", 1, secret)
        val insets = object : PlatformWindowInsets {
            override val statusBars = PlatformInsets(getTop = { 60 })
            override val navigationBars = PlatformInsets(getBottom = { 34 })
        }
        for (after in listOf(1, 30)) for (form in Nadi2FormFactor.entries) {
            val server = home().apply { chat(card, after = after); list(card) }
            server.open(form, chat = null, still = false, around = { home -> CompositionLocalProvider(LocalPlatformWindowInsets provides insets) { home() } }) {
                waitFor("Needs you, 1 card")
                press("Needs you, 1 card")
                waitFor("Open in chat")
                onNodeWithText("Open in chat").performClick()
                until("the ring of the page's jump") { rings() == 1 }
                until("the ring is brief") { rings() == 0 }
                onNodeWithText("Needs you: Password for the hotel", substring = true).performClick()
                until("the ring of the notice's jump") { rings() == 1 }
            }
        }
    }

    @Test
    fun anotherSpaceLightsTheDotAndNothingElse() {
        val server = home(waiting = false).apply {
            val two = FakeHome.spaces(listOf(FakeHome.bot("a", "Writer"), FakeHome.bot("b", "Researcher"))).dropLast(2) +
                ""","""+"""{"id":"shop","name":"Shop","isDefault":false,"hasContent":true,"hasGuests":false,"groups":[],"externalConversations":[],"botSections":[],"bots":[${FakeHome.bot("s", "Seller").replace("\"home\"", "\"shop\"").replace("\"idle\"", "\"waiting_input\"")}]}]}"""
            answer("/spaces", two)
            list()
            list(Card("c9", 1, question, bot = "s", botName = "Seller"), space = "shop")
        }
        server.open(Nadi2FormFactor.DESKTOP) {
            until("the dot") { dots() == 1 }
            assertEquals("Home, opens the Spaces menu, another Space needs you", saidOfSpaces())
            assertEquals(listOf("Home", "Shop, needs you"), saidOfEachSpace())
            assertFalse(shows("Needs you, 1 card"), "the button is of the open Space")
            assertFalse(has("Needs you:"))
            chooseSpace("Shop, needs you")
            waitFor("Needs you, 1 card")
        }
        server.open(Nadi2FormFactor.TOUCH) {
            waitFor("Back, another chat needs you")
        }
    }

    @Test
    fun theOpenChatsOwnCardIsNotOnBack() {
        val card = Card("c1", 1, question)
        val server = home().apply { chat(card); list(card) }
        server.open(Nadi2FormFactor.TOUCH, shown = "Line number 29") {
            until("the notice") { has("Needs you: Which hotel first?") }
            assertTrue(shows("Back"))
            assertFalse(shows("Back, another chat needs you"))
            assertFalse(shows("Waiting for you"))
        }
    }

    @Test
    fun aCardForSomeoneElseIsNotTheirs() {
        val server = home(waiting = false).apply { chat(Card("c1", 1, question, user = "other"), after = 0); list() }
        server.open(Nadi2FormFactor.DESKTOP, shown = "Which hotel first?") {
            waitFor("Waiting for someone else to answer")
            assertFalse(has("Needs you"))
            assertEquals(0, dots())
        }
    }

    @Test
    fun anOlderServerStillHasTheRowTheDotAndTheNotice() {
        val card = Card("c1", 1, question)
        val server = home(without = setOf(ServerRoute.WAITING_CARDS)).apply { chat(card) }
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Needs you")
            assertEquals(1, dots())
            assertFalse(has("Needs you, "))
            onNodeWithText("Writer").performClick()
            until("the notice") { has("Needs you: Which hotel first?") }
        }
        assertTrue("/waiting-cards" !in server.asked)
        // One that has the route but cannot answer says nothing either.
        home().apply { answer("/waiting-cards", "", 500) }.open(Nadi2FormFactor.TOUCH, chat = null) {
            waitFor("Needs you")
            assertFalse(has("Needs you, "))
        }
    }

    @Test
    fun longNamesAndMalayFit() {
        val name = "Pembantu Percutian Keluarga Pulau Pinang yang Sangat Teliti"
        val card = Card("c1", 1, question, botName = name)
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("ms"))
        try { for (form in Nadi2FormFactor.entries) {
            val server = home(name = name).apply { list(card, Card("c2", 2, secret, botName = name)) }
            server.open(form, chat = null, shown = name) {
                waitFor("Perlukan anda, 2 kad")
                press("Perlukan anda, 2 kad")
                waitFor("Anda hanya boleh menjawabnya dalam chat.")
                val open = onAllNodesWithText("Buka dalam chat").fetchSemanticsNodes()
                assertEquals(2, open.size)
                assertTrue(open.all { it.boundsInRoot.width > 60 && it.boundsInRoot.right <= it.root!!.semanticsOwner.rootSemanticsNode.boundsInRoot.right })
            }
        } } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun aSecondAskOfAMessageHasNoAnswers() {
        val two = Card("c1", 1, "$question,$email")
        for (form in Nadi2FormFactor.entries) {
            val server = home().apply { chat(two, after = 0); list(two) }
            server.open(form, shown = "Which hotel first?") {
                until("the notice") { has("Needs you: Which hotel first?") }
                waitFor("Answer the card above first")
                assertTrue(has("To: aina@example.com"), "what it asks can still be read")
                assertFalse(shows("Allow once") || shows("Deny"))
                assertFalse(shows("1 of 2"))
                onNodeWithText("Areca").performClick()
                until("the answer") { server.sentTo("/thread/answer").isNotEmpty() }
                assertTrue(""""answer":"x"""" in server.sentTo("/thread/answer").single())
            }
        }
    }

    @Test
    fun aServerThatDoesNotKnowTheCallIsAskedOnceAndSaysNothing() {
        val card = Card("c1", 1, question)
        // The route is in the server's description, but it answers 404 as FakeHome does by default.
        val server = home().apply { chat(card) }
        server.open(Nadi2FormFactor.DESKTOP, shown = "Line number 29") {
            until("the notice") { has("Needs you: Which hotel first?") }
            waitForIdle()
            assertEquals(1, server.asked.count { it == "/waiting-cards" })
            repeat(3) {
                server.tell("runs")
                Thread.sleep(500)
                waitForIdle()
            }
            assertEquals(1, server.asked.count { it == "/waiting-cards" }, "news does not ask it again")
            assertTrue(shows("Needs you") && dots() == 1)
            assertFalse(has("Needs you, ") || has("Not found"))
        }
    }
}

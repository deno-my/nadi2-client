package com.nadi2.client.ui

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.settings.ChatChoices
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.workingLine
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.SENDING_TAG
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

@OptIn(ExperimentalTestApi::class)
class ChatScreenUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private val trip = listOf(
        FakeChat.message("m1", 1, "user", "Plan a day in Penang"),
        FakeChat.message("m2", 2, "bot", "Take the **early** ferry", "\"botId\":\"${FakeChat.BOT}\","),
    )

    /** The chat [show] opened last. */
    private lateinit var shown: ThreadStore

    private fun ComposeUiTest.show(chat: FakeChat, wide: Boolean = true, choices: ChatChoices = ChatChoices(), onResubscribe: (() -> Unit)? = null, readOnlyBanner: (@Composable () -> Unit)? = null) {
        val store = chat.store(scope).also { it.start() }
        shown = store
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (wide) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                CompositionLocalProvider(LocalChatChoices provides choices) {
                    ChatScreen(store, row.header(), wide = wide, onBack = {}, onResubscribe = onResubscribe, readOnlyBanner = readOnlyBanner)
                }
            }
        }
    }

    private fun ComposeUiTest.composer() = onNode(hasSetTextAction())

    @Test
    fun aLineShowsWhereTheNewMessagesStartUntilThePersonWrites() = runComposeUiTest {
        show(FakeChat(trip, unreadAfterSeq = 1))
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithContentDescription("New messages").fetchSemanticsNodes().isNotEmpty() }
        val line = onNodeWithContentDescription("New messages").fetchSemanticsNode().boundsInRoot
        assertTrue(top("Plan a day in Penang") < line.top && line.bottom <= top("Take the early ferry"))
        composer().performTextInput("Thanks")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithContentDescription("New messages").fetchSemanticsNodes().isEmpty() }
    }

    private fun ComposeUiTest.startWork(chat: FakeChat) {
        composer().performTextInput("Plan my day")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithContentDescription("Stop").assertExists() }.isSuccess }
    }

    @Test
    fun sendAndStopAreBothThereWhileTheBotWorks() = runComposeUiTest {
        val chat = FakeChat()
        show(chat)
        startWork(chat)
        onNodeWithContentDescription("Send").assertIsNotEnabled()
        composer().performTextInput("And tomorrow")
        onNodeWithContentDescription("Send").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 2 }
        assertEquals("And tomorrow", chat.sent[1].getValue("text").jsonPrimitive.content)
        onNodeWithContentDescription("Stop").assertExists()
    }

    @Test
    fun returnSendsWhileTheBotWorks() = runComposeUiTest {
        val chat = FakeChat()
        show(chat)
        startWork(chat)
        composer().performTextInput("One more thing")
        composer().performKeyInput { pressKey(Key.Enter) }
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 2 }
        assertEquals("One more thing", chat.sent[1].getValue("text").jsonPrimitive.content)
    }

    @Test
    fun returnStartsANewLineWhenTurnedOffAndCommandReturnSends() = runComposeUiTest {
        val chat = FakeChat()
        show(chat, choices = ChatChoices(enterSends = false))
        composer().performTextInput("One")
        composer().performKeyInput { pressKey(Key.Enter) }
        composer().performTextInput("Two")
        assertEquals(0, chat.sent.size)
        composer().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.Enter) } }
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        assertEquals("One\nTwo", chat.sent[0].getValue("text").jsonPrimitive.content)
    }

    @Test
    fun onAPhoneTheReturnKeySendsOnlyWhenTurnedOn() = runComposeUiTest {
        val chat = FakeChat()
        show(chat, wide = false, choices = ChatChoices(enterSends = true))
        composer().performTextInput("Hello")
        composer().performImeAction()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
    }

    private val worked = listOf(
        """{"id":"s1","threadId":"t","seq":1,"role":"bot","botId":"${FakeChat.BOT}","blocks":[{"kind":"steps","steps":[{"label":"Web search","count":1}]}],"createdAt":"2026-12-09T10:01:00.000Z"}""",
        FakeChat.message("m2", 2, "bot", "Here is the plan", "\"botId\":\"${FakeChat.BOT}\","),
    )

    @Test
    fun toolActivityShowsUnlessTurnedOff() = runComposeUiTest {
        show(FakeChat(worked))
        waitFor("Here is the plan")
        onNodeWithContentDescription("1 step", substring = true).assertExists()
    }

    @Test
    fun toolActivityIsLeftOutWhenTurnedOff() = runComposeUiTest {
        show(FakeChat(worked), choices = ChatChoices(toolActivity = false))
        waitFor("Here is the plan")
        onNodeWithContentDescription("1 step", substring = true).assertDoesNotExist()
    }

    private val writing = ""","activeRuns":[{"id":"r1","userId":"u1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"2026-12-09T10:05:00.000Z"}]"""
    private val halfWritten = trip + """{"id":"progress:r1","threadId":"t","seq":3,"role":"bot","botId":"${FakeChat.BOT}","runId":"r1","blocks":[{"kind":"progress","text":"First, the ferry"}],"createdAt":"2026-12-09T10:05:00.000Z"}"""

    @Test
    fun aReplyShowsAsItIsWrittenUnlessTurnedOff() = runComposeUiTest {
        show(FakeChat(halfWritten, writing))
        waitFor("First, the ferry")
    }

    @Test
    fun aReplyWaitsUntilItIsDoneWhenStreamingIsOff() = runComposeUiTest {
        show(FakeChat(halfWritten, writing), choices = ChatChoices(streamReplies = false))
        waitFor("Thinking")
        onNodeWithText("First, the ferry").assertDoesNotExist()
    }

    @Test
    fun aReplyBeingMadeSaysThinking() = runComposeUiTest {
        val chat = FakeChat()
        show(chat)
        startWork(chat)
        onNodeWithText("Thinking").assertExists()
    }

    private fun ComposeUiTest.untilGone(text: String) = waitUntil("no $text", timeoutMillis = 5_000) { !has(text) }

    @Test
    fun theWorkingRowIsGoneWhileTheReplyIsWrittenAndBackForALaterStep() {
        for (wide in listOf(true, false)) runComposeUiTest {
            val chat = FakeChat(trip, threadExtra = busy)
            show(chat, wide = wide)
            waitFor("Thinking")
            chat.event(11, "agent.tool.called", """{"name":"web_search","executionId":"x1"}""")
            waitFor("Searching the web")
            chat.event(12, "thread.progress", """{"delta":"Two ferries leave early.","streaming":true}""")
            waitFor("Two ferries leave early.")
            untilGone("Searching the web")
            assertFalse(has("Thinking"))
            chat.event(13, "thread.progress", """{"text":"Reading a page: timetable","activity":true}""")
            waitFor("Reading a page: timetable")
            onNodeWithText("Reading a page: timetable").assertIsDisplayed()
            assertTrue(top("Reading a page: timetable") > top("Two ferries leave early."))
            chat.event(14, "agent.tool.called", """{"name":"web_fetch","executionId":"x2"}""")
            chat.event(15, "thread.progress", """{"text":"","activity":true}""")
            waitFor("Reading a page")
            // A request sent again is told of under the text.
            chat.event(16, "thread.progress", """{"delta":" The first is at 6.","streaming":true}""")
            untilGone("Reading a page")
            chat.event(17, "thread.progress", """{"text":"Retrying the model request…","activity":true,"modelRetry":true}""")
            waitFor("Retrying the model request")
        }
    }

    @Test
    fun noWorkingRowBetweenTheLastWordsAndTheFinishedMessage() = runComposeUiTest {
        val chat = FakeChat(trip, threadExtra = busy)
        show(chat, wide = false)
        waitFor("Thinking")
        chat.event(11, "thread.progress", """{"delta":"Two ferries","streaming":true}""")
        waitFor("Two ferries")
        untilGone("Thinking")
        chat.event(12, "thread.message.created", """{"role":"bot","messageId":"m5","blocks":[{"kind":"text","text":"Two ferries leave early."}]}""")
        waitUntil(timeoutMillis = 5_000) {
            assertFalse(has("Thinking"))
            has("Two ferries leave early.")
        }
        waitForIdle()
        assertFalse(has("Thinking"))
        chat.event(13, "run.completed", "{}")
        waitForIdle()
        assertFalse(has("Thinking"))
    }

    private val long = List(6) { n ->
        val more = List(12) { "Line $it of $n" }.joinToString("\\n\\n")
        FakeChat.message("m${n + 1}", n + 1, if (n % 2 == 0) "user" else "bot", "Message $n\\n\\n$more\\n\\nEnd of $n", if (n % 2 == 0) "" else "\"botId\":\"${FakeChat.BOT}\",")
    }

    /** Words, a step, words and a step again, with [check] once each is drawn: it is given the row's words, or null without the row. */
    private fun ComposeUiTest.rowComesAndGoes(chat: FakeChat, check: (String?) -> Unit) {
        fun next(seq: Int, type: String, payload: String, row: String?) {
            chat.event(seq, type, payload)
            waitUntil("$row", timeoutMillis = 5_000) { (workingLine(shown.state.value.writing) != null) == (row != null) }
            waitForIdle()
            check(row)
        }
        next(11, "thread.progress", """{"delta":"Two ferries leave early.","streaming":true}""", null)
        next(12, "agent.tool.called", """{"name":"web_search","executionId":"x1"}""", "Searching the web")
        next(13, "thread.progress", """{"delta":" The first is at 6.","streaming":true}""", null)
        next(14, "agent.tool.called", """{"name":"web_fetch","executionId":"x2"}""", "Reading a page")
    }

    @Test
    fun whoeverIsAtTheBottomStaysThereAsTheRowComesAndGoes() {
        for (wide in listOf(true, false)) runComposeUiTest {
            val chat = FakeChat(long, threadExtra = busy)
            show(chat, wide = wide)
            waitFor("Thinking")
            val row = onNodeWithText("Thinking").fetchSemanticsNode().boundsInRoot
            var reply: Float? = null
            rowComesAndGoes(chat) { words ->
                // The row is always in the same place, and the reply ends over it whether it says something or not.
                if (words != null) assertEquals(row.bottom, onNodeWithText(words).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.bottom, 1f, "$words, wide $wide")
                val end = onNodeWithText("Two ferries leave early.", substring = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.bottom
                assertTrue(end < row.top, "$words, wide $wide")
                assertEquals(reply ?: end, end, 1f, "$words, wide $wide")
                reply = end
            }
        }
    }

    @Test
    fun aMessageAndTheRowComingTogetherAreInSightAtTheBottom() {
        for (wide in listOf(true, false)) runComposeUiTest {
            val chat = FakeChat(long)
            show(chat, wide = wide)
            waitFor("End of 5")
            waitUntil(timeoutMillis = 5_000) { shown.state.value.live }
            waitForIdle()
            // Both are there before the next frame is drawn.
            mainClock.autoAdvance = false
            chat.event(10, "thread.message.created", """{"seq":7,"role":"user","messageId":"m7","blocks":[{"kind":"text","text":"From my phone"}]}""")
            chat.event(11, "run.started", """{"trigger":"user"}""")
            waitUntil(timeoutMillis = 5_000) { shown.state.value.writing.size == 1 }
            mainClock.autoAdvance = true
            waitFor("Thinking")
            waitForIdle()
            onNodeWithText("Thinking").assertIsDisplayed()
            onNodeWithText("From my phone").assertIsDisplayed()
            onNodeWithContentDescription("Jump to the newest message").assertDoesNotExist()
        }
    }

    @Test
    fun whoeverScrolledUpIsNotMovedAsTheRowComesAndGoes() {
        for (wide in listOf(true, false)) runComposeUiTest {
            val chat = FakeChat(long, threadExtra = busy)
            show(chat, wide = wide)
            waitFor("Thinking")
            onNode(hasScrollToIndexAction()).performScrollToIndex(3)
            waitForIdle()
            val reading = "Line 11 of 3"
            onNodeWithText(reading, substring = true).assertExists()
            val at = top(reading)
            rowComesAndGoes(chat) { row -> assertEquals(at, top(reading), "$row, wide $wide") }
        }
    }

    private val ended = ""","run":{"id":"r1","userId":"u1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"failed","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z","error":"Your subscription has ended, so your bots are paused. Resubscribe to keep running bots."}"""
    private val paused = "Your subscription has ended, so your bots are paused. Resubscribe to keep running bots."

    @Test
    fun aPlanThatEndedIsToldOverTheMessageBox() = runComposeUiTest {
        var opened = 0
        show(FakeChat(trip, ended), wide = false, onResubscribe = { opened++ })
        waitFor(paused)
        onNodeWithText("The reply didn’t finish").assertDoesNotExist()
        onNodeWithText("Resubscribe").performClick()
        assertEquals(1, opened)
    }

    private fun failed(error: String) = ""","run":{"id":"r1","userId":"u1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"failed","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z","retryable":true,"error":${JsonPrimitive(error)}}"""

    private fun ComposeUiTest.showFailed(error: String, fixes: RunErrorFixes, until: String = "Details") {
        val store = FakeChat(trip, failed(error)).store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ChatScreen(
                    store, row.header(), wide = true, onBack = {},
                    onAddCredit = fixes.onAddCredit, onChooseModel = fixes.onChooseModel, onConnectModel = fixes.onConnect,
                )
            }
        }
        waitFor(until)
    }

    @Test
    fun aReplyStoppedByALimitOffersAnotherModelAndNoRetry() = runComposeUiTest {
        var chosen: String? = null
        showFailed("""402: {"message":"Insufficient credits"}""", RunErrorFixes(onChooseModel = { chosen = it }))
        onNodeWithText("Your model provider reached its credit limit.").assertExists()
        onNodeWithText("Try again").assertDoesNotExist()
        onNodeWithText("Choose a model").performClick()
        assertEquals(FakeChat.BOT, chosen)
        onNodeWithText("Insufficient credits", substring = true).assertDoesNotExist()
        onNodeWithText("Details").performClick()
        onNodeWithText("Insufficient credits", substring = true).assertExists()
    }

    @Test
    fun creditThatRanOutIsToldAsThat() = runComposeUiTest {
        var connected = 0
        var credit = 0
        showFailed("Not enough model credits. Add credits in Billing or connect your own API key.", RunErrorFixes(onConnect = { connected++ }, onAddCredit = { credit++ }), until = "There is not enough model credit.")
        onNodeWithText("${row.header().title} could not answer").assertExists()
        onNodeWithText("Details").assertDoesNotExist()
        onNodeWithText("Connect AI").performClick()
        onNodeWithText("Add credit").performClick()
        assertEquals(1 to 1, connected to credit)
    }

    @Test
    fun whoHasNotChosenAnAiIsLedToTwoWays() = runComposeUiTest {
        var connected = 0
        var credit = 0
        showFailed("Connect your own API key in Models or choose Nadi Bot credits in Billing.", RunErrorFixes(onConnect = { connected++ }, onAddCredit = { credit++ }))
        onNodeWithText("Connect your AI to start chatting.").assertExists()
        onNodeWithText("Connect AI").performClick()
        onNodeWithText("Add credit").performClick()
        assertEquals(1 to 1, connected to credit)
    }

    @Test
    fun aBusyProviderOffersBothAnotherModelAndAnotherTry() = runComposeUiTest {
        showFailed("503: overloaded", RunErrorFixes(onChooseModel = {}))
        onNodeWithText("Choose a model").assertExists()
        onNodeWithText("Try again").assertExists()
    }

    @Test
    fun aMemberIsToldTheBotsArePausedWithoutTheButton() = runComposeUiTest {
        show(FakeChat(trip, ended))
        waitFor(paused)
        onNodeWithText("Resubscribe").assertDoesNotExist()
    }

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    /** Presses Reply beside the message that is number [index] from the top. */
    private fun ComposeUiTest.reply(index: Int) {
        val all = onAllNodesWithContentDescription("Reply")
        val order = all.fetchSemanticsNodes().withIndex().sortedBy { it.value.boundsInRoot.top }.map { it.index }
        all[order[index]].performClick()
    }

    @Test
    fun replyAnswersTheWholeMessageAlsoWithTextSelectedAndTheMenuHasNoQuote() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat)
        waitFor("Take the early ferry")
        onNodeWithText("Take the early ferry").performMouseInput { doubleClick(Offset(8f, centerY)) }
        reply(1)
        onNodeWithTag(QUOTE_TAG).assertTextContains("Take the early ferry")
        composer().assertIsFocused()
        for (text in listOf("Plan a day in Penang", "Take the early ferry")) {
            // The one answered is over the composer too.
            onAllNodesWithText(text)[0].performMouseInput { rightClick() }
            onNodeWithTag(MENU_TAG).assertExists()
            onNodeWithText("Quote").assertDoesNotExist()
            onNodeWithTag(MENU_TAG).performKeyInput { pressKey(Key.Escape) }
        }
        composer().performTextInput("Good")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        assertEquals("\"m2\"", chat.sent[0].getValue("replyToMessageId").toString())
        assertFalse("replyQuotes" in chat.sent[0])
    }

    @Test
    fun aChatThatIsOnlyReadHasNoReply() = runComposeUiTest {
        show(FakeChat(trip), readOnlyBanner = {})
        waitFor("Take the early ferry")
        onAllNodesWithContentDescription("Message options").assertCountEquals(2)
        onNodeWithContentDescription("Reply").assertDoesNotExist()
    }

    @Test
    fun selectedTextIsQuotedInTheReply() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat)
        waitFor("Take the early ferry")
        onNodeWithText("Take the early ferry").performMouseInput { doubleClick(Offset(8f, centerY)) }
        onNodeWithText("Quote").performClick()
        onNodeWithContentDescription("Quote: Take").assertExists()

        composer().assertIsFocused()
        composer().performTextInput("When is it?")
        // The same passage again changes nothing.
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Take the early ferry").performMouseInput { doubleClick(Offset(8f, centerY)) }
        onNodeWithText("Quote").performClick()
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        assertEquals("""[{"messageId":"m2","text":"Take","comment":"When is it?"}]""", chat.sent[0].getValue("replyQuotes").toString())
        assertFalse("text" in chat.sent[0] || "replyQuote" in chat.sent[0])
        // The composer is empty, and the sent message shows what it answers.
        assertEquals("", composer().fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        onNodeWithTag(QUOTE_TAG, useUnmergedTree = true).assertTextContains("Take")
        onNodeWithText("When is it?").assertExists()
    }

    @Test
    fun aReplyToAWholeMessageAndQuotesTakeEachOthersPlace() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat)
        waitFor("Take the early ferry")
        reply(0)
        onNodeWithTag(QUOTE_TAG).assertExists()
        onNodeWithText("Take the early ferry").performMouseInput { doubleClick(Offset(8f, centerY)) }
        onNodeWithText("Quote").performClick()
        onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
        composer().performTextInput("Hm")
        reply(0)
        onNodeWithContentDescription("Quote: Take").assertDoesNotExist()
        onNodeWithTag(QUOTE_TAG).assertTextContains("Plan a day in Penang")
        assertEquals("Hm", composer().fetchSemanticsNode().config[SemanticsProperties.EditableText].text.trim())
    }

    @Test
    fun aSentMessagesQuotesOpenAndLeadToTheirMessage() = runComposeUiTest {
        val quoting = FakeChat.message("m3", 3, "user", "Why?\\n\\nThanks", """"replyQuotes":[{"messageId":"m2","quote":"the early\nferry","comment":"Why?"}],""")
        show(FakeChat(trip + quoting))
        waitFor("Thanks")
        onNodeWithText("Why?").assertExists()
        onNodeWithContentDescription("Show in chat").assertDoesNotExist()
        onNodeWithContentDescription("Quote: the early", substring = true).performClick()
        onNodeWithTag(QUOTE_TAG, useUnmergedTree = true).assertTextContains("the early\nferry")
        onNodeWithContentDescription("Show in chat").performClick()
        waitForIdle()
    }

    @Test
    fun aQuoteCanBeTakenOffAgain() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat)
        waitFor("Plan a day in Penang")
        reply(0)
        onNodeWithTag(QUOTE_TAG).assertTextContains("Plan a day in Penang")
        onNodeWithContentDescription("Remove quote").performClick()
        composer().performTextInput("Hello")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        assertFalse("replyToMessageId" in chat.sent[0])
    }

    /** A reply long enough to fill the screen, still being written. */
    private val longReply = (1..60).joinToString("\\n\\n") { "Line $it of the plan" }

    @Test
    fun aMessageSentWhileTheBotWritesShowsAtOnceAboveALongReply() = runComposeUiTest {
        val live = """{"id":"progress:r1","threadId":"t","seq":3,"role":"bot","runId":"r1","blocks":[{"kind":"text","text":"$longReply"}],"createdAt":"2026-12-09T10:03:00.000Z"}"""
        val chat = FakeChat(trip + live, threadExtra = ""","activeRuns":[{"id":"r1","taskId":"k1","botId":"${FakeChat.BOT}","threadId":"t","status":"running","trigger":"user","createdAt":"2026-12-09T10:02:30.000Z"}]""")
        show(chat, wide = false)
        waitFor("Line 60 of the plan")
        composer().performTextInput("Make it two days")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        waitForIdle()
        onNodeWithText("Make it two days").assertIsDisplayed()
    }

    private fun ComposeUiTest.has(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.sendingLines() = onAllNodesWithTag(SENDING_TAG).fetchSemanticsNodes().size
    private fun ComposeUiTest.top(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    private val busy = ""","activeRuns":[{"id":"r1","taskId":"k1","botId":"${FakeChat.BOT}","threadId":"t","status":"running","trigger":"user","createdAt":"2026-12-09T10:02:30.000Z"}]"""

    /** Opens [trip] with the bot at work on r1 and sends "Make it two days", which the server has as m4. */
    private fun ComposeUiTest.queueOne(chat: FakeChat) {
        show(chat, wide = false)
        waitFor("Thinking")
        composer().performTextInput("Make it two days")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        chat.event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","blocks":[{"kind":"text","text":"Make it two days"}]}""")
        waitForIdle()
    }

    @Test
    fun aMessageToABotAtWorkLooksSentAndTheWorkingRowStaysLast() = runComposeUiTest {
        val chat = FakeChat(trip, threadExtra = busy)
        queueOne(chat)
        mainClock.advanceTimeBy(5_000)
        waitForIdle()
        assertEquals(0, sendingLines(), "the server has it, so it waits without a mark")
        assertTrue(top("Thinking") > top("Make it two days"))

        chat.event(12, "run.steering.claimed", """{"steeringIds":["s1"],"nextMessageSeq":5}""")
        waitForIdle()
        assertTrue(top("Thinking") > top("Make it two days"))
    }

    /** Sends a message the server does not answer until [FakeChat.releaseSends]. */
    private fun ComposeUiTest.sendSlowly(chat: FakeChat) {
        chat.holdSends()
        composer().performTextInput("Make it two days")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        mainClock.advanceTimeBy(2_000)
        assertEquals(0, sendingLines(), "nothing to say in the first seconds")
        onNodeWithText("Sending").assertDoesNotExist()
        waitUntil(timeoutMillis = 5_000) { sendingLines() == 1 }
        onNodeWithContentDescription("Sending").assertIsDisplayed()
        onNodeWithText("Sending").assertDoesNotExist()
    }

    @Test
    fun aMessageStillSendingAfterSomeSecondsHasALineUntilTheServerHasIt() = runComposeUiTest {
        val chat = FakeChat(trip, threadExtra = busy)
        show(chat, wide = false)
        waitFor("Thinking")
        sendSlowly(chat)
        val line = onNodeWithTag(SENDING_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(line.top >= onNodeWithText("Make it two days").fetchSemanticsNode().boundsInRoot.bottom)
        assertTrue(top("Thinking") > line.bottom)
        // The server has it, though its copy is still to come.
        chat.releaseSends()
        waitUntil(timeoutMillis = 5_000) { sendingLines() == 0 }
        assertTrue(top("Thinking") > top("Make it two days"))
    }

    @Test
    fun aSendThatFailsAfterSomeSecondsShowsOnlyThat() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat, wide = true)
        waitFor("Take the early ferry")
        sendSlowly(chat)
        chat.sends = false
        chat.releaseSends()
        waitFor("Not sent. Tap to retry")
        assertEquals(0, sendingLines())
    }

    /** The chat of 26 December, sent from here while the bot works on r1, with a message of another bot between the two. */
    @Test
    fun twoMessagesSentWhileTheBotWorksStayUnderEachOther() {
        for (wide in listOf(true, false)) runComposeUiTest {
            val chat = FakeChat(trip, threadExtra = busy)
            show(chat, wide = wide)
            waitFor("Thinking")
            fun send(text: String, seq: Int, place: Int, run: String) {
                composer().performTextInput(text)
                onNodeWithContentDescription("Send").performClick()
                waitUntil(timeoutMillis = 5_000) { chat.sent.any { text in it.toString() } }
                chat.event(seq, "thread.message.created", """{"seq":$place,"role":"user","messageId":"m$place","blocks":[{"kind":"text","text":"$text"}]}""", run)
                waitUntil(timeoutMillis = 5_000) { shown.state.value.messages.any { it.id == "m$place" } }
            }
            val order = mutableListOf("continue", "slightly darker bubble")
            fun check() {
                waitForIdle()
                assertEquals(order, order.sortedBy { top(it) }, "wide $wide")
                if (has("Thinking")) assertTrue(order.all { top(it) < top("Thinking") }, "wide $wide")
            }
            send("continue", 11, 4, "r1")
            chat.event(12, "thread.message.created", """{"seq":5,"role":"user","messageId":"m5","blocks":[{"kind":"bot_message_received","fromBotId":"b9","fromBotName":"Ops","text":"Done"}]}""", "r2")
            send("slightly darker bubble", 13, 6, "r2")
            check()
            var seq = 14
            fun writes(text: String, run: String) {
                chat.event(seq++, "thread.message.created", """{"role":"bot","messageId":"b$seq","blocks":[{"kind":"text","text":"$text"}]}""", run)
                waitFor(text)
                order += text
                check()
            }
            writes("Here are the files", "r1")
            writes("Build 16 is ready", "r1")
            chat.event(seq++, "run.completed", "{}")
            chat.event(seq++, "run.started", "{}", "r3")
            writes("The bubble is darker now", "r3")
            check()
        }
    }

    /** The reply being written is under the message already, so saving it moves nothing. */
    @Test
    fun aReplyIsSavedUnderAMessageSentMeanwhileWithoutAJump() {
        for (wide in listOf(true, false)) runComposeUiTest {
            val chat = FakeChat(trip, threadExtra = busy)
            show(chat, wide = wide)
            waitFor("Thinking")
            chat.event(11, "thread.progress", """{"delta":"Here is a day","streaming":true}""")
            waitFor("Here is a day")
            composer().performTextInput("Make it two days")
            onNodeWithContentDescription("Send").performClick()
            waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
            chat.event(12, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","blocks":[{"kind":"text","text":"Make it two days"}]}""")
            waitUntil(timeoutMillis = 5_000) { shown.state.value.messages.any { it.id == "m4" } }
            waitForIdle()
            fun places() = listOf("Make it two days", "Here is a day").map { top(it) }
            val written = places()
            assertTrue(written[0] < written[1], "wide $wide")
            chat.event(13, "thread.message.created", """{"role":"bot","messageId":"m5","blocks":[{"kind":"text","text":"Here is a day"}]}""")
            waitUntil(timeoutMillis = 5_000) { shown.state.value.messages.any { it.id == "m5" } }
            waitForIdle()
            assertEquals(written, places(), "saved, wide $wide")
            chat.event(14, "run.completed", "{}")
            waitUntil(timeoutMillis = 5_000) { shown.state.value.runs.none { it.runId == "r1" } }
            waitForIdle()
            assertEquals(written, places(), "done, wide $wide")
        }
    }

    @Test
    fun whoeverReadsFurtherUpIsNotMovedAsAReplyIsSavedUnderAMessageSentMeanwhile() {
        for (wide in listOf(true, false)) runComposeUiTest {
            val chat = FakeChat(long, threadExtra = busy)
            show(chat, wide = wide)
            waitFor("Thinking")
            chat.event(11, "thread.progress", """{"delta":"Here is a day","streaming":true}""")
            chat.event(12, "thread.message.created", """{"seq":7,"role":"user","messageId":"m7","blocks":[{"kind":"text","text":"Make it two days"}]}""")
            waitUntil(timeoutMillis = 5_000) { shown.state.value.messages.any { it.id == "m7" } }
            onNode(hasScrollToIndexAction()).performScrollToIndex(5)
            waitForIdle()
            val reading = "Line 11 of 3"
            val at = top(reading)
            chat.event(13, "thread.message.created", """{"role":"bot","messageId":"m8","blocks":[{"kind":"text","text":"Here is a day"}]}""")
            waitUntil(timeoutMillis = 5_000) { shown.state.value.messages.last().id == "m8" }
            waitForIdle()
            assertEquals(at, top(reading), "saved, wide $wide")
            chat.event(14, "run.completed", "{}")
            waitUntil(timeoutMillis = 5_000) { shown.state.value.runs.isEmpty() }
            waitForIdle()
            assertEquals(at, top(reading), "done, wide $wide")
        }
    }

    @Test
    fun aMessageToARestingBotHasNoLine() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat, wide = false)
        waitFor("Take the early ferry")
        composer().performTextInput("Make it two days")
        onNodeWithContentDescription("Send").performClick()
        waitFor("Make it two days")
        assertEquals(0, sendingLines())
        waitFor("Thinking")
        assertEquals(0, sendingLines())
    }

    @Test
    fun aMessageNotSentIsSentAgainWithATapAndTheSameNonce() = runComposeUiTest {
        val chat = FakeChat(trip, threadExtra = busy)
        chat.sends = false
        show(chat, wide = false)
        waitFor("Thinking")
        composer().performTextInput("Make it two days")
        onNodeWithContentDescription("Send").performClick()
        waitFor("Not sent. Tap to retry")
        waitUntil(timeoutMillis = 5_000) { sendingLines() == 0 }
        assertTrue(top("Not sent. Tap to retry") < top("Thinking"))

        chat.sends = true
        onNodeWithText("Not sent. Tap to retry").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 2 && !has("Not sent. Tap to retry") }
        assertEquals(0, sendingLines())
        assertEquals(chat.sent[0].getValue("clientNonce"), chat.sent[1].getValue("clientNonce"))
        assertEquals(1, onAllNodesWithText("Make it two days").fetchSemanticsNodes().size)
    }

    @Test
    fun aMessageNotSentIsDeletedFromItsMenu() = runComposeUiTest {
        val chat = FakeChat(trip)
        chat.sends = false
        show(chat, wide = false)
        waitFor("Take the early ferry")
        composer().performTextInput("Make it two days")
        onNodeWithContentDescription("Send").performClick()
        waitFor("Not sent. Tap to retry")
        onNodeWithText("Make it two days").performTouchInput { longClick() }
        onNodeWithText("Delete").performClick()
        waitUntil(timeoutMillis = 5_000) { !has("Make it two days") }
    }

    @Test
    fun jumpToTheNewestShowsOnlyAwayFromTheBottomAndBringsItBack() = runComposeUiTest {
        val long = (1..30).map { FakeChat.message("j$it", it, if (it % 2 == 0) "bot" else "user", "Line number $it") }
        show(FakeChat(long))
        waitFor("Line number 30")
        onNodeWithContentDescription("Jump to the newest message").assertDoesNotExist()
        onNode(hasScrollToIndexAction()).performScrollToIndex(25)
        waitForIdle()
        onNodeWithContentDescription("Jump to the newest message").assertExists().performClick()
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText("Line number 30").assertIsDisplayed() }.isSuccess }
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithContentDescription("Jump to the newest message").assertDoesNotExist() }.isSuccess }
    }

    /** In a group the bot's name and avatar are over its reply, and stay there as it is saved. */
    @Test
    fun aGroupsReplyKeepsItsPlaceAsItIsSaved() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            val chat = FakeChat(
                listOf(FakeChat.message("m1", 1, "user", "Plan it")),
                threadExtra = ""","members":[{"botId":"${FakeChat.BOT}","name":"Travel","color":"#2A92FE","avatarSet":""}]""",
            )
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val store = chat.store(scope).also { it.start() }
            setContent { Nadi2Theme(darkTheme = false, formFactor = form) { ChatScreen(store, ChatHeader(title = "Trip", botColor = null, group = true, avatar = {}), wide = form == Nadi2FormFactor.DESKTOP, onBack = {}) } }
            val words = "Take the early ferry. ".repeat(12).trim()
            waitUntil(timeoutMillis = 5_000) { store.state.value.live }
            chat.event(10, "run.started", "{}")
            chat.event(11, "thread.progress", """{"delta":"$words","streaming":true}""")
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(words).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            fun places() = listOf(words, "Travel", "Plan it").map { onNodeWithText(it).getUnclippedBoundsInRoot() }
            val written = places()
            chat.event(12, "thread.message.created", """{"role":"bot","messageId":"m2","blocks":[{"kind":"text","text":"$words"}]}""")
            waitUntil(timeoutMillis = 5_000) { store.state.value.messages.size == 2 }
            waitForIdle()
            assertEquals(written, places(), "$form")
            chat.event(13, "run.completed", "{}")
            waitUntil(timeoutMillis = 5_000) { store.state.value.runs.isEmpty() }
            waitForIdle()
            assertEquals(written, places(), "$form")
            scope.cancel()
        }
    }
}

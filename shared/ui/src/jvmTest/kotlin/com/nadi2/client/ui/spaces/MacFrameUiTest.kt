package com.nadi2.client.ui.spaces

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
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

/** A computer's window: the shown Space in the strip on every page of a Space, and what stands there otherwise. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class MacFrameUiTest {
    private val home = FakeHome()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(OneMainThread)
        home.answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        home.answer("/apps/accounts", """{"accounts":[]}""")
        home.answer("/artifacts", """{"artifacts":[],"nextCursor":null}""")
        home.answer("/collections", """[]""")
        home.answer("/pages", """{"items":[],"nextCursor":null}""")
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ComposeUiTest.press(name: String) {
        onAllNodes(hasContentDescription(name) and hasClickAction()).onFirst().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.boundsOf(name: String) = onAllNodes(hasContentDescription(name)).onFirst().fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.spacePlace() = onNode(spaceSwitcher).fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.showsSpace() = onAllNodes(spaceSwitcher).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.openRow(name: String) {
        waitFor(name)
        onAllNodes(hasText(name) and hasClickAction()).onFirst().performClick()
    }

    private fun open(vararg spaces: String, test: ComposeUiTest.() -> Unit) {
        home.hasSpaces(*spaces)
        home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "${spaces[0]} bot", test = test)
    }

    private val ofTheSpace = listOf("Bots", "Pages", "Artifacts", "Boards", "Plugins", "Usage", "Space settings")

    @Test
    fun theShownSpaceStaysInOnePlaceOnEveryPage() = open("Personal", "Work", "School") {
        val places = ofTheSpace.map { page ->
            press(page)
            assertSpaceShown("Personal")
            spacePlace()
        }
        assertEquals(1, places.toSet().size, "$places")
        assertTrue(places[0].bottom <= 44f, "${places[0]}")
    }

    @Test
    fun anotherSpaceKeepsThePage() = open("Personal", "Work", "School") {
        press("Space settings")
        waitFor("Personal settings")
        chooseSpace("Work")
        waitFor("Work settings")
        assertFalse(shows("Personal settings"))
        press("Pages")
        waitFor("No pages in Work yet")
        press("Artifacts")
        waitFor("No files in Work yet")
        chooseSpace("School")
        waitFor("No files in School yet")
        assertFalse(shows("No files in Work yet"))
    }

    @Test
    fun oneSpaceIsNotSpokenOfOnAnyPage() = open("Personal") {
        for (page in ofTheSpace + "Settings") {
            press(page)
            onNode(spaceSwitcher).assertDoesNotExist()
            assertFalse(shows("Your account"), page)
            // Its own settings are where its name is changed.
            if (page != "Space settings") assertFalse(shows("Personal"), page)
        }
    }

    @Test
    fun theAccountIsNamedWhereTheSpaceWas() = open("Personal", "Work") {
        press("Settings")
        waitFor("Your account")
        assertFalse(shows("Work"))
        press("Bots")
        assertFalse(shows("Your account"))
        assertSpaceShown("Personal")
    }

    @Test
    fun aSearchInTheOnlySpaceSaysNothingInTheStrip() = open("Personal") {
        onNodeWithContentDescription("Search").performTextInput("personal")
        waitForIdle()
        assertFalse(shows("All Spaces"))
    }

    @Test
    fun aSearchIsOfAllSpaces() = open("Personal", "Work") {
        onNodeWithContentDescription("Search all Spaces").performTextInput("work")
        waitFor("All Spaces")
        waitFor("Work bot")
        // Only the results are of every Space.
        press("Artifacts")
        assertFalse(shows("All Spaces"))
        assertSpaceShown("Personal")
    }

    private val approval = """{"kind":"ask","text":"Which hotel first?","status":"pending","actions":[{"id":"x","label":"Areca"},{"id":"y","label":"Seven"}]}"""

    /** A home with every kind of chat in the Space that opens, alone or beside two other Spaces. */
    private fun everyChat(several: Boolean) = FakeHome().apply {
        val teams = """{"id":"c1","spaceId":"home","botId":"a","provider":"slack","connected":true,"owned":true,"displayName":"#launch","participantNames":["Aina"],"teamChatAmbientEnabled":null,"teamChatRules":null,"automatedSenderPolicies":{},"automatedSenders":[],"threadId":"t9","preview":"","unread":false,"updatedAt":"2026-12-20T10:00:00.000Z"}"""
        val one = FakeHome.spaces(listOf(FakeHome.bot("a", "Writer"), FakeHome.bot("b", "Researcher")), chats = teams, groups = listOf(FakeHome.group("g", "Penang trip", "a" to "Writer", "b" to "Researcher")))
        val others = listOf("work" to "Work", "school" to "School").joinToString("") { (id, name) -> """,{"id":"$id","name":"$name","isDefault":false,"hasContent":true,"hasGuests":false,"groups":[],"externalConversations":[],"botSections":[],"bots":[]}""" }
        answer("/spaces", if (several) one.removeSuffix("]}") + others + "]}" else one)
        answer("/bots/archived", "[" + FakeHome.bot("old", "Old research", extra = ""","description":"","instructions":"","archivedAt":"2026-12-19T00:00:00.000Z","memoryScope":null,"threadId":"t","computerMode":"team","createdAt":"2026-12-19T00:00:00.000Z","voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false""") + "]")
        answer("/channels/conversations/c1/asks", """{"title":"#launch","messages":[${FakeHome.message("q1", 1, "bot", approval)}]}""")
        answer("home:/waiting-cards", """{"cards":[{"kind":"question","messageId":"c1","threadId":"t","runId":"r","botId":"a","botName":"Writer","groupId":null,"groupName":null,"sideThreadId":null,"externalConversationId":null,"waitingSince":"2026-12-24T01:01:00.000Z","message":${FakeHome.message("c1", 1, "bot", approval)}}],"total":1}""")
    }

    /** All that has a name or scrolls at the right of the chat list, with where it is in the window. */
    private fun ComposeUiTest.chatSide(): List<String> = onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
        val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            ?: "what scrolls".takeIf { SemanticsProperties.VerticalScrollAxisRange in node.config }
        name?.takeIf { node.boundsInRoot.left > 372f && node.boundsInRoot.width > 0f }?.let { "$it ${node.boundsInRoot}" }
    }

    /** The name, a button where there is one, and the messages are all where they were. */
    @Test
    fun everyChatStandsInOnePlaceWithOneSpaceAndWithThree() {
        val writer = { test: ComposeUiTest -> test.openRow("Writer"); test.waitFor("Here is the plan"); test.waitFor("Bot profile") }
        val chats = mapOf<String, Pair<List<String>, (ComposeUiTest) -> Unit>>(
            "a bot" to (listOf("Writer", "Bot profile", "Here is the plan", "what scrolls") to writer),
            "a group" to (listOf("Penang trip", "Group settings", "Here is the plan", "what scrolls") to { it.openRow("Penang trip"); it.waitFor("Here is the plan"); it.waitFor("Group settings") }),
            "an archived bot" to (listOf("Old research", "Here is the plan", "what scrolls") to { it.openRow("Archived"); it.openRow("Old research"); it.waitFor("Here is the plan") }),
            "a team chat" to (listOf("#launch", "Close", "Which hotel first?") to { it.openRow("#launch"); it.waitFor("Which hotel first?") }),
            "what needs the person" to (listOf("Needs you", "Which hotel first?") to { it.press("Needs you, 1 card"); it.waitFor("Which hotel first?") }),
            "no chat" to (listOf("Choose a chat") to { }),
        )
        val moved = mutableListOf<String>()
        for ((kind, chat) in chats) {
            val (names, show) = chat
            val (one, three) = listOf(false, true).map { several ->
                var side = emptyList<String>()
                everyChat(several).open(Nadi2FormFactor.DESKTOP, chat = null) {
                    waitFor("Needs you, 1 card")
                    waitFor("#launch")
                    show(this)
                    waitForIdle()
                    side = chatSide()
                    assertEquals(several, showsSpace(), kind)
                }
                side
            }
            if (one != three) moved += "$kind is at $one with one Space and at $three with three"
            for (name in names) assertTrue(one.any { it.startsWith("$name Rect.") }, "$kind has no $name: $one")
        }
        assertTrue(moved.isEmpty(), moved.joinToString("\n"))
    }

    /** A Space that is added or goes moves nothing, also in an open chat. */
    @Test
    fun aSecondSpaceMovesNothing() {
        val server = everyChat(several = false)
        server.open(Nadi2FormFactor.DESKTOP) {
            waitFor("Bot profile")
            waitFor("Needs you, 1 card")
            waitForIdle()
            val before = chatSide()
            val button = boundsOf("Collapse sidebar")
            for (several in listOf(true, false)) {
                server.answers["/spaces"] = everyChat(several).answers.getValue("/spaces")
                server.tell("roster")
                waitUntil("the Spaces", 10_000) { showsSpace() == several }
                waitForIdle()
                assertEquals(before, chatSide())
                assertEquals(button, boundsOf("Collapse sidebar"))
            }
        }
    }

    @Test
    fun theSettingsSectionsCollapseAndTheirIconBringsThemBack() = open("Personal", "Work") {
        press("Space settings")
        waitFor("Personal settings")
        press("Collapse sidebar")
        waitUntil("the sections are gone", 5_000) { !shows("Personal settings") }
        press("Space settings")
        waitFor("Personal settings")
    }

    @Test
    fun aLongNameStaysOverTheChatListOnEveryPage() {
        val long = "A very long name for a Space that nobody can read in one go"
        home.hasSpaces(long, "Work", "School")
        for (scale in listOf(1f, 2f)) home.open(
            Nadi2FormFactor.DESKTOP, chat = null, shown = "$long bot",
            around = { page -> CompositionLocalProvider(LocalDensity provides Density(1f, scale), content = page) },
        ) {
            val places = ofTheSpace.map { page ->
                press(page)
                spacePlace()
            }
            assertEquals(1, places.toSet().size, "$places")
            assertTrue(places[0].right <= 372f && places[0].bottom <= 44f && places[0].left > boundsOf("Collapse sidebar").right, "${places[0]} at $scale")
            chooseSpace("Work")
            assertSpaceShown("Work")
        }
    }

    @Test
    fun withTheListHiddenTheChatsNameStartsAfterTheSpace() {
        for (name in listOf("Work", "A very long name for a Space that nobody can read in one go")) open(name, "School") {
            openRow("$name bot")
            waitFor("Bot profile")
            val before = spacePlace()
            press("Collapse sidebar")
            waitUntil("the list is gone", 5_000) { !shows("Search all Spaces") }
            assertEquals(before, spacePlace())
            val title = onNode(hasText("$name bot") and hasClickAction()).fetchSemanticsNode().boundsInRoot
            assertTrue(title.left >= before.right && title.left <= before.right + 12f && title.right <= boundsOf("Bot profile").left, "$before $title")
        }
    }
}

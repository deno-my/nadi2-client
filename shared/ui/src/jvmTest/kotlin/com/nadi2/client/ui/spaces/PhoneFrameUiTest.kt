package com.nadi2.client.ui.spaces

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.UNREAD_ELSEWHERE_TAG
import com.nadi2.client.ui.calls.FakeCalls
import com.nadi2.client.ui.calls.LocalCalls
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.needsyou.NEEDS_YOU_NAME_DOT_TAG
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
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

/** A phone: the name of the Space and the search on top, the place that shows, and the row of places at the bottom. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class, InternalComposeUiApi::class)
class PhoneFrameUiTest {
    private val home = FakeHome()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(OneMainThread)
        home.answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        home.answer("/apps/accounts", """{"accounts":[]}""")
        home.answer("/artifacts", """{"items":[],"nextCursor":null}""")
        home.answer("/collections", """[]""")
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val places = listOf("Bots", "Pages", "Boards", "Plugins", "Artifacts", "Settings")

    private fun tab(name: String): SemanticsMatcher = isSelectable() and hasClickAction() and (hasText(name) or hasContentDescription(name))

    /** The places are the last on the screen, after a filter of the same name over what a search found. */
    private fun ComposeUiTest.press(tab: String) {
        onAllNodes(tab(tab)).onLast().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.pressButton(name: String) {
        onAllNodes(hasClickAction() and (hasText(name) or hasContentDescription(name))).onFirst().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.boundsOf(tab: String) = onAllNodes(tab(tab)).onLast().fetchSemanticsNode().boundsInRoot

    private fun open(vararg spaces: String, empty: Set<String> = emptySet(), unread: Set<String> = emptySet(), waiting: Set<String> = emptySet(), around: @Composable (@Composable () -> Unit) -> Unit = { it() }, test: ComposeUiTest.() -> Unit) {
        home.hasSpaces(*spaces, empty = empty, unread = unread, waiting = waiting)
        home.open(Nadi2FormFactor.TOUCH, chat = null, shown = "${spaces[0]} bot", around = around, test = test)
    }

    private fun SemanticsNodeInteraction.box() = fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.boxOf(name: String) = onAllNodes(hasClickAction() and hasContentDescription(name, substring = true)).onFirst().box()

    private fun ComposeUiTest.redDots() = onAllNodesWithTag(NEEDS_YOU_NAME_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes()

    private fun ComposeUiTest.blueDots() = onAllNodesWithTag(UNREAD_ELSEWHERE_TAG, useUnmergedTree = true).fetchSemanticsNodes()

    private fun ComposeUiTest.menuOf(space: String) = onNode(hasClickAction() and hasContentDescription(space) and hasAnyAncestor(hasTestTag(MENU_TAG)))

    @Test
    fun theBarsStayWhereTheyAreOnEveryPlace() = open("Personal", "Work", "School") {
        val seen = places.map { place ->
            press(place)
            onNode(tab(place)).assertIsSelected()
            for (other in places - place) onNode(tab(other)).assertIsNotSelected()
            assertEquals("Personal, opens the Spaces menu", saidOfSpaces())
            listOf(boxOf("Your account, "), onNode(spaceSwitcher).box(), boxOf("Search "), boxOf("New")) + places.map { boundsOf(it) }
        }
        assertEquals(1, seen.toSet().size, "$seen")
        val (account, name, search, new) = seen[0]
        assertEquals(195f, name.center.x, 1f, "the name is in the middle: $name")
        assertTrue(account.right <= name.left && name.right <= search.left && search.right <= new.left && new.right <= 390f, "$seen")
        assertEquals(search.size, new.size)
        assertEquals(1, listOf(account, name, search, new).map { it.center.y }.toSet().size, "one row: $seen")
        val row = seen[0].drop(4)
        assertEquals(1, row.map { it.width }.toSet().size, "$row")
        assertTrue(row.all { it.width >= 44f && it.height >= 44f && it.left >= 0f && it.right <= 390f && it.bottom <= 700f && it.top > 600f }, "$row")
    }

    @Test
    fun oneSpaceHasThePlacesAndNoName() = open("Personal") {
        for (place in places) {
            press(place)
            onNode(tab(place)).assertIsSelected()
            onNode(spaceSwitcher).assertDoesNotExist()
            assertFalse(shows("Spaces") || shows("Personal") || shows("Personal settings"), place)
            assertTrue(boxOf("Search").right <= boxOf("New").left, place)
        }
        assertTrue(shows("Space settings"))
        assertFalse(shows("Only you in Personal") || shows("Everyone in Personal"))
    }

    @Test
    fun theMenuChangesTheSpaceAndNotThePlace() = open("Personal", "Work", "School", empty = setOf("School")) {
        press("Settings")
        waitFor("Only you in Personal")
        chooseSpace("Work")
        waitGone("Only you in Personal")
        // The top bar has the name, so the page does not say it again.
        assertFalse(shows("Work settings"))
        press("Artifacts")
        waitFor("No files in Work yet")
        chooseSpace("School")
        waitFor("No files in School yet")
        assertFalse(shows("No files in Work yet"))
        onNode(tab("Artifacts")).assertIsSelected()
        press("Boards")
        waitFor("No boards in School yet")
        press("Bots")
        waitFor("No bots in School yet")
        assertEquals("School, opens the Spaces menu", saidOfSpaces())
    }

    @Test
    fun theMenuIsUnderTheNameWithEverySpaceAndItsMarks() = open("Personal", "Work", "School", unread = setOf("Work", "School"), waiting = setOf("School")) {
        assertEquals("Personal, opens the Spaces menu, another Space needs you, 2 unread in other Spaces", saidOfSpaces())
        val name = onNode(spaceSwitcher).box()
        onNode(spaceSwitcher).performClick()
        waitForIdle()
        menuOf("Personal").assertIsSelected()
        menuOf("Work, 1 unread").assertIsNotSelected()
        menuOf("School, needs you, 1 unread").assertIsNotSelected()
        val menu = onNodeWithTag(MENU_TAG).box()
        assertTrue(menu.top >= name.bottom, "$menu is under $name")
        assertEquals(195f, menu.center.x, 1f)
        assertEquals(1, redDots().count { it.boundsInRoot.top > menu.top }, "the Space that waits has the red dot itself")
        menuOf("Work, 1 unread").performClick()
        waitFor("Work bot")
        assertFalse(onAllNodesWithTag(MENU_TAG).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun moreSpacesThanFitScrollInTheMenu() {
        val many = List(24) { "Space ${it + 1}" }.toTypedArray()
        open(*many) {
            onNode(spaceSwitcher).performClick()
            waitForIdle()
            assertTrue(onNodeWithTag(MENU_TAG).box().bottom <= 700f)
            menuOf("Space 24").performScrollTo().assertIsDisplayed().performClick()
            waitFor("Space 24 bot")
        }
    }

    @Test
    fun theDotTellsOfTheOtherSpacesAlone() {
        // What is new in the shown Space is in its own list.
        open("Personal", "Work", unread = setOf("Personal"), waiting = setOf("Personal")) {
            assertEquals("Personal, opens the Spaces menu", saidOfSpaces())
            assertEquals(0, blueDots().size)
            assertFalse(redDots().any { it.boundsInRoot.top < onNode(spaceSwitcher).box().bottom })
        }
        open("Personal", "Work", unread = setOf("Work")) {
            assertEquals("Personal, opens the Spaces menu, 1 unread in other Spaces", saidOfSpaces())
            assertEquals(1, blueDots().size)
            assertEquals(0, redDots().size)
            for (place in places) {
                press(place)
                assertEquals(1, blueDots().size, place)
            }
        }
        open("Personal", "Work", "School", unread = setOf("Work"), waiting = setOf("School")) {
            assertEquals(0, blueDots().size, "never two dots")
            assertEquals(1, redDots().size)
            chooseSpace("School, needs you")
            waitFor("School bot")
            assertEquals(1, blueDots().size)
        }
    }

    @Test
    fun theSearchSaysWhatItSearches() = open("Personal", "Work") {
        assertTrue(shows("Search all Spaces"))
        press("Artifacts")
        waitFor("Search files in Personal")
        press("Plugins")
        waitFor("Search plugins in Personal")
        chooseSpace("Work")
        waitFor("Search plugins in Work")
        press("Settings")
        waitFor("Search all Spaces")
    }

    /** Each place, and what its search is called there. */
    private val searches = mapOf("Bots" to "Search all Spaces", "Artifacts" to "Search files in Work", "Boards" to "Search boards in Work", "Plugins" to "Search plugins in Work", "Settings" to "Search all Spaces")

    @Test
    fun theSearchOpensAndClosesTheSameOnEveryPlace() {
        home.answer("work:/collections", BOARDS)
        open("Personal", "Work") {
            chooseSpace("Work")
            for ((place, words) in searches) for (typed in listOf("", "bot")) {
                press(place)
                waitFor(words)
                val before = places.map { boundsOf(it) }
                openSearch(words)
                onNode(hasSetTextAction()).assertIsFocused().assertContentDescriptionEquals(words)
                onNode(spaceSwitcher).assertDoesNotExist()
                if (typed.isNotEmpty()) onNode(hasSetTextAction()).performTextInput(typed)
                waitForIdle()
                assertEquals(before, places.map { boundsOf(it) }, place)
                pressButton("Close search")
                onNode(hasSetTextAction()).assertDoesNotExist()
                onNode(tab(place)).assertIsSelected()
                assertEquals("Work, opens the Spaces menu", saidOfSpaces())
                // It opens empty again.
                openSearch(words)
                assertEquals("", onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
                pressButton("Close search")
            }
        }
    }

    @Test
    fun anotherPlaceEndsTheSearch() = open("Personal", "Work") {
        openSearch("Search all Spaces")
        onNode(hasSetTextAction()).performTextInput("work")
        waitFor("Work bot")
        press("Artifacts")
        waitFor("No files in Personal yet")
        onNode(hasSetTextAction()).assertDoesNotExist()
        press("Bots")
        waitFor("Personal bot")
        assertFalse(shows("Work bot"))
    }

    @Test
    fun theSystemsBackEndsTheSearchBeforeItLeavesThePlace() {
        val back = DirectNavigationEventInput()
        val system = object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(back) }
        }
        open("Personal", "Work", around = { page -> CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides system, content = page) }) {
            for (words in listOf("Artifacts" to "Search files in Personal", "Settings" to "Search all Spaces")) {
                press(words.first)
                openSearch(words.second)
                onNode(hasSetTextAction()).performTextInput("work")
                waitForIdle()
                runOnIdle { back.backCompleted() }
                waitForIdle()
                onNode(hasSetTextAction()).assertDoesNotExist()
                onNode(tab(words.first)).assertIsSelected()
            }
            runOnIdle { back.backCompleted() }
            waitForIdle()
            onNode(tab("Bots")).assertIsSelected()
        }
    }

    @Test
    fun thePlusButtonBeginsWithWhatThePlaceMakes() {
        home.answer("/apps/accounts", """{"accounts":[],"redirectUri":"https://nadi.example/cb"}""")
        open("Personal", "Work") {
            val own = mapOf("Bots" to emptyList(), "Boards" to listOf("New board"), "Plugins" to listOf("Custom MCP server", "Skill from GitHub", "Write a skill"))
            for ((place, choices) in own) {
                press(place)
                waitForIdle()
                assertFalse(shows("Add custom"), "one plus button is enough")
                onNode(hasClickAction() and hasContentDescription("New")).performClick()
                waitFor("New bot")
                for (choice in own.values.flatten()) assertEquals(choice in choices, shows(choice), "$choice on $place")
                onAllNodes(hasText((choices + "New bot").first()) and hasClickAction()).onFirst().performClick()
                waitForIdle()
                if (place == "Bots") pressButton("Cancel")
                if (place == "Boards") pressButton("Back")
            }
        }
    }

    @Test
    fun settingsSearchesTheChatsAndOpensWhatIsFoundOverThem() = open("Personal", "Work") {
        press("Settings")
        waitFor("Only you in Personal")
        openSearch("Search all Spaces")
        onNode(hasSetTextAction()).performTextInput("work")
        waitFor("Work bot")
        assertFalse(shows("Only you in Personal"), "what is found covers the settings")
        pressButton("Close search")
        waitFor("Only you in Personal")
        openSearch("Search all Spaces")
        onNode(hasSetTextAction()).performTextInput("work")
        waitFor("Work bot")
        onAllNodes(hasText("Work bot") and hasClickAction()).onFirst().performClick()
        waitFor("Here is the plan")
        assertFalse(shows("Only you in Personal"))
        onNode(hasContentDescription("Back", substring = true) and hasClickAction()).performClick()
        waitGone("Here is the plan")
        onNode(tab("Bots")).assertIsSelected()
        onNode(hasSetTextAction()).assertDoesNotExist()
    }

    private fun manyFiles() = (1..40).joinToString(",", """{"items":[""", """],"nextCursor":null}""") {
        """{"id":"f$it","botId":"personal-bot","name":"Plan $it.txt","mimeType":"text/plain","size":12,"version":1,"createdAt":"2026-12-24T01:00:00.000Z","versionCount":1,"latestId":"f$it"}"""
    }

    @Test
    fun aClosedSearchLeavesTheListWhereItWasScrolledTo() {
        home.answer("/artifacts", manyFiles())
        open("Personal", "Work") {
            press("Artifacts")
            waitFor("Plan 1.txt")
            val list = hasScrollToIndexAction()
            onNode(list).performScrollToIndex(20)
            waitForIdle()
            fun shown() = onAllNodes(hasText("Plan ", substring = true)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].first().text to it.boundsInRoot.top }
            val before = shown()
            assertFalse(before.any { it.first == "Plan 1.txt" })
            openSearch("Search files in Personal")
            onNode(hasSetTextAction()).performTextInput("plan 3")
            waitUntil("the files are narrowed", 10_000) { shown().firstOrNull()?.first == "Plan 3.txt" }
            pressButton("Close search")
            waitUntil("the files are where they were: $before", 10_000) { shown() == before }
        }
    }

    @Test
    fun theLastRowOfEveryListIsClearOfThePlaces() {
        home.answer("/artifacts", manyFiles())
        home.answer("/collections", MANY_BOARDS)
        home.answer("/apps/catalog", MANY_APPS)
        val bots = (1..30).map { FakeHome.bot("b$it", "Bot $it") }
        home.answer("/spaces", FakeHome.spaces(bots = bots))
        home.open(Nadi2FormFactor.TOUCH, chat = null, shown = "Bot 1") {
            fun clear(last: String) {
                waitForIdle()
                val row = onNode(hasText(last) and hasClickAction()).assertIsDisplayed().box()
                assertTrue(row.bottom <= boundsOf("Bots").top, "$last at $row is over the places at ${boundsOf("Bots")}")
            }
            fun toTheEnd() = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performTouchInput { repeat(12) { swipeUp(durationMillis = 60) } }
            val last = bots.indices.maxOf { it } + 1
            toTheEnd()
            clear("Bot $last")
            press("Artifacts")
            waitFor("Plan 1.txt")
            toTheEnd()
            clear("Plan 40.txt")
            press("Boards")
            waitFor("Board 1")
            toTheEnd()
            clear("Board 30")
            press("Plugins")
            waitFor("App 1")
            toTheEnd()
            clear("App 5")
            press("Settings")
            waitFor("Usage")
            onNode(hasText("Usage") and hasClickAction()).performScrollTo()
            clear("Usage")
        }
    }

    @Test
    fun theKeyboardCoversThePlacesAndNotWhatIsFound() {
        var keyboard by mutableIntStateOf(0)
        val insets = object : PlatformWindowInsets {
            override val navigationBars = PlatformInsets(getBottom = { 34 })
            override val systemBars = PlatformInsets(getTop = { 50 }, getBottom = { 34 })
            override val statusBars = PlatformInsets(getTop = { 50 })
            override val ime = PlatformInsets(getBottom = { keyboard })
        }
        home.answer("/artifacts", manyFiles())
        open("Personal", "Work", around = { page -> CompositionLocalProvider(LocalPlatformWindowInsets provides insets, content = page) }) {
            press("Artifacts")
            waitFor("Plan 1.txt")
            val before = places.map { boundsOf(it) }
            assertTrue(before.all { it.bottom <= 666f }, "clear of the home indicator: $before")
            openSearch("Search files in Personal")
            keyboard = 300
            waitForIdle()
            assertEquals(before, places.map { boundsOf(it) }, "the places do not ride on the keyboard")
            val list = onNode(hasScrollToIndexAction()).box()
            assertEquals(400f, list.bottom, 1f, "the list ends over the keyboard")
        }
    }

    @Test
    fun theCallBarIsOverThePlacesAndMovesNothing() {
        val calls = FakeCalls()
        open("Personal", "Work", around = { page -> CompositionLocalProvider(LocalCalls provides calls.host, content = page) }) {
            val before = places.map { boundsOf(it) }
            calls.host.start(ChatRow("personal-bot", ChatRow.Kind.BOT, "Personal bot", "", null, null, emptyList(), pinned = false, unread = false), full = false)
            for (place in places) {
                press(place)
                waitFor("Hang up")
                assertEquals(before, places.map { boundsOf(it) }, place)
                assertTrue(boxOf("Hang up").bottom <= before[0].top, place)
            }
        }
    }

    private fun filesOf(space: String) =
        """{"items":[{"id":"${idOf(space)}-file","botId":"${idOf(space)}-bot","name":"$space plan.txt","mimeType":"text/plain","size":12,"version":1,"createdAt":"2026-12-24T01:00:00.000Z","versionCount":1,"latestId":"${idOf(space)}-file"}],"nextCursor":null}"""

    @Test
    fun filesAreOfTheShownSpaceAndALateListIsDropped() = open("Personal", "Work", "School") {
        for (space in listOf("Work", "School")) home.answer("${idOf(space)}:/artifacts", filesOf(space))
        val late = Held(filesOf("Personal")).also { home.answers["personal:/artifacts"] = it }
        press("Artifacts")
        chooseSpace("Work")
        waitFor("Work plan.txt")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("Personal plan.txt"))
        chooseSpace("School")
        assertFalse(shows("Work plan.txt"))
        waitFor("School plan.txt")
    }

    private fun peopleOf(space: String) =
        """{"spaceName":"$space","canManage":true,"openInvites":0,"takesSpaceInvites":true,"members":[{"userId":"u1","name":"$space owner","email":"${idOf(space)}@example.com","role":"owner"}],"addable":[]}"""

    @Test
    fun settingsAreOfTheShownSpaceAndALateAnswerIsDropped() = open("Personal", "Work") {
        home.answer("/spaces/work/members", peopleOf("Work"))
        val late = Held(peopleOf("Personal")).also { home.answers["/spaces/personal/members"] = it }
        press("Settings")
        chooseSpace("Work")
        pressButton("Members")
        waitFor("Work owner")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("Personal owner"))
        pressButton("Back")
        waitGone("Work owner")
        onNode(tab("Settings")).assertIsSelected()
        assertEquals("Work, opens the Spaces menu", saidOfSpaces())
    }

    private fun usageOf(cost: Int) =
        """{"bots":[],"modelOptions":[],"totals":{"runs":7,"totalTokens":10,"costUsd":$cost.0,"tokensPartial":false},"models":[],"overTimeUnit":"day","overTime":[]}"""

    @Test
    fun usageIsOfTheShownSpaceAndALateAnswerIsDropped() = open("Personal", "Work") {
        home.answer("work:/usage", usageOf(22))
        val late = Held(usageOf(11)).also { home.answers["personal:/usage"] = it }
        press("Settings")
        onAllNodes(hasText("Usage") and hasClickAction()).onFirst().performScrollTo().performClick()
        waitForIdle()
        pressButton("Back")
        chooseSpace("Work")
        onAllNodes(hasText("Usage") and hasClickAction()).onFirst().performScrollTo().performClick()
        waitFor("\$22.00")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("\$11.00"))
        pressButton("Back")
        waitGone("\$22.00")
        assertEquals("Work, opens the Spaces menu", saidOfSpaces())
    }

    @Test
    fun thePictureOpensTheAccountOverThePlaceAndLeavesIt() = open("Personal", "Work") {
        chooseSpace("Work")
        press("Artifacts")
        waitFor("No files in Work yet")
        onAllNodes(hasContentDescription("Your account, ", substring = true)).onFirst().performClick()
        waitFor("Your account")
        for (name in listOf("Work settings", "Usage")) assertFalse(shows(name), name)
        pressButton("Close")
        waitGone("Your account")
        onNode(tab("Artifacts")).assertIsSelected()
        assertEquals("Work, opens the Spaces menu", saidOfSpaces())
        assertTrue(shows("No files in Work yet"))
    }

    /** What a chat leads to is over the chat, and back leads to it. */
    @Test
    fun aPlaceOpenedFromAChatGoesBackToTheChat() {
        home.hasSpaces("Personal", "Work")
        val commands = AppCommands()
        home.open(Nadi2FormFactor.TOUCH, chat = "personal-bot", shown = "Here is the plan", commands = commands) {
            commands.send(AppCommand.ConnectApps)
            waitFor("Search plugins in Personal")
            assertEquals(0, onAllNodes(tab("Bots")).fetchSemanticsNodes().size)
            pressButton("Back")
            waitGone("Search plugins in Personal")
            assertTrue(shows("Here is the plan"))
        }
    }

    @Test
    fun longNamesAndLargeTextKeepEveryPlaceInReach() {
        val long = "A very long name for a Space that nobody can read in one go"
        home.hasSpaces(long, "Work", "School")
        for (scale in listOf(1f, 2f, 3f)) home.open(
            Nadi2FormFactor.TOUCH, chat = null, shown = "$long bot",
            around = { page -> CompositionLocalProvider(LocalDensity provides Density(1f, scale), content = page) },
        ) {
            for (place in places) {
                onNode(tab(place)).performScrollTo().assertIsDisplayed()
                press(place)
                onNode(tab(place)).assertIsSelected()
                assertTrue(boundsOf(place).run { left >= 0f && right <= 390f }, "$place at $scale: ${boundsOf(place)}")
            }
            val name = onNode(spaceSwitcher).box()
            assertTrue(name.left >= boxOf("Your account, ").right && name.right <= boxOf("Search ").left, "$name at $scale")
            assertTrue(name.width >= 44f && name.height >= 44f, "$name at $scale")
            for (button in listOf("Your account, ", "Search ", "New")) assertTrue(boxOf(button).run { left >= 0f && right <= 390f }, "$button at $scale")
            onNode(tab("Bots")).performScrollTo()
            press("Bots")
            chooseSpace("Work")
            waitFor("Work bot")
            assertEquals("Work, opens the Spaces menu", saidOfSpaces())
            openSearch("Search all Spaces")
            assertTrue(onNode(hasSetTextAction()).box().right <= boxOf("Close search").left, "$scale")
            pressButton("Close search")
        }
    }

    private companion object {
        fun board(n: Int) = """{"id":"board$n","spaceId":"home","name":"Board $n","icon":null,"iconColor":null,"createdByBotId":null,"createdByUserId":"me","memberUserId":null,"kind":null,"fields":[{"id":"name","name":"Name","type":"text","primary":true}],"views":[],"recordCount":1,"archivedAt":null,"createdAt":"2027-01-01T00:00:00.000Z","updatedAt":"2027-01-01T00:00:00.000Z"}"""

        val BOARDS = "[${board(1)}]"
        val MANY_BOARDS = (1..30).joinToString(",", "[", "]") { board(it) }
        val MANY_APPS = (1..5).let { all ->
            all.joinToString(",", """{"categories":[""", """],"apps":[""") { """{"id":"c$it","name":"Kind $it"}""" } +
                all.joinToString(",", postfix = "]}") { """{"id":"app$it","name":"App $it","category":"c$it","line":"Line $it","about":"","abilities":[],"keywords":[],"connect":"sign_in","logo":null}""" }
        }
    }
}

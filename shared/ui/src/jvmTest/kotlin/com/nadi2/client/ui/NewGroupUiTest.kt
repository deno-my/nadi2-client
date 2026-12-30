package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.FakeHome.Companion.bot
import com.nadi2.client.ui.FakeHome.Companion.group
import com.nadi2.client.ui.FakeHome.Companion.spaces
import com.nadi2.client.ui.theme.Nadi2FormFactor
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

/** New group chat, in the whole app: a dialog on a computer and a sheet on a phone. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class NewGroupUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val twelve = (1..12).map { bot("b$it", "Bot $it.") }
    private val made = group("g", "Made", "b1" to "Bot 1.", "b2" to "Bot 2.")

    private fun home(bots: List<String> = twelve, extra: String = "") = FakeHome().apply {
        answer("/spaces", spaces(bots, extra = extra))
        answers["/groups"] = {
            answer("/spaces", spaces(bots, groups = listOf(made), extra = extra))
            200 to made
        }
    }

    private fun ComposeUiTest.openForm() {
        onAllNodes(hasContentDescription("New") and hasClickAction()).onFirst().performClick()
        waitFor("New group chat")
        onAllNodes(hasText("New group chat") and hasClickAction()).onFirst().performClick()
        waitFor("0 of 10")
    }

    private fun ComposeUiTest.choice(name: String) = onNode(hasText(name) and isToggleable())
    private fun ComposeUiTest.pick(vararg names: String) = names.forEach { choice(it).performScrollTo().performClick() }
    private val create get() = hasText("Create") and hasClickAction()

    @Test
    fun aGroupNeedsTwoBotsAndTakesTen() {
        for (form in Nadi2FormFactor.entries) home().open(form, chat = null, shown = "Bot 1.") {
            openForm()
            onNode(create).assertIsNotEnabled()
            pick("Bot 1.")
            waitFor("1 of 10")
            onNode(create).assertIsNotEnabled()
            pick("Bot 2.")
            onNode(create).assertIsEnabled()
            pick(*(3..10).map { "Bot $it." }.toTypedArray())
            waitFor("10 of 10")
            onNode(create).assertIsEnabled()
            // An eleventh cannot be picked, but one of the ten can be let go for it.
            choice("Bot 11.").performScrollTo().assertIsNotEnabled()
            pick("Bot 3.")
            choice("Bot 11.").performScrollTo().assertIsEnabled()
        }
    }

    @Test
    fun aNamedGroupIsMadeInTheOrderOfThePicksAndOpens() {
        for (form in Nadi2FormFactor.entries) home().run {
            open(form, chat = null, shown = "Bot 1.") {
                openForm()
                pick("Bot 2.", "Bot 1.")
                onAllNodes(hasSetTextAction() and hasContentDescription("Name")).onLast().performTextInput("Penang trip")
                onNode(create).performClick()
                waitFor("Message Made")
                assertEquals(listOf("""{"name":"Penang trip","botIds":["b2","b1"]}"""), sentTo("/groups"))
                assertFalse(shows("New group chat"))
            }
        }
    }

    @Test
    fun aGroupWithoutANameTakesThoseOfItsBots() = home().run {
        open(Nadi2FormFactor.TOUCH, chat = null, shown = "Bot 1.") {
            openForm()
            pick("Bot 2.", "Bot 1.")
            onNode(create).performClick()
            waitFor("Message Made")
            assertEquals(listOf("""{"name":"Bot 2., Bot 1.","botIds":["b2","b1"]}"""), sentTo("/groups"))
        }
    }

    @Test
    fun aRestrictedBotSaysWhyItCannotBePicked() {
        for (form in Nadi2FormFactor.entries) home(listOf(bot("b1", "Bot 1.", extra = ""","access":"selected""""), bot("b2", "Bot 2."), bot("b3", "Bot 3."))).open(form, chat = null, shown = "Bot 1.") {
            openForm()
            choice("Bot 1.").assertIsNotEnabled().assertTextContains("Restricted access")
            choice("Bot 2.").assertIsEnabled()
        }
    }

    /** The list of all Spaces has neither this nor what a bot does: the Space's own bots do. */
    @Test
    fun aRestrictedBotTheListDoesNotTellOfSaysSoToo() {
        for (form in Nadi2FormFactor.entries) home((1..3).map { bot("b$it", "Bot $it.") }).apply {
            answer("/bots", "[${bot("b1", "Bot 1.", extra = ""","access":"selected"""")},${bot("b2", "Bot 2.", extra = ""","access":"space"""").replace("\"title\":\"\"", "\"title\":\"Plans trips\"")}]")
        }.open(form, chat = null, shown = "Bot 1.") {
            openForm()
            waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("Bot 1.") and hasText("Restricted access") and isToggleable()).fetchSemanticsNodes().isNotEmpty() }
            choice("Bot 1.").assertIsNotEnabled()
            choice("Bot 2.").assertIsEnabled()
            if (form == Nadi2FormFactor.DESKTOP) choice("Bot 2.").assertTextContains("Plans trips")
        }
    }

    @Test
    fun aRefusalKeepsWhatWasTypedAndPicked() {
        for (form in Nadi2FormFactor.entries) home().run {
            open(form, chat = null, shown = "Bot 1.") {
                openForm()
                pick("Bot 2.", "Bot 1.", "Bot 4.")
                onAllNodes(hasSetTextAction() and hasContentDescription("Name")).onLast().performTextInput("Penang trip")
                // Bot 4 was restricted meanwhile.
                answer("/groups", """{"code":"CONFLICT","status":409,"message":"Restricted bots cannot join groups"}""", 409)
                answer("/spaces", spaces(twelve.map { if ("\"b4\"" in it) bot("b4", "Bot 4.", extra = ""","access":"selected"""") else it }))
                onNode(create).performClick()
                waitFor("A bot you picked now has restricted access and cannot be in a group. Check the bots and try again.")
                waitFor("2 of 10")
                waitFor("Penang trip")
                choice("Bot 2.").performScrollTo().assertIsOn()
                choice("Bot 1.").performScrollTo().assertIsOn()
                choice("Bot 4.").performScrollTo().assertIsNotEnabled()
                onNode(create).assertIsEnabled()
            }
        }
    }

    @Test
    fun aSharedSpaceSaysWhoCanSeeTheGroup() {
        for (shared in listOf(true, false)) home(extra = ""","shared":$shared""").open(Nadi2FormFactor.TOUCH, chat = null, shown = "Bot 1.") {
            openForm()
            val line = "Everyone in Home can see this group, write in it and change it."
            // Seen without scrolling past the bots.
            if (shared) onNodeWithText(line).assertIsDisplayed() else assertFalse(shows(line))
        }
    }

    @Test
    fun aServerWithoutTheRouteOffersNoGroup() {
        for (form in Nadi2FormFactor.entries) FakeHome(without = setOf(ServerRoute.CREATE_GROUP)).open(form, chat = null) {
            onAllNodes(hasContentDescription("New") and hasClickAction()).onFirst().performClick()
            waitFor("New Space")
            assertTrue(shows("New bot"))
            assertFalse(shows("New group chat"))
        }
    }
}

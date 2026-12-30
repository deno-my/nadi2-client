package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotSettings
import com.nadi2.client.data.bots.BotSwitch
import com.nadi2.client.data.voice.VoiceOption
import com.nadi2.client.ui.organization.flip
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class BotProfileUiTest {
    private val profile = BotProfile(
        id = "b1",
        name = "Nadi",
        description = "Plans trips",
        instructions = "Keep it short. Use Malaysian time.",
        color = "#2563EB",
        modelProvider = null,
        modelId = null,
        notifyOnFinish = true,
    )

    /** Nothing on the profile promises a page the app does not have, on a phone or a computer. */
    @Test
    fun theProfileSaysComingSoonForNothing() {
        for (form in listOf(Nadi2FormFactor.TOUCH, Nadi2FormFactor.DESKTOP)) runComposeUiTest {
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = form) {
                    Box(Modifier.size(420.dp, 2000.dp)) {
                        BotProfileContent(
                            state = BotProfileUiState(loading = false, profile = profile),
                            wide = form == Nadi2FormFactor.DESKTOP,
                            onClose = {},
                            onEdit = {},
                            models = {},
                            onNotifications = {},
                            onRetry = {},
                        )
                    }
                }
            }
            onNodeWithText("Edit").assertExists()
            onAllNodesWithText("Message").assertCountEquals(0)
            onNodeWithText("Instructions").assertExists()
            onNodeWithText(profile.instructions).assertHasClickAction()
            onNodeWithText("Notifications").assertExists()
            onAllNodesWithText("Coming soon", substring = true).assertCountEquals(0)
            onAllNodesWithText("Connect apps").assertCountEquals(0)
        }
    }

    /** New bot and Edit bot set how it looks. What it does is on the profile's Instructions page (see [BotInstructionsUiTest]). */
    @Test
    fun theBotWindowSetsOnlyHowTheBotLooks() {
        for (touch in listOf(true, false)) for (editing in listOf(true, false)) runComposeUiTest {
            val form = BotForm(profile.name, color = "#5E5CE6")
            val actions = BotFormActions(onArchive = if (editing) ({}) else null)
            val id = if (editing) "b1" else null
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (touch) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                    Box(Modifier.size(500.dp, 1200.dp)) {
                        if (touch) BotFormSheetContent("A bot", "Save", form, id, actions) else BotFormCard("A bot", "Save", form, id, actions)
                    }
                }
            }
            for (label in listOf("Name", "Shape", "Colour")) onNodeWithText(label).assertExists()
            for (gone in listOf("Instructions", "What it does", "Model", "How other bots see it", "Instruction history")) onAllNodesWithText(gone).assertCountEquals(0)
            onAllNodes(hasSetTextAction()).assertCountEquals(1)
            onNodeWithText(profile.name).performTextReplacement("Scribe")
            assertEquals("Scribe", form.name.text.toString())
        }
    }

    private fun switches(settings: BotSettings, recent: Boolean = true, sharedSpace: Boolean = true, check: ComposeUiTest.(MutableList<Any>) -> Unit) = runComposeUiTest {
        val done = mutableListOf<Any>()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.size(420.dp, 1200.dp)) {
                    BotSwitches(profile.copy(settings = settings), BotSwitchActions(recent, sharedSpace, { switch, on -> done += switch to on }, { done += it }, onOwnersComputer = { done += "my computer" to it })) {}
                }
            }
        }
        check(done)
    }

    private val known = BotSettings(computerMode = "team", autoSpeak = false, dailyCheckIns = true, replyMode = "chat", fleetManagement = true, crossSpaceCommunication = true, conversationMode = "shared")

    @Test
    fun theSwitchesFollowWhatTheServerSavesForAnApp() {
        switches(known) {
            for (title in listOf("Daily check-ins on unfinished work", "Reply in short texts", "Read replies aloud", "Computer", "Manage other bots")) onNodeWithText(title).assertExists()
            // On is how it starts, and off is what the web app shows it for.
            onNodeWithText("Allow cross-space bot communication").assertDoesNotExist()
            onNodeWithText("Conversations").assertDoesNotExist()
            onNodeWithText("Allow this bot to speak").assertDoesNotExist()
        }
        switches(known.copy(crossSpaceCommunication = false)) { onNodeWithText("Allow cross-space bot communication").assertExists() }
        // A server from before: only what it already saves.
        switches(known, recent = false) {
            onNodeWithText("Reply in short texts").assertExists()
            onNodeWithText("Give its own…").assertDoesNotExist()
            onNodeWithText("Read replies aloud").assertDoesNotExist()
        }
        switches(BotSettings()) { onNodeWithText("Notifications").assertExists() }
    }

    @Test
    fun whatABotMayDoByItselfIsTogether() {
        switches(known.copy(disabledBuiltinTools = listOf("shell"))) { done ->
            onNodeWithText("Permissions").assertExists()
            val top = { title: String -> onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top }
            val order = listOf("Read replies aloud", "Permissions", "Use my computer", "Daily check-ins on unfinished work", "Manage other bots").map(top)
            assertEquals(order.sorted(), order)
            flip("Use my computer")
            assertEquals(listOf<Any>("my computer" to false), done)
        }
        // A server that does not say which tools are off, or from before, has no such switch.
        switches(known) { onNodeWithText("Use my computer").assertDoesNotExist() }
        switches(known.copy(disabledBuiltinTools = emptyList()), recent = false) { onNodeWithText("Use my computer").assertDoesNotExist() }
    }

    @Test
    fun aComputerOfItsOwnAsksFirstAndSaysWhatHappensToTheFiles() {
        switches(known) { done ->
            onNodeWithText("Give its own…").performClick()
            onNodeWithText("It starts empty.", substring = true).assertExists()
            onNodeWithText("Cancel").performClick()
            assertEquals(emptyList(), done)
            onNodeWithText("Give its own…").performClick()
            onNodeWithText("Give its own computer").performClick()
            assertEquals<Any>(BotSwitch.OWN_COMPUTER to true, done.single())
        }
        switches(known.copy(computerMode = "dedicated")) { done ->
            onNodeWithText("Use Team Computer…").performClick()
            onNodeWithText("saved and stopped, not deleted", substring = true).assertExists()
            onNodeWithText("Use Team Computer").performClick()
            assertEquals<Any>(BotSwitch.OWN_COMPUTER to false, done.single())
        }
        // Only some people reach it, so it cannot share the Team Computer.
        switches(known.copy(computerMode = "dedicated", access = "selected")) {
            onNodeWithText("Has a computer of its own.").assertExists()
            onNodeWithText("Use Team Computer…").assertDoesNotExist()
        }
    }

    @Test
    fun aBotThePersonMayNotChangeShowsItsSwitchesAsTheyAre() = switches(known.copy(canEdit = false)) { done ->
        val all = onAllNodes(isToggleable())
        // The first is the person's own notifications.
        all[0].assertIsEnabled()
        for (index in 1 until all.fetchSemanticsNodes().size) all[index].assertIsNotEnabled()
        assertEquals(emptyList(), done)
    }

    @Test
    fun aVoiceOfItsOwnIsChosenAndGivenBack() {
        fun picker(voiceId: String?, check: ComposeUiTest.(MutableList<String?>) -> Unit) = runComposeUiTest {
            val chosen = mutableListOf<String?>()
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    Box(Modifier.size(420.dp, 1200.dp)) {
                        BotSwitches(profile.copy(settings = known.copy(voiceId = voiceId)), BotSwitchActions(voices = listOf(VoiceOption("echo", "Echo")), onVoice = { chosen += it })) {}
                    }
                }
            }
            check(chosen)
        }
        picker(null) { chosen ->
            onNodeWithText("Account default").performClick()
            onNodeWithText("Echo").performClick()
            assertEquals(listOf<String?>("echo"), chosen)
        }
        picker("echo") { chosen ->
            onNodeWithText("Echo").performClick()
            onNodeWithText("Account default").performClick()
            assertEquals(listOf<String?>(null), chosen)
        }
        // With no voice to choose, nothing is asked.
        switches(known) { onNodeWithText("Account default").assertDoesNotExist() }
    }

    @Test
    fun makingChatsPrivateIsAskedFirst() {
        switches(known.copy(canChangeConversationMode = true)) { done ->
            onNodeWithText("Make private").performClick()
            onNodeWithText("Each member gets their own chat and computer.").assertExists()
            assertEquals(emptyList(), done)
            onAllNodesWithText("Make private").onLast().performClick()
            assertEquals(listOf<Any>(true), done)
        }
        switches(known.copy(canChangeConversationMode = true), sharedSpace = false) { onNodeWithText("Conversations").assertDoesNotExist() }
        switches(known.copy(conversationMode = "private"), sharedSpace = false) {
            onNodeWithText("Conversations").assertExists()
            onNodeWithText("Make shared").assertDoesNotExist()
        }
    }
}

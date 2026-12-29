package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computer.ComputerQuestion
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.computers.ComputersArea
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Settings, Computers, Point and Ask. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PointAskUiTest {
    internal class FakeComputer(override val systemVersion: Int, allowed: Set<ComputerPermission>) : BotComputer {
        override val state = MutableStateFlow(BotComputerState(on = false, allowed = allowed))
        val opened = mutableListOf<ComputerPermission>()
        var watching = 0
        override val serverId = "this-mac"

        override fun turnOn() = Unit
        override fun turnOff() = Unit
        override fun allow(question: ComputerQuestion) = Unit
        override fun refuse(question: ComputerQuestion) = Unit
        override fun putOff(question: ComputerQuestion) = Unit
        override fun openSettings(permission: ComputerPermission) {
            opened += permission
        }

        override suspend fun watchPermissions() {
            watching++
            try {
                awaitCancellation()
            } finally {
                watching--
            }
        }
    }

    private val keys = FakeKeys()
    private val pointAsk = MacPointAsk(InMemoryLocalPreferences(), keys) {}
    private val language = Locale.getDefault()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
        Locale.setDefault(language)
    }

    private fun page(pointAsk: PointAsk? = this.pointAsk, systemVersion: Int = 26, allowed: Set<ComputerPermission> = emptySet(), language: String = "en", check: ComposeUiTest.(ComputersArea, FakeComputer) -> Unit) = runComposeUiTest {
        val computer = FakeComputer(systemVersion, allowed)
        val area = ComputersArea(computer, null, pointAsk = pointAsk)
        setContent {
            ProvideAppLanguage(language) { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Column { area.pages().last().content() } } }
        }
        check(area, computer)
    }

    private fun ComposeUiTest.sees(text: String) = onNodeWithText(text).assertExists()
    private fun ComposeUiTest.missing(text: String) = onNodeWithText(text).assertDoesNotExist()

    @Test
    fun hiddenItIsNotUnderComputers() = page(pointAsk = null) { _, _ ->
        sees("Let bots use this computer")
        missing("Point and Ask")
    }

    @Test
    fun itOpensFromComputersAndGoesBack() = page { area, _ ->
        onNodeWithText("Point and Ask").performClick()
        missing("Let bots use this computer")
        assertTrue(area.back())
        waitForIdle()
        sees("Let bots use this computer")
        assertFalse(area.back())
    }

    @Test
    fun itSaysWhatIsMissingToPoint() {
        for ((version, name) in listOf(26 to "Accessibility", 27 to "Device Control and Data Access")) page(systemVersion = version) { area, computer ->
            area.openPointAsk()
            pointAsk.turn(true)
            waitForIdle()
            missing("To point at things, allow Nadi Bot under $name.")
            pointAsk.needs(PointAskNeed.ACCESSIBILITY)
            waitForIdle()
            sees("To point at things, allow Nadi Bot under $name.")
            computer.state.value = BotComputerState(on = false, allowed = setOf(ComputerPermission.ACCESSIBILITY))
            waitForIdle()
            missing("To point at things, allow Nadi Bot under $name.")
            pointAsk.needs(PointAskNeed.BOT)
            waitForIdle()
            sees("Point and Ask needs a bot whose chat only you can read. Make the chats of a bot private, or use one in a Space of your own.")
        }
    }

    @Test
    fun offItShowsOnlyItsSwitch() = page { _, computer ->
        onNodeWithText("Point and Ask").performClick()
        onNode(isToggleable()).assertIsOff()
        missing("Shortcut")
        missing("Mac permissions")
        waitForIdle()
        assertEquals(0, computer.watching)
    }

    @Test
    fun onItShowsTheShortcutAndThePermissions() = page(systemVersion = 27, allowed = setOf(ComputerPermission.ACCESSIBILITY)) { _, computer ->
        onNodeWithText("Point and Ask").performClick()
        onNode(isToggleable()).performClick()
        assertEquals(KeyChord.DEFAULT, keys.registered)
        onNodeWithContentDescription("Option Space").assertExists()
        sees("Device Control and Data Access")
        sees("Screen & System Audio Recording")
        sees("Optional. Takes the picture of an area. You may need to reopen Nadi Bot after you allow it.")
        sees("Allowed")
        onNodeWithText("Open").performClick()
        assertEquals(listOf(ComputerPermission.SCREEN_RECORDING), computer.opened)
        assertEquals(1, computer.watching)
        onAllNodes(isToggleable()).onLast().performClick()
        assertTrue(pointAsk.state.value.inMenuBar)
    }

    @Test
    fun aPressOnThePageShowsThatItArrived() {
        pointAsk.turn(true)
        page { area, _ ->
            onNodeWithText("Point and Ask").performClick()
            sees("Other apps use Option Space too, such as the earlier Nadi Bot app. If another app opens, choose a different shortcut.")
            waitForIdle()
            keys.pressed()
            waitForIdle()
            sees("It works. The shortcut reached Nadi Bot.")
            area.leave()
            waitForIdle()
            assertFalse(pointAsk.state.value.arrived)
        }
    }

    @Test
    fun aRefusalIsNotSilent() {
        pointAsk.turn(true)
        page { _, _ ->
            onNodeWithText("Point and Ask").performClick()
            keys.answers.last()(false)
            waitForIdle()
            sees("macOS did not accept this shortcut, so it does nothing. Choose another one.")
            missing("Works in every app. Press it here to test it.")
        }
    }

    @Test
    fun theShortcutIsChangedAndCleared() {
        pointAsk.turn(true)
        page { area, _ ->
            onNodeWithText("Point and Ask").performClick()
            onNodeWithText("Change").performClick()
            sees("Press the new shortcut")
            keys.heard!!(KeyChord(0, "A"))
            waitForIdle()
            sees("Hold Control, Option or Command as well.")
            keys.heard!!(KeyChord(35, "P", control = true, shift = true))
            waitForIdle()
            onNodeWithContentDescription("Control Shift P").assertExists()

            onNodeWithText("Change").performClick()
            onNodeWithText("Clear").performClick()
            sees("Not set")
            assertNull(keys.registered)

            onNodeWithText("Set").performClick()
            missing("Clear")
            // Leaving the page ends it, or the app would take the next keys pressed anywhere in it.
            area.leave()
            waitForIdle()
            assertNull(keys.heard)
        }
    }

    @Test
    fun itIsInMalay() {
        pointAsk.turn(true)
        page(language = "ms") { _, _ ->
            onNodeWithText("Tunjuk dan Tanya").performClick()
            sees("Pintasan")
            sees("Tukar")
            onAllNodesWithText("Buka").onFirst().assertExists()
        }
    }
}

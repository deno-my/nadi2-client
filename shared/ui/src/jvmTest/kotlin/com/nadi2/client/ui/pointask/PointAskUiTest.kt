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
import com.nadi2.client.ui.FakeFocus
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

        /** The last watch also looked for the screen's. */
        var watchesScreen: Boolean? = null

        override fun turnOn() = Unit
        override fun turnOff() = Unit
        override fun allow(question: ComputerQuestion) = Unit
        override fun refuse(question: ComputerQuestion) = Unit
        override fun putOff(question: ComputerQuestion) = Unit
        override fun openSettings(permission: ComputerPermission) {
            opened += permission
        }

        override suspend fun watchPermissions(screen: Boolean) {
            watchesScreen = screen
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
    private val focus = FakeFocus()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
        Locale.setDefault(language)
    }

    private fun page(pointAsk: PointAsk? = this.pointAsk, systemVersion: Int = 26, allowed: Set<ComputerPermission> = emptySet(), language: String = "en", pairs: Boolean = true, served: Boolean = true, check: ComposeUiTest.(ComputersArea, FakeComputer) -> Unit) = runComposeUiTest {
        val computer = FakeComputer(systemVersion, allowed)
        val area = ComputersArea(computer, null, pairs, pointAsk = pointAsk, pointAskServed = served)
        setContent {
            ProvideAppLanguage(language) { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { focus.Window { Column { area.pages().last().content() } } } }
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

    private val screenUse = "Bots use it to see the screen. Point and Ask uses it to send a picture of an area."
    private val controlUse = "Bots use it to control the mouse and keyboard. Point and Ask uses it to find the text under the pointer."
    private val botsOff = "Bots can’t use this computer while the switch above is off."
    private val hint = "Is Nadi Bot in the list twice? Turn both on. If it is on already, quit Nadi Bot and open it again."

    @Test
    fun computersListsThePermissionsAlsoWhileBotsMayNotUseTheComputer() = page(systemVersion = 27) { _, computer ->
        sees("Mac permissions")
        waitForIdle()
        assertEquals(1, computer.watching)
        assertEquals(true, computer.watchesScreen)
        sees("Screen & System Audio Recording")
        sees("$screenUse You may need to reopen Nadi Bot after you allow it.")
        sees("Device Control and Data Access")
        sees(controlUse)
        sees("Point and Ask needs Device Control and Data Access. $botsOff")
        onAllNodesWithText("Open").onLast().performClick()
        assertEquals(listOf(ComputerPermission.ACCESSIBILITY), computer.opened)
        focus.leave(this)
        focus.comeBack(this)
        sees(hint)

        computer.state.value = BotComputerState(on = false, allowed = setOf(ComputerPermission.SCREEN_RECORDING, ComputerPermission.ACCESSIBILITY))
        waitForIdle()
        missing(hint)
        sees(screenUse)
        sees("Ready for Point and Ask. $botsOff")
        missing("Open")

        computer.state.value = computer.state.value.copy(on = true, connected = true)
        waitForIdle()
        sees(controlUse)
        sees("Ready. Bots can use the terminal, files and screen on this computer.")
    }

    @Test
    fun theListIsThereWhereTheServerTakesNoComputers() = page(systemVersion = 26, pairs = false) { _, computer ->
        missing("Let bots use this computer")
        sees("Mac permissions")
        sees("Point and Ask needs Accessibility.")
        computer.state.value = BotComputerState(on = false, allowed = setOf(ComputerPermission.ACCESSIBILITY))
        waitForIdle()
        sees("Ready for Point and Ask.")
    }

    @Test
    fun nothingIsSaidOfThePermissionsBeforeTheSystemAnswered() = page { _, computer ->
        computer.state.value = BotComputerState(on = false, allowed = null)
        waitForIdle()
        missing("Mac permissions")
        assertEquals(1, computer.watching)
    }

    @Test
    fun hiddenOrNotServedTheListStaysAsItWas() {
        for ((shown, served) in listOf(null to true, pointAsk to false)) page(pointAsk = shown, served = served) { _, computer ->
            waitForIdle()
            missing("Mac permissions")
            assertEquals(0, computer.watching)
            computer.state.value = BotComputerState(on = true, connected = true, allowed = setOf(ComputerPermission.SCREEN_RECORDING))
            waitForIdle()
            sees("Lets bots see the screen.")
            sees("Lets bots control the mouse and keyboard.")
            missing(controlUse)
        }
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
    fun onItShowsTheShortcutAndOnlyThePermissionThatIsMissing() = page(systemVersion = 27) { _, computer ->
        onNodeWithText("Point and Ask").performClick()
        onNode(isToggleable()).performClick()
        assertEquals(KeyChord.DEFAULT, keys.registered)
        onNodeWithContentDescription("Option Space").assertExists()
        sees("Device Control and Data Access")
        sees("Needed. Finds the text and buttons under the pointer.")
        missing("Screen & System Audio Recording")
        onNodeWithText("Open").performClick()
        assertEquals(listOf(ComputerPermission.ACCESSIBILITY), computer.opened)
        assertEquals(1, computer.watching)
        assertEquals(false, computer.watchesScreen)
        missing(hint)
        focus.leave(this)
        focus.comeBack(this)
        sees(hint)
        computer.state.value = BotComputerState(on = false, allowed = setOf(ComputerPermission.ACCESSIBILITY))
        waitForIdle()
        missing(hint)
        missing("Mac permissions")
        missing("Device Control and Data Access")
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
    fun theListIsInMalay() = page(systemVersion = 27, language = "ms") { _, computer ->
        val botsOff = "Bot tidak boleh menggunakan komputer ini semasa suis di atas dimatikan."
        sees("Bot menggunakannya untuk melihat skrin. Tunjuk dan Tanya menggunakannya untuk menghantar gambar kawasan. Anda mungkin perlu membuka semula Nadi Bot selepas membenarkannya.")
        sees("Bot menggunakannya untuk mengawal tetikus dan papan kekunci. Tunjuk dan Tanya menggunakannya untuk mencari teks di bawah penuding.")
        sees("Tunjuk dan Tanya memerlukan Kawalan Peranti dan Akses Data. $botsOff")
        onAllNodesWithText("Buka").onLast().performClick()
        focus.leave(this)
        focus.comeBack(this)
        sees("Nadi Bot ada dua kali dalam senarai? Hidupkan kedua-duanya. Jika sudah dihidupkan, keluar daripada Nadi Bot dan buka semula.")
        computer.state.value = BotComputerState(on = false, allowed = setOf(ComputerPermission.ACCESSIBILITY))
        waitForIdle()
        sees("Sedia untuk Tunjuk dan Tanya. $botsOff")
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

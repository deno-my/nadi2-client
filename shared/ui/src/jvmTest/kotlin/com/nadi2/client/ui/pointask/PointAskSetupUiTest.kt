package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.BACK_MILLIS
import com.nadi2.client.ui.FakeFocus
import com.nadi2.client.ui.LocalAppShell
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The offer in the sidebar and the setup it opens. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PointAskSetupUiTest {
    private val preferences = InMemoryLocalPreferences()
    private val keys = FakeKeys()
    private val focus = FakeFocus()
    private var started = 0
    private val pointAsk = make()
    private val offer = "Point at something in any app and ask a bot about it."
    private val clash = "Other apps use Option Space too, such as the earlier Nadi Bot app. If another app opens, choose a different shortcut."

    private fun make() = MacPointAsk(preferences, keys) { started++ }

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun sidebar(pointAsk: PointAsk? = this.pointAsk, allowed: Set<ComputerPermission>? = emptySet(), bots: List<PointBot>? = listOf(PointBot("b", "Shop helper", null)), check: ComposeUiTest.(PointAskUiTest.FakeComputer) -> Unit) = runComposeUiTest {
        val computer = PointAskUiTest.FakeComputer(26, allowed.orEmpty()).also { it.state.value = BotComputerState(on = false, allowed = allowed) }
        val shell = AppShell().also { it.mutablePointBots.value = bots }
        setContent {
            ProvideAppLanguage("en") {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    CompositionLocalProvider(LocalAppShell provides shell, LocalPointAsk provides pointAsk, LocalBotComputer provides computer) { focus.Window { Column { PointAskOffer() } } }
                }
            }
        }
        check(computer)
    }

    private fun ComposeUiTest.sees(text: String) = onNodeWithText(text).assertExists()
    private fun ComposeUiTest.missing(text: String) = onNodeWithText(text).assertDoesNotExist()
    private fun ComposeUiTest.press(text: String) {
        onAllNodesWithText(text).onLast().performClick()
        waitForIdle()
    }

    @Test
    fun itIsOfferedOnlyWhereItIsThereAndHasABotToAsk() {
        sidebar { sees(offer) }
        sidebar(pointAsk = null) { missing(offer) }
        sidebar(bots = null) { missing(offer) }
        sidebar(bots = emptyList()) { missing(offer) }
    }

    @Test
    fun notNowIsRememberedFromTheCardAndFromTheSetup() {
        sidebar {
            press("Not now")
            missing(offer)
        }
        assertFalse(make().state.value.offered, "it is offered again after a restart")
        assertNull(keys.registered)
        preferences.setBoolean("pointask.putoff", false)
        sidebar(pointAsk = make()) {
            press("Set up")
            press("Not now")
            missing("Set up Point and Ask")
            missing(offer)
        }
        assertFalse(make().state.value.offered)
    }

    @Test
    fun whoeverTurnedItOnOrOffIsNotAsked() {
        assertTrue(make().state.value.offered)
        make().turn(false)
        assertFalse(make().state.value.offered)
        val used = MacPointAsk(InMemoryLocalPreferences(mapOf("pointask.on" to true)), keys) {}
        assertFalse(used.state.value.offered)
    }

    private val about = "$offer When you send, the bot gets its text, window title and page address. It gets a picture only of an area you drag over, or of something with no text to read."
    private val sends = "When you send a question, the bot gets the text you pointed at, the window title and the page address. It gets a picture only of an area you drag over, or of something with no text to read. Point and Ask refuses password fields, password managers and private windows in browsers it knows."
    private val hint = "Is Nadi Bot in the list twice? Turn both on. If it is on already, quit Nadi Bot and open it again."
    private val accessibility = BotComputerState(on = false, allowed = setOf(ComputerPermission.ACCESSIBILITY))

    @Test
    fun onlyTheMissingAccessibilityIsAskedFor() = sidebar(allowed = setOf(ComputerPermission.SCREEN_RECORDING)) { computer ->
        press("Set up")
        sees(about)
        sees("It refuses password fields, password managers and private windows in browsers it knows.")
        sees("Accessibility")
        sees("Needed. Finds the text and buttons under the pointer.")
        missing("Screen & System Audio Recording")
        assertEquals(1, computer.watching)
        assertEquals(false, computer.watchesScreen)
        onNodeWithText("Continue").assertIsNotEnabled()
        press("Open")
        assertEquals(listOf(ComputerPermission.ACCESSIBILITY), computer.opened)

        // What the person went to allow is said to be allowed before anything else happens.
        computer.state.value = accessibility
        waitForIdle()
        sees("Allowed")
        assertFalse(pointAsk.state.value.on, "it was on before the person went on")
        onNodeWithText("Continue").assertIsEnabled()
        press("Continue")
        sees("Try your shortcut")
        missing(sends)
        assertTrue(pointAsk.state.value.on)
        assertEquals(KeyChord.DEFAULT, keys.registered)
        assertEquals(0, computer.watching)
    }

    @Test
    fun allowedAlreadyItStartsWithTheShortcutAndSaysWhatIsSent() = sidebar(allowed = null) { computer ->
        press("Set up")
        missing("Set up Point and Ask")
        missing("Try your shortcut")
        assertFalse(pointAsk.state.value.on)
        computer.state.value = accessibility
        waitForIdle()
        missing("Set up Point and Ask")
        sees("Try your shortcut")
        sees(sends)
        assertTrue(pointAsk.state.value.on)
        assertEquals(KeyChord.DEFAULT, keys.registered)
        press("Done")
        missing("Try your shortcut")
        missing(offer)
        assertTrue(pointAsk.state.value.on)
    }

    @Test
    fun allowedWithoutPressingOpenTheStepStaysUntilThePersonGoesOn() = sidebar { computer ->
        press("Set up")
        computer.state.value = accessibility
        waitForIdle()
        sees("Set up Point and Ask")
        sees("Allowed")
        assertFalse(pointAsk.state.value.on)
        press("Continue")
        sees("Try your shortcut")
        missing(sends)
    }

    @Test
    fun theHintWaitsUntilThePersonIsBackAndTheSystemHadTimeToAnswer() = sidebar { computer ->
        press("Set up")
        focus.leave(this)
        focus.comeBack(this)
        missing(hint)
        press("Open")
        mainClock.advanceTimeBy(BACK_MILLIS)
        waitForIdle()
        missing(hint)
        focus.leave(this)
        mainClock.advanceTimeBy(BACK_MILLIS)
        waitForIdle()
        missing(hint)
        focus.comeBack(this, millis = 500)
        missing(hint)
        mainClock.advanceTimeBy(BACK_MILLIS)
        waitForIdle()
        sees(hint)
        computer.state.value = accessibility
        waitForIdle()
        missing(hint)
        sees("Allowed")
    }

    @Test
    fun whatWasAllowedMeanwhileHasNoHint() = sidebar { computer ->
        press("Set up")
        press("Open")
        focus.leave(this)
        focus.comeBack(this, millis = 500)
        computer.state.value = accessibility
        waitForIdle()
        mainClock.advanceTimeBy(BACK_MILLIS)
        waitForIdle()
        missing(hint)
        onNodeWithText("Continue").assertIsEnabled()
    }

    private fun ComposeUiTest.toTheShortcut() {
        press("Set up")
        sees("Try your shortcut")
    }

    @Test
    fun aPressInTheSetupOnlySaysThatItArrived() = sidebar(allowed = setOf(ComputerPermission.ACCESSIBILITY)) {
        toTheShortcut()
        missing(offer)
        onNodeWithContentDescription("Option Space").assertExists()
        sees("Press it now. It works in every app.")
        sees(clash)
        keys.pressed()
        waitForIdle()
        sees("It works. The shortcut reached Nadi Bot.")
        sees("Use it in any app. You can change it in Settings, Computers.")
        missing(clash)
        assertEquals(0, started)
        press("Done")
        missing("Try your shortcut")
        keys.pressed()
        assertEquals(1, started, "the setup is closed and it still only says that it arrived")
        assertTrue(pointAsk.state.value.on)
    }

    @Test
    fun theShortcutCanBeChangedThere() = sidebar(allowed = setOf(ComputerPermission.ACCESSIBILITY)) {
        toTheShortcut()
        press("Change")
        sees("Press the new shortcut")
        keys.heard!!(KeyChord(0, "A"))
        waitForIdle()
        sees("Hold Control, Option or Command as well.")
        press("Cancel")
        sees("Press it now. It works in every app.")
        assertEquals(KeyChord.DEFAULT, keys.registered)
        press("Change")
        keys.heard!!(KeyChord(35, "P", control = true))
        waitForIdle()
        onNodeWithContentDescription("Control P").assertExists()
        missing(clash)
        keys.answers.last()(false)
        waitForIdle()
        sees("macOS did not accept this shortcut, so it does nothing. Choose another one.")
        missing("Press it now. It works in every app.")
    }
}

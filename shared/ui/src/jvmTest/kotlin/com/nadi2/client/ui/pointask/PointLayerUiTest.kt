package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointHover
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointRole
import com.nadi2.client.data.point.PointSource
import com.nadi2.client.data.point.PointingState
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.Canvas
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the clear layer shows, and what the mouse and the keys do on it. */
@OptIn(ExperimentalTestApi::class)
class PointLayerUiTest {
    private val language = Locale.getDefault()
    private val bot = PointBot("a", "Shop helper", "s")
    private var state by mutableStateOf(PointingState(bot))
    private var pointer: DpOffset? by mutableStateOf(DpOffset(300.dp, 200.dp))

    @AfterTest
    fun setLanguage() = Locale.setDefault(language)

    private fun thing(role: PointRole, label: String, y: Int) = PointPick(PointSource("Numbers", role, label, label), ScreenBox(1_100, y, 400, 40), 7)

    /** On the second of two screens, 1,000 points to the right of the first. */
    private fun layer(language: String = "en", manyBots: Boolean = true, check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    Box(Modifier.size(900.dp, 600.dp)) { PointLayer(state, ScreenBox(1_000, 0, 900, 600), { pointer }, here = pointer != null, manyBots) { null } }
                }
            }
        }
        check()
    }

    private fun ComposeUiTest.sees(text: String) = onNodeWithText(text, useUnmergedTree = true).assertExists()
    private fun ComposeUiTest.missing(text: String) = onNodeWithText(text, useUnmergedTree = true).assertDoesNotExist()
    private fun ComposeUiTest.placeOf(text: String) = onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test
    fun theThingUnderThePointerIsNamedAboveIt() = layer {
        state = state.copy(hover = PointHover.Thing(thing(PointRole.ROW, "Electricity", 300)))
        sees("Numbers")
        val label = placeOf("Row, Electricity")
        assertTrue(label.left > 100.dp && label.bottom < 300.dp && label.top > 255.dp, "$label")
        state = state.copy(hover = PointHover.Thing(thing(PointRole.TEXT, "Total", 10)))
        assertTrue(placeOf("Total").top > 89.dp, "without room above, it covers neither the thing nor the bot's name")
        val large = thing(PointRole.TEXT, "Notes", 10).let { it.copy(box = it.box.copy(height = 500)) }
        state = state.copy(hover = PointHover.Thing(large))
        assertTrue(placeOf("Notes").run { top > 10.dp && bottom < 60.dp }, "a large one has room for it")
    }

    @Test
    fun theBotAndTheKeysAreThereAndNearThePointer() = layer {
        val name = placeOf("Shop helper")
        assertTrue(name.left in 300.dp..340.dp && name.top in 200.dp..230.dp, "$name")
        for (text in listOf("Click", "pick", "Shift", "add more", "Tab", "change bot", "Esc", "close")) sees(text)
        pointer = DpOffset(890.dp, 595.dp)
        assertTrue(placeOf("Shop helper").run { right <= 900.dp && bottom <= 600.dp }, "all of it stays in sight")
        pointer = null
        missing("Shop helper")
        missing("Click")
    }

    @Test
    fun withOneBotThereIsNoKeyToChangeIt() = layer(manyBots = false) { missing("Tab") }

    @Test
    fun everyRefusalSaysWhy() = layer {
        val texts = mapOf(
            PointRefusal.PASSWORD to "Password fields can't be picked.",
            PointRefusal.PRIVATE to "This window is private, so it can't be picked.",
            PointRefusal.SECRET to "This looks like a password or key, so it can't be picked.",
            PointRefusal.OWN_WINDOW to "Point and Ask works in other apps. Move Nadi Bot out of the way.",
            PointRefusal.UNCLEAR to "Can't tell which window is on top here.",
            PointRefusal.UNREADABLE to "Can't read this part of the screen.",
            PointRefusal.LOCKED to "Can't read this part of the screen.",
            PointRefusal.NO_PERMISSION to "Nadi Bot is not allowed to read the screen.",
        )
        assertEquals(PointRefusal.entries.toSet(), texts.keys)
        for ((why, text) in texts) {
            state = state.copy(hover = PointHover.Refused(why))
            sees(text)
        }
        state = state.copy(hover = PointHover.TooMany)
        sees("You can pick up to 8 things.")
    }

    @Test
    fun itIsInMalayToo() = layer("ms") {
        state = state.copy(hover = PointHover.Refused(PointRefusal.PASSWORD))
        for (text in listOf("Medan kata laluan tidak boleh dipilih.", "Klik", "tukar bot")) sees(text)
    }

    @Test
    fun onlyAClickOfTheMainButtonPicks() = runComposeUiTest {
        val picks = mutableListOf<Pair<Offset, Boolean>>()
        val add = { at: Offset, more: Boolean -> picks.add(at to more).let { } }
        setContent { Box(Modifier.size(300.dp).testTag("layer").onPick(add)) }
        onNodeWithTag("layer").performMouseInput { click(Offset(20f, 30f)) }
        onNodeWithTag("layer").performMouseInput {
            rightClick(Offset(50f, 50f))
            moveTo(Offset(60f, 60f))
            press(MouseButton.Primary)
            moveTo(Offset(90f, 90f))
            moveTo(Offset(60f, 60f))
            release(MouseButton.Primary)
        }
        assertEquals(listOf(Offset(20f, 30f) to false), picks, "neither the other button nor a drag")
        onNodeWithTag("layer").performKeyInput { keyDown(Key.ShiftLeft) }
        onNodeWithTag("layer").performMouseInput { click(Offset(70f, 80f)) }
        onNodeWithTag("layer").performKeyInput { keyUp(Key.ShiftLeft) }
        assertEquals(Offset(70f, 80f) to true, picks.last())
    }

    @Test
    fun theKeysDoWhatTheHintsSay() {
        val source = Canvas()
        fun pressed(code: Int, held: Int = 0) = PointKey.of(KeyEvent(source, KeyEvent.KEY_PRESSED, 0, held, code, KeyEvent.CHAR_UNDEFINED))
        fun typed(char: Char, held: Int = 0) = PointKey.of(KeyEvent(source, KeyEvent.KEY_TYPED, 0, held, KeyEvent.VK_UNDEFINED, char))
        assertEquals(PointKey.Close, pressed(KeyEvent.VK_ESCAPE))
        assertEquals(PointKey.ChangeBot(1) to PointKey.ChangeBot(-1), pressed(KeyEvent.VK_TAB) to pressed(KeyEvent.VK_TAB, InputEvent.SHIFT_DOWN_MASK))
        assertEquals(PointKey.Finish(), pressed(KeyEvent.VK_ENTER))
        assertEquals(PointKey.Finish("H"), typed('H', InputEvent.SHIFT_DOWN_MASK))
        for (none in listOf(pressed(KeyEvent.VK_A), pressed(KeyEvent.VK_SHIFT), typed('\t'), typed('\u001b'), typed('c', InputEvent.META_DOWN_MASK), typed('\u00e5', InputEvent.ALT_DOWN_MASK))) assertNull(none)
    }
}

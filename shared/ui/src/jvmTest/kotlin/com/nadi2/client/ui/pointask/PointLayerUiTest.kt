package com.nadi2.client.ui.pointask

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointHover
import com.nadi2.client.data.point.PointNote
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointPicture
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointRole
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.PointSource
import com.nadi2.client.data.point.PointingState
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the clear layer shows, and what the mouse and the keys do on it. */
@OptIn(ExperimentalTestApi::class)
class PointLayerUiTest {
    private val language = Locale.getDefault()
    private val bot = PointBot("a", "Shop helper", "s")
    private var state by mutableStateOf(PointingState(bot))
    private val writing = PointWriting()
    private var typed = 0
    private var sends = 0
    private val removed = mutableListOf<PointPick>()
    private val box = PointBox(writing, { null }, onType = { typed++ }, onRemove = { removed += it }, onSend = { sends++ })
    private val did = mutableListOf<String>()
    private val need = PictureNeed(systemVersion = 27, openSettings = { did += "settings" }, later = { did += "later" })
    private var pointer: DpOffset? by mutableStateOf(DpOffset(300.dp, 200.dp))

    @AfterTest
    fun setLanguage() = Locale.setDefault(language)

    private fun thing(role: PointRole, label: String, y: Int) = PointPick(PointSource("Numbers", role, label, label), ScreenBox(1_100, y, 400, 40), 7)

    /** On the second of two screens, 1,000 points to the right of the first. */
    private fun layer(language: String = "en", manyBots: Boolean = true, check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    Box(Modifier.size(900.dp, 600.dp)) { PointLayer(state, ScreenBox(1_000, 0, 900, 600), { pointer }, here = pointer != null, manyBots, { null }, box, need) }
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
            PointRefusal.NO_RECORDING to "Can't read this part of the screen.",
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

    private fun area(y: Int = 100, height: Int = 90, png: ByteArray = pngOf(400, 90)) =
        PointPick(PointSource("Numbers", PointRole.REGION, "Area", windowTitle = "December", picture = PointPicture(png, 400, height)), ScreenBox(1_100, y, 400, height), 7, marked = true)

    @Test
    fun itSaysThatAPictureWillBeSentBeforeItIsTaken() = layer {
        sees("Drag")
        sees("mark an area")
        state = state.copy(taking = area())
        sees("Numbers")
        sees("Sends a picture of this area")
        state = state.copy(taking = area().let { it.copy(source = it.source.copy(app = "")) })
        sees("Sends a picture of this area")
        missing("Numbers")
        state = state.copy(taking = null, hover = PointHover.Thing(area().copy(marked = false)))
        sees("Sends a picture of this")
        missing("Area")
    }

    @Test
    fun whyThereIsNoPictureIsSaidWhereItWasAskedFor() = layer {
        val texts = mapOf(
            PointRefusal.PASSWORD to "There is a password field in this area, so no picture was taken.",
            PointRefusal.PRIVATE to "There is a private window in this area, so no picture was taken.",
            PointRefusal.UNREADABLE to "The picture could not be taken. Try again.",
            PointRefusal.UNCLEAR to "Can't tell which window is on top here.",
            PointRefusal.OWN_WINDOW to "Point and Ask works in other apps. Move Nadi Bot out of the way.",
        )
        for ((why, text) in texts) {
            state = state.copy(note = PointNote(why, area().box, ScreenPlace(1_200.0, 150.0)))
            sees(text)
            missing("Not now")
        }
        val place = placeOf(texts.getValue(PointRefusal.OWN_WINDOW))
        pointer = DpOffset(700.dp, 400.dp)
        assertEquals(place, placeOf(texts.getValue(PointRefusal.OWN_WINDOW)), "it does not follow the pointer")
        state = state.copy(note = PointNote(PointRefusal.PRIVATE, area().box, ScreenPlace(900.0, 150.0)))
        missing(texts.getValue(PointRefusal.PRIVATE))
    }

    @Test
    fun whatToAllowForAPictureIsSaidWithAWayThere() = layer {
        state = state.copy(note = PointNote(PointRefusal.NO_RECORDING, area().box, ScreenPlace(1_200.0, 150.0)))
        sees("To send a picture of an area, allow Nadi Bot under Screen & System Audio Recording. You may need to reopen Nadi Bot after you allow it.")
        sees("You can still point at text without it.")
        onNodeWithText("Open System Settings").performClick()
        onNodeWithText("Not now").performClick()
        assertEquals(listOf("settings", "later"), did)
        field().assertIsFocused()
    }

    @Test
    fun theBoxIsThereWhileThePictureIsTakenAndStaysWhereItIs() = layer {
        field().assertIsFocused()
        writing.open = true
        writing.about = area().box
        state = state.copy(taking = area())
        field().assertIsFocused().performTextInput("Why?")
        fun send() = onNodeWithContentDescription("Send").getUnclippedBoundsInRoot()
        onNodeWithContentDescription("Taking the picture\u2026").assertExists()
        sees("Sends a picture of this area")
        val before = send()
        assertTrue(before.top > 190.dp, "under the area: $before")
        state = state.copy(taking = null, picks = listOf(area()))
        assertEquals(before, send(), "nothing moves when it comes")
        onNodeWithContentDescription("Taking the picture\u2026").assertDoesNotExist()
        writing.waits = true
        onNodeWithContentDescription("Sending").assertExists()
        field().performTextInput("x")
        assertEquals("Why?", writing.text.text.toString(), "it goes out as it was sent")
    }

    @Test
    fun theBoxSaysWhyItHasNoPicture() {
        val texts = mapOf(
            PointRefusal.PASSWORD to "There is a password field in this area, so no picture was taken.",
            PointRefusal.PRIVATE to "There is a private window in this area, so no picture was taken.",
            PointRefusal.UNREADABLE to "The picture could not be taken.",
            PointRefusal.LOCKED to "The picture could not be taken.",
            PointRefusal.UNCLEAR to "Can't tell which window is on top here.",
            PointRefusal.OWN_WINDOW to "Point and Ask works in other apps. Move Nadi Bot out of the way.",
        )
        layer {
            writing.open = true
            writing.about = area().box
            for ((why, text) in texts) {
                // Also where the button was let go off every screen.
                state = state.copy(note = PointNote(why, area().box, ScreenPlace(9_000.0, 9_000.0)))
                sees(text)
                sees("Your question can still go without a picture.")
                missing("Open System Settings")
                field().assertIsFocused()
            }
            state = state.copy(note = PointNote(PointRefusal.NO_RECORDING, area().box, ScreenPlace(1_200.0, 150.0)))
            sees("To send a picture of an area, allow Nadi Bot under Screen & System Audio Recording. You may need to reopen Nadi Bot after you allow it.")
            onNodeWithText("Open System Settings").performClick()
            onNodeWithText("Not now").performClick()
            assertEquals(listOf("settings", "later"), did)
            field().assertIsFocused().performTextInput("Why?")
            assertEquals("Why?", writing.text.text.toString())
        }
        state = state.copy(note = PointNote(PointRefusal.UNREADABLE, area().box, ScreenPlace(1_200.0, 150.0)))
        layer("ms") { for (text in listOf("Gambar tidak dapat diambil.", "Soalan anda masih boleh dihantar tanpa gambar.")) sees(text) }
    }

    /** The layer is 900 by 600, on a screen that begins at 1,000. */
    @Test
    fun theBoxIsInSightForEveryArea() = layer {
        writing.open = true
        fun send() = onNodeWithContentDescription("Send").getUnclippedBoundsInRoot()
        val under = ScreenBox(1_100, 100, 400, 90)
        for (box in listOf(under, ScreenBox(1_100, 500, 400, 90), ScreenBox(1_000, 0, 900, 600), ScreenBox(1_040, 30, 820, 560), ScreenBox(1_850, 100, 40, 90), ScreenBox(700, 100, 500, 90), ScreenBox(1_500, 300, 900, 500))) for (after in listOf(state.copy(taking = null), state.copy(taking = area().copy(box = box)))) {
            writing.about = box
            state = after
            waitForIdle()
            val at = send()
            assertTrue(at.left >= 300.dp && at.right <= 900.dp && at.top >= 0.dp && at.bottom <= 600.dp, "$box: $at")
            if (box == under) assertTrue(at.top > 190.dp, "$at") else if (box.y == 500) assertTrue(at.bottom < 500.dp, "above: $at")
        }
    }

    @Test
    fun theQuestionShowsAllOfEachPictureWithAWayToRemoveIt() = layer {
        writing.open = true
        writing.about = area().box
        state = state.copy(picks = listOf(area()))
        fun shown() = onAllNodesWithContentDescription("Area", useUnmergedTree = true)
        val one = shown().fetchSemanticsNodes().single().boundsInRoot
        assertEquals(400f / 90, one.width / one.height, 0.1f)
        sees("Sends a picture of this area")
        val place = onNodeWithContentDescription("Send").getUnclippedBoundsInRoot().left
        onNodeWithContentDescription("Remove Area").performClick()
        assertEquals(listOf(area().box), removed.map { it.box })
        field().assertIsFocused()
        state = state.copy(picks = listOf(area(), area(300).copy(marked = false), thing(PointRole.ROW, "Rent", 20)))
        assertEquals(2, shown().fetchSemanticsNodes().size)
        state = state.copy(picks = emptyList())
        assertEquals(0, shown().fetchSemanticsNodes().size)
        assertEquals(place, onNodeWithContentDescription("Send").getUnclippedBoundsInRoot().left, "the box stays where it was")
    }

    @Test
    fun aPictureCanBeRemovedOnlyWhileTheServerDoesNotHaveIt() = layer {
        writing.open = true
        state = state.copy(picks = listOf(area()))
        val offline = Nadi2Error.Network("")
        val removable = mapOf(
            PointSending.Writing to true, PointSending.Sending to false,
            PointSending.Failed(offline, mayHaveIt = true) to false, PointSending.Failed(offline, mayHaveIt = true, ofPicture = true) to true,
            PointSending.Failed(Nadi2Error.Http(400, "No"), mayHaveIt = false) to true,
        )
        for ((sending, can) in removable) {
            writing.sending = sending
            onNodeWithContentDescription("Remove Area").run { if (can) assertExists() else assertDoesNotExist() }
        }
    }

    @Test
    fun onceSomethingIsPickedTheHintsSayHowToAsk() = layer {
        missing("Enter")
        state = state.copy(picks = listOf(thing(PointRole.ROW, "Rent", 300)))
        sees("Enter")
        sees("ask")
    }

    private fun ComposeUiTest.field() = onNodeWithContentDescription("Message Shop helper")

    @Test
    fun whatIsTypedWhilePointingIsInTheQuestion() = layer {
        field().assertIsFocused()
        missing("Send")
        field().performTextInput("W")
        waitForIdle()
        assertEquals(1, typed)
        writing.open = true
        waitForIdle()
        field().assertIsFocused().performTextInput("hy?")
        assertEquals("Why?", writing.text.text.toString())
        assertEquals(1, typed)
        for (text in listOf("Click", "Shift")) missing(text)
        onNodeWithContentDescription("Send").performClick()
        assertEquals(1, sends)
    }

    @Test
    fun theQuestionIsUnderWhatWasPicked() = layer {
        writing.open = true
        fun place() = onNodeWithContentDescription("Send").getUnclippedBoundsInRoot()
        state = state.copy(picks = listOf(thing(PointRole.ROW, "Rent", 20), thing(PointRole.ROW, "Electricity", 300)))
        sees("Row, Electricity")
        missing("Row, Rent")
        assertTrue(place().run { top > 350.dp && bottom < 420.dp && right in 440.dp..480.dp }, "${place()}")
        state = state.copy(picks = listOf(thing(PointRole.ROW, "Last", 555)))
        assertTrue(place().bottom < 520.dp, "over it and its label where there is no room below: ${place()}")
        state = state.copy(picks = listOf(thing(PointRole.ROW, "Menu", 2)))
        assertTrue(place().top > placeOf("Row, Menu").bottom, "and never over its label")
        state = state.copy(picks = emptyList())
        assertTrue(place().run { top in 200.dp..230.dp && right in 640.dp..680.dp }, "at the pointer without a pick: ${place()}")
        pointer = DpOffset(890.dp, 590.dp)
        assertTrue(place().run { right <= 900.dp && bottom <= 600.dp }, "all of it in sight")
    }

    @Test
    fun whySomethingWasNotSentIsSaid() = layer {
        writing.open = true
        writing.text.setTextAndPlaceCursorAtEnd("Why?")
        fun refused(status: Int, code: String?, message: String) = Nadi2Error.Http(status, message, code)
        val texts = mapOf(
            refused(400, "POINT_SOURCE_REFUSED", "A picked item") to "Not sent. Something you picked looks like a password or key. Close this and pick something else.",
            refused(400, "BAD_REQUEST", "Things picked on screen can only be sent to your own chat with a bot.") to "Not sent. Others can read this bot's chat, so what is on your screen can't go there.",
            refused(400, "BAD_REQUEST", "Input validation failed") to "Not sent. The server did not accept this question.",
            Nadi2Error.Network("") to "Not sent. Could not reach the server. Check your connection.",
        )
        for ((error, text) in texts) {
            writing.sending = PointSending.Failed(error, mayHaveIt = false)
            sees(text)
            onNodeWithContentDescription("Try again").assertExists()
        }
        val pictures = mapOf(
            refused(400, "BAD_REQUEST", "No") to "Not sent. The server did not accept the picture. Remove it to send only your words.",
            refused(413, null, "Too large") to "Not sent. The server did not accept the picture. Remove it to send only your words.",
            refused(400, "BAD_REQUEST", "Things picked on screen can only be sent to your own chat with a bot.") to "Not sent. Others can read this bot's chat, so what is on your screen can't go there.",
            Nadi2Error.Network("") to "Not sent. Could not reach the server. Check your connection.",
        )
        for ((error, text) in pictures) {
            writing.sending = PointSending.Failed(error, mayHaveIt = false, ofPicture = true)
            sees(text)
        }
        writing.sending = PointSending.Failed(refused(400, "BAD_REQUEST", "The picked image is missing."), mayHaveIt = false)
        sees("Not sent. The server did not accept the picture. Remove it to send only your words.")
        field().performTextInput("!")
        assertEquals("Why?!", writing.text.text.toString())
        for (locked in listOf(PointSending.Failed(Nadi2Error.Network(""), mayHaveIt = true), PointSending.Sending)) {
            writing.sending = locked
            field().performTextInput("x")
            assertEquals("Why?!", writing.text.text.toString(), "the server may have it already as it is")
        }
        onNodeWithContentDescription("Sending").assertExists()
        onNodeWithContentDescription("Try again").assertDoesNotExist()
    }

    @Test
    fun itIsInMalayToo() = layer("ms") {
        state = state.copy(hover = PointHover.Refused(PointRefusal.PASSWORD))
        for (text in listOf("Medan kata laluan tidak boleh dipilih.", "Klik", "tukar bot")) sees(text)
    }

    @Test
    fun aClickPicksAndADragMarks() = runComposeUiTest {
        val picks = mutableListOf<Pair<Offset, Boolean>>()
        val drags = mutableListOf<Any>()
        val mouse = PointMouse({ at, more -> picks += at to more }, { from, to -> drags += from to to }, { at, more -> drags += at to more }, { drags += "stop" })
        var there by mutableStateOf(true)
        setContent { if (there) Box(Modifier.size(300.dp).testTag("layer").onPick(mouse)) { Box(Modifier.size(300.dp, 10.dp).testTag("button").clickable { }) } }
        onNodeWithTag("layer").performMouseInput { click(Offset(20f, 30f)) }
        onNodeWithTag("layer").performMouseInput {
            rightClick(Offset(50f, 50f))
            moveTo(Offset(60f, 60f))
            press(MouseButton.Primary)
            moveTo(Offset(61f, 62f))
            moveTo(Offset(90f, 90f))
            moveTo(Offset(60f, 60f))
            release(MouseButton.Primary)
        }
        assertEquals(listOf(Offset(20f, 30f) to false), picks, "neither the other button nor a drag")
        val from = Offset(60f, 60f)
        assertEquals(listOf<Any>(from to Offset(90f, 90f), from to from, from to false), drags, "a small move is not a drag yet, and a drag that comes back still is one")
        onNodeWithTag("button").performClick()
        assertEquals(1, picks.size, "a press on a button is not for the screen behind it")
        onNodeWithTag("layer").performKeyInput { keyDown(Key.ShiftLeft) }
        onNodeWithTag("layer").performMouseInput { click(Offset(70f, 80f)) }
        onNodeWithTag("layer").performKeyInput { keyUp(Key.ShiftLeft) }
        assertEquals(Offset(70f, 80f) to true, picks.last())
        onNodeWithTag("layer").performMouseInput {
            press(MouseButton.Primary)
            moveTo(Offset(150f, 150f))
        }
        there = false
        waitForIdle()
        assertEquals("stop", drags.last())
    }

    @Test
    fun theKeysDoWhatTheHintsSay() {
        val source = Canvas()
        fun pressed(code: Int, held: Int = 0, box: Boolean = false) = PointKey.of(KeyEvent(source, KeyEvent.KEY_PRESSED, 0, held, code, KeyEvent.CHAR_UNDEFINED), box)
        fun typed(char: Char, held: Int = 0) = PointKey.of(KeyEvent(source, KeyEvent.KEY_TYPED, 0, held, KeyEvent.VK_UNDEFINED, char), box = false)
        for (box in listOf(false, true)) assertEquals(PointKey.Close, pressed(KeyEvent.VK_ESCAPE, box = box))
        assertEquals(PointKey.ChangeBot(1) to PointKey.ChangeBot(-1), pressed(KeyEvent.VK_TAB) to pressed(KeyEvent.VK_TAB, InputEvent.SHIFT_DOWN_MASK))
        assertEquals(PointKey.Finish, pressed(KeyEvent.VK_ENTER))
        assertEquals(PointKey.Send to PointKey.Nothing, pressed(KeyEvent.VK_ENTER, box = true) to pressed(KeyEvent.VK_TAB, box = true))
        assertNull(pressed(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK, box = true), "a new line")
        for (none in listOf(pressed(KeyEvent.VK_A), pressed(KeyEvent.VK_SHIFT), typed('H', InputEvent.SHIFT_DOWN_MASK), typed('\u00e5', InputEvent.ALT_DOWN_MASK))) assertNull(none, "for the field")
    }

    @Test
    fun theAppsOwnShortcutsDoNothingOnTheLayer() {
        fun command(code: Int, name: String) = KeyChord(code, name, command = true).keptFromApp
        for ((code, name) in listOf(12 to "Q", 13 to "W", 43 to ",", 4 to "H", 45 to "N", 7 to "Q")) assertTrue(command(code, name), name)
        for ((code, name) in listOf(0 to "A", 8 to "C", 9 to "V", 7 to "X", 6 to "Z", 8 to "\u0421", 123 to "\u2190", 51 to "Delete")) assertFalse(command(code, name), "$name is the field's")
        assertFalse(KeyChord(12, "Q").keptFromApp)
    }
}

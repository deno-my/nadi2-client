package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.ui.bots.BotColor
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.components.lookWithColor
import com.nadi2.client.ui.components.lookWithShape
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The shapes and colours of the New bot and Edit bot forms. */
@OptIn(ExperimentalTestApi::class)
class BotLookPickerUiTest {
    private var value by mutableStateOf("#8457FF::shape_815")

    private fun ComposeUiTest.form(formFactor: Nadi2FormFactor, start: String = "#8457FF::shape_815") {
        value = start
        val actions = BotFormActions(onColor = { value = lookWithColor(value, it) }, onShape = { value = lookWithShape(value, it) })
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = formFactor) {
                CompositionLocalProvider(LocalReduceMotion provides true) {
                    val form = BotForm(name = "Writer", color = value)
                    if (formFactor == Nadi2FormFactor.DESKTOP) BotFormCard("Edit bot", "Save", form, "b1", actions) else BotFormSheetContent("Edit bot", "Save", form, "b1", actions)
                }
            }
        }
        waitForIdle()
    }

    private val shapes = listOf("Circle", "Rounded square", "Pebble", "Pill", "Egg", "Drop", "Triangle", "Diamond", "Hexagon", "Star", "Flower", "Clover", "Heart", "Cloud", "Ghost", "Cat", "Bear", "Bunny")
    private val colours = listOf("Tangerine", "Honey", "Lime", "Leaf", "Mint", "Teal", "Sky", "Cobalt", "Grape", "Lilac", "Bubblegum", "Rose", "Cherry", "Peach", "Milk", "Ink")

    @Test
    fun everyShapeAndColourCanBePickedByItsName() {
        for (formFactor in Nadi2FormFactor.entries) runComposeUiTest {
            form(formFactor)
            onNodeWithContentDescription("Flower").assertIsSelected()
            onNodeWithContentDescription("Grape").assertIsSelected()
            val seen = mutableSetOf<String>()
            for (name in shapes) {
                onNodeWithContentDescription(name).performScrollTo().performClick()
                waitForIdle()
                onNodeWithContentDescription(name).assertIsSelected()
                assertTrue(value.startsWith("#8457FF::shape_"), value)
                seen += value
            }
            assertEquals(BotShape.entries.map { "#8457FF::shape_${it.code}" }.toSet(), seen)
            onNodeWithContentDescription("Flower").assertIsNotSelected()
            for (name in colours) {
                onNodeWithContentDescription(name).performScrollTo().performClick()
                waitForIdle()
                onNodeWithContentDescription(name).assertIsSelected()
            }
            assertEquals("${BotColor.INK.hex}::shape_${BotShape.BUNNY.code}", value)
        }
    }

    @Test
    fun aColourThatIsNotOfferedShowsAsTheBotsOwnAndStays() = runComposeUiTest {
        form(Nadi2FormFactor.DESKTOP, "#A97EFE::shape_11")
        onNodeWithContentDescription("Custom colour").assertIsSelected()
        onNodeWithContentDescription("Pill").assertIsSelected()
        onNodeWithContentDescription("Sky").performClick()
        assertEquals("${BotColor.SKY.hex}::shape_11", value, "only the colour changes")
    }

    @Test
    fun theArrowKeysGoThroughTheShapes() = runComposeUiTest {
        form(Nadi2FormFactor.DESKTOP)
        onNodeWithContentDescription("Flower").requestFocus().assertIsFocused()
        fun press(key: Key) = onRoot().performKeyInput { pressKey(key) }.also { waitForIdle() }
        press(Key.DirectionRight)
        onNodeWithContentDescription("Clover").assertIsFocused()
        press(Key.DirectionUp)
        onNodeWithContentDescription("Pebble").assertIsFocused()
        press(Key.DirectionUp)
        onNodeWithContentDescription("Pebble").assertIsFocused()
        assertEquals("#8457FF::shape_815", value, "going past them picks none")
        press(Key.Spacebar)
        assertEquals("#8457FF::shape_4", value)
    }

    @Test
    fun aColourCodeIsTakenAsItIsTyped() = runComposeUiTest {
        form(Nadi2FormFactor.DESKTOP)
        onNodeWithContentDescription("Custom colour").performClick()
        waitForIdle()
        val field = onNode(hasSetTextAction() and hasContentDescription("Colour code"))
        field.performTextClearance()
        field.performTextInput("17a39")
        waitForIdle()
        assertEquals("#8457FF::shape_815", value)
        onNodeWithText(WRONG).assertDoesNotExist()
        field.performTextInput("8")
        waitForIdle()
        assertEquals("#17A398::shape_815", value)
        field.performTextInput("0")
        waitForIdle()
        onNodeWithText(WRONG).assertExists("seven are too many")
        field.performTextClearance()
        field.performTextInput("#12xy")
        waitForIdle()
        onNodeWithText(WRONG).assertExists()
        assertEquals("#17A398::shape_815", value, "what is wrong changes nothing")
        field.performTextClearance()
        field.performTextInput("#FFFFFF")
        waitForIdle()
        onNodeWithText(WRONG).assertDoesNotExist()
        assertEquals("#FFFFFF::shape_815", value)
        onNodeWithTag(COLOR_PICKER_TAG).assertExists()
        field.performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        onNodeWithTag(COLOR_PICKER_TAG).assertDoesNotExist()
        onNodeWithContentDescription("Custom colour").assertIsSelected()
    }

    @Test
    fun aScreenReaderAndTheKeyboardMoveTheColour() = runComposeUiTest {
        form(Nadi2FormFactor.DESKTOP, "#FF0000::shape_5")
        onNodeWithContentDescription("Custom colour").performClick()
        waitForIdle()
        fun set(name: String, to: Float) = onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.SetProgress) { it(to) }.also { waitForIdle() }
        set("Hue", 1 / 3f)
        assertEquals("#00FF00::shape_5", value)
        set("Brightness", 0.6f)
        assertEquals("#009900::shape_5", value)
        set("Strength", 0f)
        assertEquals("#999999::shape_5", value)
        assertEquals("60%", onNodeWithContentDescription("Brightness").fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        set("Strength", 1f)
        assertEquals("#009900::shape_5", value, "a grey remembers its hue")
        onNodeWithContentDescription("Hue").requestFocus().performKeyInput { repeat(5) { pressKey(Key.DirectionRight) } }
        waitForIdle()
        assertTrue(value != "#009900::shape_5", value)
    }

    @Test
    fun aWrongColourCodeKeepsThePhonesSheetOpen() = runComposeUiTest {
        val picked = PickedColor("#8457FF")
        var done: String? = null
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                CompositionLocalProvider(LocalReduceMotion provides true) { ColorSheetContent(picked, { "$it::shape_815" }, "b1", onCancel = {}) { done = picked.hex } }
            }
        }
        val field = onNode(hasSetTextAction() and hasContentDescription("Colour code"))
        field.performTextClearance()
        field.performTextInput("12")
        waitForIdle()
        onNodeWithText(WRONG).assertDoesNotExist()
        onNodeWithText("Done").performClick()
        waitForIdle()
        assertNull(done)
        onNodeWithText(WRONG).assertExists()
        field.performTextInput("3456")
        waitForIdle()
        onNodeWithText("Done").performClick()
        assertEquals("#123456", done)
    }

    @Test
    fun onlySixDigitsAreAColourCode() {
        assertEquals("#17A398", hexColorOf("17a398"))
        assertEquals("#17A398", hexColorOf(" #17A398 "))
        for (wrong in listOf("", "#", "17A39", "17A3980", "17A39G", "##17A398", "17 A398", "#FFF", "１２３４５６")) assertNull(hexColorOf(wrong), wrong)
    }

    private companion object {
        const val WRONG = "Enter 6 characters, using 0 to 9 and A to F. For example, #17A398."
    }
}

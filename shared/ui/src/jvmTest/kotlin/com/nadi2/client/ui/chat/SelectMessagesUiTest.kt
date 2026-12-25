package com.nadi2.client.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import com.nadi2.client.ui.ChatHeader
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Selecting several messages on a phone, to copy them together. */
@Suppress("DEPRECATION")
@OptIn(ExperimentalTestApi::class)
class SelectMessagesUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private val clipboard = object : ClipboardManager {
        var held: AnnotatedString? = null

        override fun getText() = held

        override fun setText(annotatedString: AnnotatedString) {
            held = annotatedString
        }
    }

    private fun ComposeUiTest.chat(form: Nadi2FormFactor) {
        val messages = listOf(
            FakeChat.message("m1", 1, "user", "Plan a day"),
            FakeChat.message("m2", 2, "bot", "Ferry at eight"),
            FakeChat.message("m3", 3, "user", "And lunch?"),
        )
        val store = FakeChat(messages).store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                    ChatScreen(store, ChatHeader("Nadi", "#2A92FE", group = false) {}, wide = form == Nadi2FormFactor.DESKTOP, onBack = {})
                }
            }
        }
        waitFor("And lunch?")
    }

    @Test
    fun theyAreCopiedOldestFirstAndTheMessageBoxComesBack() = runComposeUiTest {
        chat(Nadi2FormFactor.TOUCH)
        onNodeWithText("And lunch?").performTouchInput { longClick() }
        waitFor("Select messages")
        onNodeWithText("Select messages").performClick()
        waitFor("1 selected")
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithContentDescription("And lunch?").assertIsOn()
        onNodeWithContentDescription("Plan a day").assertIsOff().performClick()
        waitFor("2 selected")
        onNodeWithText("Copy").performClick()
        waitForIdle()
        assertEquals("Plan a day\n\nAnd lunch?", clipboard.held?.text)
        assertFalse(shows("2 selected"))
        onNode(hasSetTextAction()).assertExists()
    }

    @Test
    fun withNoneSelectedThereIsNothingToCopyAndCancelEnds() = runComposeUiTest {
        chat(Nadi2FormFactor.TOUCH)
        onNodeWithText("Ferry at eight").performTouchInput { longClick() }
        waitFor("Select messages")
        onNodeWithText("Select messages").performClick()
        waitFor("1 selected")
        onNodeWithContentDescription("Ferry at eight").performClick()
        waitFor("0 selected")
        onNodeWithText("Copy").assertIsNotEnabled()
        // A long press selects as a press does, and opens no menu.
        onNodeWithContentDescription("Ferry at eight").performTouchInput { longClick() }
        waitForIdle()
        assertFalse(shows("Select text"))
        onNodeWithText("Cancel").performClick()
        waitForIdle()
        onNode(hasSetTextAction()).assertExists()
        onNodeWithText("Ferry at eight").assertExists()
    }

    @Test
    fun aComputerDoesNotOfferIt() = runComposeUiTest {
        chat(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Ferry at eight").performMouseInput { rightClick() }
        waitFor("Copy")
        assertFalse(shows("Select messages"))
    }
}

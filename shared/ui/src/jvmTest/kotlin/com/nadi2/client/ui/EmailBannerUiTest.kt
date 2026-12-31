package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.needsyou.NeedsYouState
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.Locale
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/** The banner about an email that is not verified, in the chat list of a phone and of a computer. */
@OptIn(ExperimentalTestApi::class)
class EmailBannerUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val locale = Locale.getDefault()
    private val pressed = mutableListOf<String>()

    @AfterTest
    fun stop() {
        scope.cancel()
        Locale.setDefault(locale)
    }

    private class Words(val language: String, val unverified: String, val resend: String, val sent: String, val dismiss: String)

    private val english = Words("en", "Your email is not verified. Some features are disabled.", "Resend email", "Verification link sent", "Dismiss")
    private val malay = Words("ms", "E-mel anda belum disahkan. Sesetengah ciri dilumpuhkan.", "Hantar semula e-mel", "Pautan pengesahan dihantar", "Abaikan")

    private fun space(id: String, name: String) =
        """{"id":"$id","name":"$name","isDefault":${id == "home"},"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[
            {"id":"$id-writer","spaceId":"$id","name":"Writer","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,
            "parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}]}"""

    private fun ComposeUiTest.show(
        form: Nadi2FormFactor,
        notices: HomeNotices = HomeNotices(email = EmailNotice.UNVERIFIED),
        words: Words = english,
        spaces: Int = 2,
        width: Dp = if (form == Nadi2FormFactor.TOUCH) 390.dp else 300.dp,
    ) {
        val engine = MockEngine {
            val all = listOf(space("home", "Personal"), space("work", "Work")).take(spaces).joinToString(",")
            respond(
                """{"current":{"id":"home","name":"Personal","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[$all]}""",
                HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val store = ChatListStore({ AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine) }, scope)
        runBlocking { store.refresh() }
        setContent {
            ProvideAppLanguage(words.language) {
                Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
                    Box(Modifier.size(width, 700.dp)) {
                        ChatListPane(
                            store, wide = form == Nadi2FormFactor.DESKTOP,
                            tabs = store.state.value.list.takeIf { it.spaces.size > 1 }?.let { list -> { HomeSpaceTabs(list, "home", NeedsYouState(), onSelect = {}) } },
                            banner = { EmailBanner(notices, onResend = { pressed += "resend" }, onDismiss = { pressed += "dismiss" }) },
                        )
                    }
                }
            }
        }
    }

    private val SemanticsNodeInteraction.bounds: DpRect get() = getUnclippedBoundsInRoot()

    /** The words are all there: no line is cut or left out. */
    private fun SemanticsNodeInteraction.assertWhole() {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        val words = layout.layoutInput.text.text
        val last = layout.lineCount - 1
        assertEquals(words.length, layout.getLineEnd(last), words)
        assertTrue(layout.getLineBottom(last) <= layout.size.height + 1f, words)
        for (line in 0..last) {
            assertFalse(layout.isLineEllipsized(line), words)
            assertTrue(layout.getLineRight(line) <= layout.size.width + 1f, "$words: ${layout.getLineRight(line)} in ${layout.size}")
        }
    }

    /** The button under the words and level with their start, and the X at the top right of them. */
    private fun ComposeUiTest.assertLayout(words: Words) {
        val text = onNodeWithText(words.unverified).bounds
        val label = onNodeWithText(words.resend, useUnmergedTree = true).bounds
        val button = onNodeWithText(words.resend).bounds
        val dismiss = onNodeWithContentDescription(words.dismiss).bounds
        assertTrue(button.top >= text.bottom, "the button is under the words: $button, $text")
        assertTrue(abs((button.left - text.left).value) < 1f, "the button starts where the words do: $button, $text")
        assertTrue(label.left > button.left && label.right < button.right, "the label is inside the button: $label, $button")
        assertTrue(dismiss.left >= text.right, "the X is right of the words: $dismiss, $text")
        assertTrue(dismiss.top < text.bottom && dismiss.bottom <= button.bottom, "the X is at the top: $dismiss, $text")
        onNodeWithText(words.unverified).assertWhole()
        onNodeWithText(words.resend, useUnmergedTree = true).assertWhole()
    }

    private fun eachPlace(test: ComposeUiTest.(Nadi2FormFactor, Words) -> Unit) {
        for (form in listOf(Nadi2FormFactor.TOUCH, Nadi2FormFactor.DESKTOP)) for (words in listOf(english, malay)) runComposeUiTest { test(form, words) }
    }

    @Test
    fun theButtonHasItsOwnRowUnderTheWords() = eachPlace { form, words ->
        show(form, words = words)
        assertLayout(words)
    }

    @Test
    fun itFitsTheNarrowestPhone() {
        for (words in listOf(english, malay)) runComposeUiTest {
            show(Nadi2FormFactor.TOUCH, words = words, width = 320.dp)
            assertLayout(words)
        }
    }

    @Test
    fun aPhonesButtonsAreLargeEnoughToTouch() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH)
        for (button in listOf(onNodeWithText("Resend email"), onNodeWithContentDescription("Dismiss"))) {
            val at = button.bounds
            assertTrue(at.bottom - at.top >= 44.dp && at.right - at.left >= 44.dp, "$at")
        }
    }

    @Test
    fun itIsOverTheSpaceTabs() = eachPlace { form, words ->
        show(form, words = words)
        assertTrue(onNodeWithText(words.resend).bounds.bottom <= onNodeWithContentDescription("Personal").bounds.top)
    }

    @Test
    fun onAPhoneItIsUnderTheTopRow() {
        for (spaces in 1..2) runComposeUiTest {
            show(Nadi2FormFactor.TOUCH, spaces = spaces)
            assertTrue(onNodeWithText(english.unverified).bounds.top >= onNodeWithContentDescription("New bot").bounds.bottom)
        }
    }

    @Test
    fun withOneSpaceItIsInTheSamePlaceOverTheChats() {
        val tops = (1..2).map { spaces ->
            var top = 0.dp
            runComposeUiTest {
                show(Nadi2FormFactor.TOUCH, spaces = spaces)
                if (spaces == 1) onNodeWithContentDescription("Personal").assertDoesNotExist()
                assertTrue(onNodeWithText(english.resend).bounds.bottom <= onNodeWithText("Writer", useUnmergedTree = true).bounds.top)
                top = onNodeWithText(english.unverified).bounds.top
            }
            top
        }
        assertEquals(tops[0], tops[1])
    }

    @Test
    fun onceTheLinkIsSentItSaysSoInPlaceOfTheButton() = eachPlace { form, words ->
        show(form, HomeNotices(email = EmailNotice.SENT), words)
        onNodeWithText(words.resend).assertDoesNotExist()
        val text = onNodeWithText(words.unverified).bounds
        val sent = onNodeWithText(words.sent).bounds
        val dismiss = onNodeWithContentDescription(words.dismiss).bounds
        assertTrue(sent.top >= text.bottom && sent.left == text.left, "$sent, $text")
        assertTrue(dismiss.left >= text.right && dismiss.top < text.bottom, "$dismiss, $text")
        assertTrue(sent.bottom <= onNodeWithContentDescription("Personal").bounds.top)
        onNodeWithText(words.unverified).assertWhole()
        onNodeWithText(words.sent).assertWhole()
    }

    @Test
    fun anErrorIsBetweenTheWordsAndTheButton() = eachPlace { form, words ->
        show(form, HomeNotices(email = EmailNotice.UNVERIFIED, emailError = Nadi2Error.Http(422, "Wait a minute")), words)
        val error = onNodeWithText("Wait a minute", substring = true).bounds
        assertTrue(error.top >= onNodeWithText(words.unverified).bounds.bottom && error.bottom <= onNodeWithText(words.resend).bounds.top)
        assertLayout(words)
    }

    @Test
    fun itsButtonsDoWhatTheySayAndNotTwiceWhileSending() {
        for (form in listOf(Nadi2FormFactor.TOUCH, Nadi2FormFactor.DESKTOP)) {
            pressed.clear()
            runComposeUiTest {
                show(form)
                onNodeWithText("Resend email").performClick()
                onNodeWithContentDescription("Dismiss").performClick()
                assertEquals(listOf("resend", "dismiss"), pressed)
            }
            runComposeUiTest {
                show(form, HomeNotices(email = EmailNotice.UNVERIFIED, sending = true))
                onNodeWithText("Resend email").performClick()
                assertEquals(listOf("resend", "dismiss"), pressed)
            }
        }
    }
}

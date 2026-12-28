package com.nadi2.client.ui.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.LoginField
import com.nadi2.client.data.thread.LoginValue
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.datatransfer.StringSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SecretCardTest {
    private val login = MessagePart.Secret(
        SecretKind.LOGIN, "Sign in to Penang Hotels", "https://penanghotels.example",
        fields = listOf(LoginField("Username", hidden = false), LoginField("Password", hidden = true)),
    )
    private val key = MessagePart.Secret(SecretKind.API_KEY, "API key for Weather Data", "https://api.weatherdata.example")
    private val code = MessagePart.Secret(SecretKind.CODE, "Code for penanghotels.example", "https://penanghotels.example", detail = "Sent by text to your phone.")
    private val command = MessagePart.Secret(SecretKind.COMMAND, "Deploy key for the website")

    private fun ComposeUiTest.show(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, content: @Composable () -> Unit) =
        setContent { Nadi2Theme(darkTheme = false, formFactor = form) { content() } }

    private fun ComposeUiTest.card(card: MessagePart.Secret, access: CardAccess = CardAccess.OPEN, sent: CardSend? = null): List<String> {
        val calls = mutableListOf<String>()
        show { SecretCard(card, access, sent, { calls += "open" }, { calls += "send $it" }, { calls += "dismiss" }) }
        return calls
    }

    private fun ComposeUiTest.field(label: String) = onNode(hasSetTextAction() and hasContentDescription(label))

    /** What the field draws and tells assistive technology. */
    private fun ComposeUiTest.shown(label: String): String {
        val node = field(label).fetchSemanticsNode()
        if (node.config.getOrNull(SemanticsProperties.Password) != null) {
            assertFalse(SemanticsActions.CopyText in node.config)
            // Every secret here is typed as "typed-...": these strings hold object ids in hex, so a word such as "abc" turns up by chance.
            assertTrue(node.config.map { it.value.toString() }.none { "typed" in it })
            val drawn = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(drawn)
            assertTrue(drawn.single().layoutInput.text.all { it == '\u2022' })
        }
        return node.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    }

    @Test
    fun aKeyIsMaskedSentOnceAndForgotten() = runComposeUiTest {
        val calls = card(key)
        onNodeWithText("https://api.weatherdata.example").assertExists()
        onNodeWithText("Save").assertIsNotEnabled()
        field("API key").performTextInput("typed-key\n")
        assertEquals("•".repeat(shown("API key").length), shown("API key"))
        onNodeWithText("typed-key", substring = true).assertDoesNotExist()
        onNodeWithText("Save").performClick()
        assertEquals(listOf("send typed-key"), calls)
        assertEquals("", shown("API key"))
        onNodeWithText("Dismiss").performClick()
        assertEquals("dismiss", calls.last())
    }

    /** A made-up key of several lines, as an editor on Windows copies it. */
    private val pasted = "-----BEGIN typed KEY-----\r\ntyped-line-1\r\n  typed-line-2 \r\n\r\n-----END typed KEY-----\r\n"

    private fun holding(text: String) = object : Clipboard {
        override val nativeClipboard: NativeClipboard get() = error("not used")
        override suspend fun getClipEntry() = ClipEntry(StringSelection(text))
        override suspend fun setClipEntry(clipEntry: ClipEntry?) = error("A secret is not copied")
    }

    private fun aCommandValue(form: Nadi2FormFactor) = runComposeUiTest {
        val calls = mutableListOf<String>()
        fun paste() {
            field("Value").performSemanticsAction(SemanticsActions.PasteText)
            // The clipboard is read on another thread.
            waitUntil { shown("Value").isNotEmpty() }
        }
        show(form) {
            CompositionLocalProvider(LocalClipboard provides holding(pasted)) {
                SecretCard(command, CardAccess.OPEN, null, { calls += "open" }, { calls += "send $it" }, { calls += "dismiss" })
            }
        }
        assertEquals("", shown("Value"))
        onNodeWithText("Save").assertIsNotEnabled()
        field("Value").performTextInput("typed-value ")
        onNodeWithText("Save").performClick()
        assertEquals("send typed-value ", calls.last())
        assertEquals("", shown("Value"))

        paste()
        assertEquals("\u2022".repeat(pasted.length), shown("Value"))
        onNodeWithText("typed", substring = true).assertDoesNotExist()
        onNodeWithText("Save").performClick()
        assertEquals("send -----BEGIN typed KEY-----\ntyped-line-1\n  typed-line-2 \n\n-----END typed KEY-----\n", calls.last())
        assertEquals("", shown("Value"))

        paste()
        onNodeWithText("Dismiss").performClick()
        assertEquals("dismiss", calls.last())
        assertEquals("", shown("Value"))
        assertEquals(3, calls.size)
    }

    @Test
    fun aCommandValueKeepsItsLinesOnAComputer() = aCommandValue(Nadi2FormFactor.DESKTOP)

    @Test
    fun aCommandValueKeepsItsLinesOnAPhone() = aCommandValue(Nadi2FormFactor.TOUCH)

    /** What a command card sends when [text] is pasted into it. */
    private fun sentAfterPasting(text: String): String {
        val calls = mutableListOf<String>()
        runComposeUiTest {
            show {
                CompositionLocalProvider(LocalClipboard provides holding(text)) {
                    SecretCard(command, CardAccess.OPEN, null, {}, { calls += it }, {})
                }
            }
            field("Value").performSemanticsAction(SemanticsActions.PasteText)
            waitUntil { shown("Value").isNotEmpty() }
            onNodeWithText("Save").performClick()
        }
        return calls.single()
    }

    @Test
    fun aTokenIsSentWithoutTheLfAfterIt() {
        assertEquals("typed-token", sentAfterPasting("typed-token\n"))
        assertEquals(" typed token ", sentAfterPasting(" typed token \n\n"))
    }

    @Test
    fun aTokenIsSentWithoutTheCrlfAfterIt() = assertEquals("typed-token", sentAfterPasting("typed-token\r\n"))

    @Test
    fun aKeyOfSeveralLinesKeepsItsLastLineBreak() {
        assertEquals("typed-1\ntyped-2\n", sentAfterPasting("typed-1\ntyped-2\n"))
        assertEquals("typed-1\ntyped-2\n", sentAfterPasting("typed-1\r\ntyped-2\r\n"))
    }

    @Test
    fun aKeyIsStillOneLine() = runComposeUiTest {
        val calls = card(key)
        field("API key").performTextInput("typed-\r\nkey\n")
        onNodeWithText("Save").performClick()
        assertEquals(listOf("send typed-key"), calls)
    }

    /** No text is drawn that only names or hints at the field: a screen reader still hears its label. */
    @Test
    fun everyFieldStartsBlank() = runComposeUiTest {
        var card by mutableStateOf(key)
        show { SecretCard(card, CardAccess.OPEN, null, {}, {}, {}) }
        for ((asked, label) in listOf(key to "API key", key.copy(kind = SecretKind.PASSWORD) to "Password", code to "Code", command to "Value")) {
            card = asked
            assertEquals("", shown(label))
            onNodeWithText(label).assertDoesNotExist()
        }
    }

    /** A bot can see a login's username, so only a key, a password and a value for commands say that it sees nothing. */
    @Test
    fun theNoteSaysWhoSeesWhatIsTyped() = runComposeUiTest {
        var card by mutableStateOf(key)
        show { SecretCard(card, CardAccess.OPEN, null, {}, {}, {}) }
        for (asked in listOf(key, key.copy(kind = SecretKind.PASSWORD), command)) {
            card = asked
            onNodeWithText("The bot never sees what you type.").assertExists()
        }
        card = code
        onNodeWithText("Used once and never saved.").assertExists()
        onNodeWithText("The bot never sees what you type.").assertDoesNotExist()
    }

    @Test
    fun aCodeHasToLookLikeOne() = runComposeUiTest {
        val calls = card(code)
        onNodeWithText("Only enter a code penanghotels.example sent you.").assertExists()
        onNodeWithText("Sent by text to your phone.").assertExists()
        field("Code").performTextInput("12")
        onNodeWithText("Continue").assertIsNotEnabled()
        field("Code").performTextInput("3 456")
        onNodeWithText("Continue").assertIsEnabled().performClick()
        assertEquals(listOf("send 123 456"), calls)
    }

    @Test
    fun aLoginOpensItsForm() = runComposeUiTest {
        val calls = card(login)
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithText("Continue").performClick()
        assertEquals(listOf("open"), calls)
    }

    private fun loginForm(form: Nadi2FormFactor) = runComposeUiTest {
        val sent = mutableListOf<Pair<List<LoginValue>, Boolean>>()
        var state by mutableStateOf<CardSend?>(null)
        val typed = LoginFormState(login.fields)
        show(form) {
            val onSend = { values: List<LoginValue>, remember: Boolean -> sent += values to remember }
            if (form == Nadi2FormFactor.DESKTOP) LoginFormCard(login, typed, state, onSend, {}, {}) else LoginFormSheet(login, typed, state, onSend, {}, {})
        }
        onNodeWithText("Save").assertIsNotEnabled()
        onNodeWithText("What you type is never put in the chat.").assertExists()
        // The label is above the field, once, and the field itself is blank.
        for (label in listOf("Username", "Password")) {
            onNodeWithText(label).assertExists()
            assertEquals("", shown(label))
        }
        field("Username").performTextInput("aina")
        field("Password").performTextInput("typed-1")
        assertEquals("aina", shown("Username"))
        assertEquals("•".repeat(7), shown("Password"))
        onNodeWithText("Save").performClick()
        val (values, remember) = sent.single()
        assertEquals(listOf("Username=aina", "Password=typed-1"), values.map { "${it.label}=${it.value}" })
        assertTrue(remember)
        assertEquals("", shown("Password"))

        // A failure says so; the form is empty, and can be sent to use once.
        state = CardSend("", CardError.Offline)
        onNodeWithText("Not sent. Check your connection and try again.").assertExists()
        field("Username").performTextInput("aina")
        field("Password").performTextInput("typed-2")
        onNodeWithContentDescription("Save to Vault").performClick()
        onNodeWithText("Continue").performClick()
        assertFalse(sent.last().second)
    }

    @Test
    fun theLoginFormOnAComputer() = loginForm(Nadi2FormFactor.DESKTOP)

    @Test
    fun theLoginFormOnAPhone() = loginForm(Nadi2FormFactor.TOUCH)

    @Test
    fun howCardsEnd() = runComposeUiTest {
        var card by mutableStateOf(login.copy(answered = true))
        show { SecretCard(remember(card) { card }, CardAccess.CLOSED, null, {}, {}, {}) }
        onNodeWithText("Saved").assertExists()
        card = login.copy(answered = true, remembered = false)
        onNodeWithText("Sent").assertExists()
        card = code.copy(answered = true)
        onNodeWithText("Sent").assertExists()
        card = key.copy(answered = true, dismissed = true)
        onNodeWithText("Dismissed").assertExists()
        card = key
        onNodeWithText("No longer active").assertExists()
        onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun siteInitialsComeFromTheSite() {
        assertEquals("PH", siteInitials("Sign in to Penang Hotels", "penanghotels.example"))
        assertEquals("E", siteInitials("Example sign-in", "login.example.test"))
        assertEquals("L", siteInitials("Please sign in", "login.example.test"))
    }
}

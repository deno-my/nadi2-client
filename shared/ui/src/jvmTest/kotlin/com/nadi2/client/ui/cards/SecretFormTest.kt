package com.nadi2.client.ui.cards

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.vault.VaultAuth
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.VaultKind
import com.nadi2.client.data.vault.VaultRules
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The card and the form of a payment card and of a contact. The card number is a well-known test number, and every other value is made up. */
@OptIn(ExperimentalTestApi::class)
class SecretFormTest {
    private val card = MessagePart.Secret(SecretKind.CARD, "Payment card for Penang Hotels")
    private val contact = MessagePart.Secret(SecretKind.CONTACT, "Contact details for the booking")
    private val home = VaultItem("home", auth = VaultAuth("contact"), title = "Home")
    private val cardFields = listOf("Card number", "Expiry", "Security code", "Name on card")
    private val contactFields = listOf("Full name", "Address", "Address line 2", "City", "State or region", "ZIP or postal code", "Country", "Phone", "Email")

    private val sent = mutableListOf<String>()
    private var dismissed = 0
    private var closed = 0
    private var fail: () -> Unit = {}
    private var state by mutableStateOf<CardSend?>(null)

    private fun ComposeUiTest.open(asked: MessagePart.Secret, form: Nadi2FormFactor, contacts: List<VaultItem> = emptyList()): SecretFormState {
        val typed = SecretFormState(asked.kind.vaultKind!!)
        val onSend = { value: String, failed: () -> Unit -> sent += value; fail = failed }
        val onDismiss = { failed: () -> Unit -> dismissed++; fail = failed }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                if (form == Nadi2FormFactor.DESKTOP) SecretFormCard(asked, typed, state, contacts, onSend, onDismiss, { closed++ })
                else SecretFormSheet(asked, typed, state, contacts, onSend, onDismiss, { closed++ })
            }
        }
        return typed
    }

    private fun ComposeUiTest.field(label: String) = onNode(hasSetTextAction() and hasContentDescription(label))

    private fun ComposeUiTest.shown(label: String) = field(label).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    private fun ComposeUiTest.type(label: String, text: String) = field(label).performScrollTo().performTextReplacement(text)

    private fun ComposeUiTest.typeCard() {
        type("Card number", "4242 4242 4242 4242")
        type("Expiry", "0830")
        type("Security code", "123")
        type("Name on card", "Aina Rahman")
    }

    private val typedCard = """{"number":"4242424242424242","expMonth":8,"expYear":2030,"cvc":"123","name":"Aina Rahman"}"""

    @Test
    fun theCardHasOnlyContinueAndDismiss() = runComposeUiTest {
        var shown by mutableStateOf(card)
        val calls = mutableListOf<String>()
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { SecretCard(shown, CardAccess.OPEN, null, { calls += "open" }, { calls += "send" }, { calls += "dismiss" }) } }
        for ((asked, kind) in listOf(card to "Card", contact to "Contact")) {
            shown = asked
            onNodeWithText(asked.text).assertExists()
            onNodeWithText(kind).assertExists()
            onNode(hasSetTextAction()).assertDoesNotExist()
            onNodeWithText("Continue").performClick()
            onNodeWithText("Dismiss").performClick()
        }
        assertEquals(listOf("open", "dismiss", "open", "dismiss"), calls)
        shown = card.copy(answered = true)
        onNodeWithText("Saved").assertExists()
        shown = contact.copy(answered = true, dismissed = true)
        onNodeWithText("Dismissed").assertExists()
        onNodeWithText("Continue").assertDoesNotExist()
    }

    @Test
    fun everyFieldStartsBlank() {
        for (form in Nadi2FormFactor.entries) for ((asked, fields) in listOf(card to cardFields, contact to contactFields)) runComposeUiTest {
            open(asked, form, listOf(home))
            for (label in fields) {
                onNodeWithText(label).assertExists()
                assertEquals("", shown(label), label)
            }
            for (hint in listOf("1234 5678 9012 3456", "MM/YY", "123", "Paste", "None", "Home")) onNodeWithText(hint).assertDoesNotExist()
            onNodeWithText("Save").assertIsNotEnabled()
            onNodeWithText("What you type is never put in the chat.").assertExists()
            onNodeWithText("The bot never sees what you type.").assertDoesNotExist()
        }
    }

    @Test
    fun aCardIsCheckedAsTheVaultDoes() = runComposeUiTest {
        open(card, Nadi2FormFactor.DESKTOP)
        type("Card number", "4242 4242 4242 4242")
        onNodeWithText("Save").assertIsNotEnabled()
        type("Expiry", "08/30")
        onNodeWithText("Save").assertIsEnabled()
        type("Card number", "4242 4242 4242 4241")
        onNodeWithText("Save").assertIsNotEnabled()
        type("Card number", "4242 4242 4242 4242")
        type("Security code", "12")
        onNodeWithText("Save").assertIsNotEnabled()
        type("Security code", "123")
        onNodeWithText("Save").assertIsEnabled()
        type("Expiry", "13/30")
        onNodeWithText("Save").assertIsNotEnabled()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun theNumberIsReadableAndTheCodeIsHiddenUntilTheEyeIsPressed() = runComposeUiTest {
        open(card, Nadi2FormFactor.TOUCH)
        typeCard()
        assertEquals("4242 4242 4242 4242", shown("Card number"))
        assertEquals("•••", shown("Security code"))
        onNodeWithContentDescription("Show").performClick()
        assertEquals("123", shown("Security code"))
    }

    @Test
    fun aDoubleTapSendsOnceAndAFailureKeepsWhatWasTyped() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            sent.clear()
            state = null
            open(card, form)
            typeCard()
            val save = onNodeWithText("Save")
            save.performClick()
            save.performClick()
            assertEquals(listOf(typedCard), sent)
            // A reload can lose that it is on its way.
            state = null
            save.assertIsNotEnabled()
            onNodeWithText("Dismiss request").assertIsNotEnabled()

            state = CardSend("", CardError.Offline)
            fail()
            onNodeWithText("Not sent. Check your connection and try again.").assertIsDisplayed()
            assertEquals("4242 4242 4242 4242", shown("Card number"))
            assertEquals("Aina Rahman", shown("Name on card"))
            assertEquals("•••", shown("Security code"))
            save.performClick()
            assertEquals(listOf(typedCard, typedCard), sent)
        }
    }

    @Test
    fun anErrorStaysInSightOverALongFormOnAPhone() = runComposeUiTest {
        open(contact, Nadi2FormFactor.TOUCH)
        type("Full name", "Aina Rahman")
        onNodeWithText("Save").performClick()
        state = CardSend("", CardError.VaultFull)
        fail()
        onNodeWithText("Dismiss request").performScrollTo()
        onNodeWithText("Your Vault is full. Remove items you no longer need, then try again.").assertIsDisplayed()
        onNodeWithText("Save").assertIsDisplayed()
    }

    /** What went wrong before the form was opened is not about what is typed in it now. */
    @Test
    fun aNewFormDoesNotRepeatAnOldError() = runComposeUiTest {
        state = CardSend("", CardError.Offline)
        open(card, Nadi2FormFactor.DESKTOP)
        onNodeWithText("Not sent. Check your connection and try again.").assertDoesNotExist()
    }

    @Test
    fun aContactSendsOnlyWhatIsFilledIn() = runComposeUiTest {
        open(contact, Nadi2FormFactor.DESKTOP)
        type("Full name", " Aina Rahman ")
        type("Email", "aina@example.com")
        onNodeWithText("Save").performClick()
        assertEquals(listOf("""{"name":"Aina Rahman","email":"aina@example.com"}"""), sent)
    }

    @Test
    fun billingIsAChoiceWithAWayBack() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            sent.clear()
            state = null
            open(card, form, listOf(home))
            typeCard()
            val billing = { onNodeWithContentDescription("Billing address").performScrollTo() }
            billing().performClick()
            onNodeWithText("Home").performClick()
            onNodeWithText("Home").assertExists()
            onNodeWithText("Save").performClick()
            assertEquals(typedCard.dropLast(1) + ""","billing":"home"}""", sent.last())
            fail()

            billing().performClick()
            onAllNodesWithText("None").onLast().performClick()
            onNodeWithText("Home").assertDoesNotExist()
            onNodeWithText("None").assertDoesNotExist()
            onNodeWithText("Save").performClick()
            assertEquals(typedCard, sent.last())
        }
    }

    @Test
    fun withoutSavedContactsThereIsNoBillingAddress() = runComposeUiTest {
        open(card, Nadi2FormFactor.DESKTOP)
        onNodeWithText("Billing address").assertDoesNotExist()
    }

    @Test
    fun theRequestIsDismissedOnceAndCancelOnlyCloses() = runComposeUiTest {
        open(contact, Nadi2FormFactor.DESKTOP)
        onNodeWithText("Cancel").performClick()
        assertEquals(1 to 0, closed to dismissed)
        repeat(2) { onNodeWithText("Dismiss request").performClick() }
        assertEquals(1, dismissed)
        onNodeWithText("Save").assertIsNotEnabled()
        fail()
        onNodeWithText("Dismiss request").assertIsEnabled()
        assertEquals(emptyList(), sent)
    }

    /** However it closes, by a save, Cancel, a dismissal or leaving the chat, the form goes from the screen and is emptied. */
    @Test
    fun nothingTypedOutlivesTheForm() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            var shown by mutableStateOf(true)
            val typed = SecretFormState(VaultKind.CARD)
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = form) {
                    if (shown) SecretFormHost(card, null, { listOf(home) }, { _, _ -> }, { }, { shown = false }, typed)
                }
            }
            waitForIdle()
            typeCard()
            typed.editor.billing = "home"
            assertTrue(typed.ready)
            onNodeWithText("Cancel").performClick()
            waitForIdle()
            assertFalse(shown)
            typed.editor.run {
                for (field in listOf(cardNumber, expiry, code, cardName)) {
                    assertEquals("", field.text.toString())
                    assertFalse(field.undoState.canUndo)
                }
                assertNull(billing)
            }
        }
    }

    @Test
    fun aContactIsEmptiedWhole() {
        val typed = SecretFormState(VaultKind.CONTACT)
        for (part in VaultRules.CONTACT_PARTS.keys) typed.editor.contact.getValue(part).edit { append("x") }
        val value = typed.take()!!
        assertEquals(VaultRules.CONTACT_PARTS.size, value.split(":\"x\"").size - 1)
        assertFalse(value in typed.toString())
        assertNull(typed.take())
        typed.clear()
        assertTrue(typed.editor.contact.values.all { it.text.isEmpty() })
    }
}

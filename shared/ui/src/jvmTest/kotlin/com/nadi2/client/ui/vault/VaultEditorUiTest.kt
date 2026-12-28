package com.nadi2.client.ui.vault

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.vault.VaultAuth
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.VaultKind
import com.nadi2.client.ui.AccountDataViewModel
import com.nadi2.client.ui.FakeAccountData
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The form of a Vault item, as it is drawn. */
@OptIn(ExperimentalTestApi::class)
class VaultEditorUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val account = FakeAccountData(known = true)
    private val model = VaultViewModel(FakeVaultApi(account), { AccountDataViewModel(account, { Nadi2Result.Success(null) }, {}, it) }, scope = scope)

    @AfterTest
    fun stop() = scope.cancel()

    private fun editor(kind: VaultKind, item: VaultItem? = null) = VaultEditor(kind, item, item?.title.orEmpty(), null, "Username" to "Password", emptySet(), limitsBots = false)

    private fun ComposeUiTest.top(text: String) = onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private val valueNote = "Bots never see what you type here."
    private val loginNote = "Bots never see hidden fields."

    /** Which of the two notes each form has. The bots see some of a card and all of a contact. */
    @Test
    fun onlyFormsWithAHiddenValueSayWhatBotsSee() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            var shown by mutableStateOf(editor(VaultKind.LOGIN))
            setContent { Nadi2Theme(darkTheme = false, formFactor = form) { VaultEditorPage(model, VaultState(), shown) } }
            val notes = mapOf(VaultKind.LOGIN to loginNote, VaultKind.API_KEY to valueNote, VaultKind.VARIABLE to valueNote, VaultKind.CARD to null, VaultKind.CONTACT to null)
            for (kind in VaultKind.entries) {
                shown = editor(kind)
                for (note in listOf(valueNote, loginNote)) if (note == notes.getValue(kind)) onNodeWithText(note).assertExists() else onNodeWithText(note).assertDoesNotExist()
            }
        }
    }

    @Test
    fun theNoteIsRightUnderTheValueAndASavedOneKeepsItsHelp() = runComposeUiTest {
        val saved = VaultItem("deploy-token", auth = VaultAuth("command"), title = "Token")
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { VaultEditorPage(model, VaultState(), editor(VaultKind.VARIABLE, saved)) } }
        val field = onNode(hasSetTextAction() and hasContentDescription("Value")).fetchSemanticsNode().positionInRoot.y
        assertTrue(field < top(valueNote))
        assertTrue(top(valueNote) < top("Leave it empty to keep the saved value."))
    }

    @Test
    fun aLoginSaysItOnceUnderItsFields() = runComposeUiTest {
        val login = editor(VaultKind.LOGIN).also { it.login += LoginFieldEditor("PIN", "", hidden = true) }
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { VaultEditorPage(model, VaultState(), login) } }
        assertEquals(3, login.login.size)
        val last = onNode(hasSetTextAction() and hasContentDescription("PIN")).fetchSemanticsNode().positionInRoot.y
        assertTrue(last < top(loginNote))
        assertTrue(top(loginNote) < top("Add field"))
    }
}

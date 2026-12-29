package com.nadi2.client.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.VaultKind
import com.nadi2.client.ui.LockNote
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.secret_login_note
import com.nadi2.client.ui.resources.secret_save
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.vault.CardFields
import com.nadi2.client.ui.vault.ContactFields
import com.nadi2.client.ui.vault.VaultEditor
import org.jetbrains.compose.resources.stringResource

/** The kind of Vault item a request fills in with the Vault's own fields; null for the other requests. */
internal val SecretKind.vaultKind: VaultKind?
    get() = when (this) {
        SecretKind.CARD -> VaultKind.CARD
        SecretKind.CONTACT -> VaultKind.CONTACT
        else -> null
    }

/**
 * What is typed into the form of a payment card or a contact. It lives only as long as the form is
 * open. A send that fails leaves it there, as it is much to type again.
 */
@Stable
class SecretFormState(kind: VaultKind) {
    internal val editor = VaultEditor(kind, null, "", null, "" to "", emptySet(), limitsBots = false)

    /** Something is on its way. What the chat knows of it can go with a reload, so the form remembers it too. */
    var busy by mutableStateOf(false)
        private set

    /** Something was sent from here, so the form also says what became of it. */
    var tried by mutableStateOf(false)
        private set

    val ready: Boolean get() = !busy && editor.result() != null

    /** The value to send, once: null while something is missing or already on its way. */
    fun take(): String? = if (busy) null else editor.result()?.value?.also { start() }

    /** Whether the request can be dismissed now. */
    fun startDismissing(): Boolean = !busy.also { if (!it) start() }

    /** What was sent did not go through, and can be sent again. */
    fun failed() {
        busy = false
    }

    fun clear() = editor.clear()

    private fun start() {
        busy = true
        tried = true
    }
}

/**
 * The form that the card of a payment card or a contact opens: a sheet on a phone, a dialog on a
 * computer. [onSend] and [onDismissRequest] get what to call when it did not go through; otherwise
 * the form is closed. [contacts] reads the saved contacts a card can bill to.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecretFormHost(
    card: MessagePart.Secret,
    sent: CardSend?,
    contacts: suspend () -> List<VaultItem>,
    onSend: (value: String, failed: () -> Unit) -> Unit,
    onDismissRequest: (failed: () -> Unit) -> Unit,
    onClose: () -> Unit,
    // Not saved with the screen's state: what is typed must not outlive the form.
    form: SecretFormState = remember(card.kind) { SecretFormState(card.kind.vaultKind ?: VaultKind.CONTACT) },
) {
    DisposableEffect(form) { onDispose { form.clear() } }
    val billable by produceState(emptyList<VaultItem>(), form) { if (card.kind == SecretKind.CARD) value = contacts() }
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(onClose) { SecretFormCard(card, form, sent, billable, onSend, onDismissRequest, onClose) }
    } else {
        Nadi2BottomSheet(onClose) { SecretFormSheet(card, form, sent, billable, onSend, onDismissRequest, onClose, Modifier.fillMaxHeight(SHEET_HEIGHT)) }
    }
}

@Composable
fun SecretFormCard(
    card: MessagePart.Secret,
    form: SecretFormState,
    sent: CardSend?,
    contacts: List<VaultItem>,
    onSend: (value: String, failed: () -> Unit) -> Unit,
    onDismissRequest: (failed: () -> Unit) -> Unit,
    onClose: () -> Unit,
) = FormDialog(card, actions(form, sent, onSend, onDismissRequest, onClose)) { SecretFormFields(form, sent, contacts) }

@Composable
fun SecretFormSheet(
    card: MessagePart.Secret,
    form: SecretFormState,
    sent: CardSend?,
    contacts: List<VaultItem>,
    onSend: (value: String, failed: () -> Unit) -> Unit,
    onDismissRequest: (failed: () -> Unit) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) = FormSheet(card, actions(form, sent, onSend, onDismissRequest, onClose), modifier) { SecretFormFields(form, sent, contacts) }

@Composable
private fun actions(
    form: SecretFormState,
    sent: CardSend?,
    onSend: (value: String, failed: () -> Unit) -> Unit,
    onDismissRequest: (failed: () -> Unit) -> Unit,
    onClose: () -> Unit,
): FormActions {
    val busy = form.busy || sent?.busy == true
    return FormActions(
        saveLabel = stringResource(Res.string.secret_save), ready = form.ready && !busy, busy = busy,
        onSave = { if (!busy) form.take()?.let { onSend(it, form::failed) } },
        onDismissRequest = { if (!busy && form.startDismissing()) onDismissRequest(form::failed) },
        onClose = onClose,
        // The fields can be longer than the screen, so this stays out of what scrolls.
        status = if (form.tried && sent != null) ({ CardSendLine(sent) }) else null,
    )
}

@Composable
private fun SecretFormFields(form: SecretFormState, sent: CardSend?, contacts: List<VaultItem>) {
    val desktop = Nadi2Theme.isDesktop
    val on = !form.busy && sent?.busy != true
    Column(verticalArrangement = Arrangement.spacedBy(if (desktop) 12.dp else 16.dp)) {
        // On a phone the keyboard would cover half of the form before it is read.
        if (form.editor.kind == VaultKind.CARD) CardFields(form.editor, contacts, on, asked = true, focuses = desktop)
        else ContactFields(form.editor, on, asked = true, focuses = desktop)
        LockNote(stringResource(Res.string.secret_login_note))
    }
}

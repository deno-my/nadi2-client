package com.nadi2.client.ui.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.waitsForPerson
import com.nadi2.client.data.vault.VaultItem
import kotlinx.coroutines.launch

/**
 * The [CardHost] of [store]'s chat, whose [state] this is. It also draws the form a card opens, so that
 * a card that scrolls out of view does not close it.
 */
@Composable
internal fun chatCardHost(
    store: ThreadStore,
    state: ThreadState,
    onConnectApp: (message: ChatMessage, card: MessagePart.AppConnect) -> Unit,
    /** The contacts of the Vault a payment card's form can fill in. */
    billingContacts: suspend () -> List<VaultItem>,
): CardHost {
    val scope = rememberCoroutineScope()
    val toolForms = remember(store) { HashMap<String, ToolFormState>() }
    val draftForms = remember(store) { HashMap<String, DraftFormState>() }
    val askForms = remember(store) { HashMap<String, AskFormState>() }
    var formFor by remember(store) { mutableStateOf<String?>(null) }
    val message = formFor?.let { id -> state.messages.firstOrNull { it.id == id } }
    // The one an answer goes to: another ask of its message can come before it.
    val card = message?.parts?.firstNotNullOfOrNull { part -> (part as? MessagePart.Secret)?.takeIf { it.waitsForPerson } }
    if (message != null && card != null && state.cardAccess(message, card) == CardAccess.OPEN) {
        val id = message.id
        val close = { if (formFor == id) formFor = null }
        if (card.kind == SecretKind.LOGIN) LoginFormHost(
            card, state.answers[id],
            onSend = { values, remember -> scope.launch { if (store.answerLogin(id, values, remember)) close() } },
            onDismissRequest = { scope.launch { if (store.dismiss(id)) close() } },
            onClose = close,
        ) else key(id) {
            SecretFormHost(
                card, state.answers[id], billingContacts,
                onSend = { value, failed -> scope.launch { if (store.answerSecret(id, value)) close() else failed() } },
                onDismissRequest = { failed -> scope.launch { if (store.dismiss(id)) close() else failed() } },
                onClose = close,
            )
        }
    }
    return CardHost(
        access = state::cardAccess,
        sent = state.answers::get,
        onAnswer = { id, answer -> scope.launch { store.answer(id, answer) } },
        onDismiss = { id -> scope.launch { store.dismiss(id) } },
        onChoose = { id, option -> scope.launch { store.choose(id, option) } },
        onDismissChoice = { id -> scope.launch { store.dismissChoice(id) } },
        onConnectApp = onConnectApp,
        onToolAnswer = { id, values -> scope.launch { store.answerToolQuestion(id, values) } },
        onSecret = { id, value -> scope.launch { store.answerSecret(id, value) } },
        onOpenForm = { formFor = it },
        forms = toolForms, drafts = draftForms, asks = askForms, onPicks = { id, picks -> scope.launch { store.answer(id, picks) } }, savedRule = state.savedRules::get,
    )
}

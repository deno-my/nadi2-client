package com.nadi2.client.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ANSWER_DENY
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.DraftEdit
import com.nadi2.client.data.thread.DraftField
import com.nadi2.client.data.thread.DraftKind
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.OutgoingDraft
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.LocalOnCopied
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What the person has made of a draft so far, kept while its card is scrolled out of view. */
class DraftFormState(draft: OutgoingDraft) {
    val to = TextFieldState(draft.written.to)
    val subject = TextFieldState(draft.written.subject)
    val body = TextFieldState(draft.written.body)
    var allowed by mutableStateOf(emptySet<String>())

    val edit: DraftEdit get() = DraftEdit(to.text.toString().trim(), subject.text.toString(), body.text.toString())
}

/**
 * An email, message or post a bot wants to send. While it waits, its words can be changed; what
 * goes out is what the card shows.
 */
@Composable
fun DraftCard(
    ask: MessagePart.Ask,
    draft: OutgoingDraft,
    access: CardAccess,
    sent: CardSend?,
    formOf: () -> DraftFormState,
    onAnswer: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = sent?.busy == true
    val open = !ask.answered && access == CardAccess.OPEN
    val form = remember(draft) { formOf() }
    // Once answered the server has the words that went; until then the person's own changes stay.
    val shown = if (ask.answered) draft.written else form.edit
    CardShell(
        icon = when (draft.kind) {
            DraftKind.EMAIL -> Nadi2Icons.Mail
            DraftKind.MESSAGE -> Nadi2Icons.MessageSquare
            DraftKind.POST -> Nadi2Icons.Globe
        },
        title = stringResource(if (draft.replyTo != null) Res.string.draft_reply else Res.string.draft_title, draft.source),
        sub = if (ask.readOutsideContent) stringResource(Res.string.card_outside) else "",
        modifier = modifier,
    ) {
        if (open) ask.detail?.let { CardText(it, muted = true) }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                draft.fixed != null -> draft.fixed!!.forEach { DraftLine(roleLabel(it.role), it.text) }
                draft.kind == DraftKind.POST -> Unit
                open -> DraftInput(stringResource(Res.string.draft_to), form.to, !busy, if (draft.kind == DraftKind.EMAIL) KeyboardType.Email else KeyboardType.Ascii)
                else -> DraftLine(stringResource(Res.string.draft_to), shown.to)
            }
            if (draft.kind == DraftKind.EMAIL) {
                if (open) DraftInput(stringResource(Res.string.draft_subject), form.subject, !busy)
                else if (shown.subject.isNotBlank()) DraftLine(stringResource(Res.string.draft_subject), shown.subject)
            }
            if (open) DraftInput(stringResource(Res.string.draft_message), form.body, !busy, lines = true) else DraftLine(stringResource(Res.string.draft_message), shown.body)
            if (open) for (choice in draft.allowChoices) {
                CheckRow(
                    if (draft.wholeChannel) stringResource(Res.string.draft_allow_channel) else stringResource(Res.string.draft_allow_address, choice),
                    choice in form.allowed, { on -> form.allowed = if (on) form.allowed + choice else form.allowed - choice }, enabled = !busy, style = Nadi2Theme.type.secondary,
                )
            }
        }
        when {
            ask.expired -> CardStatus(stringResource(Res.string.card_done_expired), good = false)
            ask.answered && (ask.answer == ANSWER_DENY || ask.dismissed) -> CardStatus(stringResource(Res.string.draft_discarded), good = false)
            ask.answered -> CardStatus(stringResource(Res.string.card_done_approved))
            open -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    CardButton(stringResource(if (draft.kind == DraftKind.POST) Res.string.draft_post else Res.string.draft_send), ButtonVariant.PRIMARY, enabled = !busy && draft.takes(form.edit)) {
                        onAnswer(draft.answer(form.edit, form.allowed))
                    }
                    CardButton(stringResource(Res.string.draft_discard), ButtonVariant.OUTLINE, enabled = !busy) { onAnswer(ANSWER_DENY) }
                    if (draft.kind == DraftKind.EMAIL) CopyDraft(draft, form, enabled = !busy)
                    draft.replyLink?.let { link ->
                        val uris = LocalUriHandler.current
                        CardButton(stringResource(Res.string.draft_view_post), ButtonVariant.GHOST, enabled = true) { uris.openUri(link) }
                    }
                }
                CardSendLine(sent)
            }
            else -> CardWaiting(access)
        }
    }
}

/** Copies the whole email, with who gets it and its subject, for another mail app. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun CopyDraft(draft: OutgoingDraft, form: DraftFormState, enabled: Boolean) {
    val clipboard = LocalClipboardManager.current
    val onCopied = LocalOnCopied.current
    val to = stringResource(Res.string.draft_to)
    val subject = stringResource(Res.string.draft_subject)
    val fixed = draft.fixed?.map { "${roleLabel(it.role)}: ${it.text}" }
    CardButton(stringResource(Res.string.chat_copy), ButtonVariant.GHOST, enabled) {
        val edit = form.edit
        clipboard.setText(AnnotatedString(((fixed ?: listOf("$to: ${edit.to}")) + "$subject: ${edit.subject}" + "" + edit.body).joinToString("\n")))
        onCopied()
    }
}

@Composable
private fun DraftInput(label: String, state: TextFieldState, enabled: Boolean, keyboard: KeyboardType = KeyboardType.Text, lines: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 6.dp else 8.dp)) {
        FieldLabel(label)
        Nadi2TextField(
            state, "", enabled = enabled, singleLine = !lines, label = label,
            keyboardOptions = if (keyboard == KeyboardType.Text) KeyboardOptions(capitalization = KeyboardCapitalization.Sentences) else KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        )
    }
}

@Composable
private fun DraftLine(label: String, text: String) {
    Column {
        FieldLabel(label)
        CardText(text)
    }
}

@Composable
private fun roleLabel(role: DraftField.Role): String = stringResource(
    when (role) {
        DraftField.Role.TO -> Res.string.draft_to
        DraftField.Role.CC -> Res.string.draft_cc
        DraftField.Role.BCC -> Res.string.draft_bcc
        DraftField.Role.ORIGINAL -> Res.string.draft_original
    },
)

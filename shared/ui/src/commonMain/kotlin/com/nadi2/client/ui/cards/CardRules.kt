package com.nadi2.client.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.approvals.ApprovalsApi
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.RuleDraft
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.SheetGap
import com.nadi2.client.ui.SheetPage
import com.nadi2.client.ui.approvals.RuleEditor
import com.nadi2.client.ui.approvals.RuleWords
import com.nadi2.client.ui.approvals.ruleSaveLabel
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.FocusOnOpen
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.approvals_write
import com.nadi2.client.ui.resources.card_rule_from_action
import com.nadi2.client.ui.resources.card_rule_from_command
import com.nadi2.client.ui.resources.card_rule_save
import com.nadi2.client.ui.resources.card_rule_title
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The rule being written from the card of message [messageId]. [drafted] is false when the person starts from nothing. */
class CardRule internal constructor(val messageId: String, val draft: RuleDraft, val editor: RuleEditor, val drafted: Boolean) {
    /** The sentence last sent to be saved. */
    internal var tried: String? by mutableStateOf(null)

    /** Why it was not saved, until the sentence is changed. */
    internal fun error(sent: CardSend?) = sent?.error?.takeIf { tried == editor.sentence }
}

/**
 * "Always allow..." on a chat's permissions: drafts a rule from a card, and saves it together with
 * allowing the card. The answer goes through the chat's [store], so the card is busy meanwhile and
 * takes no other.
 */
@Stable
class CardRules(private val api: ApprovalsApi, private val store: ThreadStore, private val scope: CoroutineScope) {
    /** The message whose rule the server is drafting. */
    var drafting: String? by mutableStateOf(null)
        private set

    var open: CardRule? by mutableStateOf(null)
        private set

    fun start(messageId: String, draft: RuleDraft) {
        if (drafting != null || open != null) return
        drafting = messageId
        scope.launch {
            val sentence = api.draft(draft).getOrNull().orEmpty()
            drafting = null
            // It may have been answered meanwhile, here or elsewhere.
            if (store.state.value.let { it.answers[messageId]?.busy == true || !waits(messageId, it) }) return@launch
            store.forgetFailedAnswer(messageId)
            open = CardRule(messageId, draft, RuleEditor(null, sentence, api, scope, draft.deviceId), drafted = sentence.isNotBlank())
        }
    }

    internal fun waits(messageId: String, state: ThreadState): Boolean =
        state.messages.any { m -> m.id == messageId && m.parts.any { it is MessagePart.Ask && !it.answered } }

    fun saveAndAllow() {
        val rule = open?.takeIf { it.editor.canSave } ?: return
        val sentence = rule.editor.sentence
        rule.tried = sentence
        scope.launch {
            val allowed = store.allowWithRule(rule.messageId) { runId -> api.saveAndAllow(store.target, runId, rule.messageId, sentence, rule.draft.deviceId) }
            if (allowed && open === rule) close()
        }
    }

    /** Closes the editor. What is being saved goes on, and the card says if it fails. */
    fun close() {
        val rule = open ?: return
        rule.editor.close()
        store.forgetFailedAnswer(rule.messageId)
        open = null
    }
}

/** The open rule: a dialog on a computer, and on a phone the sheet a rule has in Settings. [sent] is how its card's answer stands. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardRuleHost(rules: CardRules, rule: CardRule, sent: CardSend?) {
    if (Nadi2Theme.isDesktop) return Nadi2Dialog(rules::close) { CardRuleDialog(rule, sent, rules::saveAndAllow, rules::close) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { if (!sheet.isVisible) rules.close() } }
    Nadi2BottomSheet(rules::close, sheetState = sheet, container = Nadi2Theme.colors.background, insets = false) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // The handle over it is 11 points high.
        Box(Modifier.fillMaxWidth().height(LocalWindowInfo.current.containerDpSize.height - top - SheetGap - 11.dp)) { CardRulePage(rule, sent, rules::saveAndAllow, close) }
    }
}

@Composable
internal fun CardRuleDialog(rule: CardRule, sent: CardSend?, onSave: () -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    FocusOnOpen(focus)
    val busy = sent?.busy == true
    ConfirmContent(
        stringResource(Res.string.card_rule_title), rule.about(), ruleSaveLabel(rule.editor, Res.string.card_rule_save), onSave, onClose,
        confirmEnabled = rule.editor.canSave, busy = busy, error = rule.error(sent)?.let { cardErrorText(it) },
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = Nadi2Spacing.md), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            RuleWords(rule.editor, enabled = !busy, Modifier.focusRequester(focus))
        }
    }
}

@Composable
internal fun CardRulePage(rule: CardRule, sent: CardSend?, onSave: () -> Unit, onClose: () -> Unit) = SheetPage(stringResource(Res.string.card_rule_title), onBack = null, onClose = onClose) {
    val busy = sent?.busy == true
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        rule.error(sent)?.let { ErrorLine(cardErrorText(it)) }
        Text(rule.about(), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        RuleWords(rule.editor, enabled = !busy)
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            Nadi2Button(ruleSaveLabel(rule.editor, Res.string.card_rule_save), onSave, enabled = rule.editor.canSave, busy = busy)
        }
    }
}

@Composable
private fun CardRule.about(): String = stringResource(
    when {
        !drafted -> Res.string.approvals_write
        draft.isCommand -> Res.string.card_rule_from_command
        else -> Res.string.card_rule_from_action
    },
)

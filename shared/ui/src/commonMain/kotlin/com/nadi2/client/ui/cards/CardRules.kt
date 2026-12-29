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
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.needsyou.NeedsYouStore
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

/** The permissions rules are written from: an open chat's, or those of the "Needs you" page. */
internal interface RuleCards {
    /** The card can still take an answer. */
    fun waits(messageId: String): Boolean

    fun isBusy(messageId: String): Boolean

    fun forgetFailedAnswer(messageId: String)

    /** Allows the card with what [save] sends, so that it is busy meanwhile and takes no other answer. */
    suspend fun allow(messageId: String, save: suspend (chat: ChatTarget, runId: String) -> Nadi2Result<Boolean>): Boolean

    companion object {
        fun of(store: ThreadStore) = object : RuleCards {
            override fun waits(messageId: String) = store.state.value.messages.any { m -> m.id == messageId && m.parts.any { it is MessagePart.Ask && !it.answered && !it.held } }
            override fun isBusy(messageId: String) = store.state.value.answers[messageId]?.busy == true
            override fun forgetFailedAnswer(messageId: String) = store.forgetFailedAnswer(messageId)
            override suspend fun allow(messageId: String, save: suspend (ChatTarget, String) -> Nadi2Result<Boolean>) = store.allowWithRule(messageId) { runId -> save(store.target, runId) }
        }

        fun of(store: NeedsYouStore) = object : RuleCards {
            override fun waits(messageId: String) = store.state.value.waits(messageId)
            override fun isBusy(messageId: String) = store.state.value.sends[messageId]?.busy == true
            override fun forgetFailedAnswer(messageId: String) = store.forgetFailedAnswer(messageId)
            override suspend fun allow(messageId: String, save: suspend (ChatTarget, String) -> Nadi2Result<Boolean>) = store.allowWithRule(messageId) { card -> save(card.chat, card.runId) }
        }
    }
}

/** "Always allow..." on permissions: drafts a rule from a card, and saves it together with allowing the card. */
@Stable
class CardRules internal constructor(private val api: ApprovalsApi, private val cards: RuleCards, private val scope: CoroutineScope) {
    constructor(api: ApprovalsApi, store: ThreadStore, scope: CoroutineScope) : this(api, RuleCards.of(store), scope)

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
            if (cards.isBusy(messageId) || !cards.waits(messageId)) return@launch
            cards.forgetFailedAnswer(messageId)
            open = CardRule(messageId, draft, RuleEditor(null, sentence, api, scope, draft.deviceId), drafted = sentence.isNotBlank())
        }
    }

    internal fun waits(messageId: String): Boolean = cards.waits(messageId)

    fun saveAndAllow() {
        val rule = open?.takeIf { it.editor.canSave } ?: return
        val sentence = rule.editor.sentence
        rule.tried = sentence
        scope.launch {
            val allowed = cards.allow(rule.messageId) { chat, runId -> api.saveAndAllow(chat, runId, rule.messageId, sentence, rule.draft.deviceId) }
            if (allowed && open === rule) close()
        }
    }

    /** Closes the editor. What is being saved goes on, and the card says if it fails. */
    fun close() {
        val rule = open ?: return
        rule.editor.close()
        cards.forgetFailedAnswer(rule.messageId)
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

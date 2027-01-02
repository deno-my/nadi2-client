package com.nadi2.client.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.thread.ANSWER_ALLOW
import com.nadi2.client.data.thread.ANSWER_ALLOW_ANY_SITE
import com.nadi2.client.data.thread.ANSWER_ALLOW_RUN
import com.nadi2.client.data.thread.ANSWER_ALWAYS
import com.nadi2.client.data.thread.ANSWER_DENY
import com.nadi2.client.data.thread.AskAction
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.ChoiceOption
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.RoutineChange
import com.nadi2.client.data.thread.RuleLimit
import com.nadi2.client.data.thread.SavedRule
import com.nadi2.client.data.thread.isSettled
import com.nadi2.client.ui.MarkdownContent
import com.nadi2.client.ui.apps.LocalAppCards
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.LocalCardRing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.needsYouRing
import com.nadi2.client.data.thread.isHeld
import com.nadi2.client.data.thread.waitsForPerson
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.jetbrains.compose.resources.stringResource

/** What the cards of an open chat need from it: how each one stands, and where its answer goes. */
class CardHost(
    val access: (ChatMessage, MessagePart) -> CardAccess,
    val sent: (messageId: String) -> CardSend?,
    val onAnswer: (messageId: String, answer: String) -> Unit,
    val onDismiss: (messageId: String) -> Unit,
    val onChoose: (messageId: String, optionId: String) -> Unit,
    val onDismissChoice: (messageId: String) -> Unit,
    /** Connects the app a card names, for the bot of its message. */
    val onConnectApp: (message: ChatMessage, card: MessagePart.AppConnect) -> Unit,
    val onToolAnswer: (messageId: String, values: JsonObject?) -> Unit,
    val onSecret: (messageId: String, value: String) -> Unit,
    /** Opens the form of a login, a payment card or a contact. */
    val onOpenForm: (messageId: String) -> Unit,
    /** What is filled in so far, kept while a card is scrolled out of view. */
    val forms: MutableMap<String, ToolFormState>,
    val drafts: MutableMap<String, DraftFormState>,
    /** The rule saved here together with allowing a card, which the server does not keep on it. */
    val savedRule: (messageId: String) -> SavedRule? = { null },
    /** A question also takes the person's own words, from the message box under it. */
    val takesOwnWords: Boolean = true,
)

/** The open chat's [CardHost]; null in previews and chats that can only be read, where cards take no answer. */
val LocalCardHost = staticCompositionLocalOf<CardHost?> { null }

/** What cards need of the place they stand in outside a chat. In a chat its [ChatCards] have it. */
class CardTools(val rules: CardRules?, val onOpenPlace: ((botId: String, CardPlace) -> Unit)?)

internal val LocalCardTools = staticCompositionLocalOf<CardTools?> { null }

/** The cards of a bot's message, under its text. */
@Composable
internal fun MessageCards(message: ChatMessage, modifier: Modifier = Modifier) {
    val cards = message.parts.filter { it.isCard }
    if (cards.isEmpty()) return
    val host = LocalCardHost.current
    val rules = LocalCardTools.current?.rules ?: LocalChatCards.current?.rules
    val led = LocalCardRing.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        cards.forEachIndexed { index, card -> Box(if (led && card.waitsForPerson) Modifier.needsYouRing() else Modifier) {
            val access = (host?.access?.invoke(message, card) ?: CardAccess.CLOSED).let { if (it == CardAccess.OPEN && card.isHeld) CardAccess.HELD else it }
            // While its rule is open, the editor over the card says why an answer failed.
            val sent = host?.sent?.invoke(message.id)?.takeIf { access != CardAccess.HELD }?.takeIf { it.busy || rules?.open?.messageId != message.id }
            when (card) {
                // Once answered, a permission is one quiet line that opens to what it covered.
                is MessagePart.Ask if card.isSettled -> SettledApprovalRow(card, key = "${message.id}:$index", savedRule = host?.savedRule?.invoke(message.id))
                is MessagePart.Ask if card.draft != null -> DraftCard(
                    card, card.draft!!, access, sent,
                    formOf = { host?.drafts?.getOrPut(message.id) { DraftFormState(card.draft!!) } ?: DraftFormState(card.draft!!) },
                    onAnswer = { host?.onAnswer?.invoke(message.id, it) },
                )
                is MessagePart.Ask -> AskCard(
                    card, access, sent,
                    onAnswer = { host?.onAnswer?.invoke(message.id, it) },
                    onDismiss = { host?.onDismiss?.invoke(message.id) },
                    onAlwaysAllow = card.ruleDraft?.takeIf { rules != null && message.runId != null }?.let { draft -> { rules?.start(message.id, draft) } },
                    draftingRule = rules?.drafting == message.id,
                    takesOwnWords = host?.takesOwnWords != false,
                )
                is MessagePart.Secret -> SecretCard(
                    card, access, sent,
                    onOpenForm = { host?.onOpenForm?.invoke(message.id) },
                    onSend = { host?.onSecret?.invoke(message.id, it) },
                    onDismiss = { host?.onDismiss?.invoke(message.id) },
                )
                is MessagePart.Choice -> ChoiceCard(
                    card, access, sent,
                    onChoose = { host?.onChoose?.invoke(message.id, it) },
                    onDismiss = { host?.onDismissChoice?.invoke(message.id) },
                )
                is MessagePart.AppConnect -> ChatAppCard(message, card, host)
                is MessagePart.ToolQuestion -> ToolQuestionCard(
                    card, access, sent,
                    formOf = { zone -> host?.forms?.getOrPut(message.id) { ToolFormState(card.fields, zone) } ?: ToolFormState(card.fields, zone) },
                    onAnswer = { host?.onToolAnswer?.invoke(message.id, it) },
                )
                is MessagePart.SkillInstall, is MessagePart.SkillDraft, is MessagePart.ServerApproval, is MessagePart.Computer -> WorkCard(card, message, access, "${message.id}:$index")
                else -> Unit
            }
        } }
    }
}

/** A card about a skill, a tool server or the bot's computer, or, on a server that has not what it needs, that the web has it. */
@Composable
private fun WorkCard(card: MessagePart, message: ChatMessage, access: CardAccess, key: String) {
    val work = LocalChatCards.current
    val botId = message.botId ?: LocalChatBot.current
    if (work != null && !work.can(card)) return UseWebRow()
    when (card) {
        is MessagePart.SkillInstall -> SkillInstallCard(card, message.id, work)
        is MessagePart.SkillDraft -> SkillDraftCard(card, message.id, botId, work)
        is MessagePart.ServerApproval -> ServerApprovalCard(card, message, botId, work)
        is MessagePart.Computer -> ComputerCard(card, message, botId, access, work, key)
        else -> Unit
    }
}

/**
 * A question or a request for permission, as in mockup 04. With [onAlwaysAllow] a permission can also
 * be allowed by saving a rule for it; [draftingRule] while that is being drafted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskCard(
    ask: MessagePart.Ask,
    access: CardAccess,
    sent: CardSend?,
    onAnswer: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onAlwaysAllow: (() -> Unit)? = null,
    draftingRule: Boolean = false,
    takesOwnWords: Boolean = true,
) {
    val busy = sent?.busy == true
    val open = !ask.answered && access == CardAccess.OPEN
    // A bot's own note on its question sits under the title; what a permission covers has its own block.
    val note = ask.detail?.takeIf { !ask.approval && !ask.detailIsCode }
    val computer = ask.computer
    val quote = ask.receipt?.quote
    CardShell(
        icon = if (ask.approval) Nadi2Icons.ShieldCheck else Nadi2Icons.CircleQuestionMark,
        title = askTitle(ask),
        sub = listOfNotNull(
            note,
            computer?.fromBot?.takeIf { it.isNotBlank() }?.let { stringResource(Res.string.card_computer_from, it) },
            when {
                // Whose task it is says enough; the check's reason would hide it.
                ask.outsideReason != null && computer?.fromBot.isNullOrBlank() -> stringResource(Res.string.card_outside_reason, ask.outsideReason!!)
                ask.readOutsideContent -> stringResource(Res.string.card_outside)
                else -> null
            },
        ).joinToString("\n"),
        onDismiss = if (open && !busy && !ask.approval) onDismiss else null,
        modifier = modifier,
        asks = true,
        subIsMarkdown = ask.detailIsMarkdown,
        under = if (quote?.earlier == true && !ask.answered && access != CardAccess.CLOSED) stringResource(Res.string.card_quote_earlier) else null,
        centered = quote != null && !ask.answered,
        end = if (open && ask.approval && !ask.instructionUpdate && ask.email == null) ({ ApprovalMenu(ask, enabled = !busy, onAnswer) }) else null,
    ) {
        if (!ask.answered) ask.unapprovedRoutine?.let { UnapprovedRoutineNote(it) }
        if (!ask.answered && access != CardAccess.CLOSED) AskReview(ask, hideDetail = note != null)
        if (open) {
            when (ask.ruleLimit) {
                RuleLimit.ALWAYS -> CardHint(stringResource(Res.string.card_always_asks), Nadi2Icons.Info)
                RuleLimit.NO_RULE -> CardHint(stringResource(Res.string.card_rules_cannot), Nadi2Icons.Info)
                null -> Unit
            }
            if (ask.uncovered.isNotEmpty()) CardHint(stringResource(Res.string.card_uncovered, if (ask.uncovered.size <= 3) ask.uncovered.joinToString(", ") else ask.uncovered.first()), Nadi2Icons.Info)
            existingRuleText(ask.existingRule)?.let { CardHint(it, Nadi2Icons.Info) }
        }
        if (!ask.approval && ask.actions.isNotEmpty()) AskOptions(ask, enabled = open && !busy, sent = sent?.takeIf { it.busy }?.answer, onAnswer)
        when {
            ask.answered -> AskOutcome(ask)
            !open -> CardWaiting(access)
            ask.instructionUpdate -> InstructionAnswers(ask, sent, onAnswer)
            ask.approval -> {
                val answers = @Composable { place: Modifier ->
                    val main = if (ask.actions.any { it.id == ANSWER_ALLOW_RUN }) ANSWER_ALLOW_RUN else ANSWER_ALLOW
                    for (action in ask.actions) {
                        val label = approvalLabel(ask, action)
                        val variant = when (action.id) {
                            main -> ButtonVariant.PRIMARY
                            ANSWER_DENY -> if (quote != null) ButtonVariant.SECONDARY else ButtonVariant.GHOST
                            else -> ButtonVariant.OUTLINE
                        }
                        if (quote != null) CostButton(label, variant, enabled = !busy, place) { onAnswer(action.id) }
                        else CardButton(label, variant, enabled = !busy) { onAnswer(action.id) }
                        if (action.id == ANSWER_ALLOW && onAlwaysAllow != null) {
                            CardButton(stringResource(Res.string.card_always_allow), ButtonVariant.OUTLINE, enabled = !busy && !draftingRule, onClick = onAlwaysAllow)
                        }
                    }
                    ReviewRoutineButton(ask, enabled = !busy)
                }
                if (onAlwaysAllow != null) {
                    StackedAnswers { answers(Modifier) }
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                        // On a phone the answers to a cost share the card's width.
                        answers(if (quote != null && !Nadi2Theme.isDesktop) Modifier.weight(1f).fillMaxRowHeight() else Modifier)
                    }
                }
                CardSendLine(sent)
            }
            else -> {
                if (ask.actions.isNotEmpty()) {
                    if (takesOwnWords) CardHint(stringResource(Res.string.card_type_own))
                } else {
                    CardHint(stringResource(Res.string.card_answer_below), Nadi2Icons.CornerUpLeft)
                }
                // An option says "Sending" on its own row.
                CardSendLine(sent?.takeIf { !it.busy || ask.actions.isEmpty() })
            }
        }
    }
}

/** What a question or a permission asks, as its card's title has it. */
@Composable
internal fun askTitle(ask: MessagePart.Ask): String {
    val computer = ask.computer
    return when {
        ask.instructionUpdate -> stringResource(Res.string.card_update_instructions)
        ask.email != null -> stringResource(Res.string.email_card_title)
        computer?.app != null -> stringResource(Res.string.card_computer_app, computer.toBot, computer.app!!, computer.computer)
        computer != null -> stringResource(Res.string.card_computer_run, computer.toBot, computer.computer)
        else -> ask.text
    }
}

/** A card's buttons side by side or, where one would go to a second line, all under each other at the card's width. */
@Composable
private fun StackedAnswers(buttons: @Composable () -> Unit) = Layout(buttons) { measurables, constraints ->
    val gap = Nadi2Spacing.sm.roundToPx()
    val width = constraints.maxWidth
    val sideBySide = measurables.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gap * (measurables.size - 1) <= width
    val placed = measurables.map { it.measure(if (sideBySide) Constraints() else Constraints.fixedWidth(width)) }
    val height = if (sideBySide) placed.maxOf { it.height } else placed.sumOf { it.height } + gap * (placed.size - 1)
    layout(width, height) {
        var at = 0
        for (button in placed) {
            if (sideBySide) button.placeRelative(at, 0) else button.placeRelative(0, at)
            at += gap + if (sideBySide) button.width else button.height
        }
    }
}

/** The first bot's question: one of its options answers it, or it is closed without an answer. */
@Composable
fun ChoiceCard(choice: MessagePart.Choice, access: CardAccess, sent: CardSend?, onChoose: (String) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val answered = choice.answerId != null
    val enabled = !answered && access == CardAccess.OPEN && sent?.busy != true
    CardShell(Nadi2Icons.CircleQuestionMark, choice.question, choice.subtitle.orEmpty(), modifier, onDismiss = if (enabled) onDismiss else null, asks = true) {
        CardOptions(choice.options, chosen = choice.answerId, answered = answered, enabled = enabled, sent = sent?.takeIf { it.busy }?.answer, onChoose)
        if (!answered) {
            CardSendLine(sent?.takeIf { !it.busy })
            CardWaiting(access)
        }
    }
}

@Composable
private fun AskOptions(ask: MessagePart.Ask, enabled: Boolean, sent: String?, onAnswer: (String) -> Unit) = CardOptions(
    ask.actions.mapIndexed { index, action -> ChoiceOption(action.id, optionLetter(index), action.label) },
    chosen = if (ask.answered) chosenOption(ask)?.id else null,
    answered = ask.answered, enabled = enabled, sent = sent, onAnswer = onAnswer,
)

/** The lettered options of a question; once answered, the chosen one is checked and the others fade. */
@Composable
private fun CardOptions(options: List<ChoiceOption>, chosen: String?, answered: Boolean, enabled: Boolean, sent: String?, onAnswer: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val style = askTextStyle()
    val tile = 24.dp
    // The letter stays beside an option's first line, however many it takes.
    val line = with(LocalDensity.current) { style.lineHeight.toDp() }
    val tileTop = ((line - tile) / 2).coerceAtLeast(0.dp)
    val textTop = ((tile - line) / 2).coerceAtLeast(0.dp)
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        for (option in options) {
            val on = option.id == chosen
            val sending = !answered && sent == option.id
            val shape = RoundedCornerShape(Nadi2Radius.inset)
            Row(
                Modifier
                    .fillMaxWidth()
                    .alpha(if (answered && !on) 0.45f else 1f)
                    .clip(shape)
                    .hairline(if (on) colors.foreground else colors.cardOutline, shape)
                    .clickable(enabled = enabled, role = Role.Button) { onAnswer(option.id) }
                    .semantics { if (answered) selected = on }
                    .padding(horizontal = if (desktop) 10.dp else 12.dp, vertical = if (desktop) 8.dp else 11.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.padding(top = tileTop).size(tile).testTag(OPTION_LETTER_TAG).clip(RoundedCornerShape(Nadi2Radius.mark)).background(if (on) colors.primary else colors.muted),
                    contentAlignment = Alignment.Center,
                ) {
                    if (on) {
                        Nadi2Icon(Nadi2Icons.Check, 14.dp, colors.primaryForeground)
                    } else {
                        Text(
                            option.letter,
                            color = colors.mutedForeground,
                            style = Nadi2Theme.type.footnote.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
                Text(option.label, Modifier.weight(1f).alignByBaseline().padding(top = textTop), color = colors.foreground, style = style)
                if (sending) Text(stringResource(Res.string.card_sending), Modifier.alignByBaseline(), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
        }
    }
}

/** An option's letter or check, for tests. */
internal const val OPTION_LETTER_TAG = "option letter"

/** The words of a question or an approval: its title, its detail and its options are one size, as all of them are read to answer. */
@Composable
internal fun askTextStyle(): TextStyle = with(Nadi2Theme.type.body) { if (Nadi2Theme.isDesktop) copy(fontSize = 15.sp, lineHeight = 22.sp) else copy(fontSize = 16.sp, lineHeight = 21.sp) }

/** A, B, C and so on, so a typed "B" means that option. */
internal fun optionLetter(index: Int): String = ('A' + index).toString()

/** The option an answer names, by its id or its words, as the server reads a typed answer. */
internal fun chosenOption(ask: MessagePart.Ask): AskAction? {
    val answer = ask.answer?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return ask.actions.firstOrNull { it.id == answer } ?: ask.actions.firstOrNull { it.label.trim().equals(answer, ignoreCase = true) }
}

/** How an answered card ended. A chosen option or a reply in the chat already says it. */
@Composable
private fun AskOutcome(ask: MessagePart.Ask) {
    val answer = ask.answer
    val outcome = ask.actions.firstOrNull { it.id == answer }?.outcome
    when {
        ask.expired -> CardStatus(stringResource(Res.string.card_done_expired), good = false)
        ask.dismissed -> CardStatus(stringResource(Res.string.card_done_dismissed), good = false)
        // Changed words are an answer of their own, and a yes.
        ask.instructionUpdate -> CardStatus(stringResource(if (answer == ANSWER_DENY) Res.string.card_done_dismissed else Res.string.card_done_approved), good = answer != ANSWER_DENY)
        ask.approval -> CardStatus(approvalOutcome(ask), good = answer != ANSWER_DENY && outcome != "cancelled")
        chosenOption(ask) != null -> Unit
        answer == null || ask.answeredByMessage -> CardStatus(stringResource(Res.string.card_done_answered))
        else -> CardStatus(stringResource(Res.string.card_done_answer, answer))
    }
}

/** What became of an answered permission, in the app's words: "Allowed once", "Denied" and the rest, or that a rule was saved with it. */
@Composable
internal fun approvalOutcome(ask: MessagePart.Ask, savedRule: SavedRule? = null): String {
    val answer = ask.answer
    val action = ask.actions.firstOrNull { it.id == answer }
    return when {
        ask.expired -> stringResource(Res.string.card_done_expired)
        savedRule == SavedRule.NEW -> stringResource(Res.string.card_done_rule_saved)
        savedRule == SavedRule.ALREADY -> stringResource(Res.string.card_done_rule_already)
        answer == null -> stringResource(Res.string.card_done_answered)
        action?.outcome == "created" -> stringResource(Res.string.card_done_created)
        action?.outcome == "cancelled" -> stringResource(Res.string.card_done_cancelled)
        answer == ANSWER_ALLOW && action?.label == "Apply now" -> stringResource(Res.string.card_done_approved)
        answer == ANSWER_ALLOW && ask.allowsSpace -> stringResource(Res.string.card_done_allowed_space)
        answer == ANSWER_ALLOW -> stringResource(Res.string.card_done_allowed_once)
        answer == ANSWER_ALWAYS || answer == ANSWER_ALLOW_ANY_SITE -> stringResource(Res.string.card_done_always)
        answer == ANSWER_ALLOW_RUN -> stringResource(Res.string.card_done_run)
        answer == ANSWER_DENY -> stringResource(Res.string.card_done_denied)
        else -> stringResource(Res.string.card_done_answer, answer)
    }
}

/** The server's labels for an approval that covers the whole space. */
private val ALLOW_IN_SPACE = setOf("Allow in this space", "Allow for this chat")
private val MessagePart.Ask.allowsSpace: Boolean get() = actions.any { it.label in ALLOW_IN_SPACE }

/** A permission button's words: the app's own, in its language, for every answer it knows. */
@Composable
private fun approvalLabel(ask: MessagePart.Ask, action: AskAction): String = when {
    action.outcome == "created" -> stringResource(Res.string.card_create_space)
    action.outcome == "cancelled" -> stringResource(Res.string.card_cancel)
    ask.routine.isNotEmpty() && action.id == ANSWER_ALLOW -> stringResource(Res.string.card_approve_once)
    ask.routine.isNotEmpty() && action.id == ANSWER_ALWAYS -> stringResource(Res.string.card_always_routine)
    ask.routine.isNotEmpty() && action.id == ANSWER_DENY -> stringResource(Res.string.card_decline)
    action.id == ANSWER_ALLOW && action.label in ALLOW_IN_SPACE -> stringResource(Res.string.card_allow_space)
    action.id == ANSWER_ALLOW && action.label == "Apply now" -> stringResource(Res.string.card_apply_now)
    action.id == ANSWER_ALLOW -> stringResource(Res.string.card_allow_once)
    action.id == ANSWER_ALWAYS && ask.site != null -> stringResource(Res.string.card_always_site, ask.site!!)
    action.id == ANSWER_ALWAYS && ask.email != null -> stringResource(Res.string.email_card_allow)
    action.id == ANSWER_ALWAYS && action.label == "Always allow these tools" -> stringResource(Res.string.card_always_tools)
    action.id == ANSWER_ALWAYS -> stringResource(Res.string.card_always_tool)
    action.id == ANSWER_ALLOW_RUN -> stringResource(Res.string.card_allow_run)
    else -> stringResource(Res.string.card_deny)
}

/** Why it asks although the person has the rule for it; null for a reason this version does not know. */
@Composable
private fun existingRuleText(reason: String?): String? = when (reason) {
    "check_failed" -> Res.string.card_rule_check_failed
    "check_unsure" -> Res.string.card_rule_check_unsure
    "ask_rule" -> Res.string.card_rule_ask_rule
    "ask_mode" -> Res.string.card_rule_ask_mode
    "sensitive_file" -> Res.string.card_rule_sensitive_file
    "not_covered" -> Res.string.card_rule_not_covered
    "not_applied" -> Res.string.card_rule_not_applied
    else -> null
}?.let { stringResource(it) }

/** What the person is asked to agree to: a purchase, a routine's changes, or the tool's details. */
@Composable
private fun AskReview(ask: MessagePart.Ask, hideDetail: Boolean) {
    val receipt = ask.receipt
    ask.computer?.ownerRequest?.takeIf { it.isNotBlank() }?.let { CardText(it, muted = true) }
    val email = ask.email
    when {
        email != null -> EmailReview(email)
        ask.routine.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            for (change in ask.routine) {
                Column {
                    Text(routineLabel(change.field), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
                    CardText(routineValue(change, after = true))
                    CardText(stringResource(Res.string.card_routine_was, routineValue(change, after = false)), muted = true)
                }
            }
        }
        receipt?.quote != null -> QuoteReceipt(receipt, receipt.quote!!)
        receipt != null -> PageReceipt(receipt)
        ask.commandPurpose != null && ask.detail != null && !hideDetail -> CommandPurpose(ask.commandPurpose!!, ask.detail!!)
        ask.detail != null && !hideDetail -> if (ask.detailIsCode) MonoBlock(ask.detail!!) else Text(ask.detail!!, color = Nadi2Theme.colors.foreground, style = askTextStyle())
    }
}

@Composable
internal fun ReceiptLine(name: String, amount: String, strong: Boolean = false) {
    val style = Nadi2Theme.type.secondary.copy(fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(name, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = style)
        Text(amount, color = Nadi2Theme.colors.foreground, style = style)
    }
}

@Composable
private fun routineLabel(field: String): String = when (field) {
    "active" -> stringResource(Res.string.card_routine_status)
    "name" -> stringResource(Res.string.card_routine_name)
    "schedule" -> stringResource(Res.string.card_routine_schedule)
    "timezone" -> stringResource(Res.string.card_routine_timezone)
    "nextRun" -> stringResource(Res.string.card_routine_next)
    "inChat" -> stringResource(Res.string.card_routine_place)
    "sendToMessagingApp" -> stringResource(Res.string.card_routine_messaging)
    "prompt" -> stringResource(Res.string.card_routine_prompt)
    else -> field
}

@Composable
private fun routineValue(change: RoutineChange, after: Boolean): String {
    val value = if (after) change.after else change.before
    val on = value?.takeIf { !it.isString }?.booleanOrNull
    return when {
        on != null && change.field == "inChat" -> stringResource(if (on) Res.string.card_routine_here else Res.string.card_routine_apart)
        on != null && change.field == "sendToMessagingApp" -> stringResource(if (on) Res.string.card_routine_yes else Res.string.card_routine_no)
        on != null -> stringResource(if (on) Res.string.card_routine_active else Res.string.card_routine_paused)
        else -> value?.contentOrNull?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.card_routine_none)
    }
}

// ---- the parts every card is made of ----

/** A card's frame: an icon tile (or [tile] in its place), the title and a line under it, then [content]. */
@Composable
internal fun CardShell(
    icon: ImageVector,
    title: String,
    sub: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    tile: (@Composable () -> Unit)? = null,
    /** A question to answer: larger words, and [sub] is a part of it to read ([subIsDetail]) instead of a short quiet line. */
    asks: Boolean = false,
    subIsDetail: Boolean = asks,
    subIsMarkdown: Boolean = false,
    /** A short quiet line right under the title, before [sub]. */
    under: String? = null,
    /** The icon and [end] stand at the middle of the title and its lines, not at their top. */
    centered: Boolean = false,
    /** At the right of the title. */
    end: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Column(
        modifier
            .widthIn(max = if (desktop) 520.dp else Dp.Unspecified)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.dialog)
            .hairline(colors.cardOutline, shape)
            .padding(horizontal = if (desktop) 16.dp else 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (desktop) 10.dp else 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = if (centered) Alignment.CenterVertically else Alignment.Top) {
            Box(Modifier.size(if (desktop) 30.dp else 34.dp).clip(RoundedCornerShape(9.dp)).background(colors.muted), contentAlignment = Alignment.Center) {
                if (tile != null) tile() else Nadi2Icon(icon, 17.dp, colors.mutedForeground)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (subIsDetail) Nadi2Spacing.xs else Nadi2Spacing.xxs)) {
                if (title.isNotBlank()) {
                    Text(
                        title,
                        Modifier.semantics { heading() },
                        color = colors.foreground,
                        style = Nadi2Theme.type.body.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (!desktop) 16.sp else if (asks) 15.sp else 14.sp,
                            lineHeight = if (!desktop) 21.sp else if (asks) 22.sp else 20.sp,
                        ),
                    )
                }
                if (under != null) Text(under, color = colors.mutedForeground, style = if (desktop) Nadi2Theme.type.secondary else Nadi2Theme.type.caption)
                if (sub.isNotBlank() && subIsMarkdown) MarkdownContent(sub)
                else if (sub.isNotBlank()) Text(sub, color = if (subIsDetail) colors.foreground else colors.mutedForeground, style = if (subIsDetail) askTextStyle() else Nadi2Theme.type.caption)
            }
            end?.invoke()
            if (onDismiss != null) {
                Nadi2IconButton(
                    Nadi2Icons.X, stringResource(Res.string.card_dismiss), onDismiss,
                    tint = colors.mutedForeground, iconSize = 15.dp, size = if (desktop) 28.dp else 44.dp,
                )
            }
        }
        content()
    }
}

/** A card's button: 28 points on a computer, 40 on a phone, as in the mockup. */
@Composable
internal fun CardButton(text: String, variant: ButtonVariant, enabled: Boolean, onClick: () -> Unit) {
    Nadi2Button(text, onClick, variant = variant, size = ButtonSize.SMALL, enabled = enabled, height = if (Nadi2Theme.isDesktop) null else 40.dp)
}

/** An answer to a cost: a fingertip high on a phone, and long words wrap. */
@Composable
private fun CostButton(text: String, variant: ButtonVariant, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Nadi2Button(text, onClick, modifier, variant, ButtonSize.SMALL, enabled = enabled, height = if (Nadi2Theme.isDesktop) null else Nadi2Layout.touchTarget, wrap = true)
}

@Composable
internal fun CardText(text: String, muted: Boolean = false) {
    Text(text, color = if (muted) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.foreground, style = if (muted) Nadi2Theme.type.secondary else Nadi2Theme.type.body)
}

@Composable
internal fun CardHint(text: String, icon: ImageVector? = null) {
    val colors = Nadi2Theme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // Beside the first line when the words need more than one.
        if (icon != null) Nadi2Icon(icon, 14.dp, colors.mutedForeground, Modifier.padding(top = 2.dp))
        Text(text, color = colors.mutedForeground, style = if (Nadi2Theme.isDesktop) Nadi2Theme.type.secondary else Nadi2Theme.type.caption)
    }
}

/** How a card ended: a check in green, or a cross in grey. */
@Composable
internal fun CardStatus(text: String, good: Boolean = true) {
    val ink = if (good) Nadi2Theme.colors.success else Nadi2Theme.colors.mutedForeground
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nadi2Icon(if (good) Nadi2Icons.CircleCheck else Nadi2Icons.CircleX, if (Nadi2Theme.isDesktop) 14.dp else 16.dp, ink)
        Text(text, color = ink, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium))
    }
}

/** Why an unanswered card has no buttons. While its reply is still getting ready there is nothing to say. */
@Composable
internal fun CardWaiting(access: CardAccess) {
    when (access) {
        CardAccess.CLOSED -> CardStatus(stringResource(Res.string.card_closed), good = false)
        CardAccess.HELD -> CardHint(stringResource(Res.string.card_held))
        CardAccess.SOMEONE_ELSE -> Text(stringResource(Res.string.card_someone_else), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        CardAccess.BUSY, CardAccess.OPEN -> Unit
    }
}

/** Why an answer did not go through. */
@Composable
internal fun cardErrorText(error: CardError): String = when (error) {
    CardError.Offline -> stringResource(Res.string.card_error_offline)
    CardError.Closed -> stringResource(Res.string.card_error_closed)
    CardError.VaultBlocked -> stringResource(Res.string.secret_error_blocked)
    CardError.VaultOtherBots -> stringResource(Res.string.secret_error_other_bots)
    CardError.VaultFull -> stringResource(Res.string.secret_error_full)
    is CardError.Refused -> if (error.reason.isBlank()) stringResource(Res.string.card_error_again) else stringResource(Res.string.card_error_refused, error.reason)
}

/** Under a card's buttons: "Sending", or a short line that the answer did not go through. */
@Composable
internal fun CardSendLine(sent: CardSend?) {
    if (sent == null) return
    val text = sent.error?.let { cardErrorText(it) } ?: stringResource(Res.string.card_sending)
    Text(
        text,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (sent.busy) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.destructive,
        style = Nadi2Theme.type.caption,
    )
}

/**
 * The details of a request in monospace. Lines wrap, so nothing the person agrees to is cut off at
 * the side; long details fold, with a button that shows the rest.
 */
@Composable
internal fun MonoBlock(text: String) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    var all by remember(text) { mutableStateOf(false) }
    var folded by remember(text) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.control)).background(colors.muted).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
    ) {
        Text(
            text,
            color = colors.foreground,
            style = Nadi2Theme.type.mono.copy(fontSize = if (desktop) 12.sp else 13.sp, lineHeight = if (desktop) 18.sp else 19.sp),
            maxLines = if (all) Int.MAX_VALUE else FOLDED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!all) folded = it.hasVisualOverflow },
        )
        if (folded) {
            Text(
                stringResource(if (all) Res.string.card_show_less else Res.string.card_show_all),
                Modifier.clip(RoundedCornerShape(Nadi2Radius.mark)).clickable(role = Role.Button) { all = !all }.padding(vertical = Nadi2Spacing.xs),
                color = colors.link,
                style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium),
            )
        }
    }
}

private const val FOLDED_LINES = 12

/** An app card in a chat, as App Connect says the app stands for the message's bot. */
@Composable
private fun ChatAppCard(message: ChatMessage, card: MessagePart.AppConnect, host: CardHost?) {
    val apps = LocalAppCards.current
    val botId = message.botId ?: LocalChatBot.current
    if (apps == null) return AppConnectCard(card, onConnect = host?.let { { it.onConnectApp(message, card) } })
    val connect = apps.modelOf(botId)
    LaunchedEffect(connect) { connect.readOnce() }
    val state by connect.state.collectAsState()
    val busy by connect.busy.collectAsState()
    val signingIn = state.signingIn?.appId == card.appId && card.appId != null
    AppConnectCard(
        card,
        onConnect = host?.let { { it.onConnectApp(message, card) } },
        state = apps.state(card.appId, botId),
        botName = botId?.let(apps.botName),
        onUseInBot = { apps.useInBot(card.appId, botId) },
        busy = busy || signingIn,
        logo = state.app(card.appId)?.logo,
        catalogLine = state.app(card.appId)?.line,
    )
}

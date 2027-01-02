package com.nadi2.client.ui.cards

import com.nadi2.client.ui.apps.LocalChatBot
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ANSWER_ALLOW
import com.nadi2.client.data.thread.ANSWER_ALLOW_ANY_SITE
import com.nadi2.client.data.thread.ANSWER_DENY
import com.nadi2.client.data.thread.AskReceipt
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.JobQuote
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.UnapprovedRoutine
import com.nadi2.client.data.thread.withoutOwnRows
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_allow_every_site
import com.nadi2.client.ui.resources.card_apply
import com.nadi2.client.ui.resources.card_approval_settings
import com.nadi2.client.ui.resources.card_cancel
import com.nadi2.client.ui.resources.card_command_hide
import com.nadi2.client.ui.resources.card_command_show
import com.nadi2.client.ui.resources.card_dismiss
import com.nadi2.client.ui.resources.card_edit
import com.nadi2.client.ui.resources.card_instructions
import com.nadi2.client.ui.resources.card_more_options
import com.nadi2.client.ui.resources.card_quote_by
import com.nadi2.client.ui.resources.card_quote_cheapest
import com.nadi2.client.ui.resources.card_quote_cost
import com.nadi2.client.ui.resources.card_quote_credit
import com.nadi2.client.ui.resources.card_quote_credits
import com.nadi2.client.ui.resources.card_quote_images
import com.nadi2.client.ui.resources.card_quote_length
import com.nadi2.client.ui.resources.card_quote_model
import com.nadi2.client.ui.resources.card_quote_none
import com.nadi2.client.ui.resources.card_quote_ratio
import com.nadi2.client.ui.resources.card_quote_resolution
import com.nadi2.client.ui.resources.card_quote_unknown
import com.nadi2.client.ui.resources.card_quote_videos
import com.nadi2.client.ui.resources.card_receipt_button
import com.nadi2.client.ui.resources.card_receipt_more
import com.nadi2.client.ui.resources.card_receipt_more_plus
import com.nadi2.client.ui.resources.card_receipt_source
import com.nadi2.client.ui.resources.card_receipt_source_button
import com.nadi2.client.ui.resources.card_receipt_total
import com.nadi2.client.ui.resources.card_review_routines
import com.nadi2.client.ui.resources.card_unapproved_many
import com.nadi2.client.ui.resources.card_unapproved_one
import com.nadi2.client.ui.resources.card_unapproved_outside_many
import com.nadi2.client.ui.resources.card_unapproved_outside_one
import com.nadi2.client.ui.resources.card_unapproved_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.stringResource

/** What the bot says its command does, as plain words, with the command itself a press away. */
@Composable
internal fun CommandPurpose(purpose: String, command: String) {
    val colors = Nadi2Theme.colors
    var open by rememberSaveable(command) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Text(purpose, color = colors.foreground, style = askTextStyle())
        Row(
            Modifier.clip(RoundedCornerShape(Nadi2Radius.mark)).clickable(role = Role.Button) { open = !open }.heightIn(min = if (Nadi2Theme.isDesktop) 24.dp else 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Nadi2Icon(if (open) Nadi2Icons.ChevronDown else Nadi2Icons.ChevronRight, 13.dp, colors.mutedForeground)
            Text(stringResource(if (open) Res.string.card_command_hide else Res.string.card_command_show), color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium))
        }
        if (open) MonoBlock(command)
    }
}

/** A purchase's lines as the page has them, then what is paid, and that nobody checked it. */
@Composable
internal fun PageReceipt(receipt: AskReceipt) {
    val total = stringResource(Res.string.card_receipt_total)
    val onButton = stringResource(Res.string.card_receipt_button)
    val button = receipt.button
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        receipt.items.withoutOwnRows(listOf(total, onButton)).forEach { ReceiptLine(it.name, it.amount) }
        if (receipt.more > 0) CardText(stringResource(if (receipt.moreAtLeast) Res.string.card_receipt_more_plus else Res.string.card_receipt_more, receipt.more), muted = true)
        receipt.total?.let { ReceiptLine(total, it, strong = receipt.amount == null) }
        receipt.amount?.let { ReceiptLine(if (receipt.amountOnButton) onButton else total, it, strong = true) }
        CardHint(if (button != null) stringResource(Res.string.card_receipt_source_button, button) else stringResource(Res.string.card_receipt_source))
    }
}

/** A paid job as its service quoted it: what it makes and what that costs in one panel, and who said so under it. */
@Composable
internal fun QuoteReceipt(receipt: AskReceipt, quote: JobQuote) {
    val colors = Nadi2Theme.colors
    val credits = quote.credits
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Nadi2Radius.inset))
            .background(colors.secondary)
            .padding(horizontal = if (Nadi2Theme.isDesktop) 12.dp else 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (item in receipt.items) {
            QuoteLine(
                quoteRow(item.key) ?: item.name,
                if (item.cheapest) stringResource(Res.string.card_quote_cheapest, item.amount) else item.amount,
                nameInk = colors.mutedForeground,
            )
        }
        if (receipt.items.isNotEmpty()) Box(Modifier.padding(vertical = Nadi2Spacing.xxs).fillMaxWidth().height(Nadi2Layout.hairline).background(colors.border).testTag(QUOTE_RULE_TAG))
        QuoteLine(
            stringResource(Res.string.card_quote_cost),
            when (credits) {
                null -> stringResource(Res.string.card_quote_unknown)
                1.0 -> stringResource(Res.string.card_quote_credit)
                else -> stringResource(Res.string.card_quote_credits, if (credits % 1.0 == 0.0) formatCount(credits.toInt()) else credits.toString())
            },
            valueInk = if (credits == null) colors.warning else colors.foreground,
            valueStyle = Nadi2Theme.type.headline,
        )
    }
    CardHint(stringResource(if (credits == null) Res.string.card_quote_none else Res.string.card_quote_by, quote.service))
}

/** The line above a paid job's cost, for tests. */
internal const val QUOTE_RULE_TAG = "quote rule"

/** One fact of a paid job. A value with a word too long for the room beside its name goes under it. */
@Composable
private fun QuoteLine(name: String, value: String, nameInk: Color = Nadi2Theme.colors.foreground, valueInk: Color = Nadi2Theme.colors.foreground, valueStyle: TextStyle = Nadi2Theme.type.secondary) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(name, Modifier.align(Alignment.CenterVertically), color = nameInk, style = Nadi2Theme.type.secondary)
        Text(value, Modifier.weight(1f).align(Alignment.CenterVertically), color = valueInk, style = valueStyle, textAlign = TextAlign.End)
    }
}

@Composable
private fun quoteRow(key: String?): String? = when (key) {
    "model" -> Res.string.card_quote_model
    "length" -> Res.string.card_quote_length
    "resolution" -> Res.string.card_quote_resolution
    "aspectRatio" -> Res.string.card_quote_ratio
    "videos" -> Res.string.card_quote_videos
    "images" -> Res.string.card_quote_images
    else -> null
}?.let { stringResource(it) }

/** Why a card asks in a run of routines the person has yet to approve. */
@Composable
internal fun UnapprovedRoutineNote(ask: UnapprovedRoutine) {
    val many = ask.routines.size > 1
    val names = if (many) ask.routines.joinToString(", ") { "\"${it.second}\"" } else ask.routines.first().second
    val words = when {
        ask.afterOutsideContent && many -> Res.string.card_unapproved_outside_many
        ask.afterOutsideContent -> Res.string.card_unapproved_outside_one
        many -> Res.string.card_unapproved_many
        else -> Res.string.card_unapproved_one
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(Res.string.card_unapproved_title), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
        CardText(stringResource(words, names), muted = true)
    }
}

@Composable
private fun openCardPlace(): ((botId: String, CardPlace) -> Unit)? = LocalCardTools.current?.onOpenPlace ?: LocalChatCards.current?.onOpenPlace

/** Opens the routine a card is about, where saving it approves it. */
@Composable
internal fun ReviewRoutineButton(ask: MessagePart.Ask, enabled: Boolean) {
    val routine = ask.unapprovedRoutine?.routines?.firstOrNull()?.first ?: return
    val open = openCardPlace() ?: return
    val botId = LocalChatBot.current ?: return
    CardButton(stringResource(Res.string.card_review_routines), ButtonVariant.OUTLINE, enabled) { open(botId, CardPlace.Routine(routine)) }
}

/** The answers that reach further than this card, and where the rules are, behind a button beside the title. */
@Composable
internal fun ApprovalMenu(ask: MessagePart.Ask, enabled: Boolean, onAnswer: (String) -> Unit) {
    val open = openCardPlace()
    val botId = LocalChatBot.current
    val settings = if (open != null && botId != null) ({ open(botId, CardPlace.Approvals) }) else null
    if (!ask.anySite && settings == null) return
    var shown by remember { mutableStateOf(false) }
    Box {
        Nadi2IconButton(
            Nadi2Icons.Ellipsis, stringResource(Res.string.card_more_options), { shown = true },
            tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = if (Nadi2Theme.isDesktop) 28.dp else 44.dp, enabled = enabled,
        )
        Nadi2Dropdown(shown, { shown = false }) {
            if (ask.anySite) DropdownChoice(stringResource(Res.string.card_allow_every_site)) {
                shown = false
                onAnswer(ANSWER_ALLOW_ANY_SITE)
            }
            settings?.let { go ->
                DropdownChoice(stringResource(Res.string.card_approval_settings)) {
                    shown = false
                    go()
                }
            }
        }
    }
}

private const val INSTRUCTIONS_MAX = 20_000

/** Apply, Edit or Dismiss new instructions for a bot. Edited ones are applied as they were changed. */
@Composable
internal fun InstructionAnswers(ask: MessagePart.Ask, sent: CardSend?, onAnswer: (String) -> Unit) {
    val busy = sent?.busy == true
    var editing by rememberSaveable { mutableStateOf(false) }
    val text = rememberTextFieldState(ask.newInstructions.orEmpty())
    if (editing) {
        Nadi2TextField(
            text, "", singleLine = false, enabled = !busy, label = stringResource(Res.string.card_instructions), maxLines = 12,
            inputTransformation = InputTransformation.maxLength(INSTRUCTIONS_MAX),
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        CardButton(stringResource(Res.string.card_apply), ButtonVariant.PRIMARY, enabled = !busy && (!editing || text.text.isNotBlank())) {
            onAnswer(if (editing) JsonObject(mapOf("instructions" to JsonPrimitive(text.text.toString()))).toString() else ANSWER_ALLOW)
        }
        if (editing) {
            CardButton(stringResource(Res.string.card_cancel), ButtonVariant.GHOST, enabled = !busy) { editing = false }
        } else {
            if (ask.newInstructions != null) CardButton(stringResource(Res.string.card_edit), ButtonVariant.OUTLINE, enabled = !busy) { editing = true }
            CardButton(stringResource(Res.string.card_dismiss), ButtonVariant.GHOST, enabled = !busy) { onAnswer(ANSWER_DENY) }
        }
    }
    CardSendLine(sent)
}

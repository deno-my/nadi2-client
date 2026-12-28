package com.nadi2.client.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.approvals.ApprovalRule
import com.nadi2.client.data.approvals.RuleReading
import com.nadi2.client.data.thread.ANSWER_ALLOW
import com.nadi2.client.data.thread.ANSWER_DENY
import com.nadi2.client.data.thread.AskAction
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.settledApprovalTitle
import com.nadi2.client.ui.SheetPage
import com.nadi2.client.ui.approvals.RuleCheck
import com.nadi2.client.ui.approvals.RuleReadingView
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.BubbleText
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Composer
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DialogScrim
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SheetHandle
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.approvals_example_allow
import com.nadi2.client.ui.resources.approvals_rule
import com.nadi2.client.ui.resources.card_allow_once
import com.nadi2.client.ui.resources.card_deny
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors
import org.jetbrains.compose.resources.stringResource

/*
 * Mockups of "Always allow..." on an approval card, drawn by AlwaysAllowMockShots. They are in the
 * tests, so no build of the app has them, and none of their buttons does anything. The words the
 * app does not have yet are the web's.
 */

private const val ALWAYS_ALLOW = "Always allow..."
private const val TITLE = "Always allow this?"
private const val DRAFTED = "I drafted a rule from the command. Edit it if you like."
private const val SAVE_AND_ALLOW = "Save and allow"
private const val RULE_SAVED = "Allowed, and your rule is saved"

private const val SENTENCE = "Always allow git status on Aina's MacBook"
private const val READING = "Allow git status when it runs on Aina's MacBook."

/** The card as the server sends it for a computer command. */
internal val CommandAsk = MessagePart.Ask(
    text = "Run on your computer?",
    approval = true,
    actions = listOf(AskAction(ANSWER_ALLOW, "Allow once"), AskAction(ANSWER_DENY, "Deny")),
    detail = "git status",
    detailIsCode = true,
)

// ---- the card ----

/** [AskCard] with a third button, made of the same parts. */
@Composable
internal fun RuleOfferCard() = CardShell(
    Nadi2Icons.ShieldCheck, CommandAsk.text, "", asks = true,
    end = { ApprovalMenu(CommandAsk, enabled = true) {} },
) {
    MonoBlock(CommandAsk.detail!!)
    CardAnswers {
        CardButton(stringResource(Res.string.card_allow_once), ButtonVariant.PRIMARY, enabled = true) {}
        CardButton(ALWAYS_ALLOW, ButtonVariant.OUTLINE, enabled = true) {}
        CardButton(stringResource(Res.string.card_deny), ButtonVariant.GHOST, enabled = true) {}
    }
}

/** A card's buttons side by side or, where one would go to a second line, all under each other at the card's width. */
@Composable
private fun CardAnswers(buttons: @Composable () -> Unit) = Layout(buttons) { measurables, constraints ->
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

/** The answered card. A phone has no room for the web's words beside the title, so they go under it. */
@Composable
internal fun RuleSavedRow() {
    val title = settledApprovalTitle(CommandAsk.text)
    if (Nadi2Theme.isDesktop) return SettledRow(title, RULE_SAVED, CommandAsk.detail, Nadi2Icons.Check, "saved", code = true)
    Column {
        SettledRow(title, "", CommandAsk.detail, Nadi2Icons.Check, "saved", code = true)
        // Under the title, past the chevron and the tick.
        Text(RULE_SAVED, Modifier.padding(start = 44.dp), color = Nadi2Theme.colors.faintForeground, style = Nadi2Theme.type.secondary)
    }
}

/** The app's own card, as it is today. */
@Composable
internal fun ExistingRuleCard() = AskCard(CommandAsk.copy(existingRule = "check_unsure"), CardAccess.OPEN, null, {}, {})

// ---- the rule ----

/** The field and the reading of Settings, Approvals. Without [read] the reading has not come back yet. */
@Composable
private fun RuleWords(read: Boolean) {
    Nadi2TextField(
        rememberTextFieldState(SENTENCE), stringResource(Res.string.approvals_example_allow), singleLine = false, minHeight = 96.dp,
        inputTransformation = InputTransformation.maxLength(ApprovalRule.MAX_LENGTH), label = stringResource(Res.string.approvals_rule),
    )
    RuleReadingView(RuleCheck(SENTENCE, if (read) RuleReading(checked = true, interpretation = READING, effect = ApprovalRule.ALLOW) else null)) {}
}

@Composable
internal fun RuleDialogMock(read: Boolean) = DialogScrim(onDismiss = {}) {
    ConfirmContent(TITLE, DRAFTED, SAVE_AND_ALLOW, onConfirm = {}, onDismiss = {}) {
        Column(Modifier.padding(top = Nadi2Spacing.md), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) { RuleWords(read) }
    }
}

/** The page a rule has in the phone's Settings, in the same sheet, opened from the chat. */
@Composable
internal fun RuleSheetMock(read: Boolean) = Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.overlay).padding(top = STATUS_BAR + 8.dp)) {
    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = Nadi2Radius.sheet, topEnd = Nadi2Radius.sheet)).background(Nadi2Theme.colors.background)) {
        SheetHandle()
        SheetPage(TITLE, onBack = null, onClose = {}) {
            Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
                Text(DRAFTED, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
                RuleWords(read)
                Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    Nadi2Button(SAVE_AND_ALLOW, {})
                }
            }
        }
    }
}

// ---- a chat around the card ----

private const val BOT = "bot-code-207"
private const val BOT_NAME = "Code helper"
private const val BOT_COLOR = "#4C9DF3"
private val STATUS_BAR = 47.dp

@Composable
internal fun RuleChatMock(card: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(Modifier.fillMaxSize().background(colors.background)) {
        if (!desktop) StatusBar()
        TopBar(
            hairline = true,
            leading = { if (!desktop) Nadi2IconButton(Nadi2Icons.ChevronLeft, "Back", {}, iconSize = 26.dp) },
            center = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    BotAvatar(BOT_COLOR, BOT, 28.dp)
                    Text(BOT_NAME, color = colors.foreground, style = Nadi2Theme.type.cardTitle)
                }
            },
        )
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = if (desktop) 32.dp else 20.dp).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap)) {
                UserBubble("Did I commit everything?", userBubbleColors(colors, BOT_COLOR, group = false))
                Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    BotBubble { BubbleText(AnnotatedString("I'll check on your Mac.")) }
                    card()
                }
            }
        }
        Composer(
            rememberTextFieldState(), "Message $BOT_NAME", onSend = {},
            modifier = Modifier.widthIn(max = Nadi2Theme.dimens.threadMaxWidth).padding(start = if (desktop) 32.dp else 12.dp, end = if (desktop) 32.dp else 12.dp, top = 8.dp, bottom = if (desktop) 18.dp else 34.dp),
        )
    }
}

@Composable
private fun StatusBar() {
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxWidth().height(STATUS_BAR).padding(start = 38.dp, end = 30.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text("9:41", Modifier.weight(1f), color = colors.foreground, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.size(27.dp, 13.dp).clip(RoundedCornerShape(3.5.dp)).background(colors.foreground.copy(alpha = 0.85f)))
    }
}

/** The bar at an iPhone's bottom edge, over everything. */
@Composable
internal fun RuleHomeIndicator() = Box(Modifier.fillMaxSize().padding(bottom = 8.dp), contentAlignment = Alignment.BottomCenter) {
    Box(Modifier.size(134.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(Nadi2Theme.colors.foreground))
}

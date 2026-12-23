package com.nadi2.client.ui.approvals

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.approvals.ApprovalMode
import com.nadi2.client.data.approvals.ApprovalRule
import com.nadi2.client.data.approvals.RuleUse
import com.nadi2.client.data.approvals.SpendingLimit
import com.nadi2.client.data.approvals.SpendingPayment
import com.nadi2.client.data.approvals.SpendingPeriod
import com.nadi2.client.data.approvals.SpendingStatus
import com.nadi2.client.data.approvals.entries
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.LinkText
import com.nadi2.client.ui.ProviderNotice
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SelectField
import com.nadi2.client.ui.SelectOption
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.formatDay
import com.nadi2.client.ui.formatWhen
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.approvals_add_rule
import com.nadi2.client.ui.resources.approvals_added
import com.nadi2.client.ui.resources.approvals_allow
import com.nadi2.client.ui.resources.approvals_already
import com.nadi2.client.ui.resources.approvals_always_asks
import com.nadi2.client.ui.resources.approvals_amount
import com.nadi2.client.ui.resources.approvals_ask
import com.nadi2.client.ui.resources.approvals_ask_detail
import com.nadi2.client.ui.resources.approvals_ask_note
import com.nadi2.client.ui.resources.approvals_auto
import com.nadi2.client.ui.resources.approvals_auto_detail
import com.nadi2.client.ui.resources.approvals_auto_no_model
import com.nadi2.client.ui.resources.approvals_auto_only
import com.nadi2.client.ui.resources.approvals_block
import com.nadi2.client.ui.resources.approvals_broad
import com.nadi2.client.ui.resources.approvals_by_deleted_rule
import com.nadi2.client.ui.resources.approvals_by_rule
import com.nadi2.client.ui.resources.approvals_currency
import com.nadi2.client.ui.resources.approvals_daily
import com.nadi2.client.ui.resources.approvals_delete
import com.nadi2.client.ui.resources.approvals_edit_rule
import com.nadi2.client.ui.resources.approvals_every_command
import com.nadi2.client.ui.resources.approvals_every_mode
import com.nadi2.client.ui.resources.approvals_exact
import com.nadi2.client.ui.resources.approvals_example_allow
import com.nadi2.client.ui.resources.approvals_example_ask
import com.nadi2.client.ui.resources.approvals_example_never
import com.nadi2.client.ui.resources.approvals_from_approval
import com.nadi2.client.ui.resources.approvals_got_it
import com.nadi2.client.ui.resources.approvals_limit
import com.nadi2.client.ui.resources.approvals_limit_day
import com.nadi2.client.ui.resources.approvals_limit_month
import com.nadi2.client.ui.resources.approvals_limit_none
import com.nadi2.client.ui.resources.approvals_limit_total
import com.nadi2.client.ui.resources.approvals_limit_week
import com.nadi2.client.ui.resources.approvals_log
import com.nadi2.client.ui.resources.approvals_log_detail
import com.nadi2.client.ui.resources.approvals_log_empty
import com.nadi2.client.ui.resources.approvals_log_empty_body
import com.nadi2.client.ui.resources.approvals_mode
import com.nadi2.client.ui.resources.approvals_monthly
import com.nadi2.client.ui.resources.approvals_never
import com.nadi2.client.ui.resources.approvals_never_detail
import com.nadi2.client.ui.resources.approvals_never_note
import com.nadi2.client.ui.resources.approvals_no_reset
import com.nadi2.client.ui.resources.approvals_payments
import com.nadi2.client.ui.resources.approvals_reading
import com.nadi2.client.ui.resources.approvals_remove
import com.nadi2.client.ui.resources.approvals_removed_computer
import com.nadi2.client.ui.resources.approvals_resets
import com.nadi2.client.ui.resources.approvals_rule
import com.nadi2.client.ui.resources.approvals_rules
import com.nadi2.client.ui.resources.approvals_rules_body
import com.nadi2.client.ui.resources.approvals_same_command
import com.nadi2.client.ui.resources.approvals_save
import com.nadi2.client.ui.resources.approvals_save_anyway
import com.nadi2.client.ui.resources.approvals_save_rule
import com.nadi2.client.ui.resources.approvals_show_all
import com.nadi2.client.ui.resources.approvals_show_more
import com.nadi2.client.ui.resources.approvals_spent_day
import com.nadi2.client.ui.resources.approvals_spent_month
import com.nadi2.client.ui.resources.approvals_spent_total
import com.nadi2.client.ui.resources.approvals_spent_week
import com.nadi2.client.ui.resources.approvals_suggestion
import com.nadi2.client.ui.resources.approvals_switch_auto
import com.nadi2.client.ui.resources.approvals_this_space
import com.nadi2.client.ui.resources.approvals_too_broad
import com.nadi2.client.ui.resources.approvals_too_broad_title
import com.nadi2.client.ui.resources.approvals_unchecked
import com.nadi2.client.ui.resources.approvals_unused
import com.nadi2.client.ui.resources.approvals_used
import com.nadi2.client.ui.resources.approvals_used_once
import com.nadi2.client.ui.resources.approvals_wait_body
import com.nadi2.client.ui.resources.approvals_wait_title
import com.nadi2.client.ui.resources.approvals_weekly
import com.nadi2.client.ui.resources.approvals_write
import com.nadi2.client.ui.resources.approvals_write_help
import com.nadi2.client.ui.resources.settings_approvals
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** Settings, Approvals: the section's pages. */
class ApprovalsArea(private val viewModel: ApprovalsViewModel) : SettingsArea {
    override fun open() = viewModel.load()

    override fun back(): Boolean = viewModel.back()

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val first = SettingsAreaPage("approvals", stringResource(Res.string.settings_approvals)) { ApprovalsOverview(viewModel, state) }
        val editor = state.editor
        val over = when (state.page) {
            null -> null
            ApprovalsPage.RULE -> editor?.let {
                val title = if (it.rule == null) Res.string.approvals_add_rule else if (it.rule.editable) Res.string.approvals_edit_rule else Res.string.approvals_rule
                SettingsAreaPage(it, stringResource(title)) { RulePage(viewModel, state, it) }
            }
            ApprovalsPage.LIMIT -> state.limit?.let { SettingsAreaPage(it, stringResource(Res.string.approvals_limit)) { LimitPage(viewModel, state, it) } }
            ApprovalsPage.LOG -> state.log?.let { SettingsAreaPage(ApprovalsPage.LOG, stringResource(Res.string.approvals_log)) { LogPage(viewModel, state, it) } }
        }
        return listOfNotNull(first, over)
    }
}

@Composable
private fun ApprovalMode.label(): String = stringResource(
    when (this) {
        ApprovalMode.NEVER -> Res.string.approvals_never
        ApprovalMode.AUTO -> Res.string.approvals_auto
        ApprovalMode.ASK -> Res.string.approvals_ask
    },
)

@Composable
private fun ApprovalsOverview(viewModel: ApprovalsViewModel, state: ApprovalsState) {
    val rules = state.rules
    val review = state.review
    if (review == null || rules == null) {
        if (state.loadError != null) RetryLine(state.loadError.text(), viewModel::load) else Spinner()
        return
    }
    val detail = when (state.mode) {
        ApprovalMode.AUTO -> if (review.checkerAvailable) Res.string.approvals_auto_detail else Res.string.approvals_auto_no_model
        ApprovalMode.NEVER -> Res.string.approvals_never_detail
        ApprovalMode.ASK -> Res.string.approvals_ask_detail
        null -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        SettingsSection(stringResource(Res.string.approvals_mode), footer = detail?.let { stringResource(it) }) {
            custom {
                SegmentedControl(
                    state.modes.map { Segment(it, it.label()) }, state.mode, { it?.let(viewModel::setMode) },
                    Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md),
                )
            }
        }
        // A page over this one shows its own.
        if (state.page == null) state.problem?.let { ErrorLine(it.text()) }
        if (state.tellsOfWaiting) ProviderNotice(Nadi2Icons.CircleAlert, Nadi2Theme.colors.warning, stringResource(Res.string.approvals_wait_title), stringResource(Res.string.approvals_wait_body)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                if (ApprovalMode.AUTO in state.modes) Nadi2Button(stringResource(Res.string.approvals_switch_auto), { viewModel.setMode(ApprovalMode.AUTO) }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = !state.saving)
                Nadi2Button(stringResource(Res.string.approvals_got_it), viewModel::noticeRead, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
            }
        }
    }
    state.spending?.takeIf { it.shown }?.let { SpendingSection(it, state.payments, viewModel::openLimit) }
    RulesSection(viewModel, state, rules)
    val log = stringResource(Res.string.approvals_log)
    val logDetail = stringResource(Res.string.approvals_log_detail)
    SettingsSection(null) { row(log, icon = Nadi2Icons.History, subtitle = logDetail, trailing = SettingsTrailing.Chevron, onClick = viewModel::openLog) }
}

@Composable
private fun RulesSection(viewModel: ApprovalsViewModel, state: ApprovalsState, rules: List<ApprovalRule>) {
    val add = stringResource(Res.string.approvals_add_rule)
    val note = when (state.mode) {
        ApprovalMode.ASK -> stringResource(Res.string.approvals_ask_note)
        ApprovalMode.NEVER -> stringResource(Res.string.approvals_never_note)
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        if (state.alreadySaved) Text(stringResource(Res.string.approvals_already), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        SettingsSection(stringResource(Res.string.approvals_rules), footer = if (rules.isEmpty()) stringResource(Res.string.approvals_rules_body) else note) {
            for (rule in rules) custom { RuleRow(rule, state.mode) { viewModel.openRule(rule) } }
            row(add, icon = Nadi2Icons.Plus, trailing = SettingsTrailing.Chevron, onClick = { viewModel.openRule() })
        }
        if (rules.isEmpty()) {
            val examples = listOf(Res.string.approvals_example_allow, Res.string.approvals_example_ask, Res.string.approvals_example_never)
            Column(Modifier.padding(top = Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                for (example in examples.map { stringResource(it) }) Nadi2Button(example, { viewModel.openRule(example = example) }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
            }
        }
    }
}

private class Effect(val icon: ImageVector, val color: Color, val label: String)

@Composable
private fun ApprovalRule.look(): Effect = when (effect) {
    ApprovalRule.ALLOW -> Effect(Nadi2Icons.CircleCheck, Nadi2Theme.colors.success, stringResource(Res.string.approvals_allow))
    ApprovalRule.ASK -> Effect(Nadi2Icons.CircleQuestionMark, Nadi2Theme.colors.warning, stringResource(Res.string.approvals_ask))
    else -> Effect(Nadi2Icons.CircleX, Nadi2Theme.colors.destructive, stringResource(Res.string.approvals_block))
}

/** A rule in words, with where it applies and how it was used. One that does nothing in this [mode] is dimmed. */
@Composable
private fun RuleRow(rule: ApprovalRule, mode: ApprovalMode?, onOpen: () -> Unit) {
    val idle = mode != null && !rule.appliesIn(mode)
    val look = rule.look()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(look.icon, 20.dp, look.color, Modifier.alpha(if (idle) DIM else 1f), contentDescription = look.label)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
            Text(rule.sentence, Modifier.alpha(if (idle) DIM else 1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
            RuleFacts(rule, mode, idle)
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, Nadi2Theme.colors.faintForeground, Modifier.align(Alignment.CenterVertically))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleFacts(rule: ApprovalRule, mode: ApprovalMode?, idle: Boolean) {
    val badge = when {
        mode != ApprovalMode.ASK || !idle && !rule.everyMode -> null
        rule.everyMode -> Res.string.approvals_every_mode
        rule.repeatsInAsk -> Res.string.approvals_same_command
        else -> Res.string.approvals_auto_only
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        if (rule.broad) Chip(stringResource(Res.string.approvals_broad), color = Nadi2Theme.colors.warning)
        if (badge != null) Chip(stringResource(badge))
        if (rule.deviceId != null) Chip(rule.deviceName ?: stringResource(Res.string.approvals_removed_computer), Nadi2Icons.Monitor)
        if (rule.spaceId != null && rule.isSentence) Chip(stringResource(Res.string.approvals_this_space), Nadi2Icons.Layers)
    }
    Text(rule.facts(), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
}

@Composable
private fun ApprovalRule.facts(): String = listOfNotNull(
    botName,
    if (kind == "exact") stringResource(Res.string.approvals_exact) else null,
    stringResource(if (kind == "shell_grant") Res.string.approvals_from_approval else Res.string.approvals_added, momentText(createdAt)),
    if (kind == "shell_grant") stringResource(Res.string.approvals_every_command) else null,
    lastUsedAt?.let { if (useCount == 1) stringResource(Res.string.approvals_used_once, momentText(it)) else stringResource(Res.string.approvals_used, momentText(it), useCount) }
        ?: if (isSentence) stringResource(Res.string.approvals_unused) else null,
).joinToString("\n")

@Composable
private fun momentText(iso: String): String =
    Instant.parseOrNull(iso)?.let { formatWhen(it, Clock.System.now(), TimeZone.currentSystemDefault(), chatTimeLabels()) } ?: iso

@Composable
private fun Chip(text: String, icon: ImageVector? = null, color: Color = Nadi2Theme.colors.mutedForeground) = Row(
    Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
) {
    if (icon != null) Nadi2Icon(icon, 12.dp, color)
    Text(text, color = color, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** One rule: its words to write, or for one that cannot be changed to read, and Delete. */
@Composable
private fun RulePage(viewModel: ApprovalsViewModel, state: ApprovalsState, editor: RuleEditor) {
    val rule = editor.rule
    val colors = Nadi2Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        state.problem?.let { ErrorLine(it.text()) }
        if (rule?.editable != false) {
            val sentence = editor.sentence
            LaunchedEffect(sentence) {
                delay(CHECK_DELAY_MS)
                viewModel.check()
            }
            Text(stringResource(Res.string.approvals_write), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            Nadi2TextField(
                editor.text, stringResource(Res.string.approvals_example_allow), enabled = !state.saving, singleLine = false, minHeight = 96.dp,
                inputTransformation = InputTransformation.maxLength(ApprovalRule.MAX_LENGTH), label = stringResource(Res.string.approvals_rule),
            )
            if (sentence.isEmpty()) Text(stringResource(Res.string.approvals_write_help), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            else RuleReadingView(state.check?.takeIf { it.sentence == sentence }) { editor.text.setTextAndPlaceCursorAtEnd(it) }
        } else {
            Text(rule.sentence, color = colors.foreground, style = Nadi2Theme.type.body)
            if (rule.interpretation.isNotBlank()) Text(rule.interpretation, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        if (rule != null) Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) { RuleFacts(rule, state.mode, state.mode?.let { !rule.appliesIn(it) } == true) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            if (rule != null) Nadi2Button(stringResource(Res.string.approvals_delete), viewModel::deleteRule, variant = ButtonVariant.SECONDARY, ink = colors.destructive, icon = Nadi2Icons.Trash2, enabled = !state.saving)
            Spacer(Modifier.weight(1f))
            if (rule?.editable != false) {
                val reading = state.check?.takeIf { it.sentence == editor.sentence }?.reading
                Nadi2Button(
                    stringResource(if (reading?.tooBroad == true) Res.string.approvals_save_anyway else Res.string.approvals_save_rule), viewModel::saveRule,
                    enabled = editor.sentence.isNotEmpty() && editor.sentence != rule?.sentence && reading?.blocksSaving != true, busy = state.saving,
                )
            }
        }
    }
}

/** How the approval model reads the rule, and what stops it or warns about it. */
@Composable
private fun RuleReadingView(check: RuleCheck?, onSuggestion: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    val reading = check?.reading
    if (check?.failed == true || reading?.checked == false) {
        Text(stringResource(Res.string.approvals_unchecked), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        if (reading == null || reading.interpretation.isNotBlank()) Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.card)).background(colors.secondary).padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(stringResource(Res.string.approvals_reading), color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium))
            Text(reading?.interpretation ?: "\u2026", color = colors.foreground, style = Nadi2Theme.type.secondary)
        }
        reading?.suggestedSentence?.takeIf { it.isNotEmpty() }?.let {
            Column {
                Text(stringResource(Res.string.approvals_suggestion), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                LinkText(it, { onSuggestion(it) })
            }
        }
        if (reading?.tooBroad == true) ProviderNotice(Nadi2Icons.TriangleAlert, colors.warning, stringResource(Res.string.approvals_too_broad_title), stringResource(Res.string.approvals_too_broad))
        if (reading != null && reading.stops.isNotEmpty()) Text(stringResource(Res.string.approvals_always_asks, reading.stops.joinToString(", ")), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
}

/** Cents of [currency] as money: `$1,234.50`. */
internal fun minorMoney(amount: Long, currency: String): String {
    val sign = when (currency.lowercase()) {
        "usd" -> "$"
        "eur" -> "€"
        "gbp" -> "£"
        "ils" -> "₪"
        else -> currency.uppercase() + " "
    }
    val whole = (amount / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    return "$sign$whole.${(amount % 100).toString().padStart(2, '0')}"
}

@Composable
private fun SpendingSection(status: SpendingStatus, payments: List<SpendingPayment>, onEdit: () -> Unit) {
    val title = stringResource(Res.string.approvals_limit)
    val limit = status.limit
    val value = limit?.let { minorMoney(it.amount, it.currency).let { money -> stringResource(it.period.limit, money) } } ?: stringResource(Res.string.approvals_limit_none)
    val spent = limit?.let { stringResource(it.period.spent, minorMoney(status.spent, it.currency)) }
    var all by rememberSaveable { mutableStateOf(false) }
    val showAll = stringResource(Res.string.approvals_show_all)
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        SettingsSection(null) { row(title, icon = Nadi2Icons.CreditCard, subtitle = spent, trailing = SettingsTrailing.ValueChevron(value), onClick = onEdit) }
        if (payments.isNotEmpty()) {
            val shown = if (all) payments else payments.take(FIRST_PAYMENTS)
            val rows = shown.map { payment -> Triple(payment.site, listOfNotNull(payment.botName, momentText(payment.createdAt)).joinToString(", "), minorMoney(payment.amount, payment.currency)) }
            SettingsSection(stringResource(Res.string.approvals_payments)) {
                for ((site, detail, money) in rows) row(site, subtitle = detail, trailing = SettingsTrailing.Value(money))
                if (shown.size < payments.size) row(showAll, onClick = { all = true })
            }
        }
    }
}

private val SpendingPeriod.limit get() = when (this) {
    SpendingPeriod.DAY -> Res.string.approvals_limit_day
    SpendingPeriod.WEEK -> Res.string.approvals_limit_week
    SpendingPeriod.MONTH -> Res.string.approvals_limit_month
    SpendingPeriod.NONE -> Res.string.approvals_limit_total
}

private val SpendingPeriod.spent get() = when (this) {
    SpendingPeriod.DAY -> Res.string.approvals_spent_day
    SpendingPeriod.WEEK -> Res.string.approvals_spent_week
    SpendingPeriod.MONTH -> Res.string.approvals_spent_month
    SpendingPeriod.NONE -> Res.string.approvals_spent_total
}

private val SpendingPeriod.label get() = when (this) {
    SpendingPeriod.DAY -> Res.string.approvals_daily
    SpendingPeriod.WEEK -> Res.string.approvals_weekly
    SpendingPeriod.MONTH -> Res.string.approvals_monthly
    SpendingPeriod.NONE -> Res.string.approvals_no_reset
}

@Composable
private fun LimitPage(viewModel: ApprovalsViewModel, state: ApprovalsState, editor: LimitEditor) {
    val amount = stringResource(Res.string.approvals_amount)
    val currency = stringResource(Res.string.approvals_currency)
    val resets = stringResource(Res.string.approvals_resets)
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        state.problem?.let { ErrorLine(it.text()) }
        LabelledField(amount) { Nadi2TextField(editor.text, "200", enabled = !state.saving, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), label = amount) }
        LabelledField(currency) { SelectField(currency, SpendingLimit.CURRENCIES.map { SelectOption(it, it.uppercase()) }, state.currency, viewModel::setCurrency, enabled = !state.saving) }
        LabelledField(resets) {
            SelectField(resets, SpendingPeriod.entries.map { SelectOption(it.name, stringResource(it.label)) }, state.period.name, { viewModel.setPeriod(SpendingPeriod.valueOf(it)) }, enabled = !state.saving)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            if (editor.before != null) Nadi2Button(stringResource(Res.string.approvals_remove), viewModel::removeLimit, variant = ButtonVariant.SECONDARY, ink = Nadi2Theme.colors.destructive, icon = Nadi2Icons.Trash2, enabled = !state.saving)
            Spacer(Modifier.weight(1f))
            Nadi2Button(stringResource(Res.string.approvals_save), viewModel::saveLimit, enabled = editor.amount != null, busy = state.saving)
        }
    }
}

/** What the rules approved, newest first, by day. */
@Composable
private fun LogPage(viewModel: ApprovalsViewModel, state: ApprovalsState, log: RuleLog) {
    val zone = TimeZone.currentSystemDefault()
    val labels = chatTimeLabels()
    val computers = state.rules.orEmpty().mapNotNull { rule -> rule.deviceId?.let { id -> rule.deviceName?.let { id to it } } }.toMap()
    log.error?.let { ErrorLine(it.text()) }
    if (log.uses.isEmpty() && !log.loading && log.error == null) EmptyState(stringResource(Res.string.approvals_log_empty), stringResource(Res.string.approvals_log_empty_body), icon = Nadi2Icons.History)
    val byDay = log.uses.entries().groupBy { entry -> Instant.parseOrNull(entry.parts.first().createdAt)?.toLocalDateTime(zone)?.date }
    for (entries in byDay.values) {
        val first = Instant.parseOrNull(entries.first().parts.first().createdAt)
        val day = first?.let { formatDay(it, Clock.System.now(), zone, labels) }
        SettingsSection(day) {
            for (entry in entries) custom {
                val use = entry.parts.first()
                Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                        Text(entry.line ?: use.summary, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
                        Instant.parseOrNull(use.createdAt)?.let { Text(labels.time(it.toLocalDateTime(zone).time), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption) }
                    }
                    computers[use.deviceId]?.let { Chip(it, Nadi2Icons.Monitor) }
                    if (entry.line == null) RuleOf(use) else for (part in entry.parts) Column(Modifier.padding(start = Nadi2Spacing.md, top = Nadi2Spacing.xs)) {
                        Text(part.summary, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
                        RuleOf(part)
                    }
                }
            }
        }
    }
    if (log.loading) Spinner() else if (log.cursor != null) Row { Nadi2Button(stringResource(Res.string.approvals_show_more), viewModel::moreLog, variant = ButtonVariant.SECONDARY) }
}

/** The rule that approved it, also once it is deleted. */
@Composable
private fun RuleOf(use: RuleUse) = Text(
    stringResource(if (use.ruleId != null) Res.string.approvals_by_rule else Res.string.approvals_by_deleted_rule, use.ruleSentence),
    color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption,
)

private const val DIM = 0.5f
private const val FIRST_PAYMENTS = 5
private const val CHECK_DELAY_MS = 500L

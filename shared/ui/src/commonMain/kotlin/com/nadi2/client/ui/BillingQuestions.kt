package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExperimentalMaterial3Api
import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.billing.CancelReason
import com.nadi2.client.data.billing.SwitchPreview
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.StoreCredit
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_add_amount
import com.nadi2.client.ui.resources.billing_add_checkout
import com.nadi2.client.ui.resources.billing_add_credit
import com.nadi2.client.ui.resources.billing_add_detail
import com.nadi2.client.ui.resources.billing_add_fee
import com.nadi2.client.ui.resources.billing_add_once
import com.nadi2.client.ui.resources.billing_add_other
import com.nadi2.client.ui.resources.billing_add_pack
import com.nadi2.client.ui.resources.billing_add_packs_missing
import com.nadi2.client.ui.resources.billing_add_store_note
import com.nadi2.client.ui.resources.billing_add_total
import com.nadi2.client.ui.resources.billing_add_waits
import com.nadi2.client.ui.resources.billing_add_whole
import com.nadi2.client.ui.resources.billing_buying
import com.nadi2.client.ui.resources.billing_cancel_body
import com.nadi2.client.ui.resources.billing_cancel_confirm
import com.nadi2.client.ui.resources.billing_cancel_credit
import com.nadi2.client.ui.resources.billing_cancel_credit_only
import com.nadi2.client.ui.resources.billing_cancel_keep
import com.nadi2.client.ui.resources.billing_cancel_title
import com.nadi2.client.ui.resources.billing_cancel_trial_body
import com.nadi2.client.ui.resources.billing_cancel_trial_confirm
import com.nadi2.client.ui.resources.billing_cancel_trial_credit
import com.nadi2.client.ui.resources.billing_cancel_trial_keep
import com.nadi2.client.ui.resources.billing_cancel_trial_title
import com.nadi2.client.ui.resources.billing_credit
import com.nadi2.client.ui.resources.billing_no_switch
import com.nadi2.client.ui.resources.billing_no_switch_ending
import com.nadi2.client.ui.resources.billing_no_switch_unpaid
import com.nadi2.client.ui.resources.billing_reason
import com.nadi2.client.ui.resources.billing_reason_choose
import com.nadi2.client.ui.resources.billing_reason_complex
import com.nadi2.client.ui.resources.billing_reason_expensive
import com.nadi2.client.ui.resources.billing_reason_features
import com.nadi2.client.ui.resources.billing_reason_other
import com.nadi2.client.ui.resources.billing_reason_quality
import com.nadi2.client.ui.resources.billing_reason_service
import com.nadi2.client.ui.resources.billing_reason_switched
import com.nadi2.client.ui.resources.billing_reason_unused
import com.nadi2.client.ui.resources.billing_resume
import com.nadi2.client.ui.resources.billing_start_now_body
import com.nadi2.client.ui.resources.billing_start_now_bonus
import com.nadi2.client.ui.resources.billing_start_now_confirm
import com.nadi2.client.ui.resources.billing_start_now_title
import com.nadi2.client.ui.resources.billing_switch_confirm
import com.nadi2.client.ui.resources.billing_switch_kept
import com.nadi2.client.ui.resources.billing_switch_kept_detail
import com.nadi2.client.ui.resources.billing_switch_month_body
import com.nadi2.client.ui.resources.billing_switch_month_title
import com.nadi2.client.ui.resources.billing_switch_month_trial
import com.nadi2.client.ui.resources.billing_switch_plan_month
import com.nadi2.client.ui.resources.billing_switch_plan_year
import com.nadi2.client.ui.resources.billing_switch_today
import com.nadi2.client.ui.resources.billing_switch_unused
import com.nadi2.client.ui.resources.billing_switch_year_body
import com.nadi2.client.ui.resources.billing_switch_year_title
import com.nadi2.client.ui.resources.billing_switch_year_trial
import com.nadi2.client.ui.resources.billing_update_card
import com.nadi2.client.ui.resources.billing_web_cancel_title
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.billing_two_plans_later
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What Billing asks over its page: an amount of credit, switching the interval, or cancelling. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BillingQuestions(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus) {
    val refused = state.refused?.userText()
    when (val step = state.step) {
        null -> Unit
        is BillingStep.AddCredit -> when {
            state.soldInStore -> Nadi2BottomSheet(viewModel::closeStep) { CreditPacks(step.packs, waits = !plan.access, state.busy, state.buyingCredit, refused, viewModel::addCredit, viewModel::loadPacks) }
            else -> Nadi2Dialog(viewModel::closeStep) { CreditAmount(plan.processingFeeBps, state.busy, refused, viewModel::addCredit, viewModel::closeStep) }
        }
        BillingStep.StartNow -> Nadi2Dialog(viewModel::closeStep) {
            ConfirmContent(
                stringResource(Res.string.billing_start_now_title), stringResource(Res.string.billing_start_now_body, plan.billedEvery?.let(plan::priceOf).orEmpty()), stringResource(Res.string.billing_start_now_confirm),
                onConfirm = viewModel::startNow, onDismiss = viewModel::closeStep, busy = state.busy, error = refused, dismissLabel = stringResource(Res.string.billing_two_plans_later),
            ) { if (plan.trialHasBonusDays) Text(stringResource(Res.string.billing_start_now_bonus), Modifier.padding(top = Nadi2Spacing.lg), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary) }
        }
        BillingStep.CancelWeb -> Nadi2Dialog(viewModel::closeStep) {
            ConfirmContent(
                stringResource(Res.string.billing_web_cancel_title), plan.storeUnaffected(), stringResource(Res.string.billing_cancel_confirm),
                onConfirm = { viewModel.cancelPlan(null) }, onDismiss = viewModel::closeStep, destructive = true, busy = state.busy, error = refused, dismissLabel = stringResource(Res.string.billing_cancel_keep),
            )
        }
        is BillingStep.Switch -> Nadi2Dialog(viewModel::closeStep) { SwitchQuestion(step, plan, state.busy, refused, viewModel::switchPlan, viewModel::closeStep) }
        BillingStep.CannotSwitch -> Nadi2Dialog(viewModel::closeStep) {
            val ends = (if (plan.standing == PlanStanding.TRIAL) plan.trialEndsAt else plan.currentPeriodEndsAt)?.day().orEmpty()
            ConfirmContent(
                stringResource(Res.string.billing_no_switch),
                if (plan.cancelAtPeriodEnd) stringResource(Res.string.billing_no_switch_ending, ends) else stringResource(Res.string.billing_no_switch_unpaid),
                stringResource(if (plan.cancelAtPeriodEnd) Res.string.billing_resume else Res.string.billing_update_card),
                onConfirm = if (plan.cancelAtPeriodEnd) viewModel::resumePlan else viewModel::manage, onDismiss = viewModel::closeStep, busy = state.busy, error = refused,
                dismissLabel = stringResource(Res.string.common_close),
            )
        }
        BillingStep.Cancel -> Nadi2Dialog(viewModel::closeStep) { CancelQuestion(plan, state.balanceUsd ?: 0.0, state.busy, refused, viewModel::cancelPlan, viewModel::closeStep) }
    }
}

private val AMOUNTS = listOf(10, 20, 50)

/** What is chosen to begin with, as on the web. */
internal const val USUAL_AMOUNT = 20

/** The fee the server adds, in cents, with half a cent rounded up as it does. */
internal fun creditFeeCents(dollars: Int, bps: Int): Int = (dollars * 100 * bps + 5000) / 10_000

/** A whole amount the server sells, or null. */
internal fun creditAmount(text: String): Int? = text.trim().removePrefix("$").toIntOrNull()?.takeIf { it in 10..100 }

/** How much credit to pay for in the browser. */
@Composable
private fun CreditAmount(feeBps: Int, busy: Boolean, refused: String?, onAdd: (Int) -> Unit, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    var dollars by remember { mutableStateOf<Int?>(USUAL_AMOUNT) }
    val add = { dollars?.let(onAdd) ?: Unit }
    DialogSurface(width = if (Nadi2Theme.isDesktop) 400.dp else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.billing_add_credit), Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            CloseButton(onDismiss)
        }
        Text(stringResource(Res.string.billing_add_once), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        CreditAmounts(onChange = { dollars = it }, onSubmit = add, Modifier.padding(top = Nadi2Spacing.lg))
        HorizontalDivider(Modifier.padding(vertical = Nadi2Spacing.lg), Nadi2Layout.hairline, colors.border)
        CreditLines(dollars, feeBps, stringResource(Res.string.billing_add_total))
        if (refused != null) ErrorLine(refused, Modifier.padding(top = Nadi2Spacing.md))
        Spacer(Modifier.height(Nadi2Spacing.lg))
        Nadi2Button(stringResource(Res.string.billing_add_checkout), add, Modifier.fillMaxWidth(), enabled = dollars != null, busy = busy, height = if (Nadi2Theme.isDesktop) 36.dp else null)
    }
}

/** The usual amounts and any other whole one. [onChange] gets what is chosen, null while what is typed is not an amount the server sells. */
@Composable
internal fun CreditAmounts(onChange: (Int?) -> Unit, onSubmit: () -> Unit, modifier: Modifier = Modifier) = Column(modifier) {
    var chosen by remember { mutableStateOf<Int?>(USUAL_AMOUNT) }
    val typed = rememberTextFieldState()
    val amount = chosen ?: creditAmount(typed.text.toString())
    val changed by rememberUpdatedState(onChange)
    LaunchedEffect(amount) { changed(amount) }
    val label = stringResource(Res.string.billing_add_amount)
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        for (usual in AMOUNTS) AmountChoice("$$usual", chosen == usual, Modifier.weight(1f)) { chosen = usual }
        AmountChoice(stringResource(Res.string.billing_add_other), chosen == null, Modifier.weight(1f)) { chosen = null }
    }
    if (chosen == null) {
        val wrong = typed.text.isNotBlank() && amount == null
        LabelledField(label, Modifier.padding(top = Nadi2Spacing.lg), error = if (wrong) stringResource(Res.string.billing_add_whole) else null) {
            ProviderField(typed, label, number = true, focuses = true, failed = wrong, onSubmit = onSubmit)
        }
    }
}

/** What [credit] dollars of credit cost with the fee. */
@Composable
internal fun ColumnScope.CreditLines(credit: Int?, feeBps: Int, totalLabel: String) {
    val fee = creditFeeCents(credit ?: 0, feeBps)
    if (feeBps > 0) {
        AmountLine(stringResource(Res.string.billing_credit), "$" + dollars((credit ?: 0).toDouble()))
        AmountLine(stringResource(Res.string.billing_add_fee), "$" + dollars(fee / 100.0))
    }
    AmountLine(totalLabel, "$" + dollars((credit ?: 0) + fee / 100.0), strong = true)
}

@Composable
internal fun AmountChoice(label: String, selected: Boolean, modifier: Modifier, enabled: Boolean = true, onSelect: () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.control)
    Box(
        modifier.height(if (Nadi2Theme.isDesktop) 40.dp else 48.dp).clip(shape).background(if (selected) colors.secondary else colors.dialog)
            .border(1.dp, if (selected) colors.foreground else colors.input, shape).selectable(selected, enabled, Role.RadioButton, onClick = onSelect),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)) }
}

/** The amounts the device's store sells, each bought with a press. [buying] is the one on its way. */
@Composable
internal fun CreditPacks(packs: List<StoreCredit>?, waits: Boolean, busy: Boolean, buying: Int?, refused: String?, onBuy: (Int) -> Unit, onRetry: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = Nadi2Spacing.lg, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        Text(stringResource(Res.string.billing_add_credit), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title)
        Text(stringResource(Res.string.billing_add_detail, AppInfo.NAME), color = colors.mutedForeground, style = Nadi2Theme.type.body)
        // Said before anyone pays: without a plan the credit cannot be used yet.
        if (waits) Text(stringResource(Res.string.billing_add_waits), color = colors.foreground, style = Nadi2Theme.type.body)
        when {
            packs == null -> Spinner()
            packs.isEmpty() -> RetryLine(stringResource(Res.string.billing_add_packs_missing), onRetry)
            else -> Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                for (pack in packs) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(colors.card).clickable(enabled = !busy, role = Role.Button) { onBuy(pack.dollars) }
                        .heightIn(min = 54.dp).padding(horizontal = Nadi2Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(Res.string.billing_add_pack, pack.dollars), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium))
                    if (pack.dollars == buying) {
                        val label = stringResource(Res.string.billing_buying)
                        Box(Modifier.semantics { contentDescription = label; liveRegion = LiveRegionMode.Polite }) { BusyIcon(18.dp, colors.foreground) }
                    } else {
                        Text(pack.price, color = colors.foreground, style = Nadi2Theme.type.control)
                    }
                }
            }
        }
        if (refused != null) ErrorLine(refused)
        Text(stringResource(Res.string.billing_add_store_note), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}

@Composable
private fun SwitchQuestion(step: BillingStep.Switch, plan: PlanStatus, busy: Boolean, refused: String?, onSwitch: () -> Unit, onDismiss: () -> Unit) {
    val yearly = step.to == PlanInterval.YEAR
    val price = plan.priceOf(step.to).orEmpty()
    ConfirmContent(
        stringResource(if (yearly) Res.string.billing_switch_year_title else Res.string.billing_switch_month_title),
        if (step.preview == null) stringResource(if (yearly) Res.string.billing_switch_year_trial else Res.string.billing_switch_month_trial, price, plan.trialEndsAt?.day().orEmpty())
        else stringResource(if (yearly) Res.string.billing_switch_year_body else Res.string.billing_switch_month_body, price),
        stringResource(Res.string.billing_switch_confirm),
        onConfirm = onSwitch, onDismiss = onDismiss, busy = busy, error = refused,
    ) { if (step.preview != null) SwitchAmounts(step.preview, yearly) }
}

@Composable
private fun SwitchAmounts(preview: SwitchPreview, yearly: Boolean) = Column(Modifier.padding(top = Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
    val kept = preview.totalCents < 0
    AmountLine(stringResource(if (yearly) Res.string.billing_switch_plan_year else Res.string.billing_switch_plan_month), "$" + dollars(preview.priceCents / 100.0))
    AmountLine(stringResource(Res.string.billing_switch_unused), "−$" + dollars(preview.unusedCents / 100.0))
    HorizontalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
    AmountLine(stringResource(if (kept) Res.string.billing_switch_kept else Res.string.billing_switch_today), "$" + dollars((if (kept) -preview.totalCents else preview.totalCents) / 100.0), strong = true)
    if (kept) Text(stringResource(Res.string.billing_switch_kept_detail, AppInfo.NAME), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
}

private val CancelReason.label: StringResource
    get() = when (this) {
        CancelReason.TOO_EXPENSIVE -> Res.string.billing_reason_expensive
        CancelReason.MISSING_FEATURES -> Res.string.billing_reason_features
        CancelReason.SWITCHED -> Res.string.billing_reason_switched
        CancelReason.UNUSED -> Res.string.billing_reason_unused
        CancelReason.SERVICE -> Res.string.billing_reason_service
        CancelReason.COMPLEX -> Res.string.billing_reason_complex
        CancelReason.QUALITY -> Res.string.billing_reason_quality
        CancelReason.OTHER -> Res.string.billing_reason_other
    }

@Composable
private fun CancelQuestion(plan: PlanStatus, balanceUsd: Double, busy: Boolean, refused: String?, onCancel: (CancelReason?) -> Unit, onDismiss: () -> Unit) {
    val trial = plan.standing == PlanStanding.TRIAL
    val ends = (if (trial) plan.trialEndsAt else plan.currentPeriodEndsAt)?.day().orEmpty()
    var reason by remember { mutableStateOf("") }
    val label = stringResource(Res.string.billing_reason)
    val choices = listOf(SelectOption("", stringResource(Res.string.billing_reason_choose))) + CancelReason.entries.map { SelectOption(it.wire, stringResource(it.label)) }
    ConfirmContent(
        stringResource(if (trial) Res.string.billing_cancel_trial_title else Res.string.billing_cancel_title),
        stringResource(if (trial) Res.string.billing_cancel_trial_body else Res.string.billing_cancel_body, ends),
        stringResource(if (trial) Res.string.billing_cancel_trial_confirm else Res.string.billing_cancel_confirm),
        onConfirm = { onCancel(CancelReason.entries.firstOrNull { it.wire == reason }) }, onDismiss = onDismiss, destructive = true, busy = busy, error = refused,
        dismissLabel = stringResource(if (trial) Res.string.billing_cancel_trial_keep else Res.string.billing_cancel_keep),
    ) {
        if (balanceUsd >= 0.01) {
            val monthly = plan.monthlyCredit
            BillingNote(
                when {
                    trial -> stringResource(Res.string.billing_cancel_trial_credit, ends)
                    monthly != null -> stringResource(Res.string.billing_cancel_credit, dollars(monthly.usd), monthly.expiresAt.day(), dollars(plan.purchasedCreditUsd ?: 0.0))
                    else -> stringResource(Res.string.billing_cancel_credit_only, dollars(balanceUsd))
                },
                Modifier.padding(top = Nadi2Spacing.lg),
            )
        }
        LabelledField(label, Modifier.padding(top = Nadi2Spacing.lg)) { SelectField(label, choices, reason, { reason = it }, enabled = !busy) }
    }
}

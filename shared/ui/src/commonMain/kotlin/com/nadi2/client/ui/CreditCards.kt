package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.onboarding.AllowanceUsage
import com.nadi2.client.data.onboarding.Allowances
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_add_credit
import com.nadi2.client.ui.resources.billing_allowance_computers
import com.nadi2.client.ui.resources.billing_allowance_ended
import com.nadi2.client.ui.resources.billing_allowance_left
import com.nadi2.client.ui.resources.billing_allowance_once
import com.nadi2.client.ui.resources.billing_allowance_voice
import com.nadi2.client.ui.resources.billing_credit
import com.nadi2.client.ui.resources.billing_credit_allowance
import com.nadi2.client.ui.resources.billing_credit_bonus
import com.nadi2.client.ui.resources.billing_credit_expires
import com.nadi2.client.ui.resources.billing_credit_expires_on
import com.nadi2.client.ui.resources.billing_credit_from_plan
import com.nadi2.client.ui.resources.billing_credit_low
import com.nadi2.client.ui.resources.billing_credit_monthly
import com.nadi2.client.ui.resources.billing_credit_never
import com.nadi2.client.ui.resources.billing_credit_no_carry
import com.nadi2.client.ui.resources.billing_credit_no_carry_short
import com.nadi2.client.ui.resources.billing_credit_of
import com.nadi2.client.ui.resources.billing_credit_pending
import com.nadi2.client.ui.resources.billing_credit_purchased
import com.nadi2.client.ui.resources.billing_credit_refills
import com.nadi2.client.ui.resources.billing_credit_resubscribe
import com.nadi2.client.ui.resources.billing_credit_subscribe
import com.nadi2.client.ui.resources.billing_order_first
import com.nadi2.client.ui.resources.billing_order_last
import com.nadi2.client.ui.resources.billing_order_next
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Clock
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Where credit comes from, by the name of its card. */
internal enum class CreditSource(val title: StringResource) {
    ALLOWANCE(Res.string.billing_credit_allowance),
    MONTHLY(Res.string.billing_credit_monthly),
    BONUS(Res.string.billing_credit_bonus),
    PURCHASED(Res.string.billing_credit_purchased),
}

/** The credit in the order it is spent: the allowance, then what expires sooner, then purchased credit, which never does. */
internal fun PlanStatus.creditSources(): List<CreditSource> {
    val dated = listOfNotNull(
        // Free and given plans come without monthly credit.
        monthlyCredit?.takeIf { !complimentary && !freePlan }?.let { CreditSource.MONTHLY to it.expiresAt },
        bonusCredit?.takeIf { it.usd > 0 }?.let { CreditSource.BONUS to it.expiresAt },
    )
    return listOfNotNull(CreditSource.ALLOWANCE.takeIf { allowances != null }) + dated.sortedBy { it.second }.map { it.first } + CreditSource.PURCHASED
}

/** What the number of a card says about its turn; null for the only card. */
internal fun spendOrder(index: Int, count: Int): StringResource? = when {
    count < 2 -> null
    index == 0 -> Res.string.billing_order_first
    index == count - 1 -> Res.string.billing_order_last
    else -> Res.string.billing_order_next
}

/** Computers use their allowance first, so while some is left, low credit does not stop them. */
internal val PlanStatus.hasComputerAllowance: Boolean get() = (allowances?.computer?.leftUsd ?: 0.0) > 0

/** What a computer needs to start, when [balanceUsd] is less; null when there is enough, some computer allowance is left, or the server does not say the price. */
internal fun PlanStatus.neededToStart(balanceUsd: Double): Double? =
    computerPricing?.smallestHourUsd?.takeIf { balanceUsd < it && !hasComputerAllowance }

/** Billing's credit: a card for each source, in the order they are spent. On a computer all but the allowance share one row. */
@Composable
internal fun CreditCards(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus, balanceUsd: Double) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val sources = plan.creditSources()
    val title = stringResource(Res.string.billing_credit)
    val card = @Composable { source: CreditSource, modifier: Modifier ->
        val index = sources.indexOf(source)
        CreditCard(stringResource(source.title), spendOrder(index, sources.size)?.let { stringResource(it, index + 1) }, modifier) {
            when (source) {
                CreditSource.ALLOWANCE -> plan.allowances?.let { AllowanceCard(it) }
                CreditSource.MONTHLY -> MonthlyCard(plan)
                CreditSource.BONUS -> plan.bonusCredit?.let {
                    Amount(it.usd)
                    Note(stringResource(Res.string.billing_credit_expires, it.expiresAt.shortDay()))
                }
                CreditSource.PURCHASED -> PurchasedCard(viewModel, state, plan, balanceUsd)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (desktop) {
            val outline = Modifier.hairline(colors.cardOutline, RoundedCornerShape(Nadi2Radius.card))
            Text(title, color = colors.foreground, style = Nadi2Theme.type.headline)
            if (CreditSource.ALLOWANCE in sources) card(CreditSource.ALLOWANCE, outline)
            // As tall as the tallest.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (source in sources - CreditSource.ALLOWANCE) card(source, Modifier.weight(1f).fillMaxHeight().then(outline))
            }
        } else {
            sources.forEachIndexed { index, source -> SettingsSection(title.takeIf { index == 0 }) { custom { card(source, Modifier) } } }
        }
        if (!desktop && state.creditPending) {
            Text(stringResource(Res.string.billing_credit_pending), Modifier.padding(horizontal = Nadi2Spacing.lg).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.foreground, style = Nadi2Theme.type.secondary)
        }
    }
}

@Composable
private fun CreditCard(title: String, order: String?, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 14.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Text(title, Modifier.weight(1f).semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
        if (order != null) StatusMark(order, Nadi2Theme.colors.mutedForeground)
    }
    content()
}

@Composable
private fun AllowanceCard(allowances: Allowances) {
    allowances.voice?.let { AllowanceRow(stringResource(Res.string.billing_allowance_voice), it) }
    AllowanceRow(stringResource(Res.string.billing_allowance_computers), allowances.computer)
    val ends = allowances.endsAt
    Note(
        when {
            !allowances.oneTime -> stringResource(Res.string.billing_credit_refills, ends.shortDay())
            ends <= Clock.System.now() -> stringResource(Res.string.billing_allowance_ended, ends.day())
            else -> stringResource(Res.string.billing_allowance_once, ends.day())
        },
    )
}

@Composable
private fun AllowanceRow(name: String, usage: AllowanceUsage) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Text(name, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
        Text(stringResource(Res.string.billing_allowance_left, dollars(usage.leftUsd), dollars(usage.limitUsd)), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
    LeftBar(usage.leftUsd, usage.limitUsd)
}

@Composable
private fun MonthlyCard(plan: PlanStatus) {
    val monthly = plan.monthlyCredit ?: return
    val total = monthly.totalUsd?.takeIf { it > 0 }
    Amount(monthly.usd)
    if (total != null) LeftBar(monthly.usd, total)
    val desktop = Nadi2Theme.isDesktop
    // It refills only while the plan renews.
    val renews = plan.access && !plan.cancelAtPeriodEnd && !plan.lapsed
    Note(
        listOfNotNull(
            total?.let { stringResource(Res.string.billing_credit_of, dollars(it)) },
            // A computer's card is a third of the page.
            if (desktop) null else stringResource(Res.string.billing_credit_from_plan),
            stringResource(if (renews) Res.string.billing_credit_refills else Res.string.billing_credit_expires_on, monthly.expiresAt.shortDay()),
            stringResource(if (desktop) Res.string.billing_credit_no_carry_short else Res.string.billing_credit_no_carry),
        ).joinToString(" "),
    )
}

@Composable
private fun ColumnScope.PurchasedCard(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus, balanceUsd: Double) {
    // An older server says only the whole balance.
    Amount(plan.purchasedCreditUsd ?: balanceUsd)
    Note(stringResource(Res.string.billing_credit_never))
    // A store sells credit whatever the plan.
    if (Nadi2Theme.isDesktop) creditBlocked(state)?.let { Note(it) }
    plan.neededToStart(balanceUsd)?.let { Note(stringResource(Res.string.billing_credit_low, dollars(it)), Nadi2Theme.colors.warning) }
    if (Nadi2Theme.isDesktop && state.canAddCredit) {
        Spacer(Modifier.weight(1f))
        Nadi2Button(stringResource(Res.string.billing_add_credit), viewModel::askToAddCredit, Modifier.padding(top = 12.dp), size = ButtonSize.SMALL, enabled = !state.busy)
    }
    if (!Nadi2Theme.isDesktop && state.soldInStore && state.canAddCredit) {
        Nadi2Button(stringResource(Res.string.billing_add_credit), viewModel::askToAddCredit, Modifier.fillMaxWidth().padding(top = 12.dp), variant = ButtonVariant.SECONDARY, enabled = !state.busy, height = 48.dp)
    }
}

@Composable
private fun Amount(usd: Double) = Text(
    "$" + dollars(usd),
    Modifier.padding(top = 4.dp),
    color = Nadi2Theme.colors.foreground,
    style = (if (Nadi2Theme.isDesktop) sized(19, 26) else sized(22, 28)).copy(fontWeight = FontWeight.SemiBold),
)

@Composable
private fun Note(text: String, ink: Color = Nadi2Theme.colors.mutedForeground) = Text(text, Modifier.padding(top = 4.dp), color = ink, style = Nadi2Theme.type.secondary)

@Composable
private fun LeftBar(left: Double, limit: Double) = Column(Modifier.padding(top = 7.dp, bottom = 2.dp)) {
    ShareBar(if (limit > 0) (left / limit).toFloat() else 0f, 6.dp, Nadi2Theme.colors.secondary)
}

/** Why credit cannot be bought right now, where it is sold at all. */
@Composable
private fun creditBlocked(state: BillingUiState): String? = when {
    !state.sellsCredit || state.canAddCredit -> null
    state.plan?.standing == PlanStanding.ENDED -> stringResource(Res.string.billing_credit_resubscribe)
    else -> stringResource(Res.string.billing_credit_subscribe)
}

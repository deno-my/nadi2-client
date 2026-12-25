package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.onboarding.AllowanceUsage
import com.nadi2.client.data.onboarding.Allowances
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.SettingsSection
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
import com.nadi2.client.ui.resources.billing_credit_left
import com.nadi2.client.ui.resources.billing_credit_low
import com.nadi2.client.ui.resources.billing_credit_monthly
import com.nadi2.client.ui.resources.billing_credit_monthly_refills
import com.nadi2.client.ui.resources.billing_credit_never
import com.nadi2.client.ui.resources.billing_credit_order
import com.nadi2.client.ui.resources.billing_credit_pending
import com.nadi2.client.ui.resources.billing_credit_purchased
import com.nadi2.client.ui.resources.billing_credit_refills
import com.nadi2.client.ui.resources.billing_credit_resubscribe
import com.nadi2.client.ui.resources.billing_credit_subscribe
import com.nadi2.client.ui.resources.billing_used_first
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Clock
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Where credit comes from, by its name in Billing. */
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

/** Bought credit. An older server says only the whole balance, which is what the other sources leave of it. */
internal fun PlanStatus.purchasedLeft(balanceUsd: Double): Double =
    purchasedCreditUsd ?: (balanceUsd - (monthlyCredit?.usd ?: 0.0) - (bonusCredit?.usd ?: 0.0)).coerceAtLeast(0.0)

/** Computers use their allowance first, so while some is left, low credit does not stop them. */
internal val PlanStatus.hasComputerAllowance: Boolean get() = (allowances?.computer?.leftUsd ?: 0.0) > 0

/** What a computer needs to start, when [balanceUsd] is less; null when there is enough, some computer allowance is left, or the server does not say the price. */
internal fun PlanStatus.neededToStart(balanceUsd: Double): Double? =
    computerPricing?.smallestHourUsd?.takeIf { balanceUsd < it && !hasComputerAllowance }

/**
 * Billing's credit: the allowance in a card of its own, then one card with all other credit and a row for each source, in
 * the order they are spent. [balanceUsd] is the server's whole balance, which the allowance is not part of.
 */
@Composable
internal fun CreditCards(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus, balanceUsd: Double) {
    val title = stringResource(Res.string.billing_credit)
    val allowances = plan.allowances
    val sources = plan.creditSources() - CreditSource.ALLOWANCE
    val order = stringResource(Res.string.billing_credit_order).takeIf { sources.size > 1 }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (allowances != null) SettingsSection(title) { custom { AllowanceCard(allowances) } }
        SettingsSection(title.takeIf { allowances == null }, footer = order) {
            custom {
                Column {
                    CreditLeft(viewModel, state, plan, balanceUsd)
                    for (source in sources) {
                        HorizontalDivider(Modifier.padding(start = Nadi2Spacing.lg), thickness = Nadi2Layout.hairline, color = if (Nadi2Theme.isDesktop) Nadi2Theme.colors.cardOutline else Nadi2Theme.colors.border)
                        SourceRow(source, plan, balanceUsd)
                    }
                }
            }
        }
        if (!Nadi2Theme.isDesktop && state.creditPending) {
            Text(stringResource(Res.string.billing_credit_pending), Modifier.padding(horizontal = Nadi2Spacing.lg).semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
        }
    }
}

@Composable
private fun AllowanceCard(allowances: Allowances) = Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md)) {
    TwoEnds(Modifier.semantics(mergeDescendants = true) { heading() }) {
        Text(stringResource(CreditSource.ALLOWANCE.title), Modifier.padding(end = Nadi2Spacing.md), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
        StatusMark(stringResource(Res.string.billing_used_first), Nadi2Theme.colors.mutedForeground)
    }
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
private fun AllowanceRow(name: String, usage: AllowanceUsage) = Column(Modifier.padding(top = Nadi2Spacing.sm, bottom = Nadi2Spacing.xs).semantics(mergeDescendants = true) {}) {
    TwoEnds {
        Text(name, Modifier.padding(end = Nadi2Spacing.md), color = Nadi2Theme.colors.mutedForeground, style = noteStyle())
        Text(stringResource(Res.string.billing_allowance_left, dollars(usage.leftUsd), dollars(usage.limitUsd)), color = Nadi2Theme.colors.mutedForeground, style = noteStyle())
    }
    Spacer(Modifier.height(6.dp))
    ShareBar(if (usage.limitUsd > 0) (usage.leftUsd / usage.limitUsd).toFloat() else 0f, if (Nadi2Theme.isDesktop) 6.dp else 4.dp, Nadi2Theme.colors.secondary)
}

/** The top of the card: all the credit that is left, and the button to add more. */
@Composable
private fun CreditLeft(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus, balanceUsd: Double) = Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md)) {
    val desktop = Nadi2Theme.isDesktop
    TwoEnds {
        Column(Modifier.padding(end = Nadi2Spacing.md).semantics(mergeDescendants = true) {}) {
            Text(stringResource(Res.string.billing_credit_left), color = Nadi2Theme.colors.mutedForeground, style = noteStyle())
            Text("$" + dollars(balanceUsd), color = Nadi2Theme.colors.foreground, style = (if (desktop) sized(19, 26) else sized(24, 28)).copy(fontWeight = FontWeight.SemiBold))
        }
        // A phone sells credit only in its store.
        if (state.sellsCredit && (desktop || state.soldInStore)) {
            Nadi2Button(
                stringResource(Res.string.billing_add_credit), viewModel::askToAddCredit,
                variant = if (desktop) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY, size = if (desktop) ButtonSize.SMALL else ButtonSize.DEFAULT,
                enabled = state.canAddCredit && !state.busy, height = if (desktop) null else Nadi2Layout.touchTarget, wrap = !desktop,
            )
        }
    }
    // A store sells credit whatever the plan.
    if (desktop) creditBlocked(state)?.let { Note(it) }
    plan.neededToStart(balanceUsd)?.let { Note(stringResource(Res.string.billing_credit_low, dollars(it)), Nadi2Theme.colors.warning) }
}

@Composable
private fun SourceRow(source: CreditSource, plan: PlanStatus, balanceUsd: Double) {
    val (usd, note) = when (source) {
        CreditSource.MONTHLY -> plan.monthlyCredit?.let { it.usd to monthlyNote(plan, it.expiresAt.shortDay()) }
        CreditSource.BONUS -> plan.bonusCredit?.let { it.usd to stringResource(Res.string.billing_credit_expires, it.expiresAt.shortDay()) }
        CreditSource.PURCHASED -> plan.purchasedLeft(balanceUsd) to stringResource(Res.string.billing_credit_never)
        CreditSource.ALLOWANCE -> null
    } ?: return
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = Nadi2Theme.dimens.settingsRowHeight)
            .padding(horizontal = Nadi2Spacing.lg, vertical = if (Nadi2Theme.isDesktop) Nadi2Spacing.sm else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        val style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium)
        Column(Modifier.weight(1f)) {
            Text(stringResource(source.title), color = Nadi2Theme.colors.foreground, style = style)
            Text(note, color = Nadi2Theme.colors.mutedForeground, style = noteStyle())
        }
        Text("$" + dollars(usd), color = Nadi2Theme.colors.foreground, style = style)
    }
}

/** Monthly credit refills only while the plan renews; otherwise [day] is its last. */
@Composable
private fun monthlyNote(plan: PlanStatus, day: String): String {
    val renews = plan.access && !plan.cancelAtPeriodEnd && !plan.lapsed
    return stringResource(if (renews) Res.string.billing_credit_monthly_refills else Res.string.billing_credit_expires, day)
}

/** Two things at the ends of a line. With large text, when both do not fit, the second goes under the first. */
@Composable
private fun TwoEnds(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) = FlowRow(
    modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(6.dp),
    itemVerticalAlignment = Alignment.CenterVertically, content = content,
)

@Composable
private fun noteStyle(): TextStyle = if (Nadi2Theme.isDesktop) Nadi2Theme.type.secondary else Nadi2Theme.type.caption

@Composable
private fun Note(text: String, ink: Color = Nadi2Theme.colors.mutedForeground) = Text(text, Modifier.padding(top = Nadi2Spacing.xs), color = ink, style = noteStyle())

/** Why credit cannot be bought right now, where it is sold at all. */
@Composable
private fun creditBlocked(state: BillingUiState): String? = when {
    !state.sellsCredit || state.canAddCredit -> null
    state.plan?.standing == PlanStanding.ENDED -> stringResource(Res.string.billing_credit_resubscribe)
    else -> stringResource(Res.string.billing_credit_subscribe)
}

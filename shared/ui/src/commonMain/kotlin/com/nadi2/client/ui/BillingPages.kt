package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.billing.CreditRow
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.StuckSubscription
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_active
import com.nadi2.client.ui.resources.billing_by
import com.nadi2.client.ui.resources.billing_by_apple
import com.nadi2.client.ui.resources.billing_by_google
import com.nadi2.client.ui.resources.billing_by_web
import com.nadi2.client.ui.resources.billing_cancel
import com.nadi2.client.ui.resources.billing_cancels_on
import com.nadi2.client.ui.resources.billing_elsewhere_apple
import com.nadi2.client.ui.resources.billing_elsewhere_google
import com.nadi2.client.ui.resources.billing_elsewhere_phone
import com.nadi2.client.ui.resources.billing_ended
import com.nadi2.client.ui.resources.billing_ended_credit
import com.nadi2.client.ui.resources.billing_ended_credit_monthly
import com.nadi2.client.ui.resources.billing_ended_detail
import com.nadi2.client.ui.resources.billing_ended_on
import com.nadi2.client.ui.resources.billing_failed
import com.nadi2.client.ui.resources.billing_first_charge_on
import com.nadi2.client.ui.resources.billing_forfeited
import com.nadi2.client.ui.resources.billing_free
import com.nadi2.client.ui.resources.billing_free_months
import com.nadi2.client.ui.resources.billing_free_months_detail
import com.nadi2.client.ui.resources.billing_free_months_next
import com.nadi2.client.ui.resources.billing_free_months_off
import com.nadi2.client.ui.resources.billing_given
import com.nadi2.client.ui.resources.billing_line_first_charge
import com.nadi2.client.ui.resources.billing_line_first_charge_amount
import com.nadi2.client.ui.resources.billing_line_renews
import com.nadi2.client.ui.resources.billing_manage
import com.nadi2.client.ui.resources.billing_manage_web
import com.nadi2.client.ui.resources.billing_month_price
import com.nadi2.client.ui.resources.billing_owner_only
import com.nadi2.client.ui.resources.billing_plans_title
import com.nadi2.client.ui.resources.billing_renews_on
import com.nadi2.client.ui.resources.billing_resubscribe
import com.nadi2.client.ui.resources.billing_resubscribe_month
import com.nadi2.client.ui.resources.billing_resubscribe_year
import com.nadi2.client.ui.resources.billing_resume
import com.nadi2.client.ui.resources.billing_start_now
import com.nadi2.client.ui.resources.billing_start_now_refused
import com.nadi2.client.ui.resources.billing_subscription
import com.nadi2.client.ui.resources.billing_subscription_name
import com.nadi2.client.ui.resources.billing_switch_month
import com.nadi2.client.ui.resources.billing_switch_year
import com.nadi2.client.ui.resources.billing_transactions
import com.nadi2.client.ui.resources.billing_transactions_all
import com.nadi2.client.ui.resources.billing_transactions_none
import com.nadi2.client.ui.resources.billing_trial
import com.nadi2.client.ui.resources.billing_trial_left
import com.nadi2.client.ui.resources.billing_unpaid
import com.nadi2.client.ui.resources.billing_unused
import com.nadi2.client.ui.resources.billing_update_card
import com.nadi2.client.ui.resources.billing_upgrade
import com.nadi2.client.ui.resources.billing_web_unaffected_apple
import com.nadi2.client.ui.resources.billing_web_unaffected_google
import com.nadi2.client.ui.resources.billing_web_unpaid
import com.nadi2.client.ui.resources.billing_year_price
import com.nadi2.client.ui.resources.coming_soon_title
import com.nadi2.client.ui.resources.plan_free_detail
import com.nadi2.client.ui.resources.plan_monthly
import com.nadi2.client.ui.resources.plan_yearly
import com.nadi2.client.ui.resources.redeem_title
import com.nadi2.client.ui.resources.settings_billing
import com.nadi2.client.ui.resources.email_check_title
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What the app cannot do yet, at the end of its row. */
@Composable
internal fun comingSoon(): SettingsTrailing = SettingsTrailing.Value(stringResource(Res.string.coming_soon_title))

@Composable
internal fun billingPageTitle(state: BillingUiState, page: BillingPage = state.page): String = stringResource(
    when (page) {
        BillingPage.PLAN -> Res.string.settings_billing
        BillingPage.PLANS -> Res.string.billing_plans_title
        BillingPage.REDEEM -> if (state.redeem?.verifying != null) Res.string.email_check_title else Res.string.redeem_title
    },
)

/** Settings' Billing without its title. [email] is the account's, and [onDone] leaves Settings once a code was redeemed. */
@Composable
internal fun BillingPageContent(viewModel: BillingViewModel, state: BillingUiState, onShowCredit: () -> Unit, email: String = "", onDone: () -> Unit = {}, page: BillingPage = state.page) {
    // Back from the browser: the plan may have started, or the credit arrived, meanwhile.
    val window = LocalWindowInfo.current
    LaunchedEffect(state.plans.paying) { if (state.plans.paying) snapshotFlow { window.isWindowFocused }.drop(1).collect { if (it) viewModel.checkPayment() } }
    LaunchedEffect(state.inBrowser) { if (state.inBrowser) snapshotFlow { window.isWindowFocused }.drop(1).collect { if (it) viewModel.returned() } }
    val plan = state.plan
    when {
        page == BillingPage.REDEEM -> state.redeem?.let { RedeemPage(viewModel, it, email, onDone) }
        state.unused -> Text(stringResource(Res.string.billing_unused), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
        plan == null -> if (state.error == null) Spinner() else RetryLine(state.error.userText(), viewModel::load)
        page == BillingPage.PLANS -> PlansPage(viewModel, state.plans, state.soldInStore)
        else -> {
            state.error?.let { RetryLine(it.userText(), viewModel::load) }
            state.stuckWeb?.let { UnpaidWebPlan(viewModel, state, plan, it) }
            if (Nadi2Theme.isDesktop) {
                DesktopSubscription(viewModel, state, plan)
                state.balanceUsd?.let { CreditCards(viewModel, state, plan, it) }
                state.transactions?.let { DesktopTransactions(it, state.catalog, onShowCredit) }
                // Computers only: Apple's rules keep an app on a phone from adding paid credit with a code.
                if (state.canRedeem) {
                    val redeem = stringResource(Res.string.redeem_title)
                    SettingsSection(null) { row(redeem, trailing = SettingsTrailing.Chevron, onClick = viewModel::openRedeem) }
                }
            } else {
                PhoneSubscription(viewModel, state, plan)
                state.balanceUsd?.let { CreditCards(viewModel, state, plan, it) }
                state.transactions?.let { PhoneTransactions(it, state.catalog, onShowCredit) }
            }
            BillingQuestions(viewModel, state, plan)
        }
    }
}

@Composable
private fun PlansPage(viewModel: BillingViewModel, plans: OnboardingUiState, soldInStore: Boolean) {
    val actions = remember(viewModel) {
        OnboardingActions(
            choosePlan = viewModel::choosePlan, confirmPlan = viewModel::subscribe, checkPayment = viewModel::checkPayment,
            loadPlans = viewModel::loadPlans, restore = viewModel::restorePurchases, setAddsCredit = viewModel::setAddsCredit, setCreditDollars = viewModel::setCreditDollars,
        )
    }
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        PlanCards(plans, actions)
        PlanExtras(plans, actions)
        Spacer(Modifier.height(20.dp))
        PlanFooter(plans, actions, soldInStore)
    }
}

// ---------- The plan's words ----------

@Composable
private fun PlanStatus.statusText(): String {
    val ends = currentPeriodEndsAt ?: trialEndsAt
    return when (standing) {
        PlanStanding.ACTIVE -> if (cancelAtPeriodEnd && ends != null) stringResource(Res.string.billing_cancels_on, ends.day()) else stringResource(Res.string.billing_active)
        PlanStanding.TRIAL -> if (cancelAtPeriodEnd && ends != null) stringResource(Res.string.billing_cancels_on, (trialEndsAt ?: ends).day()) else stringResource(Res.string.billing_trial)
        PlanStanding.PAYMENT_FAILED -> stringResource(Res.string.billing_failed)
        PlanStanding.ENDED -> endedAt?.let { stringResource(Res.string.billing_ended_on, it.day()) } ?: stringResource(Res.string.billing_ended)
        PlanStanding.FREE -> stringResource(Res.string.billing_free)
        PlanStanding.GIVEN -> stringResource(Res.string.billing_given)
        PlanStanding.UNPAID -> stringResource(Res.string.billing_unpaid)
    }
}

@Composable
private fun PlanStatus.statusInk(): Color = when {
    standing == PlanStanding.PAYMENT_FAILED || standing == PlanStanding.ENDED -> Nadi2Theme.colors.destructive
    subscribed && cancelAtPeriodEnd -> Nadi2Theme.colors.warning
    else -> Nadi2Theme.colors.mutedForeground
}

/** The days of the trial that are left, the one under way included; null outside a trial, or in one that was cancelled and so ends on a date. */
internal fun PlanStatus.trialDaysLeft(now: Instant): Int? =
    trialEndsAt?.takeIf { standing == PlanStanding.TRIAL && !cancelAtPeriodEnd }?.let { ceil((it - now) / 1.days).toInt().coerceAtLeast(0) }

/** "Trial, 5 days left" */
@Composable
private fun PlanStatus.trialText(): String? = trialDaysLeft(Clock.System.now())?.let { pluralStringResource(Res.plurals.billing_trial_left, it, it) }

/** "Monthly, renews 16 Jan 2027". A plan that is ending or unpaid says only its interval, as its status says the rest. */
@Composable
private fun PlanStatus.billingLine(): String? {
    val interval = billedEvery
    val every = interval?.let { stringResource(if (it == PlanInterval.YEAR) Res.string.plan_yearly else Res.string.plan_monthly) }
    if (cancelAtPeriodEnd) return every
    return when (standing) {
        PlanStanding.ACTIVE -> currentPeriodEndsAt?.day()?.let { if (every != null) stringResource(Res.string.billing_line_renews, every, it) else stringResource(Res.string.billing_renews_on, it) }
        PlanStanding.TRIAL -> trialEndsAt?.day()?.let {
            // The server's prices are the web's. A store charges its own, which its page to manage the plan says.
            val price = interval?.takeIf { !soldByStore }?.let(::priceOf)
            when {
                every == null -> stringResource(Res.string.billing_first_charge_on, it)
                price != null -> stringResource(Res.string.billing_line_first_charge_amount, every, price, it)
                else -> stringResource(Res.string.billing_line_first_charge, every, it)
            }
        }
        else -> null
    } ?: every
}

/** What the plan bills each time, for every seat; null where the server gives no prices. */
internal fun PlanStatus.priceOf(interval: PlanInterval): String? = subscriptionPrices?.let { priceText(it.of(interval) * seats.coerceAtLeast(1)) }

// ---------- A computer ----------

@Composable
private fun DesktopSubscription(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus) {
    val colors = Nadi2Theme.colors
    val standing = plan.standing
    Column {
        SettingsSection(stringResource(Res.string.billing_subscription), footer = if (plan.canManage) null else stringResource(Res.string.billing_owner_only)) {
            custom {
                Column(Modifier.fillMaxWidth().padding(Nadi2Spacing.lg)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                        Text(stringResource(Res.string.billing_subscription_name, AppInfo.NAME), color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
                        // The line under it says a running plan's dates.
                        if (standing != PlanStanding.ACTIVE || plan.cancelAtPeriodEnd || plan.billedEvery == null) StatusMark(plan.trialText() ?: plan.statusText(), plan.statusInk())
                    }
                    desktopDetail(state, plan)?.let { Text(it, Modifier.padding(top = 4.dp), color = colors.mutedForeground, style = Nadi2Theme.type.control) }
                    if (!plan.soldByStore) FreeMonths(plan)
                    LapsedCredit(state, plan, Modifier.padding(top = 12.dp))
                    DesktopActions(viewModel, state, plan)
                }
            }
        }
        if (state.step == null && state.refused != null) ErrorLine(state.refusal(), Modifier.padding(top = Nadi2Spacing.sm))
    }
}

@Composable
private fun desktopDetail(state: BillingUiState, plan: PlanStatus): String? {
    if (plan.subscribed) {
        if (!state.soldHere) return stringResource(if (plan.subscriptionStore == "google_play") Res.string.billing_elsewhere_google else Res.string.billing_elsewhere_apple)
        val interval = plan.billedEvery ?: return null
        val price = plan.priceOf(interval)?.let { stringResource(if (interval == PlanInterval.YEAR) Res.string.billing_year_price else Res.string.billing_month_price, it) }
        val next = when {
            plan.cancelAtPeriodEnd -> null
            plan.standing == PlanStanding.TRIAL -> plan.trialEndsAt?.let { stringResource(Res.string.billing_first_charge_on, it.day()) }
            plan.standing == PlanStanding.ACTIVE -> plan.currentPeriodEndsAt?.let { stringResource(Res.string.billing_renews_on, it.day()) }
            else -> null
        }
        return listOfNotNull(price, next).joinToString(" ").ifEmpty { null }
    }
    return when (plan.standing) {
        PlanStanding.ENDED -> stringResource(Res.string.billing_ended_detail)
        PlanStanding.FREE -> stringResource(Res.string.plan_free_detail)
        else -> null
    }
}

@Composable
private fun DesktopActions(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus) {
    val failed = plan.standing == PlanStanding.PAYMENT_FAILED
    val switch = state.switchTo
    if (!state.canSubscribe && !state.canManage && !state.canCancel && !state.canStartNow && switch == null) return
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        val ended = plan.standing == PlanStanding.ENDED && !state.soldInStore
        if (state.canSubscribe && ended) {
            for ((index, offer) in state.plans.offers.withIndex()) {
                val interval = offer.choice.interval ?: continue
                Nadi2Button(
                    stringResource(if (interval == PlanInterval.YEAR) Res.string.billing_resubscribe_year else Res.string.billing_resubscribe_month, offer.price.orEmpty()),
                    { viewModel.resubscribe(interval) }, variant = if (index == 0) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = !state.busy,
                )
            }
        }
        // The page of plans also says when they could not be read.
        if (state.canSubscribe && (!ended || state.plans.offers.isEmpty())) Nadi2Button(stringResource(if (plan.standing == PlanStanding.ENDED) Res.string.billing_resubscribe else Res.string.billing_upgrade), viewModel::openPlans, size = ButtonSize.SMALL)
        if (state.canStartNow) Nadi2Button(stringResource(Res.string.billing_start_now), viewModel::askToStartNow, size = ButtonSize.SMALL, enabled = !state.busy)
        if (switch != null) {
            Nadi2Button(stringResource(if (switch == PlanInterval.YEAR) Res.string.billing_switch_year else Res.string.billing_switch_month), viewModel::askToSwitch, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = !state.busy)
        }
        // The card is changed on the page that keeps it.
        if (state.canManage) Nadi2Button(stringResource(if (failed) Res.string.billing_update_card else Res.string.billing_manage_web), viewModel::manage, variant = if (failed) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = !state.busy)
        Spacer(Modifier.weight(1f))
        if (state.canCancel) {
            if (plan.cancelAtPeriodEnd) Nadi2Button(stringResource(Res.string.billing_resume), viewModel::resumePlan, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = !state.busy)
            else Nadi2Button(stringResource(Res.string.billing_cancel), viewModel::askToCancel, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, ink = Nadi2Theme.colors.mutedForeground, enabled = !state.busy)
        }
    }
}

@Composable
private fun DesktopTransactions(rows: List<CreditRow>, catalog: ModelCatalog?, onShowAll: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.billing_transactions), Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
            if (rows.isNotEmpty()) Row(Modifier.rowButton(onShowAll).padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(Res.string.billing_transactions_all), color = colors.link, style = Nadi2Theme.type.secondary)
                Nadi2Icon(Nadi2Icons.ChevronRight, 14.dp, colors.link)
            }
        }
        val none = stringResource(Res.string.billing_transactions_none)
        SettingsSection(null) {
            if (rows.isEmpty()) custom { TableRow { Cell(none, weight = 1f, ink = colors.mutedForeground) } }
            for (row in rows) custom {
                TableRow {
                    Cell(row.whenText(), width = WhenWidth, ink = colors.mutedForeground)
                    Cell(listOfNotNull(row.title(catalog), row.callCount()).joinToString(", "), weight = 1f)
                    Cell(row.owner().orEmpty(), width = 140.dp, ink = colors.mutedForeground)
                    Cell(creditMoney(row.amountMicros), width = 76.dp, end = true, ink = creditInk(row.amountMicros))
                }
            }
        }
    }
}

// ---------- A phone ----------

@Composable
private fun PhoneSubscription(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus) {
    val colors = Nadi2Theme.colors
    val standing = plan.standing
    val name = stringResource(Res.string.billing_subscription_name, AppInfo.NAME)
    val status = plan.trialText() ?: plan.statusText()
    val ink = plan.statusInk()
    val detail = when (standing) {
        PlanStanding.ENDED -> stringResource(Res.string.billing_ended_detail)
        PlanStanding.FREE -> stringResource(Res.string.plan_free_detail)
        else -> if (plan.subscribed) plan.billingLine() else null
    }
    val billedBy = stringResource(Res.string.billing_by)
    val seller = stringResource(
        when (plan.subscriptionStore) {
            "app_store" -> Res.string.billing_by_apple
            "google_play" -> Res.string.billing_by_google
            else -> Res.string.billing_by_web
        },
    )
    val subscribe = stringResource(if (standing == PlanStanding.ENDED) Res.string.billing_resubscribe else Res.string.billing_upgrade)
    val manage = stringResource(Res.string.billing_manage)
    val cancel = stringResource(Res.string.billing_cancel)
    val resume = stringResource(Res.string.billing_resume)
    val months = plan.takeIf { it.subscribed && !it.soldByStore && it.freeMonthsBanked > 0 }?.let { it.freeMonthsText() to it.freeMonthsUse()?.replaceFirstChar(Char::uppercase) }
    val footer = when {
        months != null -> stringResource(Res.string.billing_free_months_detail, AppInfo.NAME)
        !plan.canManage -> stringResource(Res.string.billing_owner_only)
        plan.subscribed && !state.soldHere && state.soldInStore -> stringResource(Res.string.billing_elsewhere_phone)
        else -> null
    }
    // A screen reader says what a row is and its value together.
    val asOne = Modifier.semantics(mergeDescendants = true) {}
    Column {
        SettingsSection(stringResource(Res.string.billing_subscription), footer = footer) {
            row(name, modifier = asOne, subtitle = detail, trailing = SettingsTrailing.Custom { Text(status, Modifier.widthIn(max = 150.dp), color = ink, style = Nadi2Theme.type.secondary) })
            if (plan.subscribed && !state.soldHere) row(billedBy, modifier = asOne, trailing = SettingsTrailing.Value(seller))
            if (months != null) row(months.first, modifier = asOne, subtitle = months.second)
            if (state.canSubscribe) row(subscribe, titleColor = colors.link, trailing = SettingsTrailing.Chevron, onClick = viewModel::openPlans)
            if (state.canManage) row(manage, trailing = SettingsTrailing.Chevron, onClick = viewModel::manage)
            if (state.canCancel) {
                if (plan.cancelAtPeriodEnd) row(resume, titleColor = colors.link, onClick = viewModel::resumePlan) else row(cancel, titleColor = colors.destructive, onClick = viewModel::askToCancel)
            }
        }
        LapsedCredit(state, plan, Modifier.padding(top = Nadi2Spacing.sm))
        if (state.step == null && state.refused != null) ErrorLine(state.refusal(), Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm))
    }
}

@Composable
private fun PhoneTransactions(rows: List<CreditRow>, catalog: ModelCatalog?, onShowAll: () -> Unit) {
    val all = stringResource(Res.string.billing_transactions_all)
    val none = stringResource(Res.string.billing_transactions_none)
    val colors = Nadi2Theme.colors
    SettingsSection(stringResource(Res.string.billing_transactions)) {
        for (row in rows) creditRow(row, catalog)
        if (rows.isEmpty()) row(none, titleColor = colors.mutedForeground) else row(all, titleColor = colors.link, trailing = SettingsTrailing.Chevron, onClick = onShowAll)
    }
}

// ---------- Both ----------

@Composable
internal fun StatusMark(text: String, ink: Color) = Text(
    text,
    Modifier.clip(RoundedCornerShape(6.dp)).background(if (ink == Nadi2Theme.colors.mutedForeground) Nadi2Theme.colors.secondary else ink.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 1.dp),
    color = ink,
    style = sized(12, 18).copy(fontWeight = FontWeight.Medium),
)

/** What becomes of the credit now that the plan has ended. */
@Composable
private fun LapsedCredit(state: BillingUiState, plan: PlanStatus, modifier: Modifier) {
    if (plan.standing != PlanStanding.ENDED) return
    val left = state.balanceUsd?.takeIf { it >= 0.01 }
    if (left == null) {
        plan.creditForfeitedAt?.let { Text(stringResource(Res.string.billing_forfeited, it.day()), modifier, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary) }
        return
    }
    BillingNote(if (plan.monthlyCredit != null) stringResource(Res.string.billing_ended_credit_monthly) else stringResource(Res.string.billing_ended_credit, dollars(left)), modifier)
}

@Composable
private fun BillingUiState.refusal(): String = if (trialUncharged) stringResource(Res.string.billing_start_now_refused) else refused?.userText().orEmpty()

/** "2 free months banked" */
@Composable
private fun PlanStatus.freeMonthsText(): String = pluralStringResource(Res.plurals.billing_free_months, freeMonthsBanked, freeMonthsBanked)

/** What the renewal that uses the banked months does; null when none is coming, as in a trial. A monthly one uses a month for its whole price. */
@Composable
private fun PlanStatus.freeMonthsUse(): String? {
    val renews = currentPeriodEndsAt?.takeIf { state == "active" && !cancelAtPeriodEnd }?.day() ?: return null
    return if (billedEvery == PlanInterval.YEAR) stringResource(Res.string.billing_free_months_off, priceText(freeMonthsOffCents(freeMonthsBanked, subscriptionPrices?.year ?: return null)), renews)
    else stringResource(Res.string.billing_free_months_next, renews)
}

/** What banked months take off a yearly renewal: a twelfth of it each, and never more than all of it. */
internal fun freeMonthsOffCents(months: Int, yearCents: Int): Int = minOf(yearCents, (yearCents / 12.0 * months.coerceIn(0, 12)).roundToInt())

/** A computer's note of the free months waiting to be used. */
@Composable
private fun FreeMonths(plan: PlanStatus) {
    if (!plan.subscribed || plan.freeMonthsBanked <= 0) return
    Column(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Nadi2Theme.colors.secondary).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(listOfNotNull(plan.freeMonthsText(), plan.freeMonthsUse()).joinToString(", "), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
        Text(stringResource(Res.string.billing_free_months_detail, AppInfo.NAME), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
}

@Composable
internal fun PlanStatus.storeUnaffected(): String = stringResource(if (subscriptionStore == "google_play") Res.string.billing_web_unaffected_google else Res.string.billing_web_unaffected_apple)

/** A web subscription left unpaid still bills beside the store's plan, until it is paid or ended. */
@Composable
private fun UnpaidWebPlan(viewModel: BillingViewModel, state: BillingUiState, plan: PlanStatus, stuck: StuckSubscription) = WarningBox(stringResource(Res.string.billing_web_unpaid), plan.storeUnaffected()) {
    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        val size = if (Nadi2Theme.isDesktop) ButtonSize.SMALL else ButtonSize.DEFAULT
        Nadi2Button(stringResource(Res.string.billing_manage_web), viewModel::manageWeb, variant = ButtonVariant.SECONDARY, size = size, enabled = !state.busy)
        if (!stuck.cancelAtPeriodEnd) Nadi2Button(stringResource(Res.string.billing_cancel), viewModel::askToCancelWeb, variant = ButtonVariant.GHOST, size = size, enabled = !state.busy)
    }
}

/** A quiet box with something to know before going on. */
@Composable
internal fun BillingNote(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Nadi2Theme.colors.secondary).padding(horizontal = 14.dp, vertical = 12.dp),
    color = Nadi2Theme.colors.foreground,
    style = Nadi2Theme.type.secondary,
)

/** The whole row is one button. */
internal fun Modifier.rowButton(onClick: () -> Unit): Modifier = clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick)

/** Two ends of a line: what it is, and its amount. */
@Composable
internal fun ColumnScope.AmountLine(label: String, amount: String, strong: Boolean = false) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
    val ink = if (strong) Nadi2Theme.colors.foreground else Nadi2Theme.colors.mutedForeground
    val style = Nadi2Theme.type.secondary.copy(fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    Text(label, Modifier.weight(1f), color = ink, style = style)
    Text(amount, color = ink, style = style)
}

package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_active
import com.nadi2.client.ui.resources.billing_add_credit
import com.nadi2.client.ui.resources.billing_credit
import com.nadi2.client.ui.resources.billing_credit_footer
import com.nadi2.client.ui.resources.billing_ended
import com.nadi2.client.ui.resources.billing_ended_detail
import com.nadi2.client.ui.resources.billing_failed
import com.nadi2.client.ui.resources.billing_manage
import com.nadi2.client.ui.resources.billing_owner_only
import com.nadi2.client.ui.resources.billing_plans_title
import com.nadi2.client.ui.resources.billing_resubscribe
import com.nadi2.client.ui.resources.billing_subscription
import com.nadi2.client.ui.resources.billing_subscription_name
import com.nadi2.client.ui.resources.billing_transactions
import com.nadi2.client.ui.resources.billing_transactions_all
import com.nadi2.client.ui.resources.billing_trial
import com.nadi2.client.ui.resources.billing_unpaid
import com.nadi2.client.ui.resources.billing_unused
import com.nadi2.client.ui.resources.billing_upgrade
import com.nadi2.client.ui.resources.coming_soon_title
import com.nadi2.client.ui.resources.provider_credit_left
import com.nadi2.client.ui.resources.settings_billing
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.stringResource

/** What the server cannot do for the app yet, at the end of its row. */
@Composable
internal fun comingSoon(): SettingsTrailing = SettingsTrailing.Value(stringResource(Res.string.coming_soon_title))

@Composable
internal fun billingPageTitle(choosing: Boolean): String = stringResource(if (choosing) Res.string.billing_plans_title else Res.string.settings_billing)

/** Settings' Billing without its title. [choosing] is whether this is the page with the plans, opened over it. */
@Composable
internal fun BillingPageContent(viewModel: BillingViewModel, state: BillingUiState, soldInStore: Boolean, choosing: Boolean = state.choosing) {
    // Back from the browser: the plan may have started meanwhile.
    val window = LocalWindowInfo.current
    LaunchedEffect(state.plans.paying) { if (state.plans.paying) snapshotFlow { window.isWindowFocused }.drop(1).collect { if (it) viewModel.checkPayment() } }
    val plan = state.plan
    when {
        state.unused -> Text(stringResource(Res.string.billing_unused), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
        plan == null -> if (state.error == null) Spinner() else RetryLine(state.error.userText(), viewModel::load)
        choosing -> PlansPage(viewModel, state.plans, soldInStore)
        else -> {
            state.error?.let { RetryLine(it.userText(), viewModel::load) }
            Subscription(plan, state.canSubscribe, viewModel::openPlans)
            state.balanceUsd?.let { Credit(it) }
            val transactions = stringResource(Res.string.billing_transactions_all)
            val soon = comingSoon()
            SettingsSection(stringResource(Res.string.billing_transactions)) { row(transactions, trailing = soon) }
        }
    }
}

@Composable
private fun PlansPage(viewModel: BillingViewModel, plans: OnboardingUiState, soldInStore: Boolean) {
    val actions = remember(viewModel) {
        OnboardingActions(
            choosePlan = viewModel::choosePlan, confirmPlan = viewModel::subscribe, checkPayment = viewModel::checkPayment,
            loadPlans = viewModel::loadPlans, restore = viewModel::restorePurchases,
        )
    }
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        PlanCards(plans, actions)
        Spacer(Modifier.height(20.dp))
        PlanFooter(plans, actions, soldInStore)
    }
}

@Composable
private fun Subscription(plan: PlanStatus, canSubscribe: Boolean, onSubscribe: () -> Unit) {
    val colors = Nadi2Theme.colors
    val standing = plan.standing
    val name = stringResource(Res.string.billing_subscription_name, AppInfo.NAME)
    val status = stringResource(
        when (standing) {
            PlanStanding.ACTIVE -> Res.string.billing_active
            PlanStanding.TRIAL -> Res.string.billing_trial
            PlanStanding.PAYMENT_FAILED -> Res.string.billing_failed
            PlanStanding.ENDED -> Res.string.billing_ended
            PlanStanding.UNPAID -> Res.string.billing_unpaid
        },
    )
    val ink = if (standing == PlanStanding.PAYMENT_FAILED || standing == PlanStanding.ENDED) colors.destructive else colors.mutedForeground
    val detail = if (standing == PlanStanding.ENDED) stringResource(Res.string.billing_ended_detail) else null
    val subscribe = stringResource(if (standing == PlanStanding.ENDED) Res.string.billing_resubscribe else Res.string.billing_upgrade)
    val manage = stringResource(Res.string.billing_manage)
    val soon = comingSoon()
    val managed = plan.canManage && standing != PlanStanding.UNPAID && standing != PlanStanding.ENDED
    val desktop = Nadi2Theme.isDesktop
    val footer = if (plan.canManage) null else stringResource(Res.string.billing_owner_only)
    SettingsSection(stringResource(Res.string.billing_subscription), footer = footer) {
        if (desktop) {
            custom { SubscriptionCard(name, status, ink, detail, subscribe.takeIf { canSubscribe }, onSubscribe) }
        } else {
            row(name, subtitle = detail, trailing = SettingsTrailing.Custom { Text(status, color = ink, style = Nadi2Theme.type.secondary) })
            if (canSubscribe) row(subscribe, titleColor = colors.link, trailing = SettingsTrailing.Chevron, onClick = onSubscribe)
        }
        if (managed) row(manage, trailing = soon)
    }
}

/** A computer's subscription: its name with how it stands beside it, and the button under them. */
@Composable
private fun SubscriptionCard(name: String, status: String, statusInk: Color, detail: String?, action: String?, onAction: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxWidth().padding(Nadi2Spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Text(name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
            Text(
                status,
                Modifier.clip(RoundedCornerShape(6.dp)).background(colors.secondary).padding(horizontal = 7.dp, vertical = 1.dp),
                color = statusInk,
                style = sized(12, 18).copy(fontWeight = FontWeight.Medium),
            )
        }
        if (detail != null) Text(detail, Modifier.padding(top = 4.dp), color = colors.mutedForeground, style = Nadi2Theme.type.control)
        if (action != null) Nadi2Button(action, onAction, Modifier.padding(top = 14.dp), size = ButtonSize.SMALL)
    }
}

@Composable
private fun Credit(balanceUsd: Double) {
    val left = stringResource(Res.string.provider_credit_left, dollars(balanceUsd))
    val add = stringResource(Res.string.billing_add_credit)
    val soon = comingSoon()
    SettingsSection(stringResource(Res.string.billing_credit), footer = stringResource(Res.string.billing_credit_footer)) {
        custom {
            Text(
                left,
                Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 12.dp),
                color = Nadi2Theme.colors.foreground,
                style = (if (Nadi2Theme.isDesktop) sized(17, 24) else sized(18, 24)).copy(fontWeight = FontWeight.SemiBold),
            )
        }
        row(add, trailing = soon)
    }
}

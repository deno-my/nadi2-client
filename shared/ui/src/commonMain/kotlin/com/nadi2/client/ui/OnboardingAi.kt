package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.FormButton
import com.nadi2.client.ui.components.FormLink
import com.nadi2.client.ui.components.FormTitle
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.ModelMarks
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.ai_credit
import com.nadi2.client.ui.resources.billing_add_checkout
import com.nadi2.client.ui.resources.billing_buying
import com.nadi2.client.ui.resources.billing_add_credit
import com.nadi2.client.ui.resources.billing_add_packs_missing
import com.nadi2.client.ui.resources.billing_add_total
import com.nadi2.client.ui.resources.billing_credit_pending
import com.nadi2.client.ui.resources.bot_models_none
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.plan_failed
import com.nadi2.client.ui.resources.start_continue
import com.nadi2.client.ui.resources.start_credit_add
import com.nadi2.client.ui.resources.start_credit_balance
import com.nadi2.client.ui.resources.start_credit_detail
import com.nadi2.client.ui.resources.start_credit_never
import com.nadi2.client.ui.resources.start_credit_store
import com.nadi2.client.ui.resources.start_model_default
import com.nadi2.client.ui.resources.start_model_detail
import com.nadi2.client.ui.resources.start_model_more
import com.nadi2.client.ui.resources.start_model_title
import com.nadi2.client.ui.resources.start_ready
import com.nadi2.client.ui.resources.start_ready_credit
import com.nadi2.client.ui.resources.start_ready_detail
import com.nadi2.client.ui.resources.start_skip
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/*
 * Setting up the AI of a new workspace on credit: the main model, more credit, and that all is ready.
 */

@Composable
private fun StepDetail(text: String) =
    Text(text, Modifier.padding(top = 8.dp, bottom = 18.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)

// ---- the main model ----

/** So many models show at first, which is about what fits; the rest are a press away. */
private const val FIRST_MODELS = 5

@Composable
internal fun ColumnScope.ChooseModel(state: OnboardingUiState, actions: OnboardingActions) {
    StepTitle(stringResource(Res.string.start_model_title))
    StepDetail(stringResource(Res.string.start_model_detail))
    val models = state.models
    var all by remember { mutableStateOf(false) }
    when {
        models == null && state.error == null -> Spinner()
        models == null -> RetryLine(state.error?.userText().orEmpty(), actions.loadModels)
        models.isEmpty() -> Text(stringResource(Res.string.bot_models_none), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
        else -> {
            Column(Modifier.selectableGroup()) {
                for (model in if (all) models else models.take(FIRST_MODELS)) ModelRow(model, model == state.starter, model == state.model) { actions.chooseModel(model) }
            }
            if (!all && models.size > FIRST_MODELS) FormLink(stringResource(Res.string.start_model_more), { all = true }, Modifier.fillMaxWidth().padding(top = 8.dp), quiet = true)
            state.error?.let { ErrorLine(it.userText()) }
        }
    }
}

@Composable
private fun ModelRow(model: ModelChoice, starter: Boolean, selected: Boolean, onSelect: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.accent else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = if (desktop) 8.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(if (desktop) 32.dp else 36.dp).clip(CircleShape).background(colors.secondary), contentAlignment = Alignment.Center) {
            // Credit reaches many makers through one router, so the maker is in the model's id.
            val maker = model.id.substringBefore('/', "").takeIf { ModelMarks.ofProvider(it) != null } ?: model.provider
            AccountMark(maker, model.name, if (desktop) 16.dp else 19.dp)
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(model.name, Modifier.weight(1f, fill = false), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (starter) StatusMark(stringResource(Res.string.start_model_default), colors.mutedForeground)
            }
            Text(stringResource(Res.string.ai_credit, AppInfo.NAME), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
        if (selected) Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.foreground)
    }
}

@Composable
internal fun ColumnScope.ModelFooter(state: OnboardingUiState, actions: OnboardingActions) {
    FormButton(stringResource(Res.string.start_continue), actions.confirmModel, busy = state.busy && state.models != null, enabled = state.model != null)
    Spacer(Modifier.height(if (Nadi2Theme.isDesktop) 12.dp else 4.dp))
    FormLink(stringResource(Res.string.common_back), actions.back, Modifier.fillMaxWidth(), quiet = true)
}

// ---- credit ----

/** More credit, for sale here in the browser or the store. [page] lays out its footer and what is over it, which share the amount. */
@Composable
internal fun CreditStep(
    state: OnboardingUiState,
    actions: OnboardingActions,
    soldInStore: Boolean,
    page: @Composable (footer: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) -> Unit,
) {
    var typed by remember { mutableStateOf<Int?>(USUAL_AMOUNT) }
    var pack by remember { mutableStateOf<Int?>(null) }
    val packs = state.credit.packs.orEmpty()
    val dollars = if (!soldInStore) typed else (packs.firstOrNull { it.dollars == pack } ?: packs.firstOrNull { it.dollars == USUAL_AMOUNT } ?: packs.firstOrNull())?.dollars
    val add = { dollars?.let(actions.addCredit) ?: Unit }
    page({
        FormButton(if (soldInStore && dollars != null) stringResource(Res.string.start_credit_add, dollars) else stringResource(if (soldInStore) Res.string.billing_add_credit else Res.string.billing_add_checkout), add, busy = state.busy, enabled = dollars != null, busyLabel = stringResource(Res.string.billing_buying).takeIf { soldInStore })
        state.error?.let { ErrorLine(if (it is Nadi2Error.Unexpected && it.message.isBlank()) stringResource(Res.string.plan_failed) else it.userText()) }
        if (state.notice == PlanNotice.WAITING_FOR_APPROVAL) SmallPrint(stringResource(Res.string.billing_credit_pending), live = true)
        Spacer(Modifier.height(if (Nadi2Theme.isDesktop) 12.dp else 4.dp))
        FormLink(stringResource(Res.string.start_skip), actions.skipCredit, Modifier.fillMaxWidth(), quiet = true)
    }) {
        StepTitle(stringResource(Res.string.billing_add_credit))
        StepDetail(stringResource(Res.string.start_credit_detail, AppInfo.NAME))
        state.credit.balanceUsd?.let { CreditLeft(it) }
        when {
            !soldInStore -> {
                CreditAmounts(onChange = { typed = it }, onSubmit = add)
                Spacer(Modifier.height(Nadi2Spacing.lg))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { CreditLines(typed, state.credit.feeBps, stringResource(Res.string.billing_add_total)) }
            }
            state.credit.packs == null -> Spinner()
            packs.isEmpty() -> RetryLine(stringResource(Res.string.billing_add_packs_missing), actions.loadPacks)
            else -> {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    for (each in packs) AmountChoice("$" + each.dollars, each.dollars == dollars, Modifier.weight(1f), enabled = !state.busy) { pack = each.dollars }
                }
                // The store charges its own price, in the person's currency.
                packs.firstOrNull { it.dollars == dollars }?.let { SmallPrint(stringResource(Res.string.start_credit_store, it.price)) }
            }
        }
    }
}

/** "Balance $1.00. Credit never expires." */
@Composable
private fun CreditLeft(usd: Double) {
    val colors = Nadi2Theme.colors
    val balance = stringResource(Res.string.start_credit_balance, dollars(usd))
    val never = stringResource(Res.string.start_credit_never)
    val shape = RoundedCornerShape(12.dp)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = colors.foreground, fontWeight = FontWeight.SemiBold)) { append(balance) }
            append(" ")
            append(never)
        },
        Modifier.padding(bottom = 16.dp).fillMaxWidth().clip(shape).then(if (Nadi2Theme.isDesktop) Modifier.hairline(colors.border, shape) else Modifier.background(colors.card)).padding(horizontal = 16.dp, vertical = 14.dp),
        color = colors.mutedForeground,
        style = Nadi2Theme.type.body,
    )
}

// ---- ready ----

@Composable
internal fun ColumnScope.Ready(state: OnboardingUiState) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Box(Modifier.padding(top = if (desktop) 22.dp else 72.dp).align(Alignment.CenterHorizontally).size(56.dp).clip(CircleShape).background(colors.success.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Nadi2Icon(Nadi2Icons.Check, 26.dp, colors.success)
    }
    FormTitle(stringResource(Res.string.start_ready), Modifier.padding(top = 18.dp, bottom = 8.dp))
    Text(
        state.welcomeCreditCents?.let { stringResource(Res.string.start_ready_credit, dollars(it / 100.0), AppInfo.NAME) } ?: stringResource(Res.string.start_ready_detail, AppInfo.NAME),
        Modifier.fillMaxWidth(), color = colors.mutedForeground, style = Nadi2Theme.type.body, textAlign = TextAlign.Center,
    )
}

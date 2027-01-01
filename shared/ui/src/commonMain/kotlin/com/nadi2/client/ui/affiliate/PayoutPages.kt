package com.nadi2.client.ui.affiliate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.affiliate.AFFILIATE_CODE_CHANGE_DAYS
import com.nadi2.client.data.affiliate.AFFILIATE_CODE_LENGTH
import com.nadi2.client.data.affiliate.AffiliateOverview
import com.nadi2.client.data.affiliate.DUITNOW
import com.nadi2.client.data.affiliate.affiliateCode
import com.nadi2.client.data.affiliate.bonusCents
import com.nadi2.client.ui.BillingNote
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.SelectField
import com.nadi2.client.ui.SelectOption
import com.nadi2.client.ui.components.DialogButtons
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsSectionScope
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.day
import com.nadi2.client.ui.organization.PartsRow
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.affiliate_account_name
import com.nadi2.client.ui.resources.affiliate_account_name_hint
import com.nadi2.client.ui.resources.affiliate_account_number
import com.nadi2.client.ui.resources.affiliate_account_number_hint
import com.nadi2.client.ui.resources.affiliate_account_number_wrong
import com.nadi2.client.ui.resources.affiliate_amount
import com.nadi2.client.ui.resources.affiliate_amount_high
import com.nadi2.client.ui.resources.affiliate_amount_hint
import com.nadi2.client.ui.resources.affiliate_amount_low
import com.nadi2.client.ui.resources.affiliate_amount_wrong
import com.nadi2.client.ui.resources.affiliate_bonus
import com.nadi2.client.ui.resources.affiliate_cash_note
import com.nadi2.client.ui.resources.affiliate_cash_out
import com.nadi2.client.ui.resources.affiliate_choose_bank
import com.nadi2.client.ui.resources.affiliate_code
import com.nadi2.client.ui.resources.affiliate_code_locked
import com.nadi2.client.ui.resources.affiliate_code_rules
import com.nadi2.client.ui.resources.affiliate_code_save
import com.nadi2.client.ui.resources.affiliate_code_title
import com.nadi2.client.ui.resources.affiliate_convert_submit
import com.nadi2.client.ui.resources.affiliate_converting
import com.nadi2.client.ui.resources.affiliate_credit_note
import com.nadi2.client.ui.resources.affiliate_credit_you_get
import com.nadi2.client.ui.resources.affiliate_duitnow
import com.nadi2.client.ui.resources.affiliate_duitnow_hint
import com.nadi2.client.ui.resources.affiliate_duitnow_wrong
import com.nadi2.client.ui.resources.affiliate_gone
import com.nadi2.client.ui.resources.affiliate_search_bank
import com.nadi2.client.ui.resources.affiliate_send_to
import com.nadi2.client.ui.resources.affiliate_sending
import com.nadi2.client.ui.resources.affiliate_unconfirmed
import com.nadi2.client.ui.resources.affiliate_you_cash_out
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.home_try_again
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.stringResource

/** A phone's page to convert or cash out, its button at the bottom. */
@Composable
internal fun PayoutPage(model: AffiliateViewModel, form: PayoutForm, ui: AffiliateUiState) {
    val overview = ui.overview ?: return Text(stringResource(Res.string.affiliate_gone), Modifier.padding(Nadi2Spacing.lg), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    val state by form.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding().padding(horizontal = Nadi2Spacing.lg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            PayoutFields(form, state, overview)
        }
        Nadi2Button(submitText(form.kind, state), { form.send(overview) }, Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm, bottom = 12.dp), enabled = form.ready(overview), busy = state.sending, pill = true, height = 48.dp)
    }
}

/** The same in a computer's dialog. */
@Composable
internal fun PayoutDialog(model: AffiliateViewModel, form: PayoutForm, ui: AffiliateUiState) = DialogSurface(width = 420.dp) {
    val state by form.state.collectAsStateWithLifecycle()
    Text(stringResource(form.kind.title), Modifier.semantics { heading() }, color = Nadi2Theme.colors.foreground, style = dialogTitleStyle)
    val overview = ui.overview
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        if (overview == null) Text(stringResource(Res.string.affiliate_gone), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary) else PayoutFields(form, state, overview)
    }
    DialogButtons(submitText(form.kind, state), { overview?.let(form::send) }, { model.back() }, enabled = overview != null && form.ready(overview), busy = state.sending)
}

@Composable
private fun submitText(kind: PayoutKind, state: PayoutFormState): String = stringResource(
    when {
        state.sending -> if (kind == PayoutKind.CREDIT) Res.string.affiliate_converting else Res.string.affiliate_sending
        state.unconfirmedCents != null -> Res.string.home_try_again
        kind == PayoutKind.CREDIT -> Res.string.affiliate_convert_submit
        else -> Res.string.affiliate_cash_out
    },
)

@Composable
private fun ColumnScope.PayoutFields(form: PayoutForm, state: PayoutFormState, overview: AffiliateOverview) {
    AmountField(form, state, overview)
    if (form.kind == PayoutKind.BANK) BankFields(form, state, overview.cashOut?.banks.orEmpty())
    val cents = form.cents(overview) ?: 0
    Column {
        if (form.kind == PayoutKind.CREDIT) CreditSummary(cents, overview.credit.bonusBps) else {
            val label = stringResource(Res.string.affiliate_you_cash_out)
            SettingsSection(null, footer = stringResource(Res.string.affiliate_cash_note)) { summary(label, money(cents), strong = true) }
        }
    }
    if (state.unconfirmedCents != null && !state.sending) BillingNote(stringResource(Res.string.affiliate_unconfirmed), Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
    state.refused?.let { ErrorLine(it.affiliateText()) }
}

@Composable
private fun AmountField(form: PayoutForm, state: PayoutFormState, overview: AffiliateOverview) {
    val label = stringResource(Res.string.affiliate_amount)
    val minimum = form.minimum(overview)
    // While it is sent, or may have been, the balance can be without it already.
    val error = if (state.locked) null else when (checkAmount(form.amount.text.toString(), overview.availableCents, minimum)) {
        is AmountCheck.Takes -> null
        AmountCheck.NotAnAmount -> stringResource(Res.string.affiliate_amount_wrong)
        AmountCheck.TooLittle -> stringResource(Res.string.affiliate_amount_low, shortMoney(minimum))
        AmountCheck.TooMuch -> stringResource(Res.string.affiliate_amount_high, money(overview.availableCents))
    }
    LabelledField(label, help = stringResource(Res.string.affiliate_amount_hint, money(overview.availableCents), shortMoney(minimum)).takeUnless { state.locked }, error = error) {
        ProviderField(form.amount, label, enabled = !state.locked, failed = error != null, decimal = true, inputTransformation = InputTransformation.maxLength(16))
    }
}

@Composable
private fun BankFields(form: PayoutForm, state: PayoutFormState, banks: List<AffiliateOverview.Bank>) {
    val sendTo = stringResource(Res.string.affiliate_send_to)
    val choose = stringResource(Res.string.affiliate_choose_bank)
    val duitnow = state.bankId == DUITNOW
    LaunchedEffect(form) { snapshotFlow { form.accountNumber.text.toString() }.drop(1).collect { form.numberEdited() } }
    LabelledField(sendTo) {
        val options = banks.map { SelectOption(it.id, it.name) }
        SelectField(sendTo, if (state.bankId.isEmpty()) listOf(SelectOption("", choose)) + options else options, state.bankId, form::chooseBank, enabled = !state.locked, search = stringResource(Res.string.affiliate_search_bank))
    }
    val name = stringResource(Res.string.affiliate_account_name)
    LabelledField(name) {
        ProviderField(form.accountName, name, placeholder = stringResource(Res.string.affiliate_account_name_hint), enabled = !state.locked, inputTransformation = InputTransformation.maxLength(100))
    }
    val number = stringResource(if (duitnow) Res.string.affiliate_duitnow else Res.string.affiliate_account_number)
    LabelledField(
        number, help = if (duitnow) stringResource(Res.string.affiliate_duitnow_hint) else null,
        error = if (!state.wrongNumber) null else stringResource(if (duitnow) Res.string.affiliate_duitnow_wrong else Res.string.affiliate_account_number_wrong),
    ) {
        ProviderField(
            form.accountNumber, number, placeholder = if (duitnow) "" else stringResource(Res.string.affiliate_account_number_hint), enabled = !state.locked,
            failed = state.wrongNumber, number = !duitnow, inputTransformation = InputTransformation.maxLength(100),
        )
    }
}

@Composable
private fun CreditSummary(cents: Long, bonusBps: Int) {
    val amount = stringResource(Res.string.affiliate_amount)
    val bonus = stringResource(Res.string.affiliate_bonus, percent(bonusBps))
    val get = stringResource(Res.string.affiliate_credit_you_get)
    val added = bonusCents(cents, bonusBps)
    val green = Nadi2Theme.colors.success
    SettingsSection(null, footer = stringResource(Res.string.affiliate_credit_note)) {
        summary(amount, money(cents))
        if (bonusBps > 0) summary(bonus, "+${money(added)}", green)
        summary(get, money(cents + added), strong = true)
    }
}

private fun SettingsSectionScope.summary(label: String, value: String, ink: Color? = null, strong: Boolean = false) = custom {
    val style = Nadi2Theme.type.control.copy(fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    PartsRow(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = style)
        Text(value, color = ink ?: Nadi2Theme.colors.foreground, style = style)
    }
}

/** Another code for the link. */
@Composable
internal fun CustomizeCode(model: AffiliateViewModel, state: AffiliateUiState) = DialogSurface(width = if (Nadi2Theme.isDesktop) 400.dp else null) {
    val locked = state.overview?.codeChangeAt
    LaunchedEffect(model) { snapshotFlow { model.code.text.toString() }.drop(1).collect { model.codeEdited() } }
    Text(stringResource(Res.string.affiliate_code_title), Modifier.semantics { heading() }, color = Nadi2Theme.colors.foreground, style = dialogTitleStyle)
    val label = stringResource(Res.string.affiliate_code)
    LabelledField(
        label, Modifier.padding(top = Nadi2Spacing.md, bottom = Nadi2Spacing.lg),
        help = if (locked != null) stringResource(Res.string.affiliate_code_locked, locked.day()) else stringResource(Res.string.affiliate_code_rules, AFFILIATE_CODE_LENGTH.first, AFFILIATE_CODE_LENGTH.last, AFFILIATE_CODE_CHANGE_DAYS),
        error = state.codeProblem?.text(),
    ) {
        ProviderField(model.code, label, enabled = locked == null && !state.savingCode, failed = state.codeProblem != null, focuses = locked == null, inputTransformation = InputTransformation.maxLength(64), onSubmit = model::saveCode)
    }
    if (locked != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Nadi2Button(stringResource(Res.string.common_close), model::closeCustomize, pill = !Nadi2Theme.isDesktop) }
    else {
        val typed = model.code.text.toString()
        DialogButtons(stringResource(Res.string.affiliate_code_save), model::saveCode, model::closeCustomize, enabled = typed.isNotBlank() && affiliateCode(typed) != state.overview?.code, busy = state.savingCode)
    }
}

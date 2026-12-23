package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.auth.AccountProblem
import com.nadi2.client.data.auth.accountProblem
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.CodeField
import com.nadi2.client.ui.components.FormButton
import com.nadi2.client.ui.components.FormField
import com.nadi2.client.ui.components.FormFieldKind
import com.nadi2.client.ui.components.FormLink
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_problem_code
import com.nadi2.client.ui.resources.redeem_added
import com.nadi2.client.ui.resources.redeem_code
import com.nadi2.client.ui.resources.redeem_failed
import com.nadi2.client.ui.resources.redeem_open
import com.nadi2.client.ui.resources.redeem_submit
import com.nadi2.client.ui.resources.signin_code_new
import com.nadi2.client.ui.resources.signin_code_sent
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The longest credit code the server takes. */
private const val MAX_CREDIT_CODE = 64

/** Redeeming a credit code. An account whose address is not verified first enters the code emailed to it. */
@Composable
internal fun RedeemPage(viewModel: BillingViewModel, state: RedeemState, email: String, onDone: () -> Unit) {
    val added = state.addedCents
    when {
        added != null -> Added(added, onDone)
        state.verifying != null -> VerifyAddress(viewModel, state, email)
        else -> EnterCode(viewModel, state)
    }
}

@Composable
private fun EnterCode(viewModel: BillingViewModel, state: RedeemState) = Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
    val code = rememberTextFieldState()
    val ready = code.text.isNotBlank() && !state.busy
    val redeem = { if (ready) viewModel.redeem(code.text.toString()) }
    FormField(code, stringResource(Res.string.redeem_code), "", FormFieldKind.EMAIL, maxLength = MAX_CREDIT_CODE, onDone = redeem)
    state.error?.let { RedeemError(it) }
    Spacer(Modifier.height(if (Nadi2Theme.isDesktop) 16.dp else 20.dp))
    FormButton(stringResource(Res.string.redeem_submit), redeem, busy = state.busy, enabled = ready)
}

@Composable
private fun VerifyAddress(viewModel: BillingViewModel, state: RedeemState, email: String) = Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
    val desktop = Nadi2Theme.isDesktop
    val code = rememberTextFieldState()
    val ready = code.text.length == SignInViewModel.CODE_LENGTH && !state.busy
    val redeem = { if (code.text.length == SignInViewModel.CODE_LENGTH) viewModel.verifyAddress(code.text.toString()) }
    // A refused code has to be typed again.
    LaunchedEffect(state.error) { if (state.error != null) code.clearText() }
    Text(stringResource(Res.string.signin_code_sent, email), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    Spacer(Modifier.height(if (desktop) 14.dp else 18.dp))
    CodeField(code, onDone = redeem, centered = !desktop)
    state.error?.let { RedeemError(it) }
    Spacer(Modifier.height(if (desktop) 14.dp else 18.dp))
    val submit = stringResource(Res.string.redeem_submit)
    if (desktop) Nadi2Button(submit, redeem, size = ButtonSize.SMALL, enabled = ready, busy = state.busy) else FormButton(submit, redeem, busy = state.busy, enabled = ready)
    Spacer(Modifier.height(if (desktop) 14.dp else 4.dp))
    FormLink(stringResource(Res.string.signin_code_new), {
        code.clearText()
        viewModel.sendAddressCode()
    }, if (desktop) Modifier else Modifier.fillMaxWidth())
}

@Composable
private fun Added(cents: Int, onDone: () -> Unit) = Column(Modifier.fillMaxWidth().padding(top = if (Nadi2Theme.isDesktop) 40.dp else 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val desktop = Nadi2Theme.isDesktop
    val green = Nadi2Theme.colors.success
    Box(Modifier.size(if (desktop) 48.dp else 56.dp).clip(CircleShape).background(green.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Nadi2Icon(Nadi2Icons.Check, if (desktop) 22.dp else 26.dp, green) }
    Text(
        stringResource(Res.string.redeem_added, dollars(cents / 100.0)), Modifier.padding(top = 14.dp, bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline, textAlign = TextAlign.Center,
    )
    val open = stringResource(Res.string.redeem_open, AppInfo.NAME)
    if (desktop) Nadi2Button(open, onDone, size = ButtonSize.SMALL) else FormButton(open, onDone)
}

/** Under the field, at its start as on the web. */
@Composable
private fun RedeemError(error: Nadi2Error) = Text(
    error.redeemText(), Modifier.padding(top = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Assertive },
    color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption,
)

@Composable
private fun Nadi2Error.redeemText(): String =
    if (accountProblem(this) == AccountProblem.WRONG_CODE) stringResource(Res.string.account_problem_code) else userText().ifBlank { stringResource(Res.string.redeem_failed) }

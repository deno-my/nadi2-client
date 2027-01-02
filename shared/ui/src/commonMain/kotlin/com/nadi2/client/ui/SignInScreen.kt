package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.affiliate.AFFILIATE_CODE_LENGTH
import com.nadi2.client.data.affiliate.affiliateCode
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.organizations.MembersRefusal
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SignInProblem
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.data.auth.signInProblem
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.components.BrandLockup
import com.nadi2.client.ui.components.BrandMark
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CodeField
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.FieldGap
import com.nadi2.client.ui.components.FormButton
import com.nadi2.client.ui.components.FormField
import com.nadi2.client.ui.components.FormFieldKind
import com.nadi2.client.ui.components.FormLink
import com.nadi2.client.ui.components.FormTitle
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SkyCard
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.icons.SignInMarks
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_problem_code
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.email_check_title
import com.nadi2.client.ui.resources.error_app_not_listed
import com.nadi2.client.ui.resources.error_browser
import com.nadi2.client.ui.resources.error_could_not_connect
import com.nadi2.client.ui.resources.error_file_large
import com.nadi2.client.ui.resources.error_file_open
import com.nadi2.client.ui.resources.error_file_read
import com.nadi2.client.ui.resources.error_file_save
import com.nadi2.client.ui.resources.error_forbidden
import com.nadi2.client.ui.resources.extra_members_join_needs_owner
import com.nadi2.client.ui.resources.extra_members_join_no_room
import com.nadi2.client.ui.resources.extra_members_join_try_again
import com.nadi2.client.ui.resources.extra_members_view_only
import com.nadi2.client.ui.resources.error_microsoft
import com.nadi2.client.ui.resources.error_no_sign_in_page
import com.nadi2.client.ui.resources.error_not_found
import com.nadi2.client.ui.resources.error_plugin_gone
import com.nadi2.client.ui.resources.error_rate
import com.nadi2.client.ui.resources.error_server
import com.nadi2.client.ui.resources.error_server_address
import com.nadi2.client.ui.resources.error_session
import com.nadi2.client.ui.resources.error_sign_in_expired
import com.nadi2.client.ui.resources.error_sign_in_save
import com.nadi2.client.ui.resources.error_sign_in_start
import com.nadi2.client.ui.resources.error_sign_out_first
import com.nadi2.client.ui.resources.error_unexpected
import com.nadi2.client.ui.resources.error_unreadable
import com.nadi2.client.ui.resources.forgot_back
import com.nadi2.client.ui.resources.forgot_sent
import com.nadi2.client.ui.resources.forgot_submit
import com.nadi2.client.ui.resources.forgot_title
import com.nadi2.client.ui.resources.read_cannot_play
import com.nadi2.client.ui.resources.sharing_needed
import com.nadi2.client.ui.resources.signin_back
import com.nadi2.client.ui.resources.signin_code_new
import com.nadi2.client.ui.resources.signin_code_note
import com.nadi2.client.ui.resources.signin_code_sent
import com.nadi2.client.ui.resources.signin_continue
import com.nadi2.client.ui.resources.signin_continue_in_browser
import com.nadi2.client.ui.resources.signin_did_you_mean
import com.nadi2.client.ui.resources.signin_email
import com.nadi2.client.ui.resources.signin_email_hint
import com.nadi2.client.ui.resources.signin_error_network
import com.nadi2.client.ui.resources.signin_forgot
import com.nadi2.client.ui.resources.signin_last_used
import com.nadi2.client.ui.resources.signin_name
import com.nadi2.client.ui.resources.signin_name_hint
import com.nadi2.client.ui.resources.signin_no_account
import com.nadi2.client.ui.resources.signin_or
import com.nadi2.client.ui.resources.signin_password
import com.nadi2.client.ui.resources.signin_password_optional
import com.nadi2.client.ui.resources.signin_problem_apple
import com.nadi2.client.ui.resources.signin_problem_closed
import com.nadi2.client.ui.resources.signin_problem_email
import com.nadi2.client.ui.resources.signin_problem_name
import com.nadi2.client.ui.resources.signin_problem_not_allowed
import com.nadi2.client.ui.resources.signin_problem_not_ready
import com.nadi2.client.ui.resources.signin_problem_passkey
import com.nadi2.client.ui.resources.signin_problem_password
import com.nadi2.client.ui.resources.signin_problem_short_password
import com.nadi2.client.ui.resources.signin_problem_taken
import com.nadi2.client.ui.resources.signin_problem_wrong
import com.nadi2.client.ui.resources.signin_server_address
import com.nadi2.client.ui.resources.signin_server_change
import com.nadi2.client.ui.resources.signin_server_default
import com.nadi2.client.ui.resources.signin_server_note
import com.nadi2.client.ui.resources.signin_server_save
import com.nadi2.client.ui.resources.signin_server_this_computer
import com.nadi2.client.ui.resources.signin_sign_up
import com.nadi2.client.ui.resources.signin_submit
import com.nadi2.client.ui.resources.signin_tagline
import com.nadi2.client.ui.resources.signin_title
import com.nadi2.client.ui.resources.signin_waiting
import com.nadi2.client.ui.resources.signin_with_apple
import com.nadi2.client.ui.resources.signin_with_google
import com.nadi2.client.ui.resources.signin_with_passkey
import com.nadi2.client.ui.resources.signup_accept
import com.nadi2.client.ui.resources.signup_code
import com.nadi2.client.ui.resources.signup_code_hint
import com.nadi2.client.ui.resources.signup_code_wrong
import com.nadi2.client.ui.resources.signup_have_account
import com.nadi2.client.ui.resources.signup_privacy
import com.nadi2.client.ui.resources.signup_submit
import com.nadi2.client.ui.resources.signup_terms
import com.nadi2.client.ui.resources.signup_title_computer
import com.nadi2.client.ui.resources.signup_title_phone
import com.nadi2.client.ui.resources.verify_sent
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The pages before someone is signed in: signing in, making an account, and asking for a new
 * password. Apple, Google and an email with a password all sign in inside the app. On a phone the
 * brand sits in the sky and the form at the bottom; on a computer both are on one card.
 *
 * [browserSignInAvailable] adds "Continue in browser", which only development builds have, and
 * [canChangeServer] the note that changes the server.
 */
@Composable
fun SignInScreen(
    session: SessionManager,
    config: Nadi2Config,
    social: SocialSignIn,
    browserSignInAvailable: Boolean,
    canChangeServer: Boolean,
    preferences: LocalPreferences = remember { InMemoryLocalPreferences() },
) {
    val model = viewModel(key = "sign-in ${config.baseUrl}") { SignInViewModel(session, social, preferences) }
    val state by model.state.collectAsStateWithLifecycle()
    val desktop = Nadi2Theme.isDesktop
    val sent = state.page == SignInPage.RESET_SENT || state.page == SignInPage.VERIFY_SENT
    val title = when (state.page) {
        SignInPage.SIGN_IN -> stringResource(Res.string.signin_title, AppInfo.NAME)
        SignInPage.SIGN_UP -> if (desktop) stringResource(Res.string.signup_title_computer, AppInfo.NAME) else stringResource(Res.string.signup_title_phone)
        SignInPage.FORGOT -> stringResource(Res.string.forgot_title)
        else -> stringResource(Res.string.email_check_title)
    }
    val form: @Composable ColumnScope.() -> Unit = {
        when (state.page) {
            SignInPage.SIGN_IN -> SignInForm(model, state)
            SignInPage.SIGN_UP -> SignUpForm(model, state)
            SignInPage.FORGOT -> ForgotForm(model, state)
            SignInPage.RESET_SENT -> EmailSent(stringResource(Res.string.forgot_sent, state.sentTo), state.sentTo, model::back)
            SignInPage.CODE -> CodeForm(model, state)
            SignInPage.VERIFY_SENT -> EmailSent(stringResource(Res.string.verify_sent, state.sentTo), state.sentTo, model::back)
        }
        if (!sent) DeveloperActions(model, state, session, config, browserSignInAvailable, canChangeServer)
    }
    SystemBack(enabled = state.page != SignInPage.SIGN_IN, onBack = model::back)
    if (desktop) {
        SkyCard(400.dp) {
            BrandMark(52.dp, Modifier.align(Alignment.CenterHorizontally))
            FormTitle(title, Modifier.padding(top = 14.dp, bottom = 18.dp))
            form()
        }
    } else {
        PhoneSignIn(signUp = state.page == SignInPage.SIGN_UP, bottomSpace = if (sent) 60.dp else if (state.page == SignInPage.FORGOT || state.page == SignInPage.CODE) 100.dp else 0.dp) {
            if (sent) MailBadge()
            FormTitle(title, Modifier.padding(bottom = if (sent || state.page == SignInPage.CODE) 10.dp else if (state.page == SignInPage.SIGN_UP) 18.dp else 20.dp))
            form()
        }
    }
}

/** The sky with the brand in it and the form at the bottom. On a small screen, or over the keyboard, it scrolls. */
@Composable
private fun PhoneSignIn(signUp: Boolean, bottomSpace: Dp, form: @Composable ColumnScope.() -> Unit) {
    // Over the keyboard the page moves up to where the clouds and the sun are.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        SignInSky(Modifier.fillMaxSize(), orbEnd = 21.dp, orbTop = if (typing) (-100).dp else if (signUp) 56.dp else 70.dp, clouds = if (typing) emptyList() else if (signUp) PhoneClouds.take(2) else PhoneClouds)
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val tall = maxHeight > 700.dp
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = Nadi2Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(if (!tall) 24.dp else if (signUp) 91.dp else 113.dp))
                BrandLockup(46.dp)
                Spacer(Modifier.height(Nadi2Spacing.sm))
                Text(stringResource(Res.string.signin_tagline), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
                Spacer(Modifier.height(Nadi2Spacing.xl))
                Spacer(Modifier.weight(1f))
                form()
                Spacer(Modifier.height(if (tall) bottomSpace else 0.dp))
            }
        }
    }
}

@Composable
private fun ColumnScope.SignInForm(model: SignInViewModel, state: SignInUiState) {
    val desktop = Nadi2Theme.isDesktop
    val byCode = state.options.emailCode
    SocialButtons(model, state, gap = 10.dp, around = if (desktop) 16.dp else 14.dp, passkey = state.passkeys)
    if (state.options.password) {
        FormField(model.email, stringResource(Res.string.signin_email), stringResource(Res.string.signin_email_hint), FormFieldKind.EMAIL)
        FieldGap()
        FormField(model.password, stringResource(if (byCode) Res.string.signin_password_optional else Res.string.signin_password), stringResource(Res.string.signin_password), FormFieldKind.PASSWORD, onDone = submitting(model))
        if (desktop && state.options.passwordReset) {
            FormLink(stringResource(Res.string.signin_forgot), { model.open(SignInPage.FORGOT) }, Modifier.align(Alignment.End).padding(top = Nadi2Spacing.sm))
        }
        if (byCode) Text(
            stringResource(Res.string.signin_code_note), Modifier.fillMaxWidth().padding(top = 12.dp), color = Nadi2Theme.colors.mutedForeground,
            style = if (desktop) sized(12, 17) else sized(14, 20), textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(if (byCode) 12.dp else 14.dp))
        SubmitButton(stringResource(if (byCode) Res.string.signin_continue else Res.string.signin_submit), model, state)
    }
    FormError(state.error)
    Spacer(Modifier.height(if (desktop) 18.dp else 4.dp))
    if (!desktop && state.options.password && state.options.passwordReset) FormLink(stringResource(Res.string.signin_forgot), { model.open(SignInPage.FORGOT) })
    if (state.options.signUp) FormLink(stringResource(Res.string.signin_sign_up), { model.open(SignInPage.SIGN_UP) }, before = stringResource(Res.string.signin_no_account))
}

@Composable
private fun ColumnScope.SignUpForm(model: SignInViewModel, state: SignInUiState) {
    val desktop = Nadi2Theme.isDesktop
    SocialButtons(model, state, gap = if (desktop) 8.dp else 10.dp, around = 12.dp)
    if (state.options.password) {
        FormField(model.name, stringResource(Res.string.signin_name), stringResource(Res.string.signin_name_hint), FormFieldKind.NAME)
        FieldGap()
        FormField(model.email, stringResource(Res.string.signin_email), stringResource(Res.string.signin_email_hint), FormFieldKind.EMAIL, onFocus = { model.checkEmail(typed = !it) })
        EmailSuggestion(state.emailSuggestion, model::acceptSuggestion)
        FieldGap()
        FormField(model.password, stringResource(Res.string.signin_password), stringResource(Res.string.signin_password), FormFieldKind.NEW_PASSWORD, onDone = submitting(model).takeIf { state.options.referralCodeDays == null })
    }
    state.options.referralCodeDays?.let {
        if (state.options.password) FieldGap()
        ReferralCodeField(model.referralCode, it, onDone = submitting(model).takeIf { state.options.password })
    }
    if (state.options.password) {
        Spacer(Modifier.height(if (desktop) 16.dp else 14.dp))
        SubmitButton(stringResource(Res.string.signup_submit), model, state)
    }
    FormError(state.error)
    Spacer(Modifier.height(12.dp))
    AcceptTerms()
    Spacer(Modifier.height(if (desktop) 12.dp else 2.dp))
    FormLink(stringResource(Res.string.signin_submit), model::back, before = stringResource(Res.string.signup_have_account))
}

/** The code of who invited the person. One that cannot be right is only pointed out: it never keeps anyone from signing up. */
@Composable
private fun ReferralCodeField(state: TextFieldState, days: Int, onDone: (() -> Unit)?) {
    val desktop = Nadi2Theme.isDesktop
    // One kept from before is judged at once, and one being typed when the field is left.
    var left by remember { mutableStateOf(true) }
    val wrong = left && state.text.isNotBlank() && affiliateCode(state.text.toString()) == null
    FormField(state, stringResource(Res.string.signup_code), "", FormFieldKind.CODE, maxLength = 64, onDone = onDone, onFocus = { left = !it })
    Text(
        if (wrong) stringResource(Res.string.signup_code_wrong, AFFILIATE_CODE_LENGTH.first, AFFILIATE_CODE_LENGTH.last) else pluralStringResource(Res.plurals.signup_code_hint, days, days),
        Modifier.fillMaxWidth().padding(top = 6.dp, start = if (desktop) 0.dp else 16.dp, end = if (desktop) 0.dp else 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = if (wrong) Nadi2Theme.colors.destructive else Nadi2Theme.colors.mutedForeground,
        style = Nadi2Theme.type.caption,
    )
}

@Composable
private fun ColumnScope.ForgotForm(model: SignInViewModel, state: SignInUiState) {
    val desktop = Nadi2Theme.isDesktop
    FormField(model.email, stringResource(Res.string.signin_email), stringResource(Res.string.signin_email_hint), FormFieldKind.EMAIL, onDone = submitting(model))
    Spacer(Modifier.height(if (desktop) 16.dp else 14.dp))
    SubmitButton(stringResource(Res.string.forgot_submit), model, state)
    FormError(state.error)
    Spacer(Modifier.height(if (desktop) 18.dp else 4.dp))
    FormLink(stringResource(Res.string.forgot_back), model::back, Modifier.fillMaxWidth())
}

/** "Did you mean aina@gmail.com?" under an address with a likely typo. A press on the address takes it. */
@Composable
private fun EmailSuggestion(address: String?, onAccept: () -> Unit) {
    if (address == null) return
    val text = stringResource(Res.string.signin_did_you_mean, address)
    val at = text.indexOf(address)
    Text(
        buildAnnotatedString {
            append(text)
            if (at >= 0) addLink(LinkAnnotation.Clickable("email", TextLinkStyles(SpanStyle(fontWeight = FontWeight.Medium, textDecoration = TextDecoration.Underline))) { onAccept() }, at, at + address.length)
        },
        Modifier.fillMaxWidth().padding(top = 8.dp, start = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = Nadi2Theme.colors.warning,
        style = if (Nadi2Theme.isDesktop) sized(14, 20) else sized(15, 20),
    )
}

/** The six digits that were emailed. The last one sends them, as nothing is left to type. */
@Composable
private fun CodeForm(model: SignInViewModel, state: SignInUiState) {
    val desktop = Nadi2Theme.isDesktop
    Addressed(stringResource(Res.string.signin_code_sent, state.sentTo), state.sentTo)
    Spacer(Modifier.height(if (desktop) 16.dp else 20.dp))
    CodeField(model.code, onDone = submitting(model))
    Spacer(Modifier.height(if (desktop) 14.dp else 18.dp))
    val ready = model.code.text.length == SignInViewModel.CODE_LENGTH && (state.busy == null || state.busy == SignInWork.EMAIL)
    FormButton(stringResource(Res.string.signin_continue), submitting(model), busy = state.busy == SignInWork.EMAIL, enabled = ready)
    FormError(state.error)
    Spacer(Modifier.height(if (desktop) 14.dp else 4.dp))
    FormLink(stringResource(Res.string.signin_code_new), model::sendNewCode, Modifier.fillMaxWidth())
    if (desktop) Spacer(Modifier.height(6.dp))
    FormLink(stringResource(Res.string.signin_back), model::back, Modifier.fillMaxWidth())
}

/** An email is on its way to [address], which [text] names. */
@Composable
private fun ColumnScope.EmailSent(text: String, address: String, onBack: () -> Unit) {
    Addressed(text, address)
    Spacer(Modifier.height(if (Nadi2Theme.isDesktop) 18.dp else 20.dp))
    FormLink(stringResource(Res.string.forgot_back), onBack, Modifier.fillMaxWidth())
}

/** [text] with the [address] in it standing out. */
@Composable
private fun Addressed(text: String, address: String) {
    val desktop = Nadi2Theme.isDesktop
    val colors = Nadi2Theme.colors
    val at = text.indexOf(address)
    Text(
        buildAnnotatedString {
            append(text)
            if (address.isNotEmpty() && at >= 0) addStyle(SpanStyle(color = colors.foreground, fontWeight = FontWeight.SemiBold), at, at + address.length)
        },
        Modifier.fillMaxWidth(),
        color = colors.mutedForeground,
        style = if (desktop) sized(14, 21) else sized(17, 24),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun MailBadge() {
    val green = Nadi2Theme.colors.success
    Box(Modifier.padding(bottom = Nadi2Spacing.lg).size(56.dp).clip(CircleShape).background(green.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Nadi2Icon(Nadi2Icons.Mail, 26.dp, green)
    }
}

/** Apple, Google and a [passkey], where they can be used, and the "or" before the form. */
@Composable
private fun SocialButtons(model: SignInViewModel, state: SignInUiState, gap: Dp, around: Dp, passkey: Boolean = false) {
    if (state.providers.isEmpty() && !passkey) return
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        state.providers.forEach { provider ->
            val apple = provider == SocialProvider.APPLE
            FormButton(
                stringResource(if (apple) Res.string.signin_with_apple else Res.string.signin_with_google),
                { model.signInWith(provider) },
                primary = false,
                busy = state.busy == if (apple) SignInWork.APPLE else SignInWork.GOOGLE,
                enabled = state.busy == null || state.busy == if (apple) SignInWork.APPLE else SignInWork.GOOGLE,
                mark = if (apple) SignInMarks.Apple else SignInMarks.Google,
                tintMark = apple,
                note = stringResource(Res.string.signin_last_used).takeIf { state.lastUsed == if (apple) SignInWork.APPLE else SignInWork.GOOGLE },
            )
        }
        if (passkey) FormButton(
            stringResource(Res.string.signin_with_passkey), model::signInWithPasskey, primary = false, busy = state.busy == SignInWork.PASSKEY,
            enabled = state.busy == null || state.busy == SignInWork.PASSKEY, mark = Nadi2Icons.Fingerprint, note = stringResource(Res.string.signin_last_used).takeIf { state.lastUsed == SignInWork.PASSKEY },
        )
    }
    if (!state.options.password) return
    Row(Modifier.fillMaxWidth().padding(top = around, bottom = if (Nadi2Theme.isDesktop) 0.dp else around), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val line = Modifier.weight(1f).height(1.dp).background(Nadi2Theme.colors.input)
        Box(line)
        Text(stringResource(Res.string.signin_or), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        Box(line)
    }
}

/** Sends the form. A phone puts its keyboard away first, as it would cover what went wrong. */
@Composable
private fun submitting(model: SignInViewModel): () -> Unit {
    val focus = LocalFocusManager.current
    val desktop = Nadi2Theme.isDesktop
    return {
        if (!desktop) focus.clearFocus()
        model.submit()
    }
}

@Composable
private fun SubmitButton(label: String, model: SignInViewModel, state: SignInUiState) =
    FormButton(label, submitting(model), busy = state.busy == SignInWork.EMAIL, enabled = state.busy == null || state.busy == SignInWork.EMAIL,
        note = stringResource(Res.string.signin_last_used).takeIf { state.lastUsed == SignInWork.EMAIL && state.page == SignInPage.SIGN_IN })

@Composable
private fun AcceptTerms() {
    val terms = stringResource(Res.string.signup_terms)
    val privacy = stringResource(Res.string.signup_privacy)
    val text = stringResource(Res.string.signup_accept, terms, privacy)
    val links = TextLinkStyles(SpanStyle(color = Nadi2Theme.colors.foreground, textDecoration = TextDecoration.Underline))
    Text(
        buildAnnotatedString {
            append(text)
            for ((word, url) in listOf(terms to TERMS_URL, privacy to PRIVACY_URL)) {
                val at = text.indexOf(word)
                if (at >= 0) addLink(LinkAnnotation.Url(url, links), at, at + word.length)
            }
        },
        Modifier.fillMaxWidth(),
        color = Nadi2Theme.colors.mutedForeground,
        style = if (Nadi2Theme.isDesktop) sized(12, 17) else sized(13, 18),
        textAlign = TextAlign.Center,
    )
}

internal const val TERMS_URL = "https://nadi.bot/terms/"
internal const val PRIVACY_URL = "https://nadi.bot/privacy/"

/** Why signing in did not work, under the button that was pressed. Read out as it appears. */
@Composable
private fun FormError(error: SignInError?) {
    val text = when (error) {
        null -> return
        is SignInError.Field -> stringResource(
            when (error.problem) {
                FieldProblem.NAME -> Res.string.signin_problem_name
                FieldProblem.EMAIL -> Res.string.signin_problem_email
                FieldProblem.PASSWORD -> Res.string.signin_problem_password
                FieldProblem.SHORT_PASSWORD -> Res.string.signin_problem_short_password
            },
        )
        SignInError.PasskeyFailed -> stringResource(Res.string.signin_problem_passkey)
        SignInError.AppleFailed -> stringResource(Res.string.signin_problem_apple)
        is SignInError.Refused -> when (signInProblem(error.error)) {
            SignInProblem.WRONG_PASSWORD -> stringResource(Res.string.signin_problem_wrong)
            SignInProblem.EMAIL_TAKEN -> stringResource(Res.string.signin_problem_taken)
            SignInProblem.CLOSED -> stringResource(Res.string.signin_problem_closed)
            SignInProblem.NOT_ALLOWED -> stringResource(Res.string.signin_problem_not_allowed)
            SignInProblem.NOT_READY -> stringResource(Res.string.signin_problem_not_ready)
            SignInProblem.WRONG_CODE -> stringResource(Res.string.account_problem_code)
            null -> error.error.userText()
        }
    }
    ErrorLine(text)
}

/** What only a development build has: the browser, and another server. A server other than the usual one is always named. */
@Composable
private fun ColumnScope.DeveloperActions(model: SignInViewModel, state: SignInUiState, session: SessionManager, config: Nadi2Config, browser: Boolean, canChangeServer: Boolean) {
    var editing by remember(config) { mutableStateOf(false) }
    if (browser && state.page == SignInPage.SIGN_IN) {
        val waiting = state.busy == SignInWork.BROWSER
        if (waiting) {
            Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Text(stringResource(Res.string.signin_waiting), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
                Nadi2Button(stringResource(Res.string.common_cancel), model::cancel, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
            }
        } else {
            FormLink(stringResource(Res.string.signin_continue_in_browser), model::signInWithBrowser, Modifier.fillMaxWidth())
        }
    }
    if (editing) {
        ServerEditor(config, session, onSaved = { editing = false })
    } else if (canChangeServer || config.baseUrl != Nadi2Config.DEFAULT_BASE_URL) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) {
            ServerNote(config, enabled = state.busy == null, onChange = if (canChangeServer) ({ editing = true }) else null)
        }
    }
}

/** "Server: app.nadi2.example Change", in the faint footnote style; without Change when [onChange] is null. */
@Composable
private fun ServerNote(config: Nadi2Config, enabled: Boolean, onChange: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    val style = Nadi2Theme.type.footnote
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.signin_server_note, config.host), color = colors.faintForeground, style = style)
        if (onChange != null) Text(
            stringResource(Res.string.signin_server_change),
            Modifier.padding(start = Nadi2Spacing.xs).clickable(enabled = enabled, role = Role.Button, onClick = onChange),
            color = colors.mutedForeground,
            style = style.copy(textDecoration = TextDecoration.Underline),
        )
    }
}

@Composable
private fun ServerEditor(config: Nadi2Config, session: SessionManager, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val address = remember { TextFieldState(config.baseUrl) }
    var error by remember { mutableStateOf<Nadi2Error?>(null) }
    Spacer(Modifier.height(Nadi2Spacing.sm))
    Nadi2TextField(address, stringResource(Res.string.signin_server_address), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    error?.let { ErrorLine(it.userText()) }
    Spacer(Modifier.height(Nadi2Spacing.sm))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Nadi2Button(stringResource(Res.string.signin_server_default), { address.setTextAndPlaceCursorAtEnd(Nadi2Config.DEFAULT_BASE_URL) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Nadi2Button(stringResource(Res.string.signin_server_this_computer), { address.setTextAndPlaceCursorAtEnd(Nadi2Config.DEV_BASE_URL) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Spacer(Modifier.weight(1f))
        Nadi2Button(
            stringResource(Res.string.signin_server_save),
            {
                scope.launch {
                    when (val r = session.setServer(address.text.toString())) {
                        is Nadi2Result.Success -> onSaved()
                        is Nadi2Result.Failure -> error = r.error
                    }
                }
            },
            size = ButtonSize.SMALL,
        )
    }
}

/** The server's host name, as people say it: `app.nadi2.example`, not the full URL. */
internal val Nadi2Config.host: String
    get() = baseUrl.substringAfter("://").trimEnd('/')

/**
 * Shown for an error the person cannot act on beyond retrying, in the app's language: a lost
 * connection, an ended sign-in, no access, something gone, too many requests, or trouble on the
 * server. A refusal the server explains itself (another 4xx) and the app's own words keep their
 * text.
 */
@Composable
internal fun Nadi2Error.userText(): String = errorCopy(this)?.let { stringResource(it) } ?: message

/** Why an invitation could not be taken. What the organization pays is not the invited person's business. */
@Composable
internal fun Nadi2Error.joinText(): String = if (joinRefusal == MembersRefusal.PLAN) stringResource(Res.string.extra_members_join_no_room) else userText()

/** The organization takes the person neither now nor by asking again, but for [MembersRefusal.JOIN_TRY_AGAIN]; null for any other failure. */
internal val Nadi2Error.joinRefusal: String?
    get() = (this as? Nadi2Error.Http)?.code?.takeIf { it == MembersRefusal.JOIN_NEEDS_OWNER || it == MembersRefusal.JOIN_TRY_AGAIN || it == MembersRefusal.PLAN }

/** The words of [userText] for [error], or null when its own message says it best. */
fun errorCopy(error: Nadi2Error): StringResource? = when (error) {
    is Nadi2Error.Network -> Res.string.signin_error_network
    is Nadi2Error.Unauthorized -> Res.string.error_session
    is Nadi2Error.Http -> when {
        error.code == AiConsent.CODE -> Res.string.sharing_needed
        error.code == MembersRefusal.VIEW_ONLY -> Res.string.extra_members_view_only
        error.code == MembersRefusal.JOIN_NEEDS_OWNER -> Res.string.extra_members_join_needs_owner
        error.code == MembersRefusal.JOIN_TRY_AGAIN -> Res.string.extra_members_join_try_again
        error.status == 401 -> Res.string.error_session
        error.status == 403 -> Res.string.error_forbidden
        error.status == 404 -> Res.string.error_not_found
        error.status == 429 -> Res.string.error_rate
        error.status >= 500 -> Res.string.error_server
        error.message.isBlank() -> Res.string.error_unexpected
        else -> null
    }
    is Nadi2Error.Unexpected -> if (error.message.isBlank()) Res.string.error_unexpected else OWN_MESSAGES[error.message]
}

/** The app's own reasons, by their English. */
private val OWN_MESSAGES: Map<String, StringResource> by lazy {
    mapOf(
        AppMessages.NOT_REACHED to Res.string.signin_error_network,
        AppMessages.NOT_SIGNED_IN to Res.string.error_session,
        AppMessages.UNREADABLE_ANSWER to Res.string.error_unreadable,
        AppMessages.FILE_CANNOT_OPEN to Res.string.error_file_open,
        AppMessages.FILE_TOO_LARGE to Res.string.error_file_large,
        AppMessages.FILE_UNREADABLE to Res.string.error_file_read,
        AppMessages.FILE_NOT_SAVED to Res.string.error_file_save,
        AppMessages.APP_NOT_LISTED to Res.string.error_app_not_listed,
        AppMessages.PLUGIN_GONE to Res.string.error_plugin_gone,
        AppMessages.NO_SIGN_IN_PAGE to Res.string.error_no_sign_in_page,
        AppMessages.MICROSOFT_UNFINISHED to Res.string.error_microsoft,
        AppMessages.BROWSER_NOT_OPENED to Res.string.error_browser,
        AppMessages.COULD_NOT_CONNECT to Res.string.error_could_not_connect,
        AppMessages.SIGN_IN_NOT_STARTED to Res.string.error_sign_in_start,
        AppMessages.SIGN_OUT_FIRST to Res.string.error_sign_out_first,
        AppMessages.SERVER_ADDRESS to Res.string.error_server_address,
        AppMessages.SIGN_IN_NOT_SAVED to Res.string.error_sign_in_save,
        AppMessages.SIGN_IN_EXPIRED to Res.string.error_sign_in_expired,
        AppMessages.VOICE_CANNOT_PLAY to Res.string.read_cannot_play,
    )
}

/** [text] in the app's language when the app says it itself, and the server's words as they are. */
@Composable
internal fun said(text: String): String = OWN_MESSAGES[text]?.let { stringResource(it) } ?: text

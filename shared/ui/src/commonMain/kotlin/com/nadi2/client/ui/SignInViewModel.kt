package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.core.suggestEmailCorrection
import com.nadi2.client.data.affiliate.SignUpCode
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SignInOptions
import com.nadi2.client.data.auth.SignInStep
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The pages before someone is signed in. */
enum class SignInPage {
    SIGN_IN, SIGN_UP, FORGOT,

    /** A link to set a new password was asked for. */
    RESET_SENT,

    /** A code to sign in with was emailed. */
    CODE,

    /** The account's address must be verified with an emailed link before it signs in. */
    VERIFY_SENT,
}

enum class FieldProblem { NAME, EMAIL, PASSWORD, SHORT_PASSWORD }

/** What the app is busy with; every other way in waits. */
enum class SignInWork { EMAIL, APPLE, GOOGLE, PASSKEY, BROWSER }

sealed interface SignInError {
    data class Field(val problem: FieldProblem) : SignInError
    data class Refused(val error: Nadi2Error) : SignInError

    /** Apple's own sheet failed before the server was asked. Its words are for developers, so the screen says it in its own. */
    data object AppleFailed : SignInError

    /** The system's passkey sheet failed, or the server did not take what it gave. */
    data object PasskeyFailed : SignInError
}

@Immutable
data class SignInUiState(
    val page: SignInPage = SignInPage.SIGN_IN,
    val options: SignInOptions = SignInOptions(),
    /** Apple and Google, where both this device and the server have them. */
    val providers: List<SocialProvider> = emptyList(),
    /** This app can use the server's passkeys. */
    val passkeys: Boolean = false,
    val busy: SignInWork? = null,
    val error: SignInError? = null,
    /** The address an email went to. */
    val sentTo: String = "",
    /** What was probably meant by the address typed for a new account. */
    val emailSuggestion: String? = null,
    /** The way in that worked last on this device. */
    val lastUsed: SignInWork? = null,
)

/** Signing in, making an account and asking for a new password. The session itself tells the app once someone is in. */
class SignInViewModel(
    private val session: SessionManager,
    private val social: SocialSignIn,
    /** Keeps the way in that worked last, by its name. */
    private val preferences: LocalPreferences = InMemoryLocalPreferences(),
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(
        SignInUiState(providers = providersIn(SignInOptions()), lastUsed = preferences.string(LAST_WAY_IN)?.let { last -> SignInWork.entries.firstOrNull { it.name == last } }),
    )

    val state: StateFlow<SignInUiState> = mutableState.asStateFlow()

    val name = TextFieldState()
    val email = TextFieldState()
    val password = TextFieldState()
    val code = TextFieldState()

    private val keptCode = SignUpCode(preferences)

    /** The code of who invited the person, for a new account. One typed before is not shown, as this may be someone else. */
    val referralCode = TextFieldState()

    private var work: Job? = null

    /** The address the person was asked about once, and may mean after all. */
    private var warnedEmail: String? = null

    init {
        keptCode.clearUnclaimed()
        loadOptions()
    }

    /** Asks the server for its ways in. It is asked again after the server was changed. */
    fun loadOptions() {
        scope.launch {
            (session.signInOptions() as? Nadi2Result.Success)?.value?.let { options ->
                mutableState.update { it.copy(options = options, providers = providersIn(options), passkeys = options.passkeys && social.passkeys != null) }
                // Some servers say it only beside the rest.
                if (options.referralCodeDays == null) session.referralCodeDays()?.let { days -> mutableState.update { it.copy(options = it.options.copy(referralCodeDays = days)) } }
            }
        }
    }

    private fun providersIn(options: SignInOptions) = SocialProvider.entries.filter { it in options.providers && it in social.providers }

    fun open(page: SignInPage) {
        if (state.value.busy != null) return
        if (page != SignInPage.SIGN_IN && page != SignInPage.SIGN_UP) password.clearText()
        mutableState.update { it.copy(page = page, error = null, emailSuggestion = null) }
    }

    /** A new account gets the code once it exists, however it is made. The form asks for it, so only what it holds is kept. */
    private fun keepReferralCode(kind: SignInWork) {
        if (state.value.page != SignInPage.SIGN_UP) return
        state.value.options.referralCodeDays?.let { days -> keptCode.keep(referralCode.text.toString(), days, email.text.toString().takeIf { kind == SignInWork.EMAIL }) }
    }

    /** A new account's address was typed, or is being typed again: a likely typo is asked about, as an account made with one cannot be reached. */
    fun checkEmail(typed: Boolean) {
        val suggestion = if (typed && state.value.page == SignInPage.SIGN_UP) suggestEmailCorrection(email.text.toString()) else null
        mutableState.update { it.copy(emailSuggestion = suggestion) }
    }

    fun acceptSuggestion() {
        email.setTextAndPlaceCursorAtEnd(state.value.emailSuggestion ?: return)
        mutableState.update { it.copy(emailSuggestion = null) }
    }

    fun back() = open(SignInPage.SIGN_IN)

    /** The page's own button. */
    fun submit() {
        val page = state.value.page
        val email = email.text.trim().toString()
        val password = password.text.toString()
        val problem = when {
            page == SignInPage.SIGN_UP && name.text.isBlank() -> FieldProblem.NAME
            '@' !in email -> FieldProblem.EMAIL
            page == SignInPage.CODE -> null
            page == SignInPage.SIGN_IN && password.isEmpty() && !state.value.options.emailCode -> FieldProblem.PASSWORD
            page == SignInPage.SIGN_UP && password.length < MIN_PASSWORD -> FieldProblem.SHORT_PASSWORD
            else -> null
        }
        if (problem != null) {
            mutableState.update { it.copy(error = SignInError.Field(problem)) }
            return
        }
        val suggestion = if (page == SignInPage.SIGN_UP) suggestEmailCorrection(email) else null
        if (suggestion != null && warnedEmail != email) {
            warnedEmail = email
            mutableState.update { it.copy(emailSuggestion = suggestion, error = null) }
            return
        }
        when (page) {
            SignInPage.SIGN_IN -> if (password.isEmpty()) sendCode(email) else run(SignInWork.EMAIL, email) { session.signIn(email, password) }
            SignInPage.CODE -> if (code.text.length == CODE_LENGTH) run(SignInWork.EMAIL, state.value.sentTo) { session.signInWithCode(state.value.sentTo, code.text.toString()) }
            SignInPage.SIGN_UP -> run(SignInWork.EMAIL, email) { session.signUp(name.text.toString(), email, password) }
            SignInPage.FORGOT -> launch(SignInWork.EMAIL) {
                when (val sent = session.requestPasswordReset(email, state.value.options.resetUrl)) {
                    is Nadi2Result.Success -> mutableState.update { it.copy(page = SignInPage.RESET_SENT, sentTo = email) }
                    is Nadi2Result.Failure -> fail(sent.error)
                }
            }
            SignInPage.RESET_SENT, SignInPage.VERIFY_SENT -> Unit
        }
    }

    /** Emails a new code to the address the last one went to. */
    fun sendNewCode() = sendCode(state.value.sentTo)

    private fun sendCode(email: String) = launch(SignInWork.EMAIL) {
        when (val sent = session.sendSignInCode(email)) {
            is Nadi2Result.Success -> {
                code.clearText()
                mutableState.update { it.copy(page = SignInPage.CODE, sentTo = email) }
            }
            is Nadi2Result.Failure -> fail(sent.error)
        }
    }

    fun signInWithPasskey() {
        val passkeys = social.passkeys ?: return
        launch(SignInWork.PASSKEY) {
            when (val answer = session.signInWithPasskey(passkeys)) {
                null -> Unit
                is Nadi2Result.Failure -> {
                    // Which passkey was refused, and why, is for developers.
                    val known = answer.error is Nadi2Error.Network || (answer.error as? Nadi2Error.Http)?.status.let { it == 429 || (it ?: 0) >= 500 }
                    if (known) fail(answer.error) else mutableState.update { it.copy(error = SignInError.PasskeyFailed) }
                }
                is Nadi2Result.Success -> preferences.setString(LAST_WAY_IN, SignInWork.PASSKEY.name)
            }
        }
    }

    fun signInWith(provider: SocialProvider) = run(if (provider == SocialProvider.APPLE) SignInWork.APPLE else SignInWork.GOOGLE, "") {
        when (val credential = social.credential(provider, state.value.options)) {
            is Nadi2Result.Failure if provider == SocialProvider.APPLE -> {
                mutableState.update { it.copy(error = SignInError.AppleFailed) }
                null
            }
            is Nadi2Result.Failure -> credential
            is Nadi2Result.Success -> credential.value?.let { session.signInWith(it) }
        }
    }

    /** Signs in on the website. Only development builds offer it. */
    fun signInWithBrowser() = run(SignInWork.BROWSER, "") { session.signInWithBrowser().map { SignInStep.SIGNED_IN } }

    /** Stops waiting, such as for a browser that was closed. */
    fun cancel() {
        work?.cancel()
        keptCode.clearUnclaimed()
        mutableState.update { it.copy(busy = null) }
    }

    /** [ask] answers null when the person changed their mind. */
    private fun run(kind: SignInWork, email: String, ask: suspend () -> Nadi2Result<SignInStep>?) = launch(kind) {
        val answer = ask()
        if (answer !is Nadi2Result.Success) keptCode.clearUnclaimed()
        when (answer) {
            null -> Unit
            is Nadi2Result.Failure -> fail(answer.error)
            is Nadi2Result.Success -> {
                password.clearText()
                if (answer.value == SignInStep.VERIFY_EMAIL) mutableState.update { it.copy(page = SignInPage.VERIFY_SENT, sentTo = email) }
                else if (kind != SignInWork.BROWSER) preferences.setString(LAST_WAY_IN, kind.name)
            }
        }
    }

    private fun launch(kind: SignInWork, block: suspend () -> Unit) {
        if (state.value.busy != null) return
        keepReferralCode(kind)
        mutableState.update { it.copy(busy = kind, error = null) }
        work = scope.launch {
            block()
            mutableState.update { it.copy(busy = null) }
        }
    }

    private fun fail(error: Nadi2Error) = mutableState.update { it.copy(error = SignInError.Refused(error)) }

    internal companion object {
        /** The server's own rule for a new password. */
        const val MIN_PASSWORD = 8

        /** The digits of an emailed code. */
        const val CODE_LENGTH = 6

        /** The preference that names the way in that worked last. */
        const val LAST_WAY_IN = "signin.last"
    }
}

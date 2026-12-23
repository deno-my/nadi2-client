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

    /** The account's address must be verified with an emailed link before it signs in. */
    VERIFY_SENT,
}

enum class FieldProblem { NAME, EMAIL, PASSWORD, SHORT_PASSWORD }

/** What the app is busy with; every other way in waits. */
enum class SignInWork { EMAIL, APPLE, GOOGLE, BROWSER }

sealed interface SignInError {
    data class Field(val problem: FieldProblem) : SignInError
    data class Refused(val error: Nadi2Error) : SignInError

    /** Apple's own sheet failed before the server was asked. Its words are for developers, so the screen says it in its own. */
    data object AppleFailed : SignInError
}

@Immutable
data class SignInUiState(
    val page: SignInPage = SignInPage.SIGN_IN,
    val options: SignInOptions = SignInOptions(),
    /** Apple and Google, where both this device and the server have them. */
    val providers: List<SocialProvider> = emptyList(),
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

    private var work: Job? = null

    /** The address the person was asked about once, and may mean after all. */
    private var warnedEmail: String? = null

    init {
        loadOptions()
    }

    /** Asks the server for its ways in. It is asked again after the server was changed. */
    fun loadOptions() {
        scope.launch {
            (session.signInOptions() as? Nadi2Result.Success)?.value?.let { options ->
                mutableState.update { it.copy(options = options, providers = providersIn(options)) }
            }
        }
    }

    private fun providersIn(options: SignInOptions) = SocialProvider.entries.filter { it in options.providers && it in social.providers }

    fun open(page: SignInPage) {
        if (state.value.busy != null) return
        if (page != SignInPage.SIGN_IN && page != SignInPage.SIGN_UP) password.clearText()
        mutableState.update { it.copy(page = page, error = null, emailSuggestion = null) }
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
            page == SignInPage.SIGN_IN && password.isEmpty() -> FieldProblem.PASSWORD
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
            SignInPage.SIGN_IN -> run(SignInWork.EMAIL, email) { session.signIn(email, password) }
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
        mutableState.update { it.copy(busy = null) }
    }

    /** [ask] answers null when the person changed their mind. */
    private fun run(kind: SignInWork, email: String, ask: suspend () -> Nadi2Result<SignInStep>?) = launch(kind) {
        when (val answer = ask()) {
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

        /** The preference that names the way in that worked last. */
        const val LAST_WAY_IN = "signin.last"
    }
}

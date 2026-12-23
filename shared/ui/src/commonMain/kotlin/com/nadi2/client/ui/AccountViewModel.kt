package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.AccountAccessApi
import com.nadi2.client.data.auth.AccountSecurity
import com.nadi2.client.data.auth.AccountSettingsApi
import com.nadi2.client.data.auth.DeletionProof
import com.nadi2.client.data.auth.Passkey
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SubscriptionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What is open on the account's page. One thing at a time. */
sealed interface AccountStep {
    data object Name : AccountStep
    data object Password : AccountStep
    data class RenamePasskey(val passkey: Passkey) : AccountStep
    data class RemovePasskey(val passkey: Passkey) : AccountStep
    data object Delete : AccountStep
}

/** Why a step did not go through. */
sealed interface AccountIssue {
    data object ShortPassword : AccountIssue
    data object PasswordsDiffer : AccountIssue
    data class Refused(val error: Nadi2Error) : AccountIssue
}

@Immutable
data class AccountUiState(
    /** Null until it is read, and on a server whose account cannot be changed here. */
    val security: AccountSecurity? = null,
    val passkeys: List<Passkey> = emptyList(),
    /** Google can be linked on this device, with this server. */
    val canLinkGoogle: Boolean = false,
    val loadError: Nadi2Error? = null,
    val step: AccountStep? = null,
    val busy: Boolean = false,
    val issue: AccountIssue? = null,
    /** Waiting for Google's page, which may never answer. */
    val linking: Boolean = false,
    val linkIssue: AccountIssue? = null,
    /** The store that goes on billing once the account is deleted. */
    val store: SubscriptionStore? = null,
    /** The code that deletes the account was emailed. */
    val codeSent: Boolean = false,
    /** The password was just changed. */
    val passwordChanged: Boolean = false,
)

/** The signed-in person's account in Settings: its name, how it signs in, and deleting it. */
class AccountViewModel(
    private val api: AccountSettingsApi,
    /** Whether this server and this device can sign in with Google. */
    private val googleAvailable: suspend () -> Boolean,
    /** Asks on Google's own page; null when the person changed their mind. */
    private val askGoogle: suspend () -> Nadi2Result<SocialCredential.Google?>,
    private val onNameChanged: () -> Unit,
    /** Takes the token that replaces this session's. */
    private val onPasswordChanged: suspend (token: String) -> Unit,
    private val onDeleted: suspend () -> Unit,
    passwordChanged: Boolean = false,
    access: AccountAccessApi? = null,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(AccountUiState(passwordChanged = passwordChanged))

    val state: StateFlow<AccountUiState> = mutableState.asStateFlow()

    /** What else has access to the account; null where there is nothing to read it from. */
    val access: AccessViewModel? = access?.let { AccessViewModel(it, scope) }

    private var link: Job? = null

    /** Reads how the account signs in, again each time its page opens. */
    fun load() {
        access?.load()
        scope.launch {
            when (val security = api.security()) {
                // A server without these routes has nothing to show here.
                is Nadi2Result.Failure -> mutableState.update { it.copy(loadError = security.error.takeIf { error -> (error as? Nadi2Error.Http)?.status != 404 }) }
                is Nadi2Result.Success -> {
                    val passkeys = if (security.value.passkeys) api.passkeys() else Nadi2Result.Success(emptyList())
                    val google = security.value.googleLinked || googleAvailable()
                    mutableState.update {
                        it.copy(
                            security = security.value, passkeys = passkeys.getOrNull() ?: it.passkeys, canLinkGoogle = google,
                            loadError = (passkeys as? Nadi2Result.Failure)?.error,
                        )
                    }
                }
            }
        }
    }

    fun open(step: AccountStep) {
        if (state.value.busy) return
        if (step != AccountStep.Delete) return mutableState.update { it.copy(step = step, issue = null, passwordChanged = false) }
        // Whether a store goes on billing is said before anything is asked.
        work {
            val store = api.storeSubscription().getOrNull()
            mutableState.update { it.copy(step = step, store = store, codeSent = false) }
            null
        }
    }

    /** Closes what is open. False when nothing is, or while it is at work. */
    fun close(): Boolean {
        val now = state.value
        if (now.step == null) return false
        if (!now.busy) mutableState.update { it.copy(step = null, issue = null) }
        return true
    }

    /** The page closes: a question left open does not wait for the next time. */
    fun leave() {
        access?.close()
        mutableState.update { if (it.busy) it else it.copy(step = null, issue = null, linkIssue = null, passwordChanged = false) }
    }

    fun rename(name: String) = work {
        api.rename(name.trim()).then {
            onNameChanged()
            done()
        }
    }

    fun changePassword(current: String, new: String, again: String) {
        val issue = when {
            new.length < SignInViewModel.MIN_PASSWORD -> AccountIssue.ShortPassword
            new != again -> AccountIssue.PasswordsDiffer
            else -> null
        }
        if (issue != null) return mutableState.update { it.copy(issue = issue) }
        work { api.changePassword(current, new).then { onPasswordChanged(it) } }
    }

    fun renamePasskey(passkey: Passkey, name: String) = work {
        api.renamePasskey(passkey.id, name.trim()).then {
            mutableState.update { s -> s.copy(passkeys = s.passkeys.map { if (it.id == passkey.id) it.copy(name = name.trim()) else it }) }
            done()
        }
    }

    fun removePasskey(passkey: Passkey) = work {
        api.removePasskey(passkey.id).then {
            mutableState.update { s -> s.copy(passkeys = s.passkeys.filter { it.id != passkey.id }) }
            done()
        }
    }

    /** Opens Google's page. Pressed again it starts over, as a closed browser page never answers. */
    fun linkGoogle() {
        link?.cancel()
        mutableState.update { it.copy(linking = true, linkIssue = null) }
        link = scope.launch {
            val refused = when (val credential = askGoogle()) {
                is Nadi2Result.Failure -> credential.error
                is Nadi2Result.Success -> credential.value?.let { (api.linkGoogle(it) as? Nadi2Result.Failure)?.error }
            }
            mutableState.update { it.copy(linking = false, linkIssue = refused?.let(AccountIssue::Refused)) }
            if (refused == null) load()
        }
    }

    fun sendDeletionCode() = work {
        api.sendDeletionCode().then { mutableState.update { it.copy(codeSent = true) } }
    }

    fun delete(proof: DeletionProof) = work { api.delete(proof).then { onDeleted() } }

    private fun done() = mutableState.update { it.copy(step = null) }

    private suspend fun <T> Nadi2Result<T>.then(next: suspend (T) -> Unit): Nadi2Error? = when (this) {
        is Nadi2Result.Failure -> error
        is Nadi2Result.Success -> {
            next(value)
            null
        }
    }

    /** One change at a time. [block] answers why it was refused. */
    private fun work(block: suspend () -> Nadi2Error?) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, issue = null) }
        scope.launch {
            val refused = block()
            mutableState.update { it.copy(busy = false, issue = refused?.let(AccountIssue::Refused)) }
        }
    }
}

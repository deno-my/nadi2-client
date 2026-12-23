package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.AccountAccessApi
import com.nadi2.client.data.auth.AccountDataApi
import com.nadi2.client.data.auth.AccountSecurity
import com.nadi2.client.data.auth.AccountSettingsApi
import com.nadi2.client.data.auth.DeletionProof
import com.nadi2.client.data.auth.DevicePasskeys
import com.nadi2.client.data.auth.IdentityProof
import com.nadi2.client.data.auth.Passkey
import com.nadi2.client.data.auth.SignedInAgain
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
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

    /** The page of who gets the person's content. */
    data object Sharing : AccountStep
}

/** Why a step did not go through. */
sealed interface AccountIssue {
    data object ShortPassword : AccountIssue
    data object PasswordsDiffer : AccountIssue

    /** Apple's own sheet, or the system's for passkeys, failed before the server was asked. Its words are for developers. */
    data object AppleFailed : AccountIssue
    data object PasskeyFailed : AccountIssue
    data class Refused(val error: Nadi2Error) : AccountIssue
}

@Immutable
data class AccountUiState(
    /** Null until it is read, and on a server whose account cannot be changed here. */
    val security: AccountSecurity? = null,
    val passkeys: List<Passkey> = emptyList(),
    /** What can be linked on this device, with this server. */
    val linkable: Set<SocialProvider> = emptySet(),
    /** This app can add a passkey. */
    val canAddPasskey: Boolean = false,
    val addingPasskey: Boolean = false,
    val passkeyIssue: AccountIssue? = null,
    val loadError: Nadi2Error? = null,
    val step: AccountStep? = null,
    val busy: Boolean = false,
    val issue: AccountIssue? = null,
    /** The one whose page or sheet is waited for, which may never answer. */
    val linking: SocialProvider? = null,
    /** The one [linkIssue] is about. */
    val linked: SocialProvider? = null,
    val linkIssue: AccountIssue? = null,
    /** The store that goes on billing once the account is deleted. */
    val store: SubscriptionStore? = null,
    /** The code that deletes the account was emailed. */
    val codeSent: Boolean = false,
    /** Waiting for the person to sign in again in the browser, and that they did. */
    val signingInAgain: Boolean = false,
    val signedInAgain: Boolean = false,
    /** The password was just changed. */
    val passwordChanged: Boolean = false,
) {
    /** Worth suggesting on the home: a passkey for a new account that has none. */
    val offersPasskey: Boolean get() = canAddPasskey && security?.offerPasskey == true && passkeys.isEmpty()
}

/** The signed-in person's account in Settings: its name, how it signs in, and deleting it. */
class AccountViewModel(
    private val api: AccountSettingsApi,
    /** What both this server and this device can sign in with. */
    private val linkable: suspend () -> Set<SocialProvider>,
    /** Asks on the provider's own page or sheet; null when the person changed their mind. */
    private val ask: suspend (SocialProvider) -> Nadi2Result<SocialCredential?>,
    private val onNameChanged: () -> Unit,
    /** Takes the token that replaces this session's. */
    private val onPasswordChanged: suspend (token: String) -> Unit,
    private val onDeleted: suspend () -> Unit,
    passwordChanged: Boolean = false,
    access: AccountAccessApi? = null,
    /** The system's passkeys, where this app may use the server's. */
    private val devicePasskeys: DevicePasskeys? = null,
    /** Its keys and data; null where there is nothing to read them from. */
    private val dataApi: AccountDataApi? = null,
    /** Has the person sign in again in the browser; null when they changed their mind. */
    private val askToSignIn: suspend () -> Nadi2Result<SignedInAgain?> = { Nadi2Result.Success(null) },
    openUrl: (String) -> Unit = {},
    webUrl: String = "",
    /** Who gets the person's content; null on a server that does not say. */
    sharing: ((CoroutineScope) -> AiSharingViewModel)? = null,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(AccountUiState(passwordChanged = passwordChanged))

    val state: StateFlow<AccountUiState> = mutableState.asStateFlow()

    /** What else has access to the account; null where there is nothing to read it from. */
    val access: AccessViewModel? = access?.let { AccessViewModel(it, scope) }

    val data: AccountDataViewModel? = dataApi?.let { AccountDataViewModel(it, askToSignIn, openUrl, scope, webUrl) }

    val sharing: AiSharingViewModel? = sharing?.invoke(scope)

    private var link: Job? = null
    private var again: Job? = null

    /** Reads how the account signs in, again each time its page opens. */
    fun load() {
        access?.load()
        data?.load()
        sharing?.load()
        scope.launch {
            when (val security = api.security()) {
                // A server without these routes has nothing to show here.
                is Nadi2Result.Failure -> mutableState.update { it.copy(loadError = security.error.takeIf { error -> (error as? Nadi2Error.Http)?.status != 404 }) }
                is Nadi2Result.Success -> {
                    val passkeys = if (security.value.passkeys) api.passkeys() else Nadi2Result.Success(emptyList())
                    val linkable = linkable()
                    mutableState.update {
                        it.copy(
                            security = security.value, passkeys = passkeys.getOrNull() ?: it.passkeys, linkable = linkable, canAddPasskey = security.value.addPasskeys && devicePasskeys != null,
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
            mutableState.update { it.copy(step = step, store = store, codeSent = false, signedInAgain = false) }
            null
        }
    }

    /** Closes what is open. False when nothing is, or while it is at work. */
    fun close(): Boolean {
        val now = state.value
        if (now.step == null) return false
        if (!now.busy) {
            again?.cancel()
            mutableState.update { it.copy(step = null, issue = null, signingInAgain = false) }
        }
        return true
    }

    /** The page closes: a question left open does not wait for the next time. */
    fun leave() {
        access?.close()
        data?.leave()
        again?.cancel()
        mutableState.update { if (it.busy) it else it.copy(step = null, issue = null, linkIssue = null, passkeyIssue = null, passwordChanged = false, signingInAgain = false) }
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

    /** Makes a passkey in the system's own sheet. */
    fun addPasskey() {
        val device = devicePasskeys ?: return
        if (state.value.addingPasskey) return
        mutableState.update { it.copy(addingPasskey = true, passkeyIssue = null) }
        scope.launch {
            val issue = when (val challenge = api.passkeyChallenge()) {
                is Nadi2Result.Failure -> AccountIssue.Refused(challenge.error)
                is Nadi2Result.Success -> when (val made = device.create(challenge.value.options)) {
                    is Nadi2Result.Failure -> AccountIssue.PasskeyFailed
                    is Nadi2Result.Success -> made.value?.let { answer ->
                        when (val added = api.addPasskey(challenge.value.ceremony, answer)) {
                            is Nadi2Result.Failure -> AccountIssue.Refused(added.error)
                            is Nadi2Result.Success -> null.also { mutableState.update { it.copy(passkeys = it.passkeys + added.value) } }
                        }
                    }
                }
            }
            mutableState.update { it.copy(addingPasskey = false, passkeyIssue = issue) }
        }
    }

    /** Opens the provider's page or sheet. Pressed again it starts over, as a closed browser page never answers. */
    fun link(provider: SocialProvider) {
        link?.cancel()
        mutableState.update { it.copy(linking = provider, linked = provider, linkIssue = null) }
        link = scope.launch {
            val issue = when (val credential = ask(provider)) {
                is Nadi2Result.Failure -> if (provider == SocialProvider.APPLE) AccountIssue.AppleFailed else AccountIssue.Refused(credential.error)
                is Nadi2Result.Success -> credential.value?.let { (api.link(it) as? Nadi2Result.Failure)?.error }?.let(AccountIssue::Refused)
            }
            mutableState.update { it.copy(linking = null, linkIssue = issue) }
            if (issue == null) load()
        }
    }

    /** Proves who is there with the organization's sign-in, to delete the account. Pressed again it starts over. */
    fun signInAgain() {
        val data = dataApi ?: return
        again?.cancel()
        mutableState.update { it.copy(signingInAgain = true, issue = null) }
        again = scope.launch {
            val signedIn = askToSignIn()
            val answer = when (signedIn) {
                is Nadi2Result.Failure -> signedIn
                is Nadi2Result.Success -> signedIn.value?.let { data.confirm(IdentityProof.Browser(it)) }
            }
            mutableState.update { it.copy(signingInAgain = false, signedInAgain = answer is Nadi2Result.Success, issue = (answer as? Nadi2Result.Failure)?.let { refused -> AccountIssue.Refused(refused.error) }) }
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

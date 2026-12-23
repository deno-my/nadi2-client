package com.nadi2.client.ui

import com.nadi2.client.api.UploadBody
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AccountDataApi
import com.nadi2.client.data.auth.ApiKey
import com.nadi2.client.data.auth.IdentityProof
import com.nadi2.client.data.auth.SignedInAgain
import com.nadi2.client.data.auth.asksWhoIsThere
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What is asked over the keys and the data. */
sealed interface DataStep {
    data object NewKey : DataStep

    /** The whole key, kept out of [toString] as it is shown only here. */
    class KeyMade(val name: String, val key: String) : DataStep
    data class RemoveKey(val key: ApiKey) : DataStep

    /** The server asked who is there, and goes on once it knows. */
    data object ConfirmIdentity : DataStep
}

enum class DataWork { EXPORT, IMPORT }

data class AccountDataState(
    /** Null until they are read, and on a server that has none of this. */
    val keys: List<ApiKey>? = null,
    val step: DataStep? = null,
    val busy: Boolean = false,
    val issue: Nadi2Error? = null,
    /** The code that confirms who is there was emailed. */
    val codeSent: Boolean = false,
    /** Waiting for the person to sign in again in the browser. */
    val signingInAgain: Boolean = false,
    /** What is on its way. */
    val moving: DataWork? = null,
    /** The last import went through. */
    val imported: Boolean = false,
    /** The file chosen to import is no zip. */
    val notAnExport: Boolean = false,
)

/** The API keys of the account, and its data out and in. It runs in the [scope] of the page's view model. */
class AccountDataViewModel(
    private val api: AccountDataApi,
    private val askToSignIn: suspend () -> Nadi2Result<SignedInAgain?>,
    private val openUrl: (String) -> Unit,
    private val scope: CoroutineScope,
    /** The web app, for what is only there. */
    val webUrl: String = "",
) {
    private val mutableState = MutableStateFlow(AccountDataState())

    val state: StateFlow<AccountDataState> = mutableState.asStateFlow()

    /** What waits for the person to say who they are. */
    private var held: (suspend () -> Nadi2Error?)? = null
    private var again: Job? = null

    fun load() {
        scope.launch { (api.keys() as? Nadi2Result.Success)?.let { read -> mutableState.update { it.copy(keys = read.value) } } }
    }

    fun open(step: DataStep) = mutableState.update { if (it.busy) it else it.copy(step = step, issue = null) }

    fun close() {
        if (state.value.busy) return
        held = null
        again?.cancel()
        mutableState.update { it.copy(step = null, issue = null, signingInAgain = false, moving = null) }
    }

    /** The page closes: nothing left on it waits for the next time. */
    fun leave() {
        close()
        mutableState.update { it.copy(imported = false, notAnExport = false, issue = null) }
    }

    fun createKey(name: String) = change {
        api.createKey(name.trim()).then { key ->
            mutableState.update { it.copy(step = DataStep.KeyMade(name.trim(), key)) }
            load()
        }
    }

    fun removeKey(key: ApiKey) = change {
        api.removeKey(key.id).then { mutableState.update { it.copy(step = null, keys = it.keys.orEmpty() - key) } }
    }

    /** Downloads everything in the browser, which saves it as any other file. */
    fun export() = change(DataWork.EXPORT) {
        api.exportUrl().then {
            openUrl(it)
            mutableState.update { now -> now.copy(step = null) }
        }
    }

    /** Adds what [zip] holds. [discard] deletes the copy the app made of it. */
    fun import(name: String, zip: UploadBody, discard: () -> Unit = {}) {
        if (state.value.busy || !name.endsWith(".zip", ignoreCase = true)) {
            discard()
            return mutableState.update { it.copy(notAnExport = !it.busy, imported = false, issue = null) }
        }
        change(DataWork.IMPORT) {
            try {
                api.import(zip).then { mutableState.update { it.copy(imported = true) } }
            } finally {
                discard()
            }
        }
    }

    fun sendCode() = work { api.sendIdentityCode().then { mutableState.update { it.copy(codeSent = true) } } }

    fun confirm(proof: IdentityProof) = work { confirmed(proof) }

    /** Opens the organization's sign-in in the browser. Pressed again it starts over, as a closed page never answers. */
    fun signInAgain() {
        again?.cancel()
        mutableState.update { it.copy(signingInAgain = true, issue = null) }
        again = scope.launch {
            val signedIn = askToSignIn()
            mutableState.update { it.copy(signingInAgain = false, issue = (signedIn as? Nadi2Result.Failure)?.error) }
            (signedIn as? Nadi2Result.Success)?.value?.let { confirm(IdentityProof.Browser(it)) }
        }
    }

    /** Goes on with what was held once the server knows who is there. */
    private suspend fun confirmed(proof: IdentityProof): Nadi2Error? {
        (api.confirm(proof) as? Nadi2Result.Failure)?.let { return it.error }
        val next = held ?: return null.also { mutableState.update { it.copy(step = null) } }
        held = null
        mutableState.update { it.copy(step = null) }
        return next()
    }

    /** Runs another page's [block], which the server may first ask about who is there. */
    fun ask(block: suspend () -> Nadi2Error?) = change(block = block)

    /** A change the server may first ask about who is there. */
    private fun change(moving: DataWork? = null, block: suspend () -> Nadi2Error?) {
        if (state.value.busy) return
        mutableState.update { it.copy(moving = moving, imported = false, notAnExport = false) }
        work(block)
    }

    private fun work(block: suspend () -> Nadi2Error?) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, issue = null) }
        scope.launch {
            val refused = block()
            val asks = refused?.asksWhoIsThere == true
            if (asks) held = block
            mutableState.update {
                if (asks) it.copy(busy = false, step = DataStep.ConfirmIdentity, codeSent = false)
                else it.copy(busy = false, issue = refused, moving = if (it.step == DataStep.ConfirmIdentity) it.moving else null)
            }
        }
    }

    private suspend fun <T> Nadi2Result<T>.then(next: suspend (T) -> Unit): Nadi2Error? = when (this) {
        is Nadi2Result.Failure -> error
        is Nadi2Result.Success -> {
            next(value)
            null
        }
    }
}

package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.settings.AppLanguage
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.data.settings.Appearance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Who is signed in, as far as the app knows yet. */
@Immutable
data class Account(val name: String?, val email: String?, val server: String) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: email ?: server
}

/** Everything the Settings screen shows. */
@Immutable
data class SettingsUiState(
    val account: Account,
    val appearance: Appearance = Appearance.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
    /** The languages on offer, in the order shown. */
    val languages: List<AppLanguage> = AppLanguage.entries,
    /** The "Sign out?" question is open. */
    val confirmingSignOut: Boolean = false,
    /** Sign-out is under way: the server is revoking the session. */
    val signingOut: Boolean = false,
)

/**
 * Settings, for one signed-in session: the account, the theme and language (kept by
 * [settings] across launches, and applied by the whole app at once), and signing out.
 *
 * [loadAccount] fetches the name and email (`GET /me`); until it answers, or when it fails, the
 * account shows the server's name. [signOut] revokes the session on the server and forgets it.
 */
class SettingsViewModel(
    private val settings: AppSettingsStore,
    server: String,
    private val loadAccount: suspend () -> Account?,
    private val signOut: suspend () -> Unit,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(
        settings.settings.value.let { SettingsUiState(Account(null, null, server), it.appearance, it.language) },
    )

    val state: StateFlow<SettingsUiState> = mutableState.asStateFlow()

    init {
        settings.settings
            .onEach { s -> mutableState.update { it.copy(appearance = s.appearance, language = s.language) } }
            .launchIn(scope)
        scope.launch {
            val account = runCatching { loadAccount() }.getOrNull() ?: return@launch
            mutableState.update { it.copy(account = account) }
        }
    }

    fun setAppearance(appearance: Appearance) = settings.setAppearance(appearance)

    fun setLanguage(language: AppLanguage) = settings.setLanguage(language)

    fun requestSignOut() = mutableState.update { if (it.signingOut) it else it.copy(confirmingSignOut = true) }

    fun cancelSignOut() = mutableState.update { it.copy(confirmingSignOut = false) }

    fun confirmSignOut() {
        if (state.value.signingOut) return
        mutableState.update { it.copy(confirmingSignOut = false, signingOut = true) }
        scope.launch {
            try {
                signOut()
            } finally {
                mutableState.update { it.copy(signingOut = false) }
            }
        }
    }
}

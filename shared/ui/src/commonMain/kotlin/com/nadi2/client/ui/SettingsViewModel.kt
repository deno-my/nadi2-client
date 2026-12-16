package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.settings_billing
import com.nadi2.client.ui.resources.settings_general
import com.nadi2.client.ui.resources.settings_models
import org.jetbrains.compose.resources.StringResource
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
data class Account(
    val name: String?,
    val email: String?,
    val server: String,
    /** The person's picture; null until the server has one to give, and then a letter stands in. */
    val pictureUrl: String? = null,
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: email ?: server
}

/**
 * A section of Settings with its own page: an entry of the second sidebar on a computer, and the
 * page a [PhoneSettingsRow] opens on a phone. A new section is a new entry here and its page in
 * [SettingsScreen].
 */
enum class SettingsPage(val title: StringResource) {
    GENERAL(Res.string.settings_general),
    MODELS(Res.string.settings_models),
    BILLING(Res.string.settings_billing),
}

/** Everything the Settings screen shows. */
@Immutable
data class SettingsUiState(
    val account: Account,
    val appearance: Appearance = Appearance.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
    /** The languages on offer, in the order shown. */
    val languages: List<AppLanguage> = AppLanguage.entries,
    /** The sections, in the order listed. */
    val pages: List<SettingsPage> = SettingsPage.entries,
    /**
     * The section open on a phone, where the sections list is a page of its own; null shows the
     * list. A computer always shows a section beside the list: this one, or the first.
     */
    val openPage: SettingsPage? = null,
    /** The row of the phone's list whose Coming soon page is open. */
    val openSoon: PhoneSettingsRow? = null,
    /** The "Sign out?" question is open. */
    val confirmingSignOut: Boolean = false,
    /** Sign-out is under way: the server is revoking the session. */
    val signingOut: Boolean = false,
) {
    /** The section a computer shows beside the list. */
    val shownPage: SettingsPage get() = openPage ?: pages.first()
}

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

    fun openPage(page: SettingsPage) = mutableState.update { it.copy(openPage = page, openSoon = null) }

    /** Opens what a row of the phone's list leads to. */
    fun openRow(row: PhoneSettingsRow) = mutableState.update { it.copy(openPage = row.page, openSoon = row.takeIf { row.page == null }) }

    /** Back from a section to the sections list. */
    fun closePage() = mutableState.update { it.copy(openPage = null, openSoon = null) }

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

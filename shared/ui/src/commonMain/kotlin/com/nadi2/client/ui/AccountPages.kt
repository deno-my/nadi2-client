package com.nadi2.client.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.auth.AccountProblem
import com.nadi2.client.data.auth.AccountSecurity
import com.nadi2.client.data.auth.DeletionProof
import com.nadi2.client.data.auth.Passkey
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SubscriptionStore
import com.nadi2.client.data.auth.accountProblem
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.FieldGap
import com.nadi2.client.ui.components.FormField
import com.nadi2.client.ui.components.FormFieldKind
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.NameDialog
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsSectionScope
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.meetings.LocalMeetings
import com.nadi2.client.ui.resources.meeting_delete_account
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_again_note
import com.nadi2.client.ui.resources.account_apple
import com.nadi2.client.ui.resources.account_delete
import com.nadi2.client.ui.resources.account_delete_body
import com.nadi2.client.ui.resources.account_delete_code
import com.nadi2.client.ui.resources.account_delete_code_send
import com.nadi2.client.ui.resources.account_delete_title
import com.nadi2.client.ui.resources.account_delete_unavailable
import com.nadi2.client.ui.resources.account_edit
import com.nadi2.client.ui.resources.account_google
import com.nadi2.client.ui.resources.account_google_linked
import com.nadi2.client.ui.resources.account_google_waiting
import com.nadi2.client.ui.resources.account_link
import com.nadi2.client.ui.resources.account_name
import com.nadi2.client.ui.resources.account_passkey
import com.nadi2.client.ui.resources.account_passkey_add
import com.nadi2.client.ui.resources.account_passkey_delete
import com.nadi2.client.ui.resources.account_passkey_delete_body
import com.nadi2.client.ui.resources.account_passkey_delete_title
import com.nadi2.client.ui.resources.account_passkey_options
import com.nadi2.client.ui.resources.account_passkey_rename
import com.nadi2.client.ui.resources.account_password_again
import com.nadi2.client.ui.resources.account_password_changed
import com.nadi2.client.ui.resources.account_password_current
import com.nadi2.client.ui.resources.account_password_new
import com.nadi2.client.ui.resources.account_password_note
import com.nadi2.client.ui.resources.account_problem_apple
import com.nadi2.client.ui.resources.account_problem_code
import com.nadi2.client.ui.resources.account_problem_differ
import com.nadi2.client.ui.resources.account_problem_length
import com.nadi2.client.ui.resources.account_problem_link_email
import com.nadi2.client.ui.resources.account_problem_link_taken
import com.nadi2.client.ui.resources.account_problem_old_sign_in
import com.nadi2.client.ui.resources.account_problem_other_account
import com.nadi2.client.ui.resources.account_problem_passkey
import com.nadi2.client.ui.resources.account_problem_password
import com.nadi2.client.ui.resources.account_rename
import com.nadi2.client.ui.resources.account_save
import com.nadi2.client.ui.resources.account_store_apple
import com.nadi2.client.ui.resources.account_store_google
import com.nadi2.client.ui.resources.banner_dismiss
import com.nadi2.client.ui.resources.coming_soon_title
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.passkey_offer
import com.nadi2.client.ui.resources.settings_account
import com.nadi2.client.ui.resources.settings_change_password
import com.nadi2.client.ui.resources.settings_data
import com.nadi2.client.ui.resources.settings_delete_account
import com.nadi2.client.ui.resources.settings_edit_name
import com.nadi2.client.ui.resources.settings_passkeys
import com.nadi2.client.ui.resources.settings_password
import com.nadi2.client.ui.resources.settings_security
import com.nadi2.client.ui.resources.sharing_title
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** The longest names the server takes. */
private const val MAX_PERSON_NAME = 80
private const val MAX_PASSKEY_NAME = 100

internal const val APPLE_SUBSCRIPTIONS = "https://apps.apple.com/account/subscriptions"

@Composable
private fun AccountIssue.text(about: String = ""): String = when (this) {
    AccountIssue.AppleFailed -> stringResource(Res.string.account_problem_apple)
    AccountIssue.PasskeyFailed -> stringResource(Res.string.account_problem_passkey)
    AccountIssue.ShortPassword -> stringResource(Res.string.account_problem_length)
    AccountIssue.PasswordsDiffer -> stringResource(Res.string.account_problem_differ)
    is AccountIssue.Refused -> when (accountProblem(error)) {
        AccountProblem.WRONG_PASSWORD -> stringResource(Res.string.account_problem_password)
        AccountProblem.PASSWORD_LENGTH -> stringResource(Res.string.account_problem_length)
        AccountProblem.WRONG_CODE -> stringResource(Res.string.account_problem_code)
        AccountProblem.OTHER_EMAIL -> stringResource(Res.string.account_problem_link_email, about)
        AccountProblem.LINK_TAKEN -> stringResource(Res.string.account_problem_link_taken, about)
        AccountProblem.OLD_SIGN_IN -> stringResource(Res.string.account_problem_old_sign_in)
        AccountProblem.OTHER_ACCOUNT -> stringResource(Res.string.account_problem_other_account)
        null -> error.userText()
    }
}

@Composable
private fun Passkey.label(): String = name ?: stringResource(Res.string.account_passkey)

@Composable
internal fun Instant.day(): String = chatTimeLabels().date(toLocalDateTime(TimeZone.currentSystemDefault()).date, withYear = true)

/** Who is signed in. */
private fun SettingsSectionScope.accountRow(account: Account, trailing: SettingsTrailing?, onClick: (() -> Unit)? = null) = row(
    title = account.displayName,
    subtitle = (account.email ?: account.server).takeIf { it != account.displayName },
    trailing = trailing,
    onClick = onClick,
    leading = { PersonAvatar(account.displayName, if (Nadi2Theme.isDesktop) 40.dp else 44.dp, picture = account.pictureUrl) },
)

// ---------- A phone ----------

/** A phone's Account: who is signed in, how they sign in, and deleting the account. */
@Composable
internal fun AccountSettings(viewModel: AccountViewModel, state: AccountUiState, account: Account) {
    val security = state.security
    SettingsSection(null) {
        accountRow(account, SettingsTrailing.Chevron.takeIf { security != null }, if (security != null) ({ viewModel.open(AccountStep.Name) }) else null)
    }
    if (state.loadError != null) RetryLine(state.loadError.userText(), viewModel::load)
    if (security == null) return
    if (state.passwordChanged) PasswordChangedLine()
    val links = accountLinks(viewModel, state, security)
    val linkNames = links.map { stringResource(Res.string.account_link, it.name) }
    val linked = stringResource(Res.string.account_google_linked)
    val password = stringResource(Res.string.settings_change_password)
    val canChangePassword = security.hasPassword && security.passwordChangeEnabled
    if (links.isNotEmpty() || canChangePassword) Column {
        SettingsSection(null) {
            links.forEachIndexed { i, link ->
                if (link.onLink == null) row(link.name, trailing = SettingsTrailing.Value(linked)) else row(linkNames[i], trailing = SettingsTrailing.Chevron, onClick = link.onLink)
            }
            if (canChangePassword) row(password, trailing = SettingsTrailing.Chevron, onClick = { viewModel.open(AccountStep.Password) })
        }
        LinkIssue(state)
    }
    if (security.passkeys) PhonePasskeys(viewModel, state)
    viewModel.access?.let { AccessSections(it) { viewModel.data?.let { data -> ApiKeysSection(data) } } }
    val sharing = viewModel.sharing?.state?.collectAsStateWithLifecycle()?.value
    PhoneData(viewModel.data, onSharing = if (sharing?.offered == true) ({ viewModel.open(AccountStep.Sharing) }) else null) { viewModel.open(AccountStep.Delete) }
    viewModel.data?.let { DataQuestions(it, security) }
}

/** Another way to sign in: linked, or with [onLink] to link it. */
private class AccountLink(val name: String, val onLink: (() -> Unit)?, val waiting: Boolean = false)

@Composable
private fun SocialProvider.label(): String = stringResource(if (this == SocialProvider.APPLE) Res.string.account_apple else Res.string.account_google)

@Composable
private fun accountLinks(viewModel: AccountViewModel, state: AccountUiState, security: AccountSecurity): List<AccountLink> {
    val browser = LocalUriHandler.current
    return buildList {
        for (provider in SocialProvider.entries) {
            val linked = provider.id in security.linkedProviderIds
            if (linked || provider in state.linkable) add(AccountLink(provider.label(), if (linked) null else ({ viewModel.link(provider) }), state.linking == provider && provider == SocialProvider.GOOGLE))
        }
        // The organization's sign-in is linked on the web, which signs the person in there first.
        security.sso?.let { sso ->
            val page = security.ssoLinkUrl
            if (security.ssoLinked) add(AccountLink(sso.name, null)) else if (page != null) add(AccountLink(sso.name, { runCatching { browser.openUri(page) } }))
        }
    }
}

@Composable
private fun LinkIssue(state: AccountUiState) {
    val about = state.linked?.label().orEmpty()
    state.linkIssue?.let { ErrorLine(it.text(about)) }
}

@Composable
private fun PhonePasskeys(viewModel: AccountViewModel, state: AccountUiState) {
    val passkeys = state.passkeys
    val link = Nadi2Theme.colors.link
    val add = stringResource(Res.string.account_passkey_add)
    val soon = comingSoon()
    val labels = passkeys.map { it.label() }
    val days = passkeys.map { it.createdAt?.day() }
    Column {
        SettingsSection(stringResource(Res.string.settings_passkeys)) {
            passkeys.forEachIndexed { i, passkey ->
                row(labels[i], subtitle = days[i], trailing = SettingsTrailing.Custom { PasskeyMenuButton(viewModel, passkey) })
            }
            // Making a passkey needs the app and the server's address tied together at Apple.
            if (state.canAddPasskey) row(add, titleColor = link, onClick = viewModel::addPasskey) else row(add, trailing = soon)
        }
        state.passkeyIssue?.let { ErrorLine(it.text()) }
    }
}

@Composable
private fun PasskeyMenuButton(viewModel: AccountViewModel, passkey: Passkey) {
    var open by remember { mutableStateOf(false) }
    fun choose(step: AccountStep) {
        open = false
        viewModel.open(step)
    }
    Box {
        Nadi2IconButton(Nadi2Icons.Ellipsis, stringResource(Res.string.account_passkey_options, passkey.label()), { open = true }, tint = Nadi2Theme.colors.mutedForeground, iconSize = 20.dp)
        Nadi2Dropdown(open, { open = false }) {
            DropdownChoice(stringResource(Res.string.account_rename), Nadi2Icons.Pencil) { choose(AccountStep.RenamePasskey(passkey)) }
            DropdownChoice(stringResource(Res.string.account_delete), Nadi2Icons.Trash2, destructive = true) { choose(AccountStep.RemovePasskey(passkey)) }
        }
    }
}

/** A phone's page to change the password. */
@Composable
internal fun PasswordPage(viewModel: AccountViewModel, state: AccountUiState) = Column { PasswordForm(viewModel, state) }

/** The questions over the account's page: on a phone every step but the password, on a computer only what is deleted for good. */
@Composable
internal fun AccountQuestions(viewModel: AccountViewModel, state: AccountUiState, account: Account) {
    val dismiss: () -> Unit = { viewModel.close() }
    val issue = state.issue?.text()
    val phone = !Nadi2Theme.isDesktop
    when (val step = state.step) {
        null, AccountStep.Password, AccountStep.Sharing -> Unit
        AccountStep.Name -> if (phone) {
            NameDialog(
                stringResource(Res.string.settings_edit_name), stringResource(Res.string.account_name), stringResource(Res.string.account_save),
                viewModel::rename, dismiss, initial = account.name.orEmpty(), busy = state.busy, error = issue, maxLength = MAX_PERSON_NAME,
            )
        }
        is AccountStep.RenamePasskey -> if (phone) {
            NameDialog(
                stringResource(Res.string.account_rename), stringResource(Res.string.account_name), stringResource(Res.string.account_save),
                { viewModel.renamePasskey(step.passkey, it) }, dismiss, initial = step.passkey.name.orEmpty(), busy = state.busy, error = issue, maxLength = MAX_PASSKEY_NAME,
            )
        }
        is AccountStep.RemovePasskey -> Nadi2Dialog(dismiss) {
            ConfirmContent(
                stringResource(Res.string.account_passkey_delete_title, step.passkey.label()), stringResource(Res.string.account_passkey_delete_body), stringResource(Res.string.account_delete),
                { viewModel.removePasskey(step.passkey) }, dismiss, destructive = true, busy = state.busy, error = issue,
            )
        }
        AccountStep.Delete -> if (phone) state.security?.let { DeleteDialogs(viewModel, state, it, issue, dismiss) }
    }
}

@Composable
private fun DeleteDialogs(viewModel: AccountViewModel, state: AccountUiState, security: AccountSecurity, issue: String?, dismiss: () -> Unit) {
    val proof = rememberTextFieldState()
    val ready = state.signedInAgain || proof.text.isNotBlank()
    val delete = { if (ready) viewModel.delete(if (state.signedInAgain) DeletionProof.SignedInAgain else deletionProof(security, proof)) }
    Nadi2Dialog(dismiss) {
        ConfirmContent(
            stringResource(Res.string.account_delete_title), stringResource(Res.string.account_delete_body), stringResource(Res.string.account_delete),
            delete, dismiss, destructive = true, confirmEnabled = ready, busy = state.busy, error = issue,
        ) {
            state.store?.let { Text(it.note(), Modifier.padding(top = Nadi2Spacing.md), color = Nadi2Theme.colors.warning, style = Nadi2Theme.type.secondary) }
            if (keepsMeetings()) Text(stringResource(Res.string.meeting_delete_account), Modifier.padding(top = Nadi2Spacing.md), color = Nadi2Theme.colors.warning, style = Nadi2Theme.type.secondary)
            Spacer(Modifier.height(Nadi2Spacing.lg))
            DeletionProofFields(viewModel, state, security, proof, delete)
        }
    }
}

/** Said inside the question to delete an account whose store subscription goes on billing, in the web's words. */
@Composable
private fun SubscriptionStore.note() = stringResource(if (this == SubscriptionStore.APP_STORE) Res.string.account_store_apple else Res.string.account_store_google)

/** Whether deleting the account also deletes recordings of meetings from this device. */
@Composable
private fun keepsMeetings(): Boolean {
    val meetings = LocalMeetings.current?.meetings ?: return false
    return meetings.saved.collectAsStateWithLifecycle().value?.isNotEmpty() == true || meetings.recording
}

/** Suggests a passkey at the end of the chat list, once, to a new account. */
@Composable
internal fun PasskeyOffer(state: AccountUiState, onAdd: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    HomeCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.passkey_offer), Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
            Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.banner_dismiss), onDismiss, tint = Nadi2Theme.colors.mutedForeground, iconSize = if (desktop) 15.dp else 18.dp, size = if (desktop) 26.dp else 40.dp, square = desktop)
        }
        Nadi2Button(stringResource(Res.string.account_passkey_add), onAdd, Modifier.padding(top = if (desktop) 4.dp else 6.dp, bottom = 4.dp), size = if (desktop) ButtonSize.SMALL else ButtonSize.DEFAULT, busy = state.addingPasskey, enabled = !state.addingPasskey)
        state.passkeyIssue?.let { ErrorLine(it.text(), Modifier.padding(bottom = 4.dp)) }
    }
}

// ---------- A computer ----------

/** A computer's account: who is signed in, with their name changed in its place. */
@Composable
internal fun AccountSection(viewModel: AccountViewModel, state: AccountUiState, account: Account) {
    val edit = stringResource(Res.string.account_edit)
    Column {
        SettingsSection(stringResource(Res.string.settings_account)) {
            if (state.step == AccountStep.Name) {
                custom {
                    Column(Modifier.padding(Nadi2Spacing.lg)) {
                        NameForm(stringResource(Res.string.account_name), account.name.orEmpty(), MAX_PERSON_NAME, state, viewModel::rename) { viewModel.close() }
                    }
                }
            } else {
                accountRow(account, SettingsTrailing.Custom {
                    if (state.security != null) Nadi2Button(edit, { viewModel.open(AccountStep.Name) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
                })
            }
        }
        if (state.loadError != null) RetryLine(state.loadError.userText(), viewModel::load)
    }
}

/** A computer's Security: the password, Google and the passkeys. */
@Composable
internal fun SecuritySection(viewModel: AccountViewModel, state: AccountUiState) {
    val security = state.security ?: return
    val password = stringResource(Res.string.settings_password)
    val change = stringResource(Res.string.settings_change_password)
    val links = accountLinks(viewModel, state, security)
    val linkNames = links.map { stringResource(Res.string.account_link, it.name) }
    val linked = stringResource(Res.string.account_google_linked)
    val waiting = stringResource(Res.string.account_google_waiting)
    val passkeys = stringResource(Res.string.settings_passkeys)
    val add = stringResource(Res.string.account_passkey_add)
    val soon = stringResource(Res.string.coming_soon_title)
    Column {
        SettingsSection(stringResource(Res.string.settings_security)) {
            if (security.hasPassword && security.passwordChangeEnabled) {
                if (state.step == AccountStep.Password) {
                    custom {
                        Column(Modifier.padding(Nadi2Spacing.lg)) {
                            Text(password, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
                            PasswordForm(viewModel, state)
                        }
                    }
                } else {
                    row(password, trailing = SettingsTrailing.Button(change) { viewModel.open(AccountStep.Password) })
                }
            }
            links.forEachIndexed { i, link ->
                row(link.name, subtitle = waiting.takeIf { link.waiting }, trailing = link.onLink?.let { SettingsTrailing.Button(linkNames[i], it) } ?: SettingsTrailing.Value(linked))
            }
            if (security.passkeys) {
                // Making a passkey needs the app and the server's address tied together at Apple.
                row(passkeys, trailing = if (state.canAddPasskey) SettingsTrailing.Button(add, viewModel::addPasskey) else SettingsTrailing.Value("$add: $soon"))
                state.passkeys.forEach { passkey -> custom { DesktopPasskey(viewModel, state, passkey) } }
            }
        }
        LinkIssue(state)
        state.passkeyIssue?.let { ErrorLine(it.text()) }
        if (state.passwordChanged) PasswordChangedLine()
    }
}

@Composable
private fun DesktopPasskey(viewModel: AccountViewModel, state: AccountUiState, passkey: Passkey) {
    val colors = Nadi2Theme.colors
    if (state.step == AccountStep.RenamePasskey(passkey)) return Column(Modifier.padding(Nadi2Spacing.lg)) {
        NameForm(stringResource(Res.string.account_name), passkey.name.orEmpty(), MAX_PASSKEY_NAME, state, { viewModel.renamePasskey(passkey, it) }) { viewModel.close() }
    }
    val label = passkey.label()
    Row(
        Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
    ) {
        Text(label, color = colors.foreground, style = Nadi2Theme.type.control)
        Text(passkey.createdAt?.day().orEmpty(), Modifier.weight(1f).padding(start = 6.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        Nadi2IconButton(Nadi2Icons.Pencil, stringResource(Res.string.account_passkey_rename, label), { viewModel.open(AccountStep.RenamePasskey(passkey)) }, tint = colors.mutedForeground, iconSize = 15.dp, square = true)
        Nadi2IconButton(Nadi2Icons.Trash2, stringResource(Res.string.account_passkey_delete, label), { viewModel.open(AccountStep.RemovePasskey(passkey)) }, tint = colors.destructive, iconSize = 15.dp, square = true)
    }
}

/** A computer's Data: all of it out and in, and deleting the account, with its questions in the same place. */
@Composable
internal fun DeleteSection(viewModel: AccountViewModel, state: AccountUiState) {
    val security = state.security ?: return
    val title = stringResource(Res.string.settings_delete_account)
    val delete = stringResource(Res.string.account_delete)
    val moves = viewModel.data?.let { dataRows(it) }
    val sharing = stringResource(Res.string.sharing_title)
    val offered = viewModel.sharing?.state?.collectAsStateWithLifecycle()?.value?.offered == true
    SettingsSection(stringResource(Res.string.settings_data)) {
        if (offered) row(sharing, trailing = SettingsTrailing.Chevron, onClick = { viewModel.open(AccountStep.Sharing) })
        moves?.invoke(this)
        if (state.step != AccountStep.Delete) {
            row(title, trailing = SettingsTrailing.Custom {
                Nadi2Button(delete, { viewModel.open(AccountStep.Delete) }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.Trash2, ink = Nadi2Theme.colors.destructive)
            })
        } else {
            custom {
                Column(Modifier.padding(Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    Text(title, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
                    DeleteForm(viewModel, state, security)
                }
            }
        }
    }
    viewModel.data?.let {
        DataNotes(it)
        DataQuestions(it, security)
    }
}

@Composable
private fun DeleteForm(viewModel: AccountViewModel, state: AccountUiState, security: AccountSecurity) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val proof = rememberTextFieldState()
    val ready = (state.signedInAgain || proof.text.isNotBlank()) && !state.busy
    val delete = { if (ready) viewModel.delete(if (state.signedInAgain) DeletionProof.SignedInAgain else deletionProof(security, proof)) }
    Column(
        Modifier.fillMaxWidth().clip(shape).background(colors.destructive.copy(alpha = 0.07f)).hairline(colors.destructive.copy(alpha = 0.4f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Nadi2Icon(Nadi2Icons.TriangleAlert, 16.dp, colors.destructive, Modifier.padding(top = 2.dp))
            Text(stringResource(Res.string.account_delete_body), color = colors.foreground, style = Nadi2Theme.type.control)
        }
        state.store?.let { Text(it.note(), color = colors.warning, style = Nadi2Theme.type.control) }
        if (keepsMeetings()) Text(stringResource(Res.string.meeting_delete_account), color = colors.warning, style = Nadi2Theme.type.control)
        Column { DeletionProofFields(viewModel, state, security, proof, delete) }
        state.issue?.let { IssueLine(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2Button(stringResource(Res.string.settings_delete_account), delete, variant = ButtonVariant.DESTRUCTIVE, enabled = ready, busy = state.busy)
            Nadi2Button(stringResource(Res.string.common_cancel), { viewModel.close() }, variant = ButtonVariant.GHOST, enabled = !state.busy)
        }
    }
}

// ---------- Both ----------

private fun deletionProof(security: AccountSecurity, typed: TextFieldState): DeletionProof = typed.text.toString().let { if (security.hasPassword) DeletionProof.Password(it) else DeletionProof.Code(it.trim()) }

/** What proves who is deleting: the password, or for an account without one a code that is emailed first. */
@Composable
private fun ColumnScope.DeletionProofFields(viewModel: AccountViewModel, state: AccountUiState, security: AccountSecurity, proof: TextFieldState, onDone: () -> Unit) {
    if (security.hasPassword) return FormField(proof, stringResource(Res.string.account_password_current), "", FormFieldKind.PASSWORD, onDone = onDone)
    if (security.confirmsWithSso && viewModel.data != null) {
        Text(stringResource(Res.string.account_again_note), Modifier.padding(bottom = Nadi2Spacing.md), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        SignInAgainButton(security.sso?.name.orEmpty(), state.signingInAgain, state.signedInAgain, viewModel::signInAgain)
        if (state.signedInAgain || !security.emailDeletion) return
        FieldGap()
    } else if (!security.emailDeletion) return Text(stringResource(Res.string.account_delete_unavailable), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
    val desktop = Nadi2Theme.isDesktop
    Nadi2Button(
        stringResource(Res.string.account_delete_code_send), viewModel::sendDeletionCode,
        if (desktop) Modifier else Modifier.fillMaxWidth(), variant = if (desktop) ButtonVariant.OUTLINE else ButtonVariant.SECONDARY, enabled = !state.busy,
    )
    if (state.codeSent) {
        FieldGap()
        FormField(proof, stringResource(Res.string.account_delete_code), "", FormFieldKind.EMAIL, maxLength = 128, onDone = onDone)
    }
}

@Composable
private fun PasswordForm(viewModel: AccountViewModel, state: AccountUiState) {
    val current = rememberTextFieldState()
    val new = rememberTextFieldState()
    val again = rememberTextFieldState()
    val ready = !state.busy && current.text.isNotEmpty() && new.text.isNotEmpty() && again.text.isNotEmpty()
    val save = { if (ready) viewModel.changePassword(current.text.toString(), new.text.toString(), again.text.toString()) }
    FormField(current, stringResource(Res.string.account_password_current), "", FormFieldKind.PASSWORD)
    FieldGap()
    FormField(new, stringResource(Res.string.account_password_new), "", FormFieldKind.NEW_PASSWORD)
    FieldGap()
    FormField(again, stringResource(Res.string.account_password_again), "", FormFieldKind.NEW_PASSWORD, onDone = save)
    val desktop = Nadi2Theme.isDesktop
    val issue = state.issue
    Column(Modifier.padding(top = Nadi2Spacing.sm, start = if (desktop) 0.dp else Nadi2Spacing.lg, end = if (desktop) 0.dp else Nadi2Spacing.lg)) {
        if (issue != null) IssueLine(issue) else Text(stringResource(Res.string.account_password_note), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
    if (desktop) SaveButtons(save, { viewModel.close() }, ready, state.busy)
    else Nadi2Button(stringResource(Res.string.settings_change_password), save, Modifier.padding(top = Nadi2Spacing.lg).fillMaxWidth(), enabled = ready, busy = state.busy)
}

/** A computer's field to change a name in its row. */
@Composable
private fun NameForm(label: String, initial: String, maxLength: Int, state: AccountUiState, onSave: (String) -> Unit, onCancel: () -> Unit) = key(initial) {
    val name = rememberTextFieldState(initial)
    val ready = name.text.isNotBlank() && !state.busy
    val save = { if (ready) onSave(name.text.toString()) }
    FormField(name, label, "", FormFieldKind.NAME, maxLength = maxLength, onDone = save)
    state.issue?.let { Column(Modifier.padding(top = Nadi2Spacing.sm)) { IssueLine(it) } }
    SaveButtons(save, onCancel, ready, state.busy)
}

@Composable
private fun SaveButtons(onSave: () -> Unit, onCancel: () -> Unit, ready: Boolean, busy: Boolean) =
    Row(Modifier.fillMaxWidth().padding(top = Nadi2Spacing.md), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
        Nadi2Button(stringResource(Res.string.common_cancel), onCancel, variant = ButtonVariant.GHOST, enabled = !busy)
        Nadi2Button(stringResource(Res.string.account_save), onSave, enabled = ready, busy = busy)
    }

@Composable
private fun IssueLine(issue: AccountIssue) = Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Nadi2Icon(Nadi2Icons.CircleAlert, if (Nadi2Theme.isDesktop) 14.dp else 16.dp, Nadi2Theme.colors.destructive, Modifier.padding(top = 1.dp))
    Text(issue.text(), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption)
}

@Composable
private fun PasswordChangedLine() = Text(
    stringResource(Res.string.account_password_changed),
    Modifier.padding(top = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Polite },
    color = Nadi2Theme.colors.mutedForeground,
    style = Nadi2Theme.type.caption,
)

package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.auth.AccountProblem
import com.nadi2.client.data.auth.AccountSecurity
import com.nadi2.client.data.auth.ApiKey
import com.nadi2.client.data.auth.IdentityProof
import com.nadi2.client.data.auth.accountProblem
import com.nadi2.client.ui.artifacts.agoWords
import com.nadi2.client.ui.artifacts.artifactTime
import com.nadi2.client.ui.attach.AttachSource
import com.nadi2.client.ui.attach.rememberAttachmentPicker
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DialogButtons
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.FieldGap
import com.nadi2.client.ui.components.FormField
import com.nadi2.client.ui.components.FormFieldKind
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.NameDialog
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsSectionScope
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_again
import com.nadi2.client.ui.resources.account_again_done
import com.nadi2.client.ui.resources.account_again_waiting
import com.nadi2.client.ui.resources.account_delete
import com.nadi2.client.ui.resources.account_passkey_delete
import com.nadi2.client.ui.resources.account_passkey_delete_title
import com.nadi2.client.ui.resources.account_problem_code
import com.nadi2.client.ui.resources.account_problem_other_account
import com.nadi2.client.ui.resources.account_problem_password
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.data_agent
import com.nadi2.client.ui.resources.data_agent_import
import com.nadi2.client.ui.resources.data_export
import com.nadi2.client.ui.resources.data_export_yours
import com.nadi2.client.ui.resources.data_import
import com.nadi2.client.ui.resources.data_import_yours
import com.nadi2.client.ui.resources.data_imported
import com.nadi2.client.ui.resources.data_manage
import com.nadi2.client.ui.resources.data_not_export
import com.nadi2.client.ui.resources.data_recordings
import com.nadi2.client.ui.resources.data_working
import com.nadi2.client.ui.resources.data_yours
import com.nadi2.client.ui.resources.identity_send_code
import com.nadi2.client.ui.resources.identity_title
import com.nadi2.client.ui.resources.identity_unavailable
import com.nadi2.client.ui.resources.keys_copy
import com.nadi2.client.ui.resources.keys_copy_now
import com.nadi2.client.ui.resources.keys_create
import com.nadi2.client.ui.resources.keys_create_submit
import com.nadi2.client.ui.resources.keys_delete_body
import com.nadi2.client.ui.resources.keys_done
import com.nadi2.client.ui.resources.keys_key
import com.nadi2.client.ui.resources.keys_name
import com.nadi2.client.ui.resources.keys_never_used
import com.nadi2.client.ui.resources.keys_note
import com.nadi2.client.ui.resources.keys_title
import com.nadi2.client.ui.resources.keys_used
import com.nadi2.client.ui.resources.settings_data
import com.nadi2.client.ui.resources.settings_delete_account
import com.nadi2.client.ui.resources.sharing_title
import com.nadi2.client.ui.resources.signin_code
import com.nadi2.client.ui.resources.signin_continue
import com.nadi2.client.ui.resources.signin_password
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource

/** The longest name the server takes for a key. */
private const val MAX_KEY_NAME = 64

/** The account's keys for the public API; not there on a server that has none. */
@Composable
internal fun ApiKeysSection(viewModel: AccountDataViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val keys = state.keys ?: return
    val desktop = Nadi2Theme.isDesktop
    val create = stringResource(Res.string.keys_create)
    val note = stringResource(Res.string.keys_note)
    val link = Nadi2Theme.colors.link
    val used = keys.map { key -> listOfNotNull(key.start?.let { "$it…" }, key.lastUsedAt?.let { stringResource(Res.string.keys_used, ago(it)) } ?: stringResource(Res.string.keys_never_used)).joinToString(", ") }
    SettingsSection(stringResource(Res.string.keys_title), footer = if (desktop) null else "$note.") {
        if (desktop) row(note, trailing = SettingsTrailing.Button(create) { viewModel.open(DataStep.NewKey) })
        else row(create, titleColor = link, onClick = { viewModel.open(DataStep.NewKey) })
        keys.forEachIndexed { i, key ->
            row(key.name, subtitle = used[i], trailing = SettingsTrailing.Custom {
                Nadi2IconButton(
                    Nadi2Icons.Trash2, stringResource(Res.string.account_passkey_delete, key.name), { viewModel.open(DataStep.RemoveKey(key)) },
                    tint = Nadi2Theme.colors.mutedForeground, iconSize = if (desktop) 15.dp else 20.dp, square = desktop,
                )
            })
        }
    }
}

@Composable
private fun ago(at: Instant): String = artifactTime(at, Clock.System.now(), TimeZone.currentSystemDefault(), chatTimeLabels(), agoWords())

/** What a press of each row does. The last two are pages of the web. */
private class DataMoves(val export: () -> Unit, val import: () -> Unit, val importAgent: () -> Unit, val recordings: () -> Unit)

@Composable
private fun dataMoves(viewModel: AccountDataViewModel): DataMoves {
    val browser = LocalUriHandler.current
    val picker = rememberAttachmentPicker { files -> files.firstOrNull()?.let { viewModel.import(it.name, it.body, it.discard) } }
    val web = viewModel.webUrl
    return DataMoves(viewModel::export, { picker.pick(AttachSource.FILES, 1) }, { runCatching { browser.openUri("$web/app?import") } }, { runCatching { browser.openUri("$web/app?settings=general") } })
}

/** A phone's Data, with deleting the account at its end. */
@Composable
internal fun PhoneData(viewModel: AccountDataViewModel?, onSharing: (() -> Unit)?, onDelete: () -> Unit) {
    val sharing = stringResource(Res.string.sharing_title)
    val delete = stringResource(Res.string.settings_delete_account)
    val red = Nadi2Theme.colors.destructive
    val state = viewModel?.state?.collectAsStateWithLifecycle()?.value
    if (viewModel == null || state?.keys == null) return SettingsSection(null) {
        if (onSharing != null) row(sharing, trailing = SettingsTrailing.Chevron, onClick = onSharing)
        row(delete, titleColor = red, onClick = onDelete)
    }
    val moves = dataMoves(viewModel)
    val rows = listOf(
        Triple(stringResource(Res.string.data_export_yours), moves.export, state.moving == DataWork.EXPORT),
        Triple(stringResource(Res.string.data_import_yours), moves.import, state.moving == DataWork.IMPORT),
        Triple(stringResource(Res.string.data_agent_import), moves.importAgent, false),
        Triple(stringResource(Res.string.data_recordings), moves.recordings, false),
    )
    val working = stringResource(Res.string.data_working)
    Column {
        SettingsSection(stringResource(Res.string.settings_data)) {
            if (onSharing != null) row(sharing, trailing = SettingsTrailing.Chevron, onClick = onSharing)
            for ((title, move, busy) in rows) row(title, trailing = if (busy) SettingsTrailing.Value(working) else SettingsTrailing.Chevron, onClick = move)
            row(delete, titleColor = red, onClick = onDelete)
        }
        DataNotes(viewModel)
    }
}

/** A computer's rows of Data, before deleting the account; null on a server that has none of it. */
@Composable
internal fun dataRows(viewModel: AccountDataViewModel): (SettingsSectionScope.() -> Unit)? {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.keys == null) return null
    val moves = dataMoves(viewModel)
    val yours = stringResource(Res.string.data_yours)
    val agent = stringResource(Res.string.data_agent)
    val recordings = stringResource(Res.string.data_recordings)
    val import = stringResource(Res.string.data_import)
    val manage = stringResource(Res.string.data_manage)
    val moving = state.moving.takeIf { state.busy }
    return {
        row(yours, trailing = SettingsTrailing.Custom {
            Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Nadi2Button(stringResource(Res.string.data_export), moves.export, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = moving == null, busy = moving == DataWork.EXPORT)
                Nadi2Button(import, moves.import, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = moving == null, busy = moving == DataWork.IMPORT)
            }
        })
        row(agent, trailing = SettingsTrailing.Button(import, moves.importAgent))
        row(recordings, trailing = SettingsTrailing.Button(manage, moves.recordings))
    }
}

/** How the last move of the data went, under its rows. */
@Composable
internal fun DataNotes(viewModel: AccountDataViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.step != null) return
    if (state.imported) Text(stringResource(Res.string.data_imported), Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm), color = Nadi2Theme.colors.success, style = Nadi2Theme.type.caption)
    if (state.notAnExport) ErrorLine(stringResource(Res.string.data_not_export))
    state.issue?.let { ErrorLine(it.identityText()) }
}

@Composable
private fun Nadi2Error.identityText(): String = when (accountProblem(this)) {
    AccountProblem.WRONG_PASSWORD -> stringResource(Res.string.account_problem_password)
    AccountProblem.WRONG_CODE -> stringResource(Res.string.account_problem_code)
    AccountProblem.OTHER_ACCOUNT -> stringResource(Res.string.account_problem_other_account)
    else -> userText()
}

/** The questions over the keys and the data. */
@Composable
internal fun DataQuestions(viewModel: AccountDataViewModel, security: AccountSecurity) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val issue = state.issue?.identityText()
    when (val step = state.step) {
        null -> Unit
        DataStep.NewKey -> NameDialog(
            stringResource(Res.string.keys_create), stringResource(Res.string.keys_name), stringResource(Res.string.keys_create_submit),
            viewModel::createKey, viewModel::close, busy = state.busy, error = issue, maxLength = MAX_KEY_NAME,
        )
        is DataStep.KeyMade -> Nadi2Dialog(viewModel::close) { KeyMadeContent(step, viewModel::close) }
        is DataStep.RemoveKey -> Nadi2Dialog(viewModel::close) {
            ConfirmContent(
                stringResource(Res.string.account_passkey_delete_title, step.key.name), stringResource(Res.string.keys_delete_body), stringResource(Res.string.account_delete),
                { viewModel.removeKey(step.key) }, viewModel::close, destructive = true, busy = state.busy, error = issue,
            )
        }
        DataStep.ConfirmIdentity -> Nadi2Dialog(viewModel::close) { ConfirmIdentityContent(viewModel, state, security, issue) }
    }
}

/** The whole key, once. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun KeyMadeContent(made: DataStep.KeyMade, onDone: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (desktop) 8.dp else 13.dp)
    DialogSurface(width = if (desktop) 420.dp else null) {
        Text(made.name, Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
        Text(stringResource(Res.string.keys_copy_now), Modifier.padding(top = if (desktop) Nadi2Spacing.xs else 10.dp, bottom = 14.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Text(stringResource(Res.string.keys_key), Modifier.padding(bottom = 6.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        Box(Modifier.fillMaxWidth().clip(shape).background(colors.secondary).padding(horizontal = 12.dp, vertical = if (desktop) 9.dp else 13.dp)) {
            SelectionContainer { Text(made.key, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontFamily = FontFamily.Monospace)) }
        }
        Spacer(Modifier.height(if (desktop) Nadi2Spacing.lg else 22.dp))
        DialogButtons(
            stringResource(if (copied) Res.string.chat_copied else Res.string.keys_copy),
            {
                clipboard.setText(AnnotatedString(made.key))
                copied = true
            },
            onDone, dismissLabel = stringResource(Res.string.keys_done),
        )
    }
}

/** "Confirm it's you": the password, or for an account without one its organization's sign-in or an emailed code. */
@Composable
private fun ConfirmIdentityContent(viewModel: AccountDataViewModel, state: AccountDataState, security: AccountSecurity, issue: String?) {
    val desktop = Nadi2Theme.isDesktop
    val typed = rememberTextFieldState()
    val asksForText = security.hasPassword || state.codeSent
    val ready = asksForText && typed.text.isNotBlank() && !state.busy
    val confirm = { if (ready) viewModel.confirm(if (security.hasPassword) IdentityProof.Password(typed.text.toString()) else IdentityProof.Code(typed.text.trim().toString())) }
    DialogSurface(width = if (desktop) 380.dp else null) {
        Text(stringResource(Res.string.identity_title), Modifier.semantics { heading() }.padding(bottom = if (desktop) 0.dp else 14.dp), color = Nadi2Theme.colors.foreground, style = dialogTitleStyle)
        if (security.hasPassword) FormField(typed, stringResource(Res.string.signin_password), "", FormFieldKind.PASSWORD, onDone = confirm)
        else {
            Spacer(Modifier.height(if (desktop) 14.dp else 0.dp))
            if (security.ssoLinked) {
                SignInAgainButton(security.sso?.name.orEmpty(), state.signingInAgain, done = false, viewModel::signInAgain)
                FieldGap()
            }
            if (state.codeSent) {
                FormField(typed, stringResource(Res.string.signin_code), "", FormFieldKind.EMAIL, maxLength = 16, onDone = confirm)
                Spacer(Modifier.height(10.dp))
            }
            // It stays after a code was sent, as one lapses and locks after three tries.
            if (security.emailDeletion) Nadi2Button(stringResource(Res.string.identity_send_code), viewModel::sendCode, Modifier.fillMaxWidth(), variant = ButtonVariant.OUTLINE, enabled = !state.busy)
            else if (!security.ssoLinked) Text(stringResource(Res.string.identity_unavailable), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
        }
        if (issue != null) ErrorLine(issue)
        Spacer(Modifier.height(if (desktop) Nadi2Spacing.lg else 22.dp))
        DialogButtons(stringResource(Res.string.signin_continue), confirm, viewModel::close, enabled = ready, busy = state.busy)
    }
}

/** Opens the sign-in of the organization, [name], to prove who is there. */
@Composable
internal fun SignInAgainButton(name: String, waiting: Boolean, done: Boolean, onClick: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Nadi2Button(
        stringResource(if (done) Res.string.account_again_done else Res.string.account_again, name), onClick, Modifier.fillMaxWidth(),
        variant = if (Nadi2Theme.isDesktop) ButtonVariant.OUTLINE else ButtonVariant.SECONDARY, enabled = !done, icon = if (done) Nadi2Icons.Check else null,
    )
    if (waiting) Text(stringResource(Res.string.account_again_waiting), Modifier.padding(top = Nadi2Spacing.sm), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
}

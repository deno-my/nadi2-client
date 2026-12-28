package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.MoreApp
import com.nadi2.client.data.apps.MoreAppAccount
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.NameDialog
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_disconnect
import com.nadi2.client.ui.resources.account_disconnect_text
import com.nadi2.client.ui.resources.account_disconnect_title
import com.nadi2.client.ui.resources.account_managed
import com.nadi2.client.ui.resources.account_needs_sign_in_text
import com.nadi2.client.ui.resources.account_rename_label
import com.nadi2.client.ui.resources.account_rename_title
import com.nadi2.client.ui.resources.account_sign_in
import com.nadi2.client.ui.resources.app_account
import com.nadi2.client.ui.resources.app_account_rename
import com.nadi2.client.ui.resources.app_accounts
import com.nadi2.client.ui.resources.app_add_account
import com.nadi2.client.ui.resources.app_browser_text
import com.nadi2.client.ui.resources.app_connect
import com.nadi2.client.ui.resources.app_open_note
import com.nadi2.client.ui.resources.app_save
import com.nadi2.client.ui.resources.app_sign_in_note
import com.nadi2.client.ui.resources.app_signing_in
import com.nadi2.client.ui.resources.more_available_to
import com.nadi2.client.ui.resources.more_chat_from
import com.nadi2.client.ui.resources.more_just_me
import com.nadi2.client.ui.resources.more_pending
import com.nadi2.client.ui.resources.more_tools
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Connect, or Add another account once there is one, of an app beyond the catalog. */
@Composable
internal fun MoreAppButton(model: AppsViewModel, app: MoreApp, modifier: Modifier = Modifier) {
    val more by model.more.state.collectAsState()
    val another = more.accountsOf(app.id).isNotEmpty()
    val signingIn = more.signingIn?.appId == app.id
    Nadi2Button(
        stringResource(if (signingIn) Res.string.app_signing_in else if (another) Res.string.app_add_account else Res.string.app_connect),
        { model.connectMore(app) }, modifier,
        variant = if (another) ButtonVariant.OUTLINE else ButtonVariant.PRIMARY,
        icon = if (another) Nadi2Icons.Plus else null,
        pill = !Nadi2Theme.isDesktop, busy = more.signingIn != null,
    )
}

/**
 * An app beyond the catalog: the iPhone's pushed page, and the inside of the computer's sheet. Its
 * accounts are for every bot of the person's, so there is no choice of bots, as on the web.
 */
@Composable
internal fun MoreAppBody(model: AppsViewModel, app: MoreApp, header: Boolean) {
    val desktop = Nadi2Theme.isDesktop
    val more by model.more.state.collectAsState()
    val channels by model.channels.state.collectAsState()
    val forOrganization by model.forOrganization.collectAsState()
    val accounts = more.accountsOf(app.id)
    val signingIn = more.signingIn?.takeIf { it.appId == app.id }
    LaunchedEffect(app.id, accounts.isNotEmpty()) { if (accounts.isNotEmpty()) model.readTools(app.id) }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        if (header) PageHead(app.name, null, app.logo) {
            if (accounts.isEmpty()) {
                Spacer(Modifier.height(Nadi2Spacing.lg))
                MoreAppButton(model, app, Modifier.fillMaxWidth())
            }
        }
        if (signingIn != null) BrowserWait(app.name, stringResource(if (signingIn.slow) Res.string.more_pending else Res.string.app_browser_text, app.name), model::cancelMore)
        if (accounts.isEmpty()) {
            PageNote(stringResource(if (app.noAuth) Res.string.app_open_note else Res.string.app_sign_in_note, app.name))
        } else {
            Column {
                Label(stringResource(if (accounts.size == 1) Res.string.app_account else Res.string.app_accounts))
                Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    accounts.forEach { MoreAccountCard(model, app, it, more.tools[app.id]?.size, more.organization) }
                }
            }
            if (!desktop) ConnectGroup {
                GroupLineRow(stringResource(Res.string.app_add_account), leading = Nadi2Icons.Plus, action = true, enabled = more.signingIn == null) { model.connectMore(app) }
            }
        }
        // An owner or admin says who the next account is for.
        more.organization?.let { organization ->
            ConnectGroup {
                PickerRow(
                    stringResource(Res.string.more_available_to), listOf(Pick(JUST_ME, stringResource(Res.string.more_just_me)), Pick(ORGANIZATION, organization)),
                    if (forOrganization) ORGANIZATION else JUST_ME, enabled = more.signingIn == null,
                ) { model.forOrganization(it == ORGANIZATION) }
            }
        }
        val tools = more.tools[app.id].orEmpty().takeIf { accounts.isNotEmpty() }.orEmpty()
        val chat = app.slug.takeIf { app.chatApp && channels.channels.channel(it) != null }
        if (tools.isNotEmpty() || chat != null) ConnectGroup {
            var open by remember(app.id) { mutableStateOf(false) }
            if (tools.isNotEmpty()) {
                GroupLineRow(stringResource(Res.string.more_tools), icon = if (open) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown) { open = !open }
                if (open) Text(
                    tools.joinToString("\n"),
                    Modifier.fillMaxWidth().padding(horizontal = if (desktop) 14.dp else Nadi2Spacing.lg).padding(bottom = Nadi2Spacing.md),
                    color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
                )
                if (chat != null) GroupLine()
            }
            if (chat != null) GroupLineRow(stringResource(Res.string.more_chat_from, app.name), icon = Nadi2Icons.ChevronRight) { model.openChannelFromApp(chat) }
        }
    }
}

private const val JUST_ME = "me"
private const val ORGANIZATION = "organization"

/** One account of an app beyond the catalog, with Rename and Disconnect where the person may. */
@Composable
private fun MoreAccountCard(model: AppsViewModel, app: MoreApp, account: MoreAppAccount, tools: Int?, organization: String?) {
    var renaming by remember { mutableStateOf(false) }
    var disconnecting by remember { mutableStateOf(false) }
    ConnectGroup {
        AccountLine(
            account.name, app.name, account.status, tools?.takeIf { it > 0 },
            if (!account.canManage) emptyList() else listOf(
                MenuItem(stringResource(Res.string.app_account_rename), Nadi2Icons.Pencil) { renaming = true },
                MenuItem(stringResource(Res.string.account_disconnect), Nadi2Icons.Trash2, destructive = true, startsGroup = true) { disconnecting = true },
            ),
        ) {
            if (!account.connected && account.organization && account.canManage) {
                Nadi2Button(stringResource(Res.string.account_sign_in), { model.signInAgain(account, app.name) }, size = ButtonSize.SMALL, pill = !Nadi2Theme.isDesktop)
            }
        }
        val note = when {
            !account.canManage -> stringResource(Res.string.account_managed)
            !account.connected -> stringResource(Res.string.account_needs_sign_in_text, app.name, account.name)
            else -> null
        }
        if (account.organization && organization != null) {
            GroupLine()
            GroupLineRow(stringResource(Res.string.more_available_to), organization)
        }
        if (note != null) {
            GroupLine()
            Text(note, Modifier.fillMaxWidth().padding(horizontal = if (Nadi2Theme.isDesktop) 14.dp else Nadi2Spacing.lg, vertical = 10.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
    }
    if (renaming) NameDialog(
        title = stringResource(Res.string.account_rename_title), label = stringResource(Res.string.account_rename_label), confirmLabel = stringResource(Res.string.app_save),
        initial = account.name, onDismiss = { renaming = false },
        onConfirm = {
            renaming = false
            model.rename(account, it)
        },
    )
    if (disconnecting) ConfirmDialog(
        title = stringResource(Res.string.account_disconnect_title, accountTitle(app.name, account.name)), message = stringResource(Res.string.account_disconnect_text),
        confirmLabel = stringResource(Res.string.account_disconnect), destructive = true, onDismiss = { disconnecting = false },
        onConfirm = {
            disconnecting = false
            model.remove(account)
        },
    )
}

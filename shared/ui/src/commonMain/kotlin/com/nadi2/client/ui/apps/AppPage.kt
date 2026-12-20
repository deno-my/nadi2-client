package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AccountKind
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.apps.CatalogApp
import com.nadi2.client.data.apps.ConnectKind
import com.nadi2.client.data.apps.ConnectOutcome
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.LinkText
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2Switch
import com.nadi2.client.ui.components.NameDialog
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_all_bots
import com.nadi2.client.ui.resources.account_bots_count
import com.nadi2.client.ui.resources.account_bots_label
import com.nadi2.client.ui.resources.account_check
import com.nadi2.client.ui.resources.account_disconnect
import com.nadi2.client.ui.resources.account_disconnect_text
import com.nadi2.client.ui.resources.account_disconnect_title
import com.nadi2.client.ui.resources.account_key_refused_text
import com.nadi2.client.ui.resources.account_managed
import com.nadi2.client.ui.resources.account_more
import com.nadi2.client.ui.resources.account_needs_sign_in_text
import com.nadi2.client.ui.resources.account_needs_web_text
import com.nadi2.client.ui.resources.account_no_bots
import com.nadi2.client.ui.resources.app_account_rename
import com.nadi2.client.ui.resources.account_rename_label
import com.nadi2.client.ui.resources.account_rename_title
import com.nadi2.client.ui.resources.account_sign_in
import com.nadi2.client.ui.resources.account_sign_in_again
import com.nadi2.client.ui.resources.account_status_connected
import com.nadi2.client.ui.resources.account_status_needs_sign_in
import com.nadi2.client.ui.resources.account_status_not_working
import com.nadi2.client.ui.resources.account_status_off
import com.nadi2.client.ui.resources.account_status_tools
import com.nadi2.client.ui.resources.app_abilities
import com.nadi2.client.ui.resources.app_about
import com.nadi2.client.ui.resources.app_account
import com.nadi2.client.ui.resources.app_accounts
import com.nadi2.client.ui.resources.app_add_account
import com.nadi2.client.ui.resources.app_browser_text
import com.nadi2.client.ui.resources.app_browser_title
import com.nadi2.client.ui.resources.app_connect
import com.nadi2.client.ui.resources.app_key_account_hint
import com.nadi2.client.ui.resources.app_key_account_name
import com.nadi2.client.ui.resources.app_key_get
import com.nadi2.client.ui.resources.app_key_label
import com.nadi2.client.ui.resources.app_key_note
import com.nadi2.client.ui.resources.app_microsoft_note
import com.nadi2.client.ui.resources.app_key_refused_hint
import com.nadi2.client.ui.resources.app_key_sign_in_instead
import com.nadi2.client.ui.resources.app_key_title
import com.nadi2.client.ui.resources.app_key_use
import com.nadi2.client.ui.resources.app_open_note
import com.nadi2.client.ui.resources.app_save
import com.nadi2.client.ui.resources.app_sign_in_note
import com.nadi2.client.ui.resources.app_signing_in
import com.nadi2.client.ui.resources.app_update_key
import com.nadi2.client.ui.resources.app_update_key_title
import com.nadi2.client.ui.resources.app_web_note
import com.nadi2.client.ui.resources.bots_all
import com.nadi2.client.ui.resources.bots_all_text
import com.nadi2.client.ui.resources.bots_title
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.connected_custom_server
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What an app page shows: a catalog app, or a custom server made on the web (no [app]). */
internal class AppPageSubject(val app: CatalogApp?, val accounts: List<AppAccount>) {
    val name: String get() = app?.name ?: accounts.firstOrNull()?.name.orEmpty()
    val custom: Boolean get() = app == null
}

internal fun AppsState.subject(key: String): AppPageSubject? {
    if (key.startsWith(AppsViewModel.ACCOUNT_PREFIX)) {
        val account = accounts.firstOrNull { it.id == key.removePrefix(AppsViewModel.ACCOUNT_PREFIX) } ?: return null
        return AppPageSubject(null, listOf(account))
    }
    val app = app(key) ?: return null
    return AppPageSubject(app, accountsOf(app.id))
}

/**
 * One app: the iPhone's pushed page and the inside of the computer's sheet. Under the header come
 * how it connects (or the sign-in under way), its accounts, About and What bots can do. On a
 * computer the header is the sheet's own ([AppSheetHeader]), so [header] is false.
 */
@Composable
internal fun ColumnScope.AppPageBody(
    model: AppsViewModel,
    subject: AppPageSubject,
    bots: List<ChatRow>,
    onOpenUrl: (String) -> Unit,
    header: Boolean,
    keyForm: Boolean,
    onKeyForm: (Boolean) -> Unit,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val state by model.state.collectAsState()
    val busy by model.busy.collectAsState()
    val app = subject.app
    val signingIn = state.signingIn?.takeIf { app != null && it.appId == app.id }
    if (header) {
        Column(Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
            AppLogo(subject.name, app?.logo, 76.dp, appId = app?.id, custom = subject.custom)
            Spacer(Modifier.height(10.dp))
            Text(subject.name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title, textAlign = TextAlign.Center)
            Text(app?.line ?: stringResource(Res.string.connected_custom_server), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
            if (app != null && subject.accounts.isEmpty() && !keyForm) {
                Spacer(Modifier.height(Nadi2Spacing.lg))
                MainButton(model, app, busy, signingIn != null, newAccount = false, onKeyForm = onKeyForm, modifier = Modifier.fillMaxWidth())
                UseKeyLink(app, onKeyForm)
            }
        }
    }
    if (app != null && signingIn?.inBrowser == true) BrowserWait(app, model::cancelSignIn)
    if (app != null && subject.accounts.isEmpty() && signingIn?.inBrowser != true && !(desktop && keyForm)) {
        Text(connectNote(app), Modifier.padding(start = if (desktop) 0.dp else Nadi2Spacing.lg, bottom = Nadi2Spacing.lg), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
    if (desktop && keyForm && app != null) {
        KeyForm(model, app, newAccount = subject.accounts.isNotEmpty(), onOpenUrl, onDone = { onKeyForm(false) }, onCancel = { onKeyForm(false) })
        Spacer(Modifier.height(Nadi2Spacing.lg))
    }
    if (subject.accounts.isNotEmpty()) {
        Label(stringResource(if (subject.accounts.size == 1) Res.string.app_account else Res.string.app_accounts))
        Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            subject.accounts.forEach { AccountCard(model, it, app, bots, onKeyFormFor = { onKeyForm(true) }) }
        }
        if (!desktop && app != null) {
            Spacer(Modifier.height(Nadi2Spacing.sm))
            AddAccountRow(model, app, busy || signingIn != null, onKeyForm)
        }
        Spacer(Modifier.height(Nadi2Spacing.lg))
    }
    if (app != null && app.about.isNotBlank()) {
        Label(stringResource(Res.string.app_about))
        Panel { Text(app.about, Modifier.padding(if (desktop) 0.dp else Nadi2Spacing.md), color = colors.mutedForeground.takeIf { !desktop } ?: colors.foreground, style = Nadi2Theme.type.secondary.takeIf { desktop } ?: Nadi2Theme.type.body) }
        Spacer(Modifier.height(Nadi2Spacing.lg))
    }
    if (app != null && app.abilities.isNotEmpty()) {
        Label(stringResource(Res.string.app_abilities))
        Panel {
            app.abilities.forEachIndexed { index, ability ->
                if (index > 0 && !desktop) HorizontalDivider(Modifier.padding(start = 40.dp), thickness = 0.5.dp, color = colors.border)
                Row(Modifier.fillMaxWidth().padding(horizontal = if (desktop) 0.dp else Nadi2Spacing.md, vertical = if (desktop) 3.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    Nadi2Icon(Nadi2Icons.Check, 15.dp, colors.mutedForeground, Modifier.padding(top = 3.dp))
                    Text(ability, color = colors.foreground, style = if (desktop) Nadi2Theme.type.body else Nadi2Theme.type.body)
                }
            }
        }
    }
}

@Composable
private fun connectNote(app: CatalogApp): String = when (app.connect) {
    ConnectKind.SIGN_IN, ConnectKind.SIGN_IN_OR_KEY -> stringResource(Res.string.app_sign_in_note, app.name)
    ConnectKind.KEY -> stringResource(Res.string.app_key_note, app.name)
    ConnectKind.OPEN -> stringResource(Res.string.app_open_note, app.name)
    ConnectKind.WEB -> stringResource(Res.string.app_web_note, app.name)
    ConnectKind.MICROSOFT -> stringResource(Res.string.app_microsoft_note)
}

@Composable
private fun Label(text: String) {
    val desktop = Nadi2Theme.isDesktop
    Text(
        text,
        Modifier.padding(start = if (desktop) 0.dp else Nadi2Spacing.lg, bottom = if (desktop) 6.dp else 8.dp),
        color = Nadi2Theme.colors.mutedForeground,
        style = if (desktop) Nadi2Theme.type.secondary else Nadi2Theme.type.secondary,
    )
}

/** On a phone, content sits on a filled group; in the computer's sheet it sits on the sheet. */
@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    if (Nadi2Theme.isDesktop) {
        Column(content = content)
    } else {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(Nadi2Theme.colors.card), content = content)
    }
}

/**
 * The app's main button: Connect (which starts the sign-in, opens the key form, or connects an
 * app with nothing to sign in to), or Add another account once one is connected.
 */
@Composable
internal fun MainButton(
    model: AppsViewModel,
    app: CatalogApp,
    busy: Boolean,
    signingIn: Boolean,
    newAccount: Boolean,
    onKeyForm: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (app.connect == ConnectKind.WEB) return
    val label = when {
        signingIn -> stringResource(Res.string.app_signing_in)
        newAccount -> stringResource(Res.string.app_add_account)
        else -> stringResource(Res.string.app_connect)
    }
    Nadi2Button(
        label,
        onClick = { if (app.connect == ConnectKind.KEY) onKeyForm(true) else model.connect(app, newAccount = newAccount) },
        modifier = modifier,
        variant = if (newAccount) ButtonVariant.OUTLINE else ButtonVariant.PRIMARY,
        icon = if (newAccount) Nadi2Icons.Plus else null,
        pill = !Nadi2Theme.isDesktop,
        busy = busy || signingIn,
    )
}

@Composable
private fun AddAccountRow(model: AppsViewModel, app: CatalogApp, busy: Boolean, onKeyForm: (Boolean) -> Unit) {
    if (app.connect == ConnectKind.WEB) return
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(colors.card)
            .clickable(enabled = !busy, role = Role.Button) { if (app.connect == ConnectKind.KEY) onKeyForm(true) else model.connect(app, newAccount = true) }
            .heightIn(min = 52.dp).padding(horizontal = Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(Nadi2Icons.Plus, 20.dp, colors.link)
        Text(stringResource(Res.string.app_add_account), color = colors.link, style = Nadi2Theme.type.body)
    }
}

/** The computer's wait for a sign-in in the browser, with Cancel. */
@Composable
private fun BrowserWait(app: CatalogApp, onCancel: () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(
        Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.lg).clip(shape).background(colors.muted).padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(Nadi2Icons.ExternalLink, 18.dp, colors.mutedForeground)
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.app_browser_title), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium))
            Text(stringResource(Res.string.app_browser_text, app.name), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        Nadi2Button(stringResource(Res.string.common_cancel), onCancel, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
    }
}

/** How an account stands, in its colour: "✓ Connected, 14 tools", or a warning. */
@Composable
internal fun AccountStatusLine(account: AppAccount, modifier: Modifier = Modifier, tools: Boolean = true) {
    val colors = Nadi2Theme.colors
    val (text, color, icon) = when (account.status) {
        AccountStatus.CONNECTED -> Triple(
            if (tools && account.toolCount != null) pluralStringResource(Res.plurals.account_status_tools, account.toolCount!!, account.toolCount!!) else stringResource(Res.string.account_status_connected),
            colors.success, Nadi2Icons.Check,
        )
        AccountStatus.NEEDS_SIGN_IN, AccountStatus.PENDING -> Triple(stringResource(Res.string.account_status_needs_sign_in), colors.warning, Nadi2Icons.TriangleAlert)
        AccountStatus.DISABLED -> Triple(stringResource(Res.string.account_status_off), colors.mutedForeground, null)
        else -> Triple(stringResource(Res.string.account_status_not_working), colors.warning, Nadi2Icons.TriangleAlert)
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (icon != null) Nadi2Icon(icon, 13.dp, color)
        Text(text, color = color, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Who can use an account, in words: "All bots", one bot's name, or "2 bots". */
@Composable
internal fun botsWords(account: AppAccount, bots: List<ChatRow>): String {
    val mine = bots.filter { it.id in account.botIds }
    return when {
        account.allBots -> stringResource(Res.string.account_all_bots)
        mine.isEmpty() -> stringResource(Res.string.account_no_bots)
        mine.size == 1 -> mine.single().name
        else -> pluralStringResource(Res.plurals.account_bots_count, mine.size, mine.size)
    }
}

/**
 * One account: its first letter, name and state, who can use it, the fix when it needs one
 * (Sign in, Update key), and "…" with Check connection, Rename, Sign in again or Update key, and
 * Disconnect. An organization's account the person may not manage shows no changes but its bots.
 */
@Composable
private fun AccountCard(model: AppsViewModel, account: AppAccount, app: CatalogApp?, bots: List<ChatRow>, onKeyFormFor: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val picker by model.picker.collectAsState()
    var renaming by remember { mutableStateOf(false) }
    var disconnecting by remember { mutableStateOf(false) }
    var updatingKey by remember { mutableStateOf(false) }
    var botsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(picker) {
        if (picker == account.id) {
            botsOpen = true
            model.openPicker(null)
        }
    }
    val appName = app?.name ?: account.name
    // A Microsoft account is chosen, checked and removed in the web app; here it only signs in again.
    val microsoft = account.kind == AccountKind.MICROSOFT
    val fix: (() -> Unit)? = when {
        account.connected -> null
        microsoft -> ({ model.signInAgain(account) })
        !account.canManage -> null
        account.kind == AccountKind.KEY -> ({ updatingKey = true })
        account.kind == AccountKind.SIGN_IN -> ({ model.signInAgain(account) })
        else -> null
    }
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.card else Nadi2Radius.group)
    Column(
        Modifier.fillMaxWidth().clip(shape).then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(colors.card)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (desktop) 14.dp else Nadi2Spacing.lg, vertical = if (desktop) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
        ) {
            AccountInitial(account.name)
            Column(Modifier.weight(1f)) {
                Text(account.name, color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AccountStatusLine(account)
            }
            if (desktop && !microsoft) BotsMenuButton(model, account, bots, botsOpen, onOpen = { botsOpen = it })
            if (fix != null) {
                Nadi2Button(
                    stringResource(if (account.kind == AccountKind.KEY) Res.string.app_update_key else Res.string.account_sign_in),
                    fix, size = ButtonSize.SMALL, pill = !desktop,
                )
            }
            if (!microsoft) AccountMore(model, account, appName, onRename = { renaming = true }, onUpdateKey = { updatingKey = true }, onDisconnect = { disconnecting = true })
        }
        val note = when {
            !account.canManage && !microsoft -> stringResource(Res.string.account_managed)
            account.status == AccountStatus.NEEDS_SIGN_IN -> stringResource(Res.string.account_needs_sign_in_text, appName, account.name)
            account.status == AccountStatus.NOT_WORKING && account.kind == AccountKind.KEY -> stringResource(Res.string.account_key_refused_text, appName)
            account.status == AccountStatus.NOT_WORKING -> account.message
            account.status == AccountStatus.NEEDS_CLIENT -> stringResource(Res.string.account_needs_web_text)
            else -> null
        }
        if (!desktop && !microsoft) {
            HorizontalDivider(Modifier.padding(start = Nadi2Spacing.lg), thickness = 0.5.dp, color = colors.border)
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = stringResource(Res.string.account_bots_label)) { botsOpen = true }
                    .heightIn(min = 48.dp).padding(horizontal = Nadi2Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.account_bots_label), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body)
                Text(botsWords(account, bots), color = colors.mutedForeground, style = Nadi2Theme.type.body, maxLines = 1)
                Spacer(Modifier.width(6.dp))
                Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
            }
        }
        if (note != null) {
            HorizontalDivider(thickness = 0.5.dp, color = if (desktop) colors.cardOutline else colors.border)
            Text(note, Modifier.fillMaxWidth().padding(horizontal = if (desktop) 14.dp else Nadi2Spacing.lg, vertical = 10.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
    }
    if (!desktop && botsOpen) BotsSheet(model, account, appName, bots) { botsOpen = false }
    if (renaming) {
        NameDialog(
            title = stringResource(Res.string.account_rename_title),
            label = stringResource(Res.string.account_rename_label),
            confirmLabel = stringResource(Res.string.app_save),
            initial = account.name,
            onConfirm = {
                renaming = false
                model.rename(account, it)
            },
            onDismiss = { renaming = false },
        )
    }
    if (disconnecting) {
        ConfirmDialog(
            title = stringResource(Res.string.account_disconnect_title, accountTitle(appName, account.name)),
            message = stringResource(Res.string.account_disconnect_text),
            confirmLabel = stringResource(Res.string.account_disconnect),
            onConfirm = {
                disconnecting = false
                model.remove(account)
            },
            onDismiss = { disconnecting = false },
            destructive = true,
        )
    }
    if (updatingKey && app != null) {
        KeyDialog(model, app, account) { updatingKey = false }
    }
}

/** The account's "…": Check connection, then what the person may change. */
@Composable
private fun AccountMore(model: AppsViewModel, account: AppAccount, appName: String, onRename: () -> Unit, onUpdateKey: () -> Unit, onDisconnect: () -> Unit) {
    val colors = Nadi2Theme.colors
    val menus = LocalMenuHost.current
    var anchor by remember { mutableStateOf(Rect.Zero) }
    val title = stringResource(Res.string.account_more, "$appName, ${account.name}")
    val check = stringResource(Res.string.account_check)
    val rename = stringResource(Res.string.app_account_rename)
    val signInAgain = stringResource(Res.string.account_sign_in_again)
    val updateKey = stringResource(Res.string.app_update_key)
    val disconnect = stringResource(Res.string.account_disconnect)
    Nadi2IconButton(
        Nadi2Icons.Ellipsis, title,
        onClick = {
            menus.open(
                MenuRequest(
                    title = "$appName, ${account.name}",
                    items = listOfNotNull(
                        MenuItem(check, Nadi2Icons.RefreshCw) { model.test(account) },
                        MenuItem(rename, Nadi2Icons.Pencil, onClick = onRename).takeIf { account.canManage },
                        MenuItem(signInAgain, Nadi2Icons.KeyRound) { model.signInAgain(account) }.takeIf { account.canManage && account.kind == AccountKind.SIGN_IN },
                        MenuItem(updateKey, Nadi2Icons.Key, onClick = onUpdateKey).takeIf { account.canManage && account.kind == AccountKind.KEY },
                        MenuItem(disconnect, Nadi2Icons.Trash2, destructive = true, startsGroup = true, onClick = onDisconnect).takeIf { account.canManage },
                    ),
                    anchor = anchor,
                ),
            )
        },
        modifier = Modifier.onGloballyPositioned { anchor = it.boundsInRoot() },
        tint = colors.mutedForeground, iconSize = if (Nadi2Theme.isDesktop) 16.dp else 20.dp, square = Nadi2Theme.isDesktop,
    )
}

/** The computer's bots menu on an account: "All bots ▾", with a check per bot. Each change saves at once. */
@Composable
private fun BotsMenuButton(model: AppsViewModel, account: AppAccount, bots: List<ChatRow>, open: Boolean, onOpen: (Boolean) -> Unit) {
    val colors = Nadi2Theme.colors
    val label = stringResource(Res.string.account_bots_label)
    Box {
        val shape = RoundedCornerShape(6.dp)
        Row(
            Modifier.clip(shape).hairline(colors.input, shape).clickable(onClickLabel = label, role = Role.DropdownList) { onOpen(true) }
                .height(28.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Nadi2Icon(Nadi2Icons.Users, 13.dp, colors.mutedForeground)
            Text(botsWords(account, bots), color = colors.foreground, style = Nadi2Theme.type.caption, maxLines = 1)
            Nadi2Icon(Nadi2Icons.ChevronDown, 11.dp, colors.mutedForeground)
        }
        if (open) CoversNativeViews()
        Nadi2Dropdown(open, onDismiss = { onOpen(false) }, minWidth = 220.dp) {
            DropdownChoice(stringResource(Res.string.bots_all), Nadi2Icons.Users, checked = account.allBots) {
                model.setBots(account, !account.allBots, if (account.allBots) bots.map { it.id } else emptyList())
            }
            bots.forEachIndexed { index, bot ->
                DropdownChoice(bot.name, checked = account.usableBy(bot.id), startsGroup = index == 0) {
                    model.setForBot(account, bot.id, !account.usableBy(bot.id), bots.map { it.id })
                }
            }
        }
    }
}

/** The phone's "Bots that can use Notion": All bots, and a tick per bot. Each change saves at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotsSheet(model: AppsViewModel, account: AppAccount, appName: String, bots: List<ChatRow>, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    Nadi2BottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.bots_title, appName), Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), onDismiss, iconSize = 17.dp)
            }
            Column(Modifier.padding(horizontal = Nadi2Spacing.lg).clip(RoundedCornerShape(Nadi2Radius.group)).background(colors.card)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = Nadi2Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.bots_all), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body)
                    Nadi2Switch(account.allBots, { on -> model.setBots(account, on, if (on) emptyList() else bots.map { it.id }) })
                }
            }
            Text(stringResource(Res.string.bots_all_text), Modifier.padding(horizontal = 32.dp, vertical = 6.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            Spacer(Modifier.height(Nadi2Spacing.md))
            Column(Modifier.padding(horizontal = Nadi2Spacing.lg).clip(RoundedCornerShape(Nadi2Radius.group)).background(colors.card)) {
                bots.forEachIndexed { index, bot ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp, color = colors.border)
                    val on = account.usableBy(bot.id)
                    Row(
                        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { model.setForBot(account, bot.id, it, bots.map { b -> b.id }) }
                            .heightIn(min = 52.dp).padding(horizontal = Nadi2Spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
                    ) {
                        BotAvatar(bot.color, bot.id, 28.dp, logo = bot.logoAvatar)
                        Text(bot.name, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (on) Nadi2Icon(Nadi2Icons.Check, 18.dp, if (account.allBots) colors.mutedForeground else colors.link)
                    }
                }
            }
        }
    }
}

/**
 * The key form: the account's name, the key (hidden, with show) and where to get one. A key the
 * app refuses shows its sentence under the field; nothing is saved. Apps that also sign in offer
 * "Sign in instead".
 */
@Composable
internal fun KeyForm(model: AppsViewModel, app: CatalogApp, newAccount: Boolean, onOpenUrl: (String) -> Unit, onDone: () -> Unit, onCancel: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val busy by model.busy.collectAsState()
    val label = rememberTextFieldState()
    val key = rememberTextFieldState()
    var error by remember { mutableStateOf<String?>(null) }
    val hint = stringResource(Res.string.app_key_refused_hint)
    val submit = {
        if (key.text.isNotBlank()) {
            error = null
            model.connect(app, key = key.text.toString(), label = label.text.toString(), newAccount = newAccount) { outcome ->
                when (outcome) {
                    is ConnectOutcome.Connected -> onDone()
                    is ConnectOutcome.KeyRefused -> error = "${outcome.message} $hint"
                    is ConnectOutcome.Failed -> error = outcome.message
                    ConnectOutcome.Cancelled -> Unit
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (desktop) 12.dp else 16.dp)) {
        LabelledField(stringResource(Res.string.app_key_account_name)) {
            ProviderField(label, stringResource(Res.string.app_key_account_name), placeholder = stringResource(Res.string.app_key_account_hint), pastes = false, enabled = !busy)
        }
        LabelledField(stringResource(Res.string.app_key_label), error = error) {
            ProviderField(key, stringResource(Res.string.app_key_label), placeholder = app.keyPlaceholder.orEmpty(), secret = true, enabled = !busy, failed = error != null, onSubmit = submit)
        }
        app.keyHelpUrl?.let { url -> LinkText(stringResource(Res.string.app_key_get, app.name), { onOpenUrl(url) }) }
        Text(stringResource(Res.string.app_key_note, app.name), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            if (app.connect == ConnectKind.SIGN_IN_OR_KEY) {
                LinkText(stringResource(Res.string.app_key_sign_in_instead), {
                    onCancel()
                    model.connect(app, newAccount = newAccount)
                }, Modifier.weight(1f))
            }
            if (desktop) Nadi2Button(stringResource(Res.string.common_cancel), onCancel, variant = ButtonVariant.SECONDARY, enabled = !busy)
            Nadi2Button(
                stringResource(Res.string.app_connect), submit,
                modifier = if (desktop) Modifier else Modifier.weight(1f),
                pill = !desktop, busy = busy, enabled = key.text.isNotBlank(),
            )
        }
    }
}

/** The phone's key form, in a sheet: "Connect GitHub". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeySheet(model: AppsViewModel, app: CatalogApp, newAccount: Boolean, onOpenUrl: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    Nadi2BottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)) {
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), onDismiss, Modifier.align(Alignment.CenterStart), iconSize = 17.dp)
                Text(stringResource(Res.string.app_key_title, app.name), Modifier.align(Alignment.Center).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
            }
            AppLogo(app.name, app.logo, 56.dp, Modifier.align(Alignment.CenterHorizontally).padding(bottom = Nadi2Spacing.lg), appId = app.id)
            KeyForm(model, app, newAccount, onOpenUrl, onDone = onDismiss, onCancel = onDismiss)
        }
    }
}

/** A new key for a key account: the field, and the app's sentence if it refuses the key. */
@Composable
private fun KeyDialog(model: AppsViewModel, app: CatalogApp, account: AppAccount, onDismiss: () -> Unit) {
    val busy by model.busy.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    val hint = stringResource(Res.string.app_key_refused_hint)
    val key = rememberTextFieldState()
    val save = {
        error = null
        model.updateKey(account, key.text.toString()) { outcome ->
            when (outcome) {
                is ConnectOutcome.Connected -> onDismiss()
                is ConnectOutcome.KeyRefused -> error = "${outcome.message} $hint"
                is ConnectOutcome.Failed -> error = outcome.message
                ConnectOutcome.Cancelled -> Unit
            }
        }
    }
    Nadi2Dialog(onDismiss) {
        ConfirmContent(
            title = stringResource(Res.string.app_update_key_title, accountTitle(app.name, account.name)),
            message = stringResource(Res.string.app_key_note, app.name),
            confirmLabel = stringResource(Res.string.app_save),
            onConfirm = save,
            onDismiss = onDismiss,
            confirmEnabled = key.text.isNotBlank(),
            busy = busy,
            error = error,
        ) {
            Spacer(Modifier.height(Nadi2Spacing.md))
            ProviderField(key, stringResource(Res.string.app_key_label), placeholder = app.keyPlaceholder.orEmpty(), secret = true, enabled = !busy, failed = error != null, focuses = true, onSubmit = save)
            app.keyHelpUrl?.let { url ->
                val open = androidx.compose.ui.platform.LocalUriHandler.current
                LinkText(stringResource(Res.string.app_key_get, app.name), { runCatching { open.openUri(url) } })
            }
        }
    }
}

/** Whether the app can show "Use an API key" beside its sign-in. */
internal val CatalogApp.offersKey: Boolean get() = connect == ConnectKind.SIGN_IN_OR_KEY

@Composable
internal fun UseKeyLink(app: CatalogApp, onKeyForm: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    if (app.offersKey) LinkText(stringResource(Res.string.app_key_use), { onKeyForm(true) }, modifier)
}

/** "Notion (Work)", or just the app's name when the account has no name of its own. */
internal fun accountTitle(appName: String, accountName: String): String =
    if (accountName.isBlank() || accountName.equals(appName, ignoreCase = true)) appName else "$appName ($accountName)"

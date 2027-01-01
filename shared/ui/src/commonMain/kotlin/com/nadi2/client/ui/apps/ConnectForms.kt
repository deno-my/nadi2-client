package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import com.nadi2.client.data.apps.AddressProblem
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.BotAccess
import com.nadi2.client.data.apps.CatalogApp
import com.nadi2.client.data.apps.ClientSetup
import com.nadi2.client.data.apps.ConnectKind
import com.nadi2.client.data.apps.ConnectOutcome
import com.nadi2.client.data.apps.addressProblem
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.LinkText
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.monoField
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.address_credentials
import com.nadi2.client.ui.resources.address_fragment
import com.nadi2.client.ui.resources.address_invalid
import com.nadi2.client.ui.resources.address_local
import com.nadi2.client.ui.resources.address_not_https
import com.nadi2.client.ui.resources.address_path
import com.nadi2.client.ui.resources.app_address
import com.nadi2.client.ui.resources.app_cloud_agent_note
import com.nadi2.client.ui.resources.app_connect
import com.nadi2.client.ui.resources.app_copy
import com.nadi2.client.ui.resources.app_key_account_hint
import com.nadi2.client.ui.resources.app_key_account_hint_own
import com.nadi2.client.ui.resources.app_key_account_name
import com.nadi2.client.ui.resources.app_key_account_name_optional
import com.nadi2.client.ui.resources.app_key_get
import com.nadi2.client.ui.resources.app_key_label
import com.nadi2.client.ui.resources.app_key_note
import com.nadi2.client.ui.resources.app_key_once
import com.nadi2.client.ui.resources.app_key_refused_hint
import com.nadi2.client.ui.resources.app_key_sign_in_instead
import com.nadi2.client.ui.resources.app_key_title
import com.nadi2.client.ui.resources.app_key_use
import com.nadi2.client.ui.resources.app_save
import com.nadi2.client.ui.resources.app_save_sign_in
import com.nadi2.client.ui.resources.app_stored
import com.nadi2.client.ui.resources.app_update_key_title
import com.nadi2.client.ui.resources.apps_try_again
import com.nadi2.client.ui.resources.bots_access
import com.nadi2.client.ui.resources.bots_all
import com.nadi2.client.ui.resources.bots_all_text
import com.nadi2.client.ui.resources.bots_all_text_in
import com.nadi2.client.ui.resources.client_create
import com.nadi2.client.ui.resources.client_create_with_secret
import com.nadi2.client.ui.resources.client_id
import com.nadi2.client.ui.resources.client_open
import com.nadi2.client.ui.resources.client_redirect
import com.nadi2.client.ui.resources.client_register
import com.nadi2.client.ui.resources.client_secret
import com.nadi2.client.ui.resources.client_secret_optional
import com.nadi2.client.ui.resources.client_title
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * What an app asks for before it connects: the address of the person's own server, a key and where
 * to get one, and the account's name. A key the app refuses shows its sentence under the field, and
 * nothing is saved. An app that also signs in offers that instead.
 */
@Composable
internal fun ConnectForm(model: AppsViewModel, app: CatalogApp, newAccount: Boolean, bots: List<ChatRow>, onOpenUrl: (String) -> Unit, onDone: () -> Unit, onCancel: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val busy by model.busy.collectAsState()
    val forBot by model.forBot.collectAsState()
    val setup = app.setup.takeIf { app.asksAddress }
    val address = rememberTextFieldState(setup?.defaultUrl.orEmpty())
    val label = rememberTextFieldState()
    val key = rememberTextFieldState()
    var withKey by remember { mutableStateOf(setup == null || !setup.signIn && setup.takesKey) }
    var access by remember { mutableStateOf(forBot?.let { BotAccess(false, listOf(it.first)) } ?: BotAccess()) }
    var error by remember { mutableStateOf<String?>(null) }
    val hint = stringResource(Res.string.app_key_refused_hint)
    val typed = address.text.toString()
    val problem = if (setup != null && typed.isNotBlank()) addressProblem(typed) else null
    val ready = (setup == null || typed.isNotBlank() && problem == null) && (!withKey || key.text.isNotBlank())
    val submit = {
        if (ready && !busy) {
            error = null
            val done = { outcome: ConnectOutcome ->
                when (outcome) {
                    is ConnectOutcome.Connected, is ConnectOutcome.NeedsClient -> onDone()
                    is ConnectOutcome.KeyRefused -> error = "${outcome.message} $hint"
                    is ConnectOutcome.Failed -> error = outcome.message
                    ConnectOutcome.Cancelled -> Unit
                }
            }
            if (app.cloudAgent) model.connectCloudAgent(app, key.text.toString(), label.text.toString(), access, done)
            else model.connect(app, key = key.text.toString().takeIf { withKey }, label = label.text.toString(), newAccount = newAccount, address = typed.takeIf { setup != null }, onDone = done)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (desktop) 12.dp else 16.dp)) {
        if (setup != null) {
            if (setup.steps.isNotEmpty()) Steps(setup.steps)
            val url = stringResource(Res.string.app_address)
            LabelledField(url, error = problem?.let { stringResource(it.words) }) {
                ProviderField(address, url, placeholder = setup.placeholder.orEmpty(), pastes = true, mono = true, enabled = !busy, failed = problem != null, onSubmit = submit.takeIf { !withKey })
            }
        }
        val name = stringResource(if (app.cloudAgent) Res.string.app_key_account_name_optional else Res.string.app_key_account_name)
        LabelledField(name) {
            ProviderField(
                label, name, placeholder = stringResource(if (app.cloudAgent) Res.string.app_key_account_hint_own else Res.string.app_key_account_hint),
                pastes = false, enabled = !busy, words = true, inputTransformation = InputTransformation.maxLength(MAX_ACCOUNT_NAME),
            )
        }
        if (withKey) LabelledField(stringResource(Res.string.app_key_label), help = if (app.cloudAgent) stringResource(Res.string.app_key_once) else null, error = error) {
            ProviderField(key, stringResource(Res.string.app_key_label), placeholder = app.keyPlaceholder.orEmpty(), secret = true, enabled = !busy, failed = error != null, onSubmit = submit)
        } else error?.let { ErrorLine(it) }
        if (withKey) app.keyHelpUrl?.let { url -> LinkText(stringResource(Res.string.app_key_get, app.name), { onOpenUrl(url) }) }
        app.notes.forEach { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
        if (app.cloudAgent) {
            BotAccessSection(access, bots, enabled = !busy) { access = it }
            Text(stringResource(Res.string.app_cloud_agent_note, app.name), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
        if (withKey) Text(stringResource(Res.string.app_key_note, app.name), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            if (setup != null && setup.signIn && setup.takesKey) {
                LinkText(stringResource(if (withKey) Res.string.app_key_sign_in_instead else Res.string.app_key_use), {
                    withKey = !withKey
                    error = null
                }, Modifier.weight(1f))
            } else if (app.connect == ConnectKind.SIGN_IN_OR_KEY) {
                LinkText(stringResource(Res.string.app_key_sign_in_instead), {
                    onCancel()
                    model.connect(app, newAccount = newAccount)
                }, Modifier.weight(1f))
            }
            if (desktop) Nadi2Button(stringResource(Res.string.common_cancel), onCancel, variant = ButtonVariant.SECONDARY, enabled = !busy)
            Nadi2Button(
                stringResource(Res.string.app_connect), submit,
                modifier = if (desktop) Modifier else Modifier.weight(1f),
                pill = !desktop, busy = busy, enabled = ready,
            )
        }
    }
}

/** The longest name of an account. */
internal const val MAX_ACCOUNT_NAME = 120

/** What to do first, numbered. */
@Composable
private fun Steps(steps: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val colors = Nadi2Theme.colors
    steps.forEachIndexed { index, step ->
        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Text("${index + 1}.", Modifier.widthIn(min = 16.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            Text(step, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.secondary)
        }
    }
}

internal val AddressProblem.words: StringResource get() = when (this) {
    AddressProblem.INVALID -> Res.string.address_invalid
    AddressProblem.NOT_HTTPS -> Res.string.address_not_https
    AddressProblem.CREDENTIALS -> Res.string.address_credentials
    AddressProblem.FRAGMENT -> Res.string.address_fragment
    AddressProblem.LOCAL_HOST -> Res.string.address_local
    AddressProblem.PATH -> Res.string.address_path
}

/** Which bots may use what a form is about: every one, or each by its switch. */
@Composable
internal fun BotAccessSection(access: BotAccess, bots: List<ChatRow>, enabled: Boolean = true, title: String? = stringResource(Res.string.bots_access), onChange: (BotAccess) -> Unit) {
    val every = stringResource(Res.string.bots_all)
    val ids = bots.map { it.id }
    SettingsSection(title, footer = spaceWords(Res.string.bots_all_text, Res.string.bots_all_text_in)) {
        row(every, trailing = SettingsTrailing.Switch(access.allBots, enabled) { onChange(access.every(it, ids)) })
        if (!access.allBots) bots.forEach { bot ->
            row(bot.name, leading = { BotAvatar(bot.color, bot.id, 28.dp) }, trailing = SettingsTrailing.Switch(access.has(bot.id), enabled) { onChange(access.with(bot.id, it, ids)) })
        }
    }
}

/** A value to copy, such as a redirect URI, with a check for a moment once it is copied. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
internal fun CopyField(label: String, value: String) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2.seconds)
            copied = false
        }
    }
    LabelledField(label) {
        val shape = RoundedCornerShape(if (desktop) Nadi2Radius.control else Nadi2Radius.card)
        Row(Modifier.fillMaxWidth().clip(shape).background(colors.muted).padding(start = if (desktop) 10.dp else 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f).padding(vertical = 8.dp)) { Text(value, color = colors.foreground, style = monoField()) }
            Nadi2IconButton(if (copied) Nadi2Icons.Check else Nadi2Icons.Copy, stringResource(Res.string.app_copy, label), {
                clipboard.setText(AnnotatedString(value))
                copied = true
            }, tint = colors.mutedForeground, iconSize = if (desktop) 15.dp else 19.dp)
        }
    }
}

/** A form over the page: a dialog on a computer, a sheet on a phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FormDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    if (Nadi2Theme.isDesktop) Nadi2Dialog(onDismiss) {
        DialogSurface(width = 480.dp) {
            Text(title, Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            Spacer(Modifier.height(Nadi2Spacing.md))
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    } else Nadi2BottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp)) {
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), onDismiss, Modifier.align(Alignment.CenterStart), iconSize = 17.dp)
                Text(title, Modifier.align(Alignment.Center).padding(horizontal = 44.dp).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline, textAlign = TextAlign.Center)
            }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

/** The buttons under a form: Cancel on a computer, and what it does. */
@Composable
internal fun FormButtons(label: String, onConfirm: () -> Unit, onCancel: () -> Unit, enabled: Boolean, busy: Boolean) {
    val desktop = Nadi2Theme.isDesktop
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
        if (desktop) Nadi2Button(stringResource(Res.string.common_cancel), onCancel, variant = ButtonVariant.SECONDARY, enabled = !busy)
        Nadi2Button(label, onConfirm, if (desktop) Modifier else Modifier.weight(1f), pill = !desktop, busy = busy, enabled = enabled)
    }
}

/**
 * For an account whose service must be told of its clients first: the redirect URI to register, and
 * the client's id and secret. Saving goes on to the sign-in.
 */
@Composable
internal fun ClientDialog(model: AppsViewModel, account: AppAccount, appName: String, onDismiss: () -> Unit) {
    val busy by model.busy.collectAsState()
    var setup by remember { mutableStateOf<ClientSetup?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    val id = rememberTextFieldState()
    val secret = rememberTextFieldState()
    val uri = LocalUriHandler.current
    LaunchedEffect(tries) {
        error = null
        when (val answer = model.store.clientSetup(account)) {
            is Nadi2Result.Success -> {
                setup = answer.value
                answer.value.clientId?.let(id::setTextAndPlaceCursorAtEnd)
            }
            is Nadi2Result.Failure -> error = answer.error.said
        }
    }
    FormDialog(stringResource(Res.string.client_title, accountTitle(appName, account.name)), onDismiss) {
        val asked = setup
        if (asked == null) {
            error?.let {
                ErrorLine(it)
                LinkText(stringResource(Res.string.apps_try_again), { tries++ })
            } ?: Box(Modifier.fillMaxWidth().height(120.dp)) { Spinner() }
            return@FormDialog
        }
        val service = asked.providerName
        Text(
            when {
                service == null -> stringResource(Res.string.client_register)
                asked.secretRequired -> stringResource(Res.string.client_create_with_secret, service)
                else -> stringResource(Res.string.client_create, service)
            },
            color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
        )
        CopyField(stringResource(Res.string.client_redirect), asked.redirectUri)
        asked.createUrl?.let { url -> LinkText(stringResource(Res.string.client_open, service ?: account.name), { runCatching { uri.openUri(url) } }) }
        // A saved secret stays when the same client is kept.
        val kept = asked.clientId != null && asked.clientId == id.text.trim().toString()
        val ready = id.text.isNotBlank() && (!asked.secretRequired || kept || secret.text.isNotBlank())
        val save = {
            if (ready && !busy) {
                error = null
                model.saveClient(account, id.text.toString(), secret.text.toString()) { outcome ->
                    when (outcome) {
                        is ConnectOutcome.Connected -> onDismiss()
                        ConnectOutcome.Cancelled -> onDismiss()
                        is ConnectOutcome.Failed -> error = outcome.message
                        is ConnectOutcome.KeyRefused -> error = outcome.message
                        is ConnectOutcome.NeedsClient -> tries++
                    }
                }
            }
        }
        val idWord = stringResource(Res.string.client_id)
        LabelledField(idWord) { ProviderField(id, idWord, pastes = true, mono = true, enabled = !busy) }
        val secretWord = stringResource(if (asked.secretRequired) Res.string.client_secret else Res.string.client_secret_optional)
        LabelledField(secretWord, error = error) {
            ProviderField(secret, secretWord, placeholder = if (kept) stringResource(Res.string.app_stored) else "", secret = true, enabled = !busy, failed = error != null, onSubmit = save)
        }
        FormButtons(stringResource(Res.string.app_save_sign_in), save, onDismiss, ready, busy)
    }
}

/** The phone's [ConnectForm], in a sheet: "Connect GitHub". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeySheet(model: AppsViewModel, app: CatalogApp, newAccount: Boolean, bots: List<ChatRow>, onOpenUrl: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    Nadi2BottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)) {
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), onDismiss, Modifier.align(Alignment.CenterStart), iconSize = 17.dp)
                Text(stringResource(Res.string.app_key_title, app.name), Modifier.align(Alignment.Center).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
            }
            AppLogo(app.name, app.logo, 56.dp, Modifier.align(Alignment.CenterHorizontally).padding(bottom = Nadi2Spacing.lg), appId = app.id)
            ConnectForm(model, app, newAccount, bots, onOpenUrl, onDone = onDismiss, onCancel = onDismiss)
        }
    }
}

/** A new key for a key account: the field, and the app's sentence if it refuses the key. */
@Composable
internal fun KeyDialog(model: AppsViewModel, app: CatalogApp?, account: AppAccount, onDismiss: () -> Unit) {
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
                is ConnectOutcome.NeedsClient, ConnectOutcome.Cancelled -> Unit
            }
        }
    }
    val name = app?.name ?: account.name
    Nadi2Dialog(onDismiss) {
        ConfirmContent(
            title = stringResource(Res.string.app_update_key_title, accountTitle(name, account.name)),
            message = stringResource(Res.string.app_key_note, name),
            confirmLabel = stringResource(Res.string.app_save),
            onConfirm = save,
            onDismiss = onDismiss,
            confirmEnabled = key.text.isNotBlank(),
            busy = busy,
            error = error,
        ) {
            Spacer(Modifier.height(Nadi2Spacing.md))
            ProviderField(key, stringResource(Res.string.app_key_label), placeholder = app?.keyPlaceholder.orEmpty(), secret = true, enabled = !busy, failed = error != null, focuses = true, onSubmit = save)
            app?.keyHelpUrl?.let { url ->
                val open = androidx.compose.ui.platform.LocalUriHandler.current
                LinkText(stringResource(Res.string.app_key_get, name), { runCatching { open.openUri(url) } })
            }
        }
    }
}

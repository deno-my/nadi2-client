package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.ConnectOutcome
import com.nadi2.client.data.apps.ServerAccess
import com.nadi2.client.data.apps.ServerClient
import com.nadi2.client.data.apps.ServerEdit
import com.nadi2.client.data.apps.ServerSettings
import com.nadi2.client.data.apps.ServerTest
import com.nadi2.client.data.apps.ServerTransport
import com.nadi2.client.ui.Disclosure
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.LinkText
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.SelectField
import com.nadi2.client.ui.SelectOption
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.app_save
import com.nadi2.client.ui.resources.app_save_sign_in
import com.nadi2.client.ui.resources.app_stored
import com.nadi2.client.ui.resources.apps_try_again
import com.nadi2.client.ui.resources.client_id
import com.nadi2.client.ui.resources.client_redirect
import com.nadi2.client.ui.resources.client_secret_optional
import com.nadi2.client.ui.resources.provider_advanced
import com.nadi2.client.ui.resources.provider_header_add
import com.nadi2.client.ui.resources.provider_header_name
import com.nadi2.client.ui.resources.provider_header_remove
import com.nadi2.client.ui.resources.provider_header_value
import com.nadi2.client.ui.resources.provider_headers
import com.nadi2.client.ui.resources.server_about
import com.nadi2.client.ui.resources.server_about_hint
import com.nadi2.client.ui.resources.server_add_title
import com.nadi2.client.ui.resources.server_address_from
import com.nadi2.client.ui.resources.server_auth
import com.nadi2.client.ui.resources.server_auth_header
import com.nadi2.client.ui.resources.server_auth_none
import com.nadi2.client.ui.resources.server_auth_sign_in
import com.nadi2.client.ui.resources.server_auth_token
import com.nadi2.client.ui.resources.server_client
import com.nadi2.client.ui.resources.server_client_text
import com.nadi2.client.ui.resources.server_edit_title
import com.nadi2.client.ui.resources.server_header_name
import com.nadi2.client.ui.resources.server_header_value
import com.nadi2.client.ui.resources.server_header_value_needed
import com.nadi2.client.ui.resources.server_name
import com.nadi2.client.ui.resources.server_needs_sign_in
import com.nadi2.client.ui.resources.server_params
import com.nadi2.client.ui.resources.server_scopes
import com.nadi2.client.ui.resources.server_test
import com.nadi2.client.ui.resources.server_token
import com.nadi2.client.ui.resources.server_token_optional
import com.nadi2.client.ui.resources.server_tools_found
import com.nadi2.client.ui.resources.server_tools_more
import com.nadi2.client.ui.resources.server_transport
import com.nadi2.client.ui.resources.server_unreachable
import com.nadi2.client.ui.resources.server_url
import com.nadi2.client.ui.resources.server_verbatim
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.Url
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val MAX_URL = 2048
private const val MAX_DESCRIPTION = 2000
private const val MAX_HEADERS = 20

/** How a custom server knows the person. */
internal enum class ServerAuth { NONE, SIGN_IN, TOKEN, HEADER }

private class HeaderRow {
    val name = TextFieldState()
    val value = TextFieldState()
}

/** Whether [text] is a whole web address; which ones it can reach is the server's to say. */
internal fun isServerUrl(text: String): Boolean {
    val url = text.trim()
    if (!url.startsWith("https://") && !url.startsWith("http://") || url.any { it.isWhitespace() }) return false
    return url.substringAfter("://").isNotEmpty() && runCatching { Url(url).host.isNotEmpty() }.getOrDefault(false)
}

private val TextFieldState.words: String get() = text.toString().trim()

/**
 * "Connect a custom MCP server": its name and address, how it knows the person, and a test that
 * saves nothing. Any change after a test clears what it found. One that signs people in is saved
 * first, then signed in to.
 */
@Composable
internal fun AddServerDialog(model: AppsViewModel, redirectUri: String, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val busy by model.busy.collectAsState()
    val name = rememberTextFieldState()
    val url = rememberTextFieldState()
    val token = rememberTextFieldState()
    val clientId = rememberTextFieldState()
    val clientSecret = rememberTextFieldState()
    val scopes = rememberTextFieldState()
    val headers = remember { mutableStateListOf<HeaderRow>() }
    var transport by remember { mutableStateOf(ServerTransport.STREAMABLE_HTTP) }
    var auth by remember { mutableStateOf(ServerAuth.NONE) }
    var clientOpen by remember { mutableStateOf(false) }
    var headersOpen by remember { mutableStateOf(false) }
    var tested by remember { mutableStateOf<ServerTest?>(null) }
    var testing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val access = {
        ServerAccess(
            transport, url.words,
            headers.mapNotNull { row -> row.name.words.takeIf { it.isNotEmpty() }?.let { it to row.value.words } }.toMap(),
            token.words.takeIf { auth == ServerAuth.TOKEN && it.isNotEmpty() },
        )
    }
    LaunchedEffect(Unit) { snapshotFlow { access() }.drop(1).collect { tested = null; error = null } }
    val urlOk = isServerUrl(url.words)
    val on = !busy && !testing
    val save = {
        if (on && urlOk && name.words.isNotEmpty()) {
            error = null
            val client = clientId.words.takeIf { auth == ServerAuth.SIGN_IN && it.isNotEmpty() }
                ?.let { ServerClient(it, clientSecret.words.ifEmpty { null }, scopes.words.ifEmpty { null }) }
            model.addServer(name.words, access(), signsIn = auth == ServerAuth.SIGN_IN, client) { outcome ->
                when (outcome) {
                    is ConnectOutcome.Failed -> error = outcome.message
                    is ConnectOutcome.KeyRefused -> error = outcome.message
                    else -> onDismiss()
                }
            }
        }
    }
    FormDialog(stringResource(Res.string.server_add_title), onDismiss) {
        val nameWord = stringResource(Res.string.server_name)
        LabelledField(nameWord) { ProviderField(name, nameWord, enabled = on, focuses = true, words = true, inputTransformation = InputTransformation.maxLength(MAX_ACCOUNT_NAME)) }
        UrlField(url, on)
        TransportField(transport, on) { transport = it }
        val authWord = stringResource(Res.string.server_auth)
        LabelledField(authWord) {
            SelectField(
                authWord,
                listOf(
                    SelectOption(ServerAuth.NONE.name, stringResource(Res.string.server_auth_none)),
                    SelectOption(ServerAuth.SIGN_IN.name, stringResource(Res.string.server_auth_sign_in)),
                    SelectOption(ServerAuth.TOKEN.name, stringResource(Res.string.server_auth_token)),
                    SelectOption(ServerAuth.HEADER.name, stringResource(Res.string.server_auth_header)),
                ),
                auth.name,
                {
                    auth = ServerAuth.valueOf(it)
                    tested = null
                    if (auth == ServerAuth.HEADER && headers.isEmpty()) headers += HeaderRow()
                },
                enabled = on,
            )
        }
        if (auth == ServerAuth.TOKEN) Secret(token, stringResource(Res.string.server_token), on)
        if (auth == ServerAuth.SIGN_IN) {
            Disclosure(stringResource(Res.string.server_client), clientOpen) { clientOpen = it }
            if (clientOpen) {
                Text(stringResource(Res.string.server_client_text), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
                ClientFields(redirectUri, clientId, clientSecret, scopes, on)
            }
        }
        val headerFields = auth == ServerAuth.HEADER
        if (!headerFields) Disclosure(stringResource(Res.string.provider_headers), headersOpen) { headersOpen = it }
        if (headerFields || headersOpen) HeaderRows(headers, on)
        tested?.let { TestResult(it) }
        error?.let { ErrorLine(it) }
        Nadi2Button(
            stringResource(Res.string.server_test),
            {
                testing = true
                error = null
                scope.launch {
                    when (val answer = model.store.api.servers.test(access())) {
                        is Nadi2Result.Success -> tested = answer.value
                        is Nadi2Result.Failure -> error = answer.error.said
                    }
                    testing = false
                }
            },
            if (Nadi2Theme.isDesktop) Modifier else Modifier.fillMaxWidth(), variant = ButtonVariant.OUTLINE, pill = !Nadi2Theme.isDesktop, enabled = on && urlOk, busy = testing,
        )
        FormButtons(stringResource(if (auth == ServerAuth.SIGN_IN) Res.string.app_save_sign_in else Res.string.app_save), save, onDismiss, enabled = urlOk && name.words.isNotEmpty() && !testing, busy = busy)
    }
}

@Composable
private fun UrlField(url: TextFieldState, enabled: Boolean, help: String? = null) {
    val word = stringResource(Res.string.server_url)
    LabelledField(word, help = help) {
        ProviderField(url, word, placeholder = "https://example.com/mcp", pastes = true, mono = true, enabled = enabled, inputTransformation = InputTransformation.maxLength(MAX_URL))
    }
}

@Composable
private fun TransportField(value: ServerTransport, enabled: Boolean, onChange: (ServerTransport) -> Unit) {
    LabelledField(stringResource(Res.string.server_transport)) {
        SegmentedControl(
            listOf(Segment(ServerTransport.STREAMABLE_HTTP, "Streamable HTTP"), Segment(ServerTransport.SSE, "SSE")), value, { if (enabled && it != null) onChange(it) }, Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Secret(state: TextFieldState, label: String, enabled: Boolean, saved: Boolean = false) = LabelledField(label) {
    ProviderField(state, label, placeholder = if (saved) stringResource(Res.string.app_stored) else "", secret = true, mono = true, enabled = enabled)
}

@Composable
private fun Exact(state: TextFieldState, label: String, enabled: Boolean) = LabelledField(label) { ProviderField(state, label, mono = true, enabled = enabled) }

@Composable
private fun ClientFields(redirectUri: String, id: TextFieldState, secret: TextFieldState, scopes: TextFieldState, enabled: Boolean, savedSecret: Boolean = false) {
    CopyField(stringResource(Res.string.client_redirect), redirectUri)
    Exact(id, stringResource(Res.string.client_id), enabled)
    Secret(secret, stringResource(Res.string.client_secret_optional), enabled, savedSecret)
    Exact(scopes, stringResource(Res.string.server_scopes), enabled)
}

@Composable
private fun HeaderRows(rows: MutableList<HeaderRow>, enabled: Boolean) {
    val name = stringResource(Res.string.provider_header_name)
    val value = stringResource(Res.string.provider_header_value)
    LabelledField(stringResource(Res.string.provider_headers)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { row ->
                key(row) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProviderField(row.name, name, Modifier.weight(1f), placeholder = name, mono = true, enabled = enabled)
                        ProviderField(row.value, value, Modifier.weight(1f), placeholder = value, secret = true, pastes = false, mono = true, enabled = enabled)
                        Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.provider_header_remove), { rows.remove(row) }, tint = Nadi2Theme.colors.mutedForeground, iconSize = if (Nadi2Theme.isDesktop) 16.dp else 20.dp)
                    }
                }
            }
            if (rows.size < MAX_HEADERS) Nadi2Button(stringResource(Res.string.provider_header_add), { rows += HeaderRow() }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.Plus, enabled = enabled)
        }
    }
}

/** What a test found: the server's first tools, that it asks for a sign-in, or why it could not be reached. */
@Composable
private fun TestResult(test: ServerTest) {
    val colors = Nadi2Theme.colors
    if (!test.works && !test.needsSignIn) return ErrorLine(test.message ?: stringResource(Res.string.server_unreachable))
    Row(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Nadi2Icon(if (test.works) Nadi2Icons.Check else Nadi2Icons.KeyRound, 16.dp, if (test.works) colors.success else colors.mutedForeground, Modifier.padding(top = 2.dp))
        Column {
            Text(
                if (test.works) pluralStringResource(Res.plurals.server_tools_found, test.tools.size, test.tools.size) else stringResource(Res.string.server_needs_sign_in),
                color = colors.foreground, style = Nadi2Theme.type.body,
            )
            val first = test.tools.take(SHOWN_TOOLS)
            val more = test.tools.size - first.size
            if (first.isNotEmpty()) Text(
                first.joinToString(", ") + if (more > 0) " " + stringResource(Res.string.server_tools_more, more) else "",
                color = colors.mutedForeground, style = Nadi2Theme.type.secondary,
            )
        }
    }
}

private const val SHOWN_TOOLS = 3

/** A custom server's settings: its name, what bots use it for, and under More settings the rest. */
@Composable
internal fun EditServerDialog(model: AppsViewModel, account: AppAccount, onDismiss: () -> Unit) {
    var settings by remember { mutableStateOf<ServerSettings?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(tries) {
        failed = null
        when (val answer = model.store.api.servers.settings(account.id)) {
            is Nadi2Result.Success -> settings = answer.value
            is Nadi2Result.Failure -> failed = answer.error.said
        }
    }
    FormDialog(stringResource(Res.string.server_edit_title, account.name), onDismiss) {
        val read = settings
        if (read != null) EditServer(model, account, read, onDismiss)
        else failed?.let {
            ErrorLine(it)
            LinkText(stringResource(Res.string.apps_try_again), { tries++ })
        } ?: Box(Modifier.fillMaxWidth().height(120.dp)) { Spinner() }
    }
}

@Composable
private fun EditServer(model: AppsViewModel, account: AppAccount, saved: ServerSettings, onDismiss: () -> Unit) {
    val savedHeader = saved.headerKeys.firstOrNull().orEmpty()
    val name = rememberTextFieldState(saved.name)
    val description = rememberTextFieldState(account.description)
    val url = rememberTextFieldState(saved.endpoint)
    val token = rememberTextFieldState()
    val header = rememberTextFieldState(savedHeader)
    val headerValue = rememberTextFieldState()
    val clientId = rememberTextFieldState(saved.client.clientId.orEmpty())
    val clientSecret = rememberTextFieldState()
    val scopes = rememberTextFieldState()
    val params = rememberTextFieldState()
    var transport by remember { mutableStateOf(saved.transport) }
    var verbatim by remember { mutableStateOf(saved.verbatimResults) }
    var advanced by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val on = !saving
    val edit = ServerEdit(
        saved.revision, name.words, transport, url.words, token.words, header.words, headerValue.words, clientId.words, clientSecret.words, scopes.words, params.words, verbatim,
    )
    val unchanged = ServerEdit(saved.revision, name.words, saved.transport, saved.endpoint, "", savedHeader, "", saved.client.clientId.orEmpty(), "", "", "", saved.verbatimResults)
    // A saved header's value is not known here, so another name needs its own.
    val headerAsks = header.words.isNotEmpty() && header.words != savedHeader && headerValue.words.isEmpty()
    val ready = name.words.isNotEmpty() && isServerUrl(url.words) && !headerAsks
    val nameWord = stringResource(Res.string.server_name)
    LabelledField(nameWord) { ProviderField(name, nameWord, enabled = on, words = true, inputTransformation = InputTransformation.maxLength(MAX_ACCOUNT_NAME)) }
    val about = stringResource(Res.string.server_about)
    LabelledField(about) {
        Nadi2TextField(description, stringResource(Res.string.server_about_hint), enabled = on, singleLine = false, minHeight = 64.dp, inputTransformation = InputTransformation.maxLength(MAX_DESCRIPTION), label = about)
    }
    UrlField(url, on && saved.addressFrom == null, help = saved.addressFrom?.let { stringResource(Res.string.server_address_from, it) })
    TransportField(transport, on && saved.addressFrom == null) { transport = it }
    Disclosure(stringResource(Res.string.provider_advanced), advanced) { advanced = it }
    if (advanced) {
        Secret(token, stringResource(Res.string.server_token_optional), on, saved.hasSecret)
        Exact(header, stringResource(Res.string.server_header_name), on)
        LabelledField(stringResource(Res.string.server_header_value), error = if (headerAsks) stringResource(Res.string.server_header_value_needed) else null) {
            ProviderField(headerValue, stringResource(Res.string.server_header_value), placeholder = if (savedHeader.isNotEmpty() && header.words == savedHeader) stringResource(Res.string.app_stored) else "", secret = true, mono = true, enabled = on)
        }
        val keptClient = saved.client.clientId != null && clientId.words == saved.client.clientId
        ClientFields(saved.client.redirectUri, clientId, clientSecret, scopes, on, savedSecret = keptClient)
        Exact(params, stringResource(Res.string.server_params), on)
        val whole = stringResource(Res.string.server_verbatim)
        SettingsSection(null) { row(whole, trailing = SettingsTrailing.Switch(verbatim, on) { verbatim = it }) }
    }
    error?.let { ErrorLine(it) }
    FormButtons(stringResource(Res.string.app_save), {
        saving = true
        error = null
        scope.launch {
            val about = description.words.takeIf { it != account.description }
            when (val answer = model.store.saveServer(account.id, edit.takeIf { it != unchanged }, name.words, about)) {
                is Nadi2Result.Success -> onDismiss()
                is Nadi2Result.Failure -> error = answer.error.said
            }
            saving = false
        }
    }, onDismiss, enabled = ready && on, busy = saving)
}

/** What a person can add of their own, from "Add custom": a menu on a computer, and a sheet on a phone. */
@Composable
internal fun AddCustomDialogs(model: AppsViewModel) {
    val adding by model.adding.collectAsState()
    val state by model.state.collectAsState()
    when (adding) {
        AddCustom.SERVER -> AddServerDialog(model, state.redirectUri.orEmpty()) { model.add(null) }
        AddCustom.SKILL_FROM_GITHUB -> ImportSkillDialog(model.skills) { model.add(null) }
        AddCustom.SKILL -> WriteSkillDialog(model.skills) { model.add(null) }
        null -> Unit
    }
}

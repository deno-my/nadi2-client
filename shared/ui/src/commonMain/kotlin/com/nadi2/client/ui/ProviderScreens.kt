package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.data.bots.ModelAccount
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.models.ConnectionKind
import com.nadi2.client.data.models.MAX_SERVER_HEADERS
import com.nadi2.client.data.models.ProviderCatalog
import com.nadi2.client.data.models.ProviderConnection
import com.nadi2.client.data.models.ProviderOffer
import com.nadi2.client.data.models.ProviderRepository
import com.nadi2.client.data.models.RoutingField
import com.nadi2.client.data.models.ServerProtocol
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2Switch
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToLong

/** A form is no wider than this on a computer. */
private val FormWidth = 560.dp

/** The title of a provider page. */
@Composable
internal fun providerPageTitle(state: ProvidersUiState): String = when (val page = state.page) {
    ProviderPage.Connected -> stringResource(Res.string.settings_models)
    ProviderPage.Choose -> stringResource(Res.string.provider_connect_title)
    is ProviderPage.Connect -> stringResource(Res.string.provider_connect_named, page.form.offer?.name.orEmpty())
    is ProviderPage.Server -> if (page.form.readyMade) stringResource(Res.string.provider_connect_named, page.form.offer?.name.orEmpty()) else stringResource(Res.string.provider_custom)
    is ProviderPage.Reconnect -> stringResource(Res.string.provider_sign_in_again)
    is ProviderPage.Detail -> state.connection(page.connectionId)?.name.orEmpty()
    is ProviderPage.ReplaceKey -> stringResource(Res.string.provider_replace_key)
    is ProviderPage.Limits -> page.model.label
    ProviderPage.OwnModels -> stringResource(Res.string.own_models_all)
}

/**
 * The shown provider page without its title, and the question over it. [underConnected] follows the list of what is connected.
 * [ownModels] is the list of every bot and routine with a model of its own.
 * [onCredit] adds credit on a computer, and opens it on a phone.
 */
@Composable
internal fun ProviderPageContent(viewModel: ProvidersViewModel, state: ProvidersUiState, onCredit: (() -> Unit)? = null, ownModels: OwnModelsViewModel? = null, underConnected: @Composable () -> Unit = {}) {
    val desktop = Nadi2Theme.isDesktop
    val catalog = state.catalog
    if (catalog == null) {
        if (state.error == null) Spinner() else RetryLine(state.error.text(), viewModel::load)
        return
    }
    val page = state.page
    val wide = page == ProviderPage.Connected || page == ProviderPage.Choose || page == ProviderPage.OwnModels
    val gap = when (page) {
        ProviderPage.Choose -> 16.dp
        is ProviderPage.Detail -> if (desktop) 20.dp else 16.dp
        is ProviderPage.Limits -> 18.dp
        else -> if (desktop) 24.dp else 22.dp
    }
    // What a page remembers, as an open menu, is not the next page's.
    key(page) {
        Column(if (wide) Modifier.fillMaxWidth() else Modifier.widthIn(max = FormWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            when (page) {
                ProviderPage.Connected -> {
                    ConnectedProvidersPage(viewModel, catalog, onCredit)
                    underConnected()
                    ownModels?.let { OwnModelsRow(it, viewModel::openOwnModels) }
                }
                ProviderPage.Choose -> ChooseProviderPage(viewModel, catalog)
                is ProviderPage.Connect -> ConnectPage(viewModel, state, page.form)
                is ProviderPage.Server -> ServerForm(viewModel, page.form)
                is ProviderPage.Reconnect -> state.connection(page.connectionId)?.let { SignInSteps(viewModel, state, catalog.offerOf(it), it) }
                is ProviderPage.Detail -> state.connection(page.connectionId)?.let { DetailPage(viewModel, state, it, page.form) }
                is ProviderPage.ReplaceKey -> state.connection(page.connectionId)?.let { ReplaceKeyPage(viewModel, it, page.form) }
                is ProviderPage.Limits -> state.connection(page.connectionId)?.let { LimitsPage(viewModel, it, page) }
                ProviderPage.OwnModels -> ownModels?.let { OwnModelsPage(it) }
            }
        }
    }
    state.disconnecting?.let { DisconnectDialog(viewModel, state, it) }
}

/**
 * "+ Provider" on a phone: the provider screens in a sheet over the model picker, from the list to
 * choose from. Back on that list closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProviderSheet(viewModel: ProvidersViewModel, state: ProvidersUiState, onDismiss: () -> Unit) {
    val close = {
        viewModel.toRoot()
        onDismiss()
    }
    Nadi2BottomSheet(close) {
        ProviderSheetContent(viewModel, state, Modifier.fillMaxHeight(SHEET_HEIGHT).imePadding()) { if (!viewModel.back()) close() }
    }
}

/** [ProviderSheet] with a view model of its own, which lasts while the sheet is open. With [setsMainModel] what is connected becomes the main model. */
@Composable
internal fun ProviderSheetHost(repository: ProviderRepository, onConnected: (connectionId: String) -> Unit, onDismiss: () -> Unit, setsMainModel: Boolean = false) {
    val connected by rememberUpdatedState(onConnected)
    val dismiss by rememberUpdatedState(onDismiss)
    val viewModel = viewModel(key = "provider-sheet") {
        ProvidersViewModel(repository, ProviderPage.Choose, setsMainModel = setsMainModel)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.load() }
    LaunchedEffect(state.connected) {
        state.connected?.let {
            viewModel.connectedSeen()
            connected(it.id)
            dismiss()
        }
    }
    ProviderSheet(viewModel, state, onDismiss)
}

/** How much of the screen the sheet takes: 770 of an iPhone's 844 points. */
private const val SHEET_HEIGHT = 0.912f

@Composable
internal fun ProviderSheetContent(viewModel: ProvidersViewModel, state: ProvidersUiState, modifier: Modifier = Modifier, onBack: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm)) {
        Box(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 6.dp)) {
            Text(
                providerPageTitle(state),
                Modifier.align(Alignment.Center).padding(horizontal = 48.dp).semantics { heading() },
                color = Nadi2Theme.colors.foreground,
                style = sized(17, 22).copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, Modifier.align(Alignment.CenterStart), iconSize = 24.dp)
        }
        key(state.page) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp)) { ProviderPageContent(viewModel, state) }
        }
    }
}

// ---- what is connected ----

@Composable
private fun ColumnScope.ConnectedProvidersPage(viewModel: ProvidersViewModel, catalog: ProviderCatalog, onCredit: (() -> Unit)?) {
    val desktop = Nadi2Theme.isDesktop
    val tile = if (desktop) 32.dp else 36.dp
    val title = stringResource(Res.string.providers_title)
    val add = stringResource(Res.string.provider_connect_title)
    val builtIn = stringResource(Res.string.provider_credit_built_in)
    val balance = catalog.credit?.balanceUsd?.let { stringResource(Res.string.provider_credit_left, dollars(it)) }
    val working = stringResource(Res.string.provider_connected)
    val broken = stringResource(Res.string.provider_sign_in_again)
    val rows = catalog.connections.map { it to it.summary() }
    val link = Nadi2Theme.colors.link
    Column {
        if (desktop) {
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline)
                Nadi2Button(add, viewModel::openChoose, size = ButtonSize.SMALL, icon = Nadi2Icons.Plus)
            }
        }
        if (catalog.credit != null || rows.isNotEmpty()) {
            SettingsSection(title.takeUnless { desktop }) {
                if (catalog.credit != null) {
                    val trailing = SettingsTrailing.Custom {
                        if (balance != null) Text(balance, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
                        when {
                            onCredit == null -> Unit
                            desktop -> Nadi2Button(stringResource(Res.string.billing_add_credit), onCredit, Modifier.padding(start = 12.dp), ButtonVariant.SECONDARY, ButtonSize.SMALL)
                            else -> Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, Nadi2Theme.colors.faintForeground)
                        }
                    }
                    row(ModelCatalog.CREDIT_NAME, subtitle = builtIn, leading = { ProviderTile(ModelAccount.CREDIT, ModelCatalog.CREDIT_NAME, tile) }, trailing = trailing, onClick = onCredit.takeUnless { desktop })
                }
                for ((connection, summary) in rows) {
                    val status = if (connection.needsSignIn) broken else working
                    custom { ConnectionRow(connection, summary, status) { viewModel.openConnection(connection) } }
                }
            }
        }
    }
    if (!desktop) SettingsSection(null) { row(add, icon = Nadi2Icons.Plus, titleColor = link, iconTint = link, onClick = viewModel::openChoose) }
}

/** A connection with its status: at the end on a computer, before the rest on a phone, where names are long. */
@Composable
private fun ConnectionRow(connection: ProviderConnection, summary: String, status: String, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val statusInk = if (connection.needsSignIn) colors.warning else colors.mutedForeground
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = if (desktop) 8.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        ProviderTile(connection.provider, connection.providerName, if (desktop) 32.dp else 36.dp)
        Column(Modifier.weight(1f)) {
            Text(connection.providerName, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row {
                if (!desktop) Text(if (summary.isEmpty()) status else "$status, ", color = statusInk, style = sized(14, 18).copy(fontWeight = if (connection.needsSignIn) FontWeight.Medium else FontWeight.Normal), maxLines = 1)
                if (summary.isNotEmpty()) Text(summary, color = colors.mutedForeground, style = if (desktop) Nadi2Theme.type.caption else sized(14, 18), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (desktop) Text(status, color = statusInk, style = sized(13, 18))
        Nadi2Icon(Nadi2Icons.ChevronRight, if (desktop) 16.dp else 18.dp, colors.faintForeground)
    }
}

/** What tells a connection apart: its name and that it is a key, the account signed in, or the server. */
@Composable
private fun ProviderConnection.summary(): String = when (kind) {
    ConnectionKind.API_KEY -> listOfNotNull(label, stringResource(Res.string.provider_api_key)).joinToString(", ")
    ConnectionKind.SERVER -> label ?: host.orEmpty()
    else -> label.orEmpty()
}

/** "12.40" for 12.4. */
internal fun dollars(amount: Double): String {
    val cents = (amount.coerceAtLeast(0.0) * 100).roundToLong()
    return "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
}

// ---- choosing one ----

@Composable
private fun ColumnScope.ChooseProviderPage(viewModel: ProvidersViewModel, catalog: ProviderCatalog) {
    val desktop = Nadi2Theme.isDesktop
    val query = rememberTextFieldState()
    SearchField(query, placeholder = stringResource(Res.string.provider_search), onClear = { query.clearText() })
    val words = query.text.trim().toString()
    if (words.isNotEmpty()) {
        val found = catalog.choices.filter { it.name.contains(words, ignoreCase = true) || it.provider.contains(words, ignoreCase = true) }
        if (found.isEmpty()) Text(stringResource(Res.string.provider_none_found), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary) else OfferGroup(null, found, viewModel::choose)
        return
    }
    catalog.customServer?.let { server ->
        val title = stringResource(Res.string.provider_custom)
        val body = stringResource(Res.string.provider_custom_body)
        SettingsSection(null) {
            row(title, subtitle = body, trailing = SettingsTrailing.Chevron, onClick = { viewModel.choose(server) }, leading = {
                Box(Modifier.size(if (desktop) 30.dp else 34.dp).clip(CircleShape).background(Nadi2Theme.colors.secondary), contentAlignment = Alignment.Center) {
                    Nadi2Icon(Nadi2Icons.Link, if (desktop) 15.dp else 17.dp, Nadi2Theme.colors.foreground)
                }
            })
        }
    }
    val (popular, others) = catalog.choices.partition { it.popular }
    if (popular.isNotEmpty()) OfferGroup(stringResource(Res.string.provider_popular), popular, viewModel::choose)
    if (others.isNotEmpty()) OfferGroup(stringResource(Res.string.provider_all), others, viewModel::choose)
}

@Composable
private fun OfferGroup(title: String?, offers: List<ProviderOffer>, onChoose: (ProviderOffer) -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    SettingsSection(title) {
        for (offer in offers) custom {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoose(offer) }.heightIn(min = if (desktop) 44.dp else 50.dp).padding(horizontal = 16.dp, vertical = if (desktop) 6.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
            ) {
                ProviderTile(if (offer.isServer) "" else offer.provider, offer.name, if (desktop) 28.dp else 34.dp)
                Text(offer.name, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(if (offer.signsIn && offer.takesKey) Res.string.provider_by_both else if (offer.signsIn) Res.string.provider_by_sign_in else Res.string.provider_api_key),
                    color = colors.mutedForeground,
                    style = if (desktop) sized(13, 18) else sized(15, 20),
                    maxLines = 1,
                )
                Nadi2Icon(Nadi2Icons.ChevronRight, if (desktop) 16.dp else 18.dp, colors.faintForeground)
            }
        }
    }
}

// ---- connecting ----

/** A main button: across the page on a phone, as wide as its words on a computer. */
@Composable
private fun PageButton(
    text: String,
    onClick: () -> Unit,
    variant: ButtonVariant = ButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    Nadi2Button(text, onClick, if (Nadi2Theme.isDesktop) Modifier else Modifier.fillMaxWidth(), variant = variant, icon = icon, enabled = enabled, busy = busy)
}

@Composable
private fun ColumnScope.ConnectPage(viewModel: ProvidersViewModel, state: ProvidersUiState, form: ProviderForm) {
    val offer = form.offer ?: return
    val signIn = state.signIn
    if (!offer.signsIn) return KeyForm(viewModel, form)
    // While a sign-in is under way it has the page to itself.
    if (!offer.takesKey || signIn.attempt != null || signIn.done != null || signIn.submitting) return SignInSteps(viewModel, state, offer, null)
    SignInProblem(signIn)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageButton(
            signInLabel(offer, offer.name), { viewModel.startSignIn(offer) },
            icon = Nadi2Icons.SquareArrowOutUpRight.takeUnless { signIn.starting }, busy = signIn.starting, enabled = !form.busy,
        )
        if (offer.provider == ANTHROPIC) stringResource(Res.string.provider_hint_claude).let { Text(it, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(Modifier.weight(1f), thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
        Text(stringResource(Res.string.provider_or_key), color = Nadi2Theme.colors.faintForeground, style = Nadi2Theme.type.caption)
        HorizontalDivider(Modifier.weight(1f), thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
    }
    KeyForm(viewModel, form, ButtonVariant.SECONDARY)
}

@Composable
private fun RoutingFields(form: ProviderForm) {
    for ((field, text) in form.routing) {
        val label = stringResource(
            when (field) {
                RoutingField.ACCOUNT -> Res.string.provider_account_id
                RoutingField.GATEWAY -> Res.string.provider_gateway_id
                RoutingField.PROJECT -> Res.string.provider_project_id
                RoutingField.REGION -> Res.string.provider_region
            },
        )
        LabelledField(label) { ProviderField(text, label, mono = true, enabled = !form.busy) }
    }
}

@Composable
private fun KeyForm(viewModel: ProvidersViewModel, form: ProviderForm, variant: ButtonVariant = ButtonVariant.PRIMARY) {
    val offer = form.offer ?: return
    RoutingFields(form)
    val label = stringResource(Res.string.provider_api_key)
    LabelledField(label, help = stringResource(Res.string.provider_key_help), error = form.error?.text()) {
        ProviderField(form.key, label, focuses = !offer.signsIn && form.routing.isEmpty(), placeholder = stringResource(Res.string.provider_key_placeholder), secret = true, enabled = !form.busy, failed = form.error != null, onSubmit = { viewModel.save(form) })
    }
    if (offer.models.isNotEmpty()) {
        val model = stringResource(Res.string.provider_model)
        LabelledField(model) { SelectField(model, offer.models.map { SelectOption(it.id, it.label) }, form.modelId.orEmpty(), { form.modelId = it }, enabled = !form.busy) }
    }
    if (offer.retentionControl) SettingsSection(null) { custom { RetentionRow(form.zeroRetention, { form.zeroRetention = it }, !form.busy, stringResource(Res.string.provider_retention_body)) } }
    PageButton(stringResource(if (form.busy) Res.string.provider_checking else Res.string.provider_connect), { viewModel.save(form) }, variant, enabled = form.ready, busy = form.busy)
}

@Composable
private fun RetentionRow(on: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean, body: String? = null) =
    SwitchRow(stringResource(Res.string.provider_retention), on, onChange, enabled, body)

@Composable
private fun SwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true, body: String? = null) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.foreground, style = Nadi2Theme.type.body)
            body?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
        }
        Nadi2Switch(on, onChange, enabled = enabled)
    }
}

// ---- signing in ----

private const val ANTHROPIC = "anthropic"
private const val CHATGPT = "openai-codex"

/** "Sign in with Claude": the server says it in English only, so what follows "with" is taken from it. */
@Composable
private fun signInLabel(offer: ProviderOffer?, name: String): String =
    stringResource(Res.string.provider_sign_in_with, offer?.signInLabel?.substringAfter("Sign in with ", "")?.ifBlank { null } ?: name)

/** Opens a page of the provider's in the browser. */
private fun UriHandler.open(url: String) {
    runCatching { openUri(url) }
}

@Composable
private fun SignInProblem(signIn: ProviderSignInState) {
    val error = signIn.error ?: return
    ProviderNotice(Nadi2Icons.CircleAlert, Nadi2Theme.colors.destructive, error.text(), stringResource(Res.string.provider_nothing_connected))
}

private enum class SignInStepState { DONE, NOW, NEXT, BUSY }

/**
 * Signing in at a provider, one step at a time: a setting to turn on there when it needs one, the
 * code to type there or to paste from it, and that it worked. [connection] is signed in again.
 */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun ColumnScope.SignInSteps(viewModel: ProvidersViewModel, state: ProvidersUiState, offer: ProviderOffer?, connection: ProviderConnection?) {
    val browser = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val signIn = state.signIn
    signIn.done?.let { return SignInDone(viewModel, state.connection(it), connection?.provider ?: offer?.provider.orEmpty()) }
    val attempt = signIn.attempt
    val name = connection?.providerName ?: offer?.name.orEmpty()
    val label = signInLabel(offer, name)
    val start = { viewModel.startSignIn(offer, connection) }
    // A page that shows a code to paste opens by itself; one that asks for a code waits until it was seen.
    LaunchedEffect(attempt?.id) { viewModel.pageToOpen()?.let(browser::open) }
    if (attempt == null && !signIn.submitting) {
        SignInProblem(signIn)
        if (signIn.error == null && offer?.provider == CHATGPT) stringResource(Res.string.provider_hint_chatgpt).let { Text(it, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body) }
    }
    val setup = offer?.setup
    // Once the provider gave a code, its setting was on.
    val setupDone = signIn.begun || attempt != null
    Column {
        var number = 1
        if (setup != null) {
            SignInStep(number++, if (setupDone) SignInStepState.DONE else SignInStepState.NOW, setup.label, note = setup.note.takeUnless { setupDone }) {
                if (!setupDone) StepAction { Nadi2Button(stringResource(Res.string.provider_open_settings), { browser.open(setup.url) }, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.SquareArrowOutUpRight) }
            }
        }
        when {
            attempt == null -> {
                SignInStep(number, if (signIn.submitting) SignInStepState.BUSY else if (setup != null && !setupDone) SignInStepState.NEXT else SignInStepState.NOW, if (setup != null) stringResource(Res.string.provider_get_code) else label, last = true) {
                    if (!signIn.submitting) StepAction { Nadi2Button(label, start, icon = Nadi2Icons.SquareArrowOutUpRight.takeIf { setup == null }, enabled = !signIn.starting) }
                }
            }
            attempt.userCode != null -> {
                val code = attempt.userCode.orEmpty()
                SignInStep(number++, SignInStepState.NOW, stringResource(Res.string.provider_enter_code, attempt.place)) {
                    Text(
                        code,
                        Modifier.padding(top = 10.dp),
                        color = Nadi2Theme.colors.foreground,
                        style = (if (Nadi2Theme.isDesktop) sized(26, 34) else sized(30, 38)).copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, letterSpacing = 0.14.em),
                    )
                    StepAction {
                        Nadi2Button(stringResource(Res.string.provider_copy_open), {
                            clipboard.setText(AnnotatedString(code))
                            browser.open(attempt.url)
                        }, icon = Nadi2Icons.Copy)
                    }
                }
                val minutes = ((attempt.expiresInSeconds + 59) / 60).toInt()
                SignInStep(number, SignInStepState.BUSY, stringResource(Res.string.provider_waiting), note = pluralStringResource(Res.plurals.provider_expires, minutes, minutes), last = true) {
                    LinkText(stringResource(Res.string.provider_new_code), start, Modifier.padding(top = 8.dp))
                }
            }
            else -> {
                SignInStep(number++, SignInStepState.DONE, stringResource(Res.string.provider_sign_in_at, attempt.place)) {
                    StepAction {
                        Nadi2Button(stringResource(Res.string.provider_open_again, attempt.place), { browser.open(attempt.url) }, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.SquareArrowOutUpRight)
                    }
                }
                SignInStep(number, if (signIn.submitting) SignInStepState.BUSY else SignInStepState.NOW, stringResource(Res.string.provider_paste_code_title), last = true) {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val field = stringResource(Res.string.provider_paste_code)
                        ProviderField(viewModel.pastedCode, field, focuses = true, placeholder = field, pastes = true, mono = true, enabled = !signIn.submitting, failed = signIn.error != null, onSubmit = viewModel::submitCode)
                        signIn.error?.let { Text(it.text(), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption) }
                        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Nadi2Button(stringResource(Res.string.provider_submit), viewModel::submitCode, enabled = !signIn.submitting && viewModel.pastedCode.text.isNotBlank())
                            LinkText(stringResource(Res.string.provider_start_over), start)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepAction(content: @Composable () -> Unit) = Box(Modifier.padding(top = 12.dp)) { content() }

@Composable
private fun SignInStep(number: Int, state: SignInStepState, title: String, note: String? = null, last: Boolean = false, content: @Composable ColumnScope.() -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val mark = if (desktop) 22.dp else 26.dp
    val (fill, ink) = when (state) {
        SignInStepState.DONE -> colors.success to Color.White
        SignInStepState.NOW -> colors.primary to colors.primaryForeground
        else -> colors.secondary to colors.mutedForeground
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(mark).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
                when (state) {
                    SignInStepState.DONE -> Nadi2Icon(Nadi2Icons.Check, mark * 0.6f, ink)
                    SignInStepState.BUSY -> BusyIcon(mark * 0.6f, ink)
                    else -> Text("$number", color = ink, style = (if (desktop) sized(12, 14) else sized(13, 15)).copy(fontWeight = FontWeight.SemiBold))
                }
            }
            if (!last) Box(Modifier.padding(vertical = 6.dp).width(1.5.dp).weight(1f).background(colors.input))
        }
        Column(Modifier.weight(1f).padding(top = if (desktop) 1.dp else 2.dp, bottom = if (last) 0.dp else 24.dp)) {
            Text(title, color = if (state == SignInStepState.NEXT) colors.mutedForeground else colors.foreground, style = (if (desktop) sized(14, 20) else sized(17, 22)).copy(fontWeight = FontWeight.SemiBold))
            note?.let { Text(it, Modifier.padding(top = 4.dp), color = colors.mutedForeground, style = if (desktop) sized(13, 18) else sized(15, 20)) }
            content()
        }
    }
}

@Composable
private fun ColumnScope.SignInDone(viewModel: ProvidersViewModel, connection: ProviderConnection?, provider: String) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (desktop) 60.dp else 70.dp, bottom = if (desktop) 24.dp else 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.padding(bottom = 12.dp)) {
            ProviderTile(provider, connection?.providerName ?: provider, 72.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(28.dp).clip(CircleShape).background(if (desktop) colors.background else colors.dialog).padding(3.dp).clip(CircleShape).background(colors.success),
                contentAlignment = Alignment.Center,
            ) { Nadi2Icon(Nadi2Icons.Check, 14.dp, Color.White) }
        }
        Text(stringResource(Res.string.provider_connected), Modifier.semantics { heading() }, color = colors.foreground, style = (if (desktop) sized(17, 24) else sized(20, 26)).copy(fontWeight = FontWeight.SemiBold))
        connection?.label?.let { Text(stringResource(Res.string.provider_signed_in_as, it), color = colors.mutedForeground, style = Nadi2Theme.type.body, textAlign = TextAlign.Center) }
        Text(
            stringResource(Res.string.provider_done_body),
            Modifier.padding(top = 8.dp).widthIn(max = 320.dp),
            color = colors.mutedForeground, style = if (desktop) sized(13, 18) else sized(15, 20), textAlign = TextAlign.Center,
        )
    }
    Box(Modifier.align(Alignment.CenterHorizontally)) { PageButton(stringResource(Res.string.models_done), viewModel::signInSeen) }
}

// ---- custom servers ----

private val ProtocolNames = mapOf(
    ServerProtocol.CHAT_COMPLETIONS to "Chat Completions",
    ServerProtocol.RESPONSES to "Responses",
    ServerProtocol.ANTHROPIC_MESSAGES to "Anthropic Messages",
)

/** A custom server, new or saved, or a ready-made one, whose address is known. */
@Composable
private fun ServerForm(viewModel: ProvidersViewModel, form: ProviderForm) {
    // The server is asked for its models once typing rests, so each letter is not a request.
    LaunchedEffect(form) {
        viewModel.probe(form)
        snapshotFlow { listOf<Any>(form.url.text.toString(), form.keyText, form.protocol, form.headers.map { it.name.text.toString() to it.value.text.toString() }, form.headersChanged) }.drop(1).collectLatest {
            form.addressChanged()
            delay(PROBE_PAUSE_MS)
            viewModel.probe(form)
        }
    }
    val unreachable = form.unreachable
    if (!form.readyMade) {
        val url = stringResource(Res.string.provider_server_url)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LabelledField(url, help = stringResource(Res.string.provider_server_help), error = unreachable?.let { stringResource(Res.string.provider_unreachable) }) {
                ProviderField(form.url, url, placeholder = "https://models.example.com/v1", mono = true, enabled = !form.busy, failed = unreachable != null)
            }
            if (unreachable != null) TryAgain { viewModel.probe(form) }
        }
    }
    val keyLabel = stringResource(Res.string.provider_api_key)
    val saved = form.connection?.hasKey == true
    LabelledField(keyLabel, help = if (form.readyMade) stringResource(Res.string.provider_key_help) else null, error = if (form.readyMade) unreachable?.text() else null) {
        ProviderField(
            form.key, keyLabel, secret = true, enabled = !form.busy, failed = form.readyMade && unreachable != null,
            placeholder = stringResource(if (form.readyMade) Res.string.provider_key_placeholder else if (saved) Res.string.provider_key_saved else Res.string.provider_key_optional),
        )
    }
    if (form.readyMade && unreachable != null) TryAgain { viewModel.probe(form) }
    ServerModel(form)
    AdvancedServer(form)
    form.error?.let { Text(it.text(), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption) }
    PageButton(stringResource(if (form.busy) Res.string.provider_saving else Res.string.provider_save), { viewModel.save(form) }, enabled = form.ready, busy = form.busy)
}

private const val PROBE_PAUSE_MS = 700L

/** The most models listed with a tick box; the model field's menu can be searched for the rest. */
private const val MAX_SERVER_ROWS = 100

@Composable
private fun TryAgain(onClick: () -> Unit) = Nadi2Button(stringResource(Res.string.home_try_again), onClick, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.RefreshCw)

@Composable
private fun ServerModel(form: ProviderForm) {
    val colors = Nadi2Theme.colors
    val label = stringResource(Res.string.provider_model)
    val rows = form.rows
    var typing by remember(form) { mutableStateOf(false) }
    val other = stringResource(Res.string.provider_model_other)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LabelledField(label) {
            if (!typing && form.serverModel in rows) {
                SelectField(label, rows.map { SelectOption(it, it) } + SelectOption("", other), form.serverModel, {
                    form.pickModel(it)
                    if (it.isEmpty()) typing = true
                }, enabled = !form.busy, mono = true)
            } else {
                ProviderField(form.typedModel, label, placeholder = "exact-model-id", mono = true, enabled = !form.busy)
            }
        }
        val found = form.found
        when {
            form.probing -> Text(stringResource(Res.string.provider_finding), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            !found.isNullOrEmpty() -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Nadi2Icon(Nadi2Icons.Check, 14.dp, colors.success)
                Text(pluralStringResource(Res.plurals.provider_found, found.size, found.size), color = colors.success, style = Nadi2Theme.type.caption)
            }
        }
    }
}

@Composable
private fun AdvancedServer(form: ProviderForm) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    var open by remember(form) { mutableStateOf(false) }
    if (open && form.rows.size > 1) {
        val rows = form.rows
        SettingsSection(stringResource(Res.string.provider_enabled_models)) {
            for (id in rows.take(MAX_SERVER_ROWS)) custom {
                val main = id == form.serverModel
                CheckRow(id, main || id in form.enabled, { form.setEnabled(id, it) }, Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 14.dp else 16.dp, vertical = if (Nadi2Theme.isDesktop) 9.dp else 11.dp), enabled = !main && !form.busy, style = monoField())
            }
        }
    }
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { open = !open }.heightIn(min = if (desktop) 24.dp else 44.dp).padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nadi2Icon(if (open) Nadi2Icons.ChevronDown else Nadi2Icons.ChevronRight, if (desktop) 16.dp else 18.dp, colors.mutedForeground)
        Text(stringResource(Res.string.provider_advanced), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium))
    }
    if (!open) return
    val protocol = stringResource(Res.string.provider_protocol)
    LabelledField(protocol) {
        SelectField(protocol, ServerProtocol.entries.map { SelectOption(it.wire, ProtocolNames.getValue(it)) }, form.protocol.wire, { form.protocol = ServerProtocol.of(it) }, enabled = !form.busy)
    }
    val name = stringResource(Res.string.provider_header_name)
    val value = stringResource(Res.string.provider_header_value)
    val remove = stringResource(Res.string.provider_header_remove)
    LabelledField(stringResource(Res.string.provider_headers)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (form.savedHeaders.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.provider_headers_saved, form.savedHeaders.joinToString(", ")), Modifier.weight(1f), color = colors.foreground, style = monoField())
                    Nadi2IconButton(Nadi2Icons.X, remove, form::removeSavedHeaders, tint = colors.mutedForeground, iconSize = if (desktop) 16.dp else 20.dp)
                }
            }
            form.headers.forEach { row ->
                key(row) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProviderField(row.name, name, Modifier.weight(1f), placeholder = name, mono = true, enabled = !form.busy)
                        ProviderField(row.value, value, Modifier.weight(1f), placeholder = value, secret = true, pastes = false, mono = true, enabled = !form.busy)
                        Nadi2IconButton(Nadi2Icons.X, remove, { form.removeHeader(row) }, tint = colors.mutedForeground, iconSize = if (desktop) 16.dp else 20.dp)
                    }
                }
            }
            if (form.headers.size < MAX_SERVER_HEADERS) {
                Nadi2Button(stringResource(Res.string.provider_header_add), form::addHeader, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.Plus, enabled = !form.busy)
            }
        }
    }
}

// ---- one connection ----

@Composable
private fun ProviderHero(connection: ProviderConnection, body: String) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ProviderTile(connection.provider, connection.providerName, if (desktop) 40.dp else 48.dp)
        Column(Modifier.weight(1f)) {
            Text(connection.providerName, color = colors.foreground, style = (if (desktop) sized(16, 22) else sized(19, 24)).copy(fontWeight = FontWeight.SemiBold))
            if (body.isNotEmpty()) Text(body, color = colors.mutedForeground, style = if (desktop) sized(13, 18) else sized(15, 20), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DetailPage(viewModel: ProvidersViewModel, state: ProvidersUiState, connection: ProviderConnection, form: ProviderForm?) {
    val key = connection.kind == ConnectionKind.API_KEY
    ProviderHero(
        connection,
        when (connection.kind) {
            ConnectionKind.API_KEY -> stringResource(Res.string.provider_with_key)
            ConnectionKind.SERVER -> connection.host.orEmpty()
            else -> connection.label ?: stringResource(Res.string.provider_signed_in)
        },
    )
    if (connection.needsSignIn) {
        val signsIn = connection.kind == ConnectionKind.SIGN_IN
        val action = stringResource(if (signsIn) Res.string.provider_sign_in_again else Res.string.provider_replace_key)
        ProviderNotice(Nadi2Icons.TriangleAlert, Nadi2Theme.colors.warning, action, stringResource(if (signsIn) Res.string.provider_broken else Res.string.provider_broken_key)) {
            PageButton(action, { viewModel.openReconnect(connection) })
        }
    }
    NameRow(viewModel, state, connection)
    val retention = state.catalog?.offerOf(connection)?.retentionControl == true
    if (key) {
        val replace = stringResource(Res.string.provider_replace_key)
        SettingsSection(null) {
            row(replace, trailing = SettingsTrailing.Chevron, onClick = { viewModel.openReplaceKey(connection) })
            if (retention) custom { RetentionRow(connection.zeroRetention, { viewModel.setZeroRetention(connection, it) }, !state.saving) }
        }
    }
    state.notice?.let { Text(it.text(), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption) }
    if (form != null) ServerForm(viewModel, form)
    ConnectionModels(viewModel, connection)
    val disconnect = stringResource(Res.string.provider_disconnect)
    val red = Nadi2Theme.colors.destructive
    if (Nadi2Theme.isDesktop) {
        Nadi2Button(disconnect, { viewModel.askDisconnect(connection) }, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Trash2, ink = red)
    } else {
        SettingsSection(null) {
            custom {
                Box(Modifier.fillMaxWidth().clickable(role = Role.Button) { viewModel.askDisconnect(connection) }.heightIn(min = Nadi2Theme.dimens.settingsRowHeight), contentAlignment = Alignment.Center) {
                    Text(disconnect, color = red, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium))
                }
            }
        }
    }
}

@Composable
private fun NameRow(viewModel: ProvidersViewModel, state: ProvidersUiState, connection: ProviderConnection) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val label = stringResource(Res.string.provider_name)
    if (state.renaming) {
        val buttons: @Composable RowScope.() -> Unit = {
            Nadi2Button(stringResource(Res.string.common_cancel), viewModel::cancelRename, variant = ButtonVariant.GHOST, enabled = !state.saving)
            Nadi2Button(stringResource(Res.string.provider_save), { viewModel.rename(connection) }, enabled = !state.saving && viewModel.newName.text.isNotBlank())
        }
        LabelledField(label) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderField(viewModel.newName, label, Modifier.weight(1f), focuses = true, enabled = !state.saving, onSubmit = { viewModel.rename(connection) })
                buttons()
            }
        }
        return
    }
    val rename = stringResource(Res.string.provider_rename)
    SettingsSection(null) {
        custom {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = rename) { viewModel.startRename(connection) }.heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
            ) {
                Text(label, color = colors.foreground, style = Nadi2Theme.type.body)
                Text(connection.label ?: connection.providerName, Modifier.weight(1f), color = colors.mutedForeground, style = if (desktop) sized(13, 18) else sized(15, 20), textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Nadi2Icon(Nadi2Icons.Pencil, if (desktop) 15.dp else 17.dp, colors.faintForeground)
            }
        }
    }
}

/** How many models are listed before "Show all". */
private const val SHOWN_MODELS = 8

/** From how many models on they can be searched. */
private const val SEARCHED_MODELS = 4

@Composable
private fun ConnectionModels(viewModel: ProvidersViewModel, connection: ProviderConnection) {
    val models = connection.models
    if (models.isEmpty()) return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val query = rememberTextFieldState()
    var all by remember { mutableStateOf(false) }
    val words = query.text.trim().toString()
    val found = models.filter { it.label.contains(words, ignoreCase = true) || it.id.contains(words, ignoreCase = true) }
    val shown = if (all) found else found.take(SHOWN_MODELS)
    val more = stringResource(Res.string.provider_show_all, found.size)
    Column(verticalArrangement = Arrangement.spacedBy(if (desktop) 8.dp else 10.dp)) {
        Text(stringResource(Res.string.settings_models), Modifier.padding(start = if (desktop) 0.dp else 16.dp).semantics { heading() }, color = if (desktop) colors.foreground else colors.mutedForeground, style = if (desktop) sized(14, 20).copy(fontWeight = FontWeight.SemiBold) else Nadi2Theme.type.caption)
        if (models.size >= SEARCHED_MODELS) SearchField(query, placeholder = stringResource(Res.string.models_search), onClear = { query.clearText() })
        if (shown.isEmpty()) Text(stringResource(Res.string.bot_models_no_match), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        else SettingsSection(null) {
            for (model in shown) custom {
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { viewModel.openModel(connection, model) }.heightIn(min = if (desktop) 40.dp else 46.dp).padding(horizontal = Nadi2Spacing.lg, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
                ) {
                    Text(model.label, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Nadi2Icon(Nadi2Icons.ChevronRight, if (desktop) 16.dp else 18.dp, colors.faintForeground)
                }
            }
            if (shown.size < found.size) row(more, titleColor = colors.link, onClick = { all = true })
        }
    }
}

@Composable
private fun ReplaceKeyPage(viewModel: ProvidersViewModel, connection: ProviderConnection, form: ProviderForm) {
    ProviderHero(connection, connection.label.orEmpty())
    RoutingFields(form)
    val label = stringResource(Res.string.provider_api_key)
    LabelledField(label, help = stringResource(Res.string.provider_replace_help), error = form.error?.text()) {
        ProviderField(form.key, label, focuses = form.routing.isEmpty(), placeholder = stringResource(Res.string.provider_replace_placeholder), secret = true, enabled = !form.busy, failed = form.error != null, onSubmit = { viewModel.save(form) })
    }
    PageButton(stringResource(if (form.busy) Res.string.provider_checking else Res.string.provider_replace_key), { viewModel.save(form) }, enabled = form.ready, busy = form.busy)
}

@Composable
private fun LimitsPage(viewModel: ProvidersViewModel, connection: ProviderConnection, page: ProviderPage.Limits) {
    val form = page.form
    Text(connection.name, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
    val context = stringResource(Res.string.provider_context)
    LabelledField(context) { ProviderField(form.context, context, placeholder = form.contextDefault?.toString().orEmpty(), number = true, enabled = !form.busy) }
    val output = stringResource(Res.string.provider_output)
    LabelledField(output) { ProviderField(form.output, output, placeholder = form.outputDefault?.toString().orEmpty(), number = true, enabled = !form.busy) }
    if (form.capabilities) {
        val images = stringResource(Res.string.provider_images)
        SettingsSection(null) { custom { SwitchRow(images, form.images, { form.images = it }, !form.busy) } }
    }
    if (form.images) {
        val most = stringResource(Res.string.provider_max_images)
        LabelledField(most) { ProviderField(form.maxImages, most, number = true, enabled = !form.busy) }
    }
    if (form.capabilities) {
        val thinking = stringResource(Res.string.bot_thinking)
        LabelledField(thinking) { SelectField(thinking, form.levels.map { SelectOption(it, thinkingName(it)) }, form.thinking, { form.thinking = it }, enabled = !form.busy) }
    }
    form.error?.let { Text(it.text(), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Nadi2Button(stringResource(Res.string.provider_save), { viewModel.saveLimits(page) }, enabled = form.changed && !form.busy)
        if (form.customized) Nadi2Button(stringResource(Res.string.provider_reset), { viewModel.resetLimits(page) }, variant = ButtonVariant.GHOST, ink = Nadi2Theme.colors.mutedForeground, enabled = !form.busy)
    }
}

@Composable
private fun DisconnectDialog(viewModel: ProvidersViewModel, state: ProvidersUiState, asked: Disconnecting) {
    val connection = state.connection(asked.connectionId) ?: return
    val preview = asked.preview
    val message = buildList {
        add(stringResource(Res.string.provider_disconnect_body))
        if (preview != null && preview.usedBy.isNotEmpty()) {
            val more = preview.usedByTotal - preview.usedBy.size
            add(
                if (more > 0) stringResource(Res.string.provider_disconnect_more, preview.usedBy.joinToString(", "), more)
                else stringResource(Res.string.provider_disconnect_uses, named(preview.usedBy)),
            )
        }
        if (preview?.mainModel == true) add(stringResource(Res.string.provider_disconnect_main))
    }.joinToString(" ")
    Nadi2Dialog(viewModel::cancelDisconnect) {
        ConfirmContent(
            stringResource(Res.string.provider_disconnect_title, connection.name), message, stringResource(Res.string.provider_disconnect_confirm),
            onConfirm = viewModel::disconnect, onDismiss = viewModel::cancelDisconnect, destructive = true, busy = asked.busy, error = asked.error?.text(),
        )
    }
}

/** "Travel planner and Researcher". */
@Composable
private fun named(names: List<String>): String =
    if (names.size < 2) names.firstOrNull().orEmpty() else stringResource(Res.string.provider_and, names.dropLast(1).joinToString(", "), names.last())

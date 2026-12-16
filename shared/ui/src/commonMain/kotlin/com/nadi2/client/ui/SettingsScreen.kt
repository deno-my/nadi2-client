package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.appVersion
import com.nadi2.client.data.settings.AppLanguage
import com.nadi2.client.data.settings.Appearance
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsSectionScope
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.coming_soon_body
import com.nadi2.client.ui.resources.coming_soon_title
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.home_search
import com.nadi2.client.ui.resources.settings_account
import com.nadi2.client.ui.resources.settings_appearance
import com.nadi2.client.ui.resources.settings_change_password
import com.nadi2.client.ui.resources.settings_data
import com.nadi2.client.ui.resources.settings_delete_account
import com.nadi2.client.ui.resources.settings_edit_name
import com.nadi2.client.ui.resources.settings_kept_computer
import com.nadi2.client.ui.resources.settings_kept_device
import com.nadi2.client.ui.resources.settings_language
import com.nadi2.client.ui.resources.settings_language_footer
import com.nadi2.client.ui.resources.settings_link_google
import com.nadi2.client.ui.resources.settings_passkeys
import com.nadi2.client.ui.resources.settings_password
import com.nadi2.client.ui.resources.settings_preferences
import com.nadi2.client.ui.resources.settings_sections
import com.nadi2.client.ui.resources.settings_security
import com.nadi2.client.ui.resources.settings_sign_out
import com.nadi2.client.ui.resources.settings_sign_out_confirm_computer
import com.nadi2.client.ui.resources.settings_sign_out_confirm_device
import com.nadi2.client.ui.resources.settings_sign_out_confirm_title
import com.nadi2.client.ui.resources.settings_signing_out
import com.nadi2.client.ui.resources.settings_theme_dark
import com.nadi2.client.ui.resources.settings_theme_light
import com.nadi2.client.ui.resources.settings_theme_system
import com.nadi2.client.ui.resources.settings_time_zone
import com.nadi2.client.ui.resources.settings_time_zone_unset
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.settings_version
import com.nadi2.client.ui.resources.zone_failed
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource

/**
 * A computer's Settings for the signed-in session, from its [viewModel]: the chosen section's page.
 * The sections are [SettingsSectionsSidebar], the panel beside it. A phone has [PhoneSettingsSheet].
 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, providers: ProvidersViewModel, spaceModels: SpaceModelsViewModel, spaceId: String?, billing: BillingViewModel, soldInStore: Boolean, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val providersState by providers.state.collectAsStateWithLifecycle()
    val spaceModelsState by spaceModels.state.collectAsStateWithLifecycle()
    val billingState by billing.state.collectAsStateWithLifecycle()
    val shown = state.shownPage
    // Read again each time the page opens, as another device may have changed them.
    LaunchedEffect(shown, spaceId, providersState.catalog) { if (shown == SettingsPage.MODELS) spaceModels.load(spaceId) }
    LaunchedEffect(shown) {
        when (shown) {
            SettingsPage.MODELS -> providers.load()
            SettingsPage.BILLING -> billing.open()
            SettingsPage.GENERAL, SettingsPage.ACCOUNT -> viewModel.readAccount()
        }
    }
    SettingsContent(
        state,
        onAppearanceChange = viewModel::setAppearance,
        onLanguageChange = viewModel::setLanguage,
        onTimeZoneChange = viewModel::setTimeZone,
        onSignOut = viewModel::requestSignOut,
        models = SettingsPages(
            title = providerPageTitle(providersState),
            page = providersState.page,
            onBack = if (providersState.atRoot) null else ({ providers.back() }),
        ) { ProviderPageContent(providers, providersState) { SpaceModelsContent(spaceModels, spaceModelsState) } },
        billing = SettingsPages(billingPageTitle(billingState.choosing), billingState.choosing, if (billingState.choosing) ({ billing.back() }) else null) {
            BillingPageContent(billing, billingState, soldInStore)
        },
        modifier = modifier,
    )
}

/** "Sign out?", asked from Settings. */
@Composable
fun SignOutQuestion(viewModel: SettingsViewModel, state: SettingsUiState) {
    if (state.confirmingSignOut) {
        ConfirmDialog(
            title = stringResource(Res.string.settings_sign_out_confirm_title),
            message = stringResource(
                if (Nadi2Theme.isDesktop) Res.string.settings_sign_out_confirm_computer else Res.string.settings_sign_out_confirm_device,
            ),
            confirmLabel = stringResource(Res.string.settings_sign_out),
            destructive = true,
            onConfirm = viewModel::confirmSignOut,
            onDismiss = viewModel::cancelSignOut,
        )
    }
}

/** A section which has pages of its own: the shown one's title, and back to the one before. */
class SettingsPages(val title: String, val page: Any, val onBack: (() -> Unit)?, val content: @Composable () -> Unit)

/** A computer's Settings page: the section chosen in [SettingsSectionsSidebar], under its name. */
@Composable
fun SettingsContent(
    state: SettingsUiState,
    onAppearanceChange: (Appearance) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onTimeZoneChange: (String) -> Unit,
    onSignOut: () -> Unit,
    models: SettingsPages,
    billing: SettingsPages,
    modifier: Modifier = Modifier,
) {
    val ownPages: @Composable (SettingsPages) -> Unit = { key(it.page) { DesktopSettingsPage(it.title, modifier, it.onBack) { it.content() } } }
    when (val shown = state.shownPage) {
        SettingsPage.GENERAL, SettingsPage.ACCOUNT -> DesktopSettingsPage(stringResource(shown.title), modifier) { GeneralSettings(state, onAppearanceChange, onLanguageChange, onTimeZoneChange, onSignOut) }
        SettingsPage.MODELS -> ownPages(models)
        SettingsPage.BILLING -> ownPages(billing)
    }
}

@Composable
internal fun DesktopSettingsPage(title: String, modifier: Modifier, onBack: (() -> Unit)? = null, page: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val layout = SettingsPageWidth.layout(maxWidth)
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
            Column(
                Modifier
                    .padding(start = layout.start)
                    .width(layout.content)
                    .testTag(SettingsPageContentTag)
                    .padding(top = PanelTitleTop, bottom = 28.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (onBack != null) Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, Modifier.offset(x = (-6).dp).height(28.dp), tint = colors.mutedForeground, iconSize = 19.dp, square = true)
                    Text(title, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title)
                }
                Spacer(Modifier.height(Nadi2Spacing.xl))
                Column(verticalArrangement = Arrangement.spacedBy(28.dp)) { page() }
            }
        }
    }
}

/** The test tag of the column a computer's Settings page is laid out in. */
const val SettingsPageContentTag = "settings.page.content"

/**
 * How wide a computer's Settings page is, inside the right pane of the Settings split panel.
 * The page is left-aligned: when the pane is wide it starts [StartWide] from the divider and is
 * [Max] wide, the rest of the pane staying empty on the right. As the window narrows the start
 * space shrinks first, down to [Edge], then the page itself, down to [Min]; a pane narrower than
 * that scrolls sideways.
 */
object SettingsPageWidth {
    val Max: Dp = 990.dp
    val Min: Dp = 480.dp

    /** The space before the page when the pane has room for it. */
    val StartWide: Dp = 128.dp

    /** The smallest space kept before and after the page while it can still shrink. */
    val Edge: Dp = 32.dp

    /** Where the page starts and how wide it is, in a right pane [paneWidth] wide. */
    fun layout(paneWidth: Dp): SettingsPageLayout {
        val content = (paneWidth - Edge * 2).coerceIn(Min, Max)
        val spare = paneWidth - content
        val start = if (spare >= Edge * 2) minOf(StartWide, spare - Edge) else (spare / 2).coerceAtLeast(0.dp)
        return SettingsPageLayout(start, content)
    }
}

/** A Settings page's start space from the divider and its width. */
@Immutable
data class SettingsPageLayout(val start: Dp, val content: Dp)

/**
 * The computer's second sidebar while Settings is chosen: a large "Settings" over the sections,
 * the shown one filled.
 */
@Composable
fun SettingsSectionsSidebar(
    pages: List<SettingsPage>,
    selected: SettingsPage,
    onSelect: (SettingsPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    val sectionsLabel = stringResource(Res.string.settings_sections)
    Column(modifier.fillMaxHeight()) {
        Text(
            stringResource(Res.string.settings_title),
            Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = PanelTitleTop, bottom = Nadi2Spacing.md).semantics { heading() },
            color = colors.foreground,
            style = Nadi2Theme.type.title,
            maxLines = 1,
        )
        LazyColumn(
            Modifier.fillMaxSize().selectableGroup().semantics { contentDescription = sectionsLabel },
            contentPadding = PaddingValues(horizontal = Nadi2Spacing.sm, vertical = Nadi2Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs),
        ) {
            items(pages, key = { it.name }) { page -> SectionsSidebarRow(stringResource(page.title), page == selected) { onSelect(page) } }
        }
    }
}

@Composable
private fun SectionsSidebarRow(title: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(if (selected) colors.sidebarAccent else if (hovered) colors.sidebarHover else Color.Transparent)
            .hoverable(interaction)
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .heightIn(min = Nadi2Layout.controlHeight)
            .padding(horizontal = Nadi2Spacing.md),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(title, color = if (selected) colors.foreground else colors.mutedForeground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PhoneBackBar(onBack: () -> Unit) =
    TopBar(leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) })

@Composable
private fun PhonePageTitle(title: String) = Text(
    title,
    Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm).semantics { heading() },
    color = Nadi2Theme.colors.foreground,
    style = Nadi2Theme.type.largeTitle,
)

/** A phone's page not built yet, opened from the chat list: the back button, its large title, and that it is coming soon. */
@Composable
internal fun PhoneComingSoonPage(title: String, icon: ImageVector, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        PhoneBackBar(onBack)
        PhonePageTitle(title)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            EmptyState(stringResource(Res.string.coming_soon_title), stringResource(Res.string.coming_soon_body), icon = icon)
        }
    }
}

/** A computer's General: the account, the preferences, how the person signs in, Sign out, and the app's version. */
@Composable
private fun GeneralSettings(
    state: SettingsUiState,
    onAppearanceChange: (Appearance) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onTimeZoneChange: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    val soon = comingSoon()
    val editName = stringResource(Res.string.settings_edit_name)
    val password = stringResource(Res.string.settings_password)
    val google = stringResource(Res.string.settings_link_google)
    val passkeys = stringResource(Res.string.settings_passkeys)
    val delete = stringResource(Res.string.settings_delete_account)
    SettingsSection(stringResource(Res.string.settings_account)) {
        accountRow(state.account)
        row(editName, trailing = soon)
    }
    val languageLabel = stringResource(Res.string.settings_language)
    val zoneLabel = stringResource(Res.string.settings_time_zone)
    val noZone = stringResource(Res.string.settings_time_zone_unset)
    val zone = state.account.timeZone
    val zones = remember(zone, noZone) { timeZoneOptions(zone, noZone) }
    Column {
        SettingsSection(stringResource(Res.string.settings_preferences), footer = stringResource(Res.string.settings_kept_computer)) {
            custom { AppearanceRow(state.appearance, onAppearanceChange) }
            custom {
                SelectRow(languageLabel, state.languages.map { SelectOption(it.tag, it.nativeName) }, state.language.tag) { tag -> AppLanguage.fromTag(tag)?.let(onLanguageChange) }
            }
            custom { SelectRow(zoneLabel, zones, zone.orEmpty()) { if (it.isNotEmpty()) onTimeZoneChange(it) } }
        }
        if (state.zoneFailed) ErrorLine(stringResource(Res.string.zone_failed), Modifier.padding(top = Nadi2Spacing.sm))
    }
    SettingsSection(stringResource(Res.string.settings_security)) {
        row(password, trailing = soon)
        row(google, trailing = soon)
        row(passkeys, trailing = soon)
    }
    SettingsSection(stringResource(Res.string.settings_data)) { row(delete, trailing = soon) }
    Nadi2Button(
        stringResource(if (state.signingOut) Res.string.settings_signing_out else Res.string.settings_sign_out),
        onSignOut,
        Modifier.fillMaxWidth(),
        variant = ButtonVariant.SECONDARY,
        icon = Nadi2Icons.LogOut,
        enabled = !state.signingOut,
    )
    Text(
        stringResource(Res.string.settings_version, AppInfo.NAME, appVersion()),
        Modifier.fillMaxWidth(),
        color = Nadi2Theme.colors.faintForeground,
        style = Nadi2Theme.type.footnote,
    )
}

/** Who is signed in. */
private fun SettingsSectionScope.accountRow(account: Account) = row(
    title = account.displayName,
    subtitle = (account.email ?: account.server).takeIf { it != account.displayName },
    leading = { PersonAvatar(account.displayName, if (Nadi2Theme.isDesktop) 40.dp else 44.dp, picture = account.pictureUrl) },
)

/** A phone's Account: who is signed in, how they sign in, and deleting the account. */
@Composable
internal fun AccountSettings(account: Account) {
    val soon = comingSoon()
    val signIn = listOf(Res.string.settings_edit_name, Res.string.settings_link_google, Res.string.settings_change_password, Res.string.settings_passkeys).map { stringResource(it) }
    val delete = stringResource(Res.string.settings_delete_account)
    SettingsSection(null) { accountRow(account) }
    SettingsSection(null) { signIn.forEach { row(it, trailing = soon) } }
    SettingsSection(null) { row(delete, trailing = soon) }
}

/** Every zone a person would look for, by name, with the [chosen] one among them. */
internal fun timeZoneOptions(chosen: String?, unset: String): List<SelectOption> {
    val places = TimeZone.availableZoneIds.filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") } + "UTC" + listOfNotNull(chosen)
    return listOfNotNull(SelectOption("", unset).takeIf { chosen == null }) + places.distinct().sorted().map { SelectOption(it, it.replace('_', ' ')) }
}

/** A phone's General: the theme, and the languages listed in their own names. */
@Composable
internal fun AppearanceAndLanguage(state: SettingsUiState, onAppearanceChange: (Appearance) -> Unit, onLanguageChange: (AppLanguage) -> Unit) {
    Column {
        Text(
            stringResource(Res.string.settings_appearance),
            Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = 6.dp),
            color = Nadi2Theme.colors.mutedForeground,
            style = Nadi2Theme.type.caption,
        )
        SegmentedControl(themeSegments(), state.appearance, onAppearanceChange, Modifier.fillMaxWidth(), track = Nadi2Theme.colors.secondary, height = 44.dp)
    }
    val footer = stringResource(Res.string.settings_language_footer) + "\n\n" + stringResource(Res.string.settings_kept_device)
    SettingsSection(stringResource(Res.string.settings_language), footer = footer) {
        state.languages.forEach { language ->
            choice(language.nativeName, selected = language == state.language, onSelect = { onLanguageChange(language) })
        }
    }
}

/** A computer's row with a menu at its end, as wide as the theme's choices above it. */
@Composable
private fun SelectRow(label: String, options: List<SelectOption>, value: String, onSelect: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().height(Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
    SelectField(label, options, value, onSelect, Modifier.width(Nadi2Layout.themeControlWidth), search = stringResource(Res.string.home_search))
}

/**
 * A language's name in that language, so a person can find their own whatever the app is in
 * now. Not a string resource for that reason.
 */
val AppLanguage.nativeName: String
    get() = when (this) {
        AppLanguage.ENGLISH -> "English"
        AppLanguage.MALAY -> "Bahasa Melayu"
    }

@Composable
private fun themeSegments() = listOf(
    Segment(Appearance.SYSTEM, stringResource(Res.string.settings_theme_system), Nadi2Icons.Monitor),
    Segment(Appearance.LIGHT, stringResource(Res.string.settings_theme_light), Nadi2Icons.Sun),
    Segment(Appearance.DARK, stringResource(Res.string.settings_theme_dark), Nadi2Icons.Moon),
)

@Composable
private fun AppearanceRow(appearance: Appearance, onChange: (Appearance) -> Unit) = Row(
    Modifier.fillMaxWidth().height(Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(stringResource(Res.string.settings_appearance), Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
    SegmentedControl(themeSegments(), appearance, onChange, Modifier.width(Nadi2Layout.themeControlWidth))
}

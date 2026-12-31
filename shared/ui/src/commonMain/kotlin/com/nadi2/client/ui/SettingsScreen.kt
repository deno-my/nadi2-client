package com.nadi2.client.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.appVersion
import com.nadi2.client.data.settings.AppLanguage
import com.nadi2.client.data.settings.Appearance
import com.nadi2.client.data.settings.ChatChoices
import com.nadi2.client.data.settings.ListDensity
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.meetings.AllMeetings
import com.nadi2.client.ui.meetings.LocalMeetings
import com.nadi2.client.ui.meetings.MeetingInSettings
import com.nadi2.client.ui.meetings.MeetingSettings
import com.nadi2.client.ui.offline.OfflineSettings
import com.nadi2.client.ui.phone.LiveCardSettings
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.home_search
import com.nadi2.client.ui.resources.meeting_settings
import com.nadi2.client.ui.resources.meeting_sign_out
import com.nadi2.client.ui.resources.meeting_sign_out_live
import com.nadi2.client.ui.resources.settings_appearance
import com.nadi2.client.ui.resources.settings_chat
import com.nadi2.client.ui.resources.settings_chat_enter
import com.nadi2.client.ui.resources.settings_chat_failed
import com.nadi2.client.ui.resources.settings_chat_model_picker
import com.nadi2.client.ui.resources.settings_chat_stream
import com.nadi2.client.ui.resources.settings_chat_tools
import com.nadi2.client.ui.resources.settings_chat_web_images
import com.nadi2.client.ui.resources.settings_density
import com.nadi2.client.ui.resources.settings_density_comfortable
import com.nadi2.client.ui.resources.settings_density_compact
import com.nadi2.client.ui.resources.settings_every_space
import com.nadi2.client.ui.resources.settings_group_you
import com.nadi2.client.ui.resources.settings_group_you_everywhere
import com.nadi2.client.ui.resources.settings_haptics
import com.nadi2.client.ui.resources.settings_inbox
import com.nadi2.client.ui.resources.settings_language
import com.nadi2.client.ui.resources.settings_language_footer
import com.nadi2.client.ui.resources.settings_notifications
import com.nadi2.client.ui.resources.settings_notifications_open
import com.nadi2.client.ui.resources.settings_open_links
import com.nadi2.client.ui.resources.settings_open_links_detail
import com.nadi2.client.ui.resources.settings_organization
import com.nadi2.client.ui.resources.settings_preferences
import com.nadi2.client.ui.resources.settings_saved_account
import com.nadi2.client.ui.resources.settings_sections
import com.nadi2.client.ui.resources.settings_short_replies
import com.nadi2.client.ui.resources.settings_sign_out
import com.nadi2.client.ui.resources.settings_sign_out_confirm_computer
import com.nadi2.client.ui.resources.settings_sign_out_confirm_device
import com.nadi2.client.ui.resources.settings_sign_out_confirm_title
import com.nadi2.client.ui.resources.settings_signing_out
import com.nadi2.client.ui.resources.settings_sounds
import com.nadi2.client.ui.resources.settings_sounds_short
import com.nadi2.client.ui.resources.settings_style
import com.nadi2.client.ui.resources.settings_style_custom
import com.nadi2.client.ui.resources.settings_style_failed
import com.nadi2.client.ui.resources.settings_style_original
import com.nadi2.client.ui.resources.settings_theme_dark
import com.nadi2.client.ui.resources.settings_theme_light
import com.nadi2.client.ui.resources.settings_theme_system
import com.nadi2.client.ui.resources.settings_time_zone
import com.nadi2.client.ui.resources.settings_time_zone_unset
import com.nadi2.client.ui.resources.settings_time_zone_use
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.settings_unified_inbox
import com.nadi2.client.ui.resources.settings_licences
import com.nadi2.client.ui.resources.settings_version
import com.nadi2.client.ui.resources.sharing_title
import com.nadi2.client.ui.resources.zone_failed
import com.nadi2.client.ui.spaces.LocalSpaceName
import com.nadi2.client.ui.spaces.Organizations
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The view models behind Settings' pages. */
class SettingsModels(
    val settings: SettingsViewModel,
    val account: AccountViewModel,
    val providers: ProvidersViewModel,
    val spaceModels: SpaceModelsViewModel,
    val billing: BillingViewModel,
    val usage: UsageViewModel,
    /** Billing leads to every change of the credit. */
    val showCredit: () -> Unit,
    /** Opens the invitation for a friend; null while there is nobody to invite. */
    val onInvite: (() -> Unit)? = null,
    /** The sections of [ServedSettingsPages] this server has. */
    val areas: Map<SettingsPage, SettingsArea> = emptyMap(),
    /** Every bot and routine with a model of its own, under Models. */
    val ownModels: OwnModelsViewModel? = null,
    /** On a phone, the organizations to choose from are on its first page. */
    val organizations: Organizations? = null,
    /** What a phone's Settings has of the shown Space, over the sections. */
    val places: List<PhonePlace> = emptyList(),
    /** Where a phone's first page is scrolled to, for as long as Settings is open or a page it led to is. */
    val homeScroll: ScrollState? = null,
    /** A phone's Artifacts page, in the sheet. */
    val artifacts: (@Composable () -> Unit)? = null,
)

/**
 * A computer's Settings for the signed-in session, from its [models]: the chosen section's page.
 * The sections are [SettingsSectionsSidebar], the panel beside it. A phone has [PhoneSettingsSheet].
 */
@Composable
fun SettingsScreen(models: SettingsModels, spaceId: String?, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel = models.settings
    val providers = models.providers
    val spaceModels = models.spaceModels
    val billing = models.billing
    val state by viewModel.state.collectAsStateWithLifecycle()
    val providersState by providers.state.collectAsStateWithLifecycle()
    val spaceModelsState by spaceModels.state.collectAsStateWithLifecycle()
    val billingState by billing.state.collectAsStateWithLifecycle()
    val shown = state.shownPage
    // Read again each time the page opens, as another device may have changed them.
    LaunchedEffect(shown, spaceId, providersState.catalog) { if (shown == SettingsPage.MODELS) spaceModels.load(spaceId) }
    LaunchedEffect(shown) {
        when (shown) {
            SettingsPage.MODELS -> {
                providers.load()
                billing.load()
            }
            SettingsPage.BILLING -> billing.open()
            SettingsPage.GENERAL, SettingsPage.ACCOUNT -> {
                viewModel.readAccount()
                models.account.load()
            }
            else -> Unit
        }
    }
    val area = models.areas[shown]
    LaunchedEffect(area) { area?.open() }
    DisposableEffect(shown) {
        onDispose {
            models.account.leave()
            area?.leave()
        }
    }
    val areaPage = area?.let { key(it) { it.pages() } }
    val addCredit = {
        billing.askForCreditOnOpening()
        viewModel.openPage(SettingsPage.BILLING)
    }
    Box(modifier) {
        SettingsContent(
            state,
            models.account,
            onAppearanceChange = viewModel::setAppearance,
            onLanguageChange = viewModel::setLanguage,
            onTimeZoneChange = viewModel::setTimeZone,
            onSignOut = viewModel::requestSignOut,
            onChatChange = viewModel::setChat,
            onSoundsChange = viewModel::setSounds,
            onOpenLinksChange = viewModel::setOpenLinks,
            onShortRepliesChange = viewModel::setShortReplies,
            onDensityChange = viewModel::setDensity,
            onUnifiedInboxChange = viewModel::setUnifiedInbox,
            onCustomStyle = viewModel::makeCustomStyle,
            subtitle = stringResource(Res.string.settings_every_space).takeIf { LocalSpaceName.current != null },
            onLicences = { if (it) viewModel.openGeneral(GeneralPage.LICENCES) else viewModel.closeGeneral() },
            models = SettingsPages(
                title = providerPageTitle(providersState),
                page = providersState.page,
                onBack = if (providersState.atRoot) null else ({ providers.back() }),
            ) { ProviderPageContent(providers, providersState, addCredit.takeIf { billingState.canAddCredit }, models.ownModels) { SpaceModelsContent(spaceModels, spaceModelsState, remember(providers) { ManageModels(providers) }) } },
            billing = SettingsPages(billingPageTitle(billingState), billingState.page, if (billingState.page != BillingPage.PLAN) ({ billing.back() }) else null) {
                BillingPageContent(billing, billingState, models.showCredit, state.account.email.orEmpty(), onClose)
            },
            area = areaPage?.let { pages -> SettingsPages(pages.last().title, pages.last().id, if (pages.size > 1) ({ area.back() }) else null, pages.last().content) },
        )
        area?.Questions()
        if (shown == SettingsPage.MODELS && providersState.atRoot) KeepOwnNotice(spaceModels, spaceModelsState, Modifier.align(Alignment.BottomCenter))
    }
}

/** "Sign out?", asked from Settings. */
@Composable
fun SignOutQuestion(viewModel: SettingsViewModel, state: SettingsUiState) {
    val meetings = LocalMeetings.current?.meetings
    if (state.confirmingSignOut) {
        ConfirmDialog(
            title = stringResource(Res.string.settings_sign_out_confirm_title),
            message = listOfNotNull(
                stringResource(Res.string.meeting_sign_out_live).takeIf { meetings?.recording == true },
                stringResource(if (Nadi2Theme.isDesktop) Res.string.settings_sign_out_confirm_computer else Res.string.settings_sign_out_confirm_device),
                stringResource(Res.string.meeting_sign_out).takeIf { meetings?.recording == true || meetings?.saved?.value?.isNotEmpty() == true },
            ).joinToString(" "),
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
    account: AccountViewModel,
    onAppearanceChange: (Appearance) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onTimeZoneChange: (String) -> Unit,
    onSignOut: () -> Unit,
    models: SettingsPages,
    billing: SettingsPages,
    modifier: Modifier = Modifier,
    onChatChange: (ChatChoices) -> Unit = {},
    onSoundsChange: (Boolean) -> Unit = {},
    onOpenLinksChange: (Boolean) -> Unit = {},
    onShortRepliesChange: (Boolean) -> Unit = {},
    onDensityChange: (ListDensity) -> Unit = {},
    onUnifiedInboxChange: (Boolean) -> Unit = {},
    onCustomStyle: () -> Unit = {},
    /** Opens the licences, or goes back from them. */
    onLicences: (open: Boolean) -> Unit = {},
    /** The shown one of [ServedSettingsPages]. */
    area: SettingsPages? = null,
    /** Under the title of General. */
    subtitle: String? = null,
) {
    val ownPages: @Composable (SettingsPages) -> Unit = { key(it.page) { DesktopSettingsPage(it.title, modifier, it.onBack) { it.content() } } }
    val accountState by account.state.collectAsStateWithLifecycle()
    val sharingTitle = stringResource(Res.string.sharing_title)
    val sharing = account.sharing?.takeIf { accountState.step == AccountStep.Sharing }?.let { SettingsPages(sharingTitle, AccountStep.Sharing, { account.close() }) { AiSharingPage(it) } }
    val meetings = LocalMeetings.current
    when (val shown = state.shownPage) {
        SettingsPage.GENERAL, SettingsPage.ACCOUNT -> if (sharing != null) ownPages(sharing) else if (state.generalPage == GeneralPage.LICENCES) ownPages(
            SettingsPages(stringResource(Res.string.settings_licences), GeneralPage.LICENCES, { onLicences(false) }) { LicencesPage() },
        ) else if (meetings?.listInSettings == true) ownPages(
            SettingsPages(stringResource(Res.string.meeting_settings), meetings.meetingInSettings ?: meetings, { meetings.backInSettings() }) { if (meetings.meetingInSettings != null) MeetingInSettings(meetings) else AllMeetings(meetings) },
        ) else DesktopSettingsPage(stringResource(shown.title), modifier, subtitle = subtitle) { GeneralSettings(state, account, onTimeZoneChange, onSignOut, onChatChange, onSoundsChange, onOpenLinksChange, onShortRepliesChange, onUnifiedInboxChange, { onLicences(true) }) }
        SettingsPage.APPEARANCE -> DesktopSettingsPage(stringResource(shown.title), modifier) { AppearanceSettings(state, onAppearanceChange, onLanguageChange, onDensityChange, onCustomStyle) }
        SettingsPage.MODELS -> ownPages(models)
        SettingsPage.BILLING -> ownPages(billing)
        // A place of its own here, outside Settings.
        SettingsPage.USAGE, SettingsPage.ARTIFACTS -> Unit
        // One of [ServedSettingsPages].
        else -> area?.let { ownPages(it) }
    }
}

@Composable
internal fun DesktopSettingsPage(title: String, modifier: Modifier, onBack: (() -> Unit)? = null, subtitle: String? = null, max: Dp = SettingsPageWidth.Max, page: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val layout = SettingsPageWidth.layout(maxWidth, max)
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
                if (subtitle != null) Text(subtitle, Modifier.padding(top = Nadi2Spacing.xs), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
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
 * The page is centred in its pane, with the same space before and after it. When the pane is wide
 * the page is [Max] wide. As the window narrows the space shrinks first, down to [Edge] on each
 * side, then the page itself, down to [Min], and then the space again, down to nothing; a pane
 * narrower than [Min] scrolls sideways.
 */
object SettingsPageWidth {
    val Max: Dp = 680.dp

    /** The same for a page of figures side by side, such as Usage. */
    val Wide: Dp = 990.dp
    val Min: Dp = 480.dp

    /** The smallest space kept before and after the page while it can still shrink. */
    val Edge: Dp = 32.dp

    /** Where the page starts and how wide it is, at most [max], in a right pane [paneWidth] wide. */
    fun layout(paneWidth: Dp, max: Dp = Max): SettingsPageLayout {
        val content = (paneWidth - Edge * 2).coerceIn(Min, max)
        val start = ((paneWidth - content) / 2).coerceAtLeast(0.dp)
        return SettingsPageLayout(start, content)
    }
}

/** A Settings page's start space from the divider and its width. */
@Immutable
data class SettingsPageLayout(val start: Dp, val content: Dp)

/** Something a list of sections leads to: its [name] and [icon], and [detail] at the row's end. */
class ListGroupRow<T>(val value: T, val name: String, val icon: ImageVector? = null, val detail: String? = null)

/** Rows of a list of sections that belong together, under a heading that says why. */
class ListGroup<T>(val title: String?, val rows: List<ListGroupRow<T>>)

/**
 * The sections of Settings by whose they are: the person's, in every Space; this device's; and those of the
 * [organization], under its name.
 */
@Composable
internal fun settingsGroups(pages: List<SettingsPage>, organization: String?): List<ListGroup<SettingsPage>> = pages.groupBy { it.group }.map { (group, of) ->
    val title = when (group) {
        SettingsGroup.YOU -> spaceWords(Res.string.settings_group_you, Res.string.settings_group_you_everywhere)
        SettingsGroup.DEVICE -> stringResource(thisDevice)
        SettingsGroup.ORGANIZATION -> organization ?: stringResource(Res.string.settings_organization)
    }
    // A phone's own look is a picture of the phone, and a computer's of what is chosen there.
    ListGroup(title, of.map { ListGroupRow(it, stringResource(it.title), if (it == SettingsPage.APPEARANCE && !Nadi2Theme.isDesktop) Nadi2Icons.Smartphone else it.icon) })
}

/** What this device is called: "This Mac". */
internal expect val thisDevice: StringResource

/**
 * The computer's second sidebar while Settings is chosen: a large "Settings" over the sections in their groups,
 * the shown one filled.
 */
@Composable
fun SettingsSectionsSidebar(
    pages: List<SettingsPage>,
    selected: SettingsPage,
    onSelect: (SettingsPage) -> Unit,
    modifier: Modifier = Modifier,
    /** The name of the organization in use. */
    organization: String? = null,
) {
    SectionsSidebar(stringResource(Res.string.settings_title), stringResource(Res.string.settings_sections), settingsGroups(pages, organization), selected, onSelect, modifier)
}

/** A second sidebar with the sections of one place under its large [title], in [groups], and [footer] after the last of them. */
@Composable
internal fun <T> SectionsSidebar(title: String, label: String, groups: List<ListGroup<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, footer: String? = null) {
    val colors = Nadi2Theme.colors
    Column(modifier.fillMaxHeight()) {
        Text(
            title,
            Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = PanelTitleTop, bottom = Nadi2Spacing.md).semantics { heading() },
            color = colors.foreground,
            style = Nadi2Theme.type.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LazyColumn(
            Modifier.fillMaxSize().selectableGroup().semantics { contentDescription = label },
            contentPadding = PaddingValues(horizontal = Nadi2Spacing.sm, vertical = Nadi2Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs),
        ) {
            groups.forEachIndexed { at, group ->
                group.title?.let { item(key = "group $at") { SidebarHeading(it, Modifier.padding(top = if (at == 0) 0.dp else Nadi2Spacing.lg)) } }
                items(group.rows, key = { "row ${it.value}" }) { row -> SectionsSidebarRow(row.name, row.icon, row.detail, row.value == selected) { onSelect(row.value) } }
            }
            if (footer != null) item(key = "footer") {
                Text(footer, Modifier.padding(horizontal = Nadi2Spacing.sm, vertical = Nadi2Spacing.md), color = colors.mutedForeground, style = Nadi2Theme.type.footnote)
            }
        }
    }
}

@Composable
private fun SidebarHeading(title: String, modifier: Modifier) = Text(
    title,
    modifier.padding(horizontal = Nadi2Spacing.sm, vertical = 6.dp).semantics { heading() },
    color = Nadi2Theme.colors.mutedForeground,
    style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun SectionsSidebarRow(title: String, icon: ImageVector?, detail: String?, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val ink = if (selected) colors.foreground else colors.mutedForeground
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(if (selected) colors.sidebarAccent else if (hovered) colors.sidebarHover else Color.Transparent)
            .hoverable(interaction)
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .heightIn(min = Nadi2Layout.controlHeight)
            // An icon starts right under the panel's title.
            .padding(start = if (icon != null) Nadi2Spacing.sm else Nadi2Spacing.md, end = Nadi2Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Nadi2Icon(icon, 16.dp, ink)
        Text(title, Modifier.weight(1f), color = ink, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
    }
}

/** A computer's General: the account, how the person signs in, the preferences, Sign out, and the app's version. */
@Composable
private fun GeneralSettings(
    state: SettingsUiState,
    account: AccountViewModel,
    onTimeZoneChange: (String) -> Unit,
    onSignOut: () -> Unit,
    onChatChange: (ChatChoices) -> Unit,
    onSoundsChange: (Boolean) -> Unit,
    onOpenLinksChange: (Boolean) -> Unit,
    onShortRepliesChange: (Boolean) -> Unit,
    onUnifiedInboxChange: (Boolean) -> Unit,
    onLicences: () -> Unit,
) {
    val accountState by account.state.collectAsStateWithLifecycle()
    AccountSection(account, accountState, state.account)
    SecuritySection(account, accountState)
    val zoneLabel = stringResource(Res.string.settings_time_zone)
    val noZone = stringResource(Res.string.settings_time_zone_unset)
    val zone = state.account.timeZone
    val zones = remember(zone, noZone) { timeZoneOptions(zone, noZone) }
    val useDevice = state.otherZone?.let { stringResource(Res.string.settings_time_zone_use, zoneName(it)) }
    Column {
        SettingsSection(stringResource(Res.string.settings_preferences), footer = stringResource(Res.string.settings_saved_account)) {
            custom {
                SelectRow(zoneLabel, zones, zone.orEmpty(), before = {
                    if (useDevice != null) Nadi2Button(useDevice, { state.otherZone?.let(onTimeZoneChange) }, Modifier.padding(end = Nadi2Spacing.md), variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
                }) { if (it.isNotEmpty()) onTimeZoneChange(it) }
            }
        }
        if (state.zoneFailed) ErrorLine(stringResource(Res.string.zone_failed), Modifier.padding(top = Nadi2Spacing.sm))
    }
    InboxSettings(state, onUnifiedInboxChange)
    ChatSwitches(state, onChatChange, onOpenLinksChange, onShortRepliesChange)
    OfflineSettings()
    MeetingSettings()
    NotificationSettings(state, onSoundsChange)
    LiveCardSettings()
    account.access?.let { AccessSections(it) { account.data?.let { data -> ApiKeysSection(data) } } }
    DeleteSection(account, accountState)
    AccountQuestions(account, accountState, state.account)
    Nadi2Button(
        stringResource(if (state.signingOut) Res.string.settings_signing_out else Res.string.settings_sign_out),
        onSignOut,
        Modifier.fillMaxWidth(),
        variant = ButtonVariant.SECONDARY,
        icon = Nadi2Icons.LogOut,
        enabled = !state.signingOut,
    )
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Text(stringResource(Res.string.settings_version, AppInfo.NAME, appVersion()), color = Nadi2Theme.colors.faintForeground, style = Nadi2Theme.type.footnote)
        LinkText(stringResource(Res.string.settings_licences), onLicences)
    }
}

/** A computer's Appearance and language: how the app looks on it. The language is the account's as well, for its emails. */
@Composable
private fun AppearanceSettings(state: SettingsUiState, onAppearance: (Appearance) -> Unit, onLanguage: (AppLanguage) -> Unit, onDensity: (ListDensity) -> Unit, onCustomStyle: () -> Unit) {
    val language = stringResource(Res.string.settings_language)
    Column {
        SettingsSection(null) {
            custom { AppearanceRow(state.appearance, onAppearance) }
            if (state.customStyle) custom { BotStyleRow(state.stylingBots, onCustomStyle) }
            custom { DensityRow(state.density, onDensity) }
            custom {
                SelectRow(language, state.languages.map { SelectOption(it.tag, it.nativeName) }, state.language.tag) { tag -> AppLanguage.fromTag(tag)?.let(onLanguage) }
            }
        }
        if (state.styleFailed) ErrorLine(stringResource(Res.string.settings_style_failed), Modifier.padding(top = Nadi2Spacing.sm))
    }
}

/** `Asia/Kuala_Lumpur` as it is shown. */
internal fun zoneName(zone: String): String = zone.replace('_', ' ')

/** Every zone a person would look for, by name, with the [chosen] one among them. */
internal fun timeZoneOptions(chosen: String?, unset: String): List<SelectOption> {
    val places = TimeZone.availableZoneIds.filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") } + "UTC" + listOfNotNull(chosen)
    return listOfNotNull(SelectOption("", unset).takeIf { chosen == null }) + places.distinct().sorted().map { SelectOption(it, zoneName(it)) }
}

/** A phone's Appearance and language: the theme, the language, which opens a page of its own, and the taps felt. */
@Composable
internal fun PhoneAppearance(state: SettingsUiState, viewModel: SettingsViewModel) {
    Column {
        Text(
            stringResource(Res.string.settings_appearance),
            Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = 6.dp),
            color = Nadi2Theme.colors.mutedForeground,
            style = Nadi2Theme.type.caption,
        )
        SegmentedControl(themeSegments(), state.appearance, viewModel::setAppearance, Modifier.fillMaxWidth(), track = Nadi2Theme.colors.secondary, height = 44.dp)
    }
    val language = stringResource(Res.string.settings_language)
    Column {
        SettingsSection(null) {
            row(language, trailing = valueAndChevron(state.language.nativeName), onClick = { viewModel.openGeneral(GeneralPage.LANGUAGE) })
            if (state.customStyle) custom { BotStyleRow(state.stylingBots, viewModel::makeCustomStyle) }
        }
        if (state.styleFailed) ErrorLine(stringResource(Res.string.settings_style_failed), Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = Nadi2Spacing.sm))
    }
    if (LocalHaptics.current.available) {
        val haptics = stringResource(Res.string.settings_haptics)
        SettingsSection(null) { row(haptics, trailing = SettingsTrailing.Switch(state.haptics, viewModel::setHaptics)) }
    }
}

/** A phone's General: the time zone, which opens a page of its own, and the switches. */
@Composable
internal fun PhoneGeneral(state: SettingsUiState, viewModel: SettingsViewModel) {
    val zoneLabel = stringResource(Res.string.settings_time_zone)
    val zone = state.account.timeZone?.let(::zoneName) ?: stringResource(Res.string.settings_time_zone_unset)
    val useDevice = state.otherZone?.let { stringResource(Res.string.settings_time_zone_use, zoneName(it)) }
    val link = Nadi2Theme.colors.link
    Column {
        SettingsSection(null, footer = stringResource(Res.string.settings_saved_account)) {
            row(zoneLabel, trailing = valueAndChevron(zone), onClick = { viewModel.openGeneral(GeneralPage.TIME_ZONE) })
            if (useDevice != null) row(useDevice, titleColor = link, onClick = { state.otherZone?.let(viewModel::setTimeZone) })
        }
        if (state.zoneFailed) ErrorLine(stringResource(Res.string.zone_failed), Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = Nadi2Spacing.sm))
    }
    InboxSettings(state, viewModel::setUnifiedInbox)
    ChatSwitches(state, viewModel::setChat, viewModel::setOpenLinks, viewModel::setShortReplies)
    OfflineSettings()
    MeetingSettings()
    NotificationSettings(state, viewModel::setSounds)
    LiveCardSettings()
    val licences = stringResource(Res.string.settings_licences)
    SettingsSection(null) { row(licences, trailing = SettingsTrailing.Chevron, onClick = { viewModel.openGeneral(GeneralPage.LICENCES) }) }
}

/** The switches for how chats look and behave. */
@Composable
private fun ChatSwitches(state: SettingsUiState, onChange: (ChatChoices) -> Unit, onOpenLinks: (Boolean) -> Unit, onShortReplies: (Boolean) -> Unit) {
    val chat = state.chat
    val openLinks = state.account.chat?.openLinks
    val shortReplies = state.account.chat?.shortReplies
    val desktop = Nadi2Theme.isDesktop
    val enter = stringResource(Res.string.settings_chat_enter)
    val picker = stringResource(Res.string.settings_chat_model_picker)
    val stream = stringResource(Res.string.settings_chat_stream)
    val tools = stringResource(Res.string.settings_chat_tools)
    val images = stringResource(Res.string.settings_chat_web_images)
    val links = stringResource(Res.string.settings_open_links)
    val linksDetail = stringResource(Res.string.settings_open_links_detail)
    val short = stringResource(Res.string.settings_short_replies)
    Column {
        SettingsSection(stringResource(Res.string.settings_chat)) {
            row(enter, trailing = SettingsTrailing.Switch(chat.enterSends ?: desktop) { onChange(chat.copy(enterSends = it)) })
            row(picker, trailing = SettingsTrailing.Switch(chat.modelPicker) { onChange(chat.copy(modelPicker = it)) })
            row(stream, trailing = SettingsTrailing.Switch(chat.streamReplies) { onChange(chat.copy(streamReplies = it)) })
            row(tools, trailing = SettingsTrailing.Switch(chat.toolActivity) { onChange(chat.copy(toolActivity = it)) })
            row(images, trailing = SettingsTrailing.Switch(chat.webImages) { onChange(chat.copy(webImages = it)) })
            if (openLinks != null) row(links, subtitle = linksDetail, trailing = SettingsTrailing.Switch(openLinks, onOpenLinks))
            if (shortReplies != null) row(short, trailing = SettingsTrailing.Switch(shortReplies, onShortReplies))
        }
        if (state.chatFailed || state.linksFailed) SwitchFailed()
    }
}

/** The chats of several organizations in one list, for those in more than one. */
@Composable
private fun InboxSettings(state: SettingsUiState, onChange: (Boolean) -> Unit) {
    val on = state.account.chat?.unifiedInbox ?: return
    val unified = stringResource(Res.string.settings_unified_inbox)
    Column {
        SettingsSection(stringResource(Res.string.settings_inbox)) { row(unified, trailing = SettingsTrailing.Switch(on, onChange)) }
        if (state.inboxFailed) SwitchFailed()
    }
}

/** The link to this app's notifications in the system's settings; null where the system has none. */
internal expect val notificationSettingsUrl: String?

@Composable
private fun SwitchFailed() {
    val side = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg
    ErrorLine(stringResource(Res.string.settings_chat_failed), Modifier.padding(start = side, end = side, top = Nadi2Spacing.sm))
}

/** The sound of alerts, which the account keeps, and the way to the system's own settings. */
@Composable
private fun NotificationSettings(state: SettingsUiState, onSounds: (Boolean) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val sounds = state.account.chat?.sounds
    val settings = notificationSettingsUrl
    if (sounds == null && settings == null) return
    val browser = LocalUriHandler.current
    val label = stringResource(if (desktop) Res.string.settings_sounds else Res.string.settings_sounds_short)
    val open = stringResource(Res.string.settings_notifications_open)
    Column {
        SettingsSection(stringResource(Res.string.settings_notifications)) {
            if (sounds != null) row(label, trailing = SettingsTrailing.Switch(sounds, onSounds))
            if (settings != null) row(open, trailing = SettingsTrailing.Chevron, onClick = { runCatching { browser.openUri(settings) } })
        }
        if (state.soundsFailed) SwitchFailed()
    }
}

private fun valueAndChevron(value: String) = SettingsTrailing.Custom {
    Text(value, Modifier.widthIn(max = 200.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, Nadi2Theme.colors.faintForeground, Modifier.padding(start = Nadi2Spacing.sm))
}

/** A phone's page with the languages, in their own names. */
@Composable
internal fun LanguageChoices(chosen: AppLanguage, languages: List<AppLanguage>, onChoose: (AppLanguage) -> Unit) =
    SettingsSection(null, footer = stringResource(Res.string.settings_language_footer)) {
        languages.forEach { choice(it.nativeName, selected = it == chosen, onSelect = { onChoose(it) }) }
    }

/** A phone's page with every time zone, to search and choose from. */
@Composable
internal fun TimeZoneChoices(chosen: String?, onChoose: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    val query = rememberTextFieldState()
    val zones = remember(chosen) { timeZoneOptions(chosen, "").filter { it.value.isNotEmpty() } }
    val words = query.text.toString().trim()
    val shown = remember(zones, words) { zones.filter { it.label.contains(words, ignoreCase = true) || it.value.contains(words, ignoreCase = true) } }
    val list = rememberLazyListState(zones.indexOfFirst { it.value == chosen }.minus(3).coerceAtLeast(0))
    LaunchedEffect(words) { if (words.isNotEmpty()) list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().imePadding().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 6.dp)) {
        SearchField(query, Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.md), placeholder = stringResource(Res.string.home_search), onClear = { query.clearText() })
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false).clip(RoundedCornerShape(topStart = Nadi2Radius.group, topEnd = Nadi2Radius.group)).background(colors.card).selectableGroup(),
            list, contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        ) {
            items(shown, key = { it.value }) { zone ->
                Row(
                    Modifier.fillMaxWidth().selectable(zone.value == chosen, role = Role.RadioButton) { onChoose(zone.value) }.heightIn(min = 48.dp).padding(horizontal = Nadi2Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(zone.label, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body)
                    if (zone.value == chosen) Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.link)
                }
            }
        }
    }
}

/** A computer's row with a menu at its end, as wide as the theme's choices above it. */
@Composable
private fun SelectRow(label: String, options: List<SelectOption>, value: String, before: @Composable () -> Unit = {}, onSelect: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().height(Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
    before()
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

private enum class BotStyle { ORIGINAL, CUSTOM }

/** The bots as they are drawn, or a new bot that makes pictures for them, which each one then has as its own. */
@Composable
private fun BotStyleRow(busy: Boolean, onCustom: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(stringResource(Res.string.settings_style), Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
    SegmentedControl(
        listOf(Segment(BotStyle.ORIGINAL, stringResource(Res.string.settings_style_original)), Segment(BotStyle.CUSTOM, stringResource(Res.string.settings_style_custom))),
        if (busy) BotStyle.CUSTOM else BotStyle.ORIGINAL, { if (it == BotStyle.CUSTOM) onCustom() }, Modifier.width(if (Nadi2Theme.isDesktop) 240.dp else 180.dp),
    )
}

@Composable
private fun DensityRow(density: ListDensity, onChange: (ListDensity) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(stringResource(Res.string.settings_density), Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
    SegmentedControl(
        listOf(Segment(ListDensity.COMFORTABLE, stringResource(Res.string.settings_density_comfortable)), Segment(ListDensity.COMPACT, stringResource(Res.string.settings_density_compact))),
        density, onChange, Modifier.width(240.dp),
    )
}

@Composable
private fun AppearanceRow(appearance: Appearance, onChange: (Appearance) -> Unit) = Row(
    Modifier.fillMaxWidth().height(Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(stringResource(Res.string.settings_appearance), Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
    SegmentedControl(themeSegments(), appearance, onChange, Modifier.width(Nadi2Layout.themeControlWidth))
}

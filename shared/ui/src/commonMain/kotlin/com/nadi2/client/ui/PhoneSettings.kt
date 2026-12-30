package com.nadi2.client.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.appVersion
import com.nadi2.client.ui.calls.CallBarUnder
import com.nadi2.client.ui.components.BrandMark
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.meetings.AllMeetings
import com.nadi2.client.ui.meetings.LocalMeetings
import com.nadi2.client.ui.meetings.MeetingInSettings
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.boards_title
import com.nadi2.client.ui.resources.coming_soon_body
import com.nadi2.client.ui.resources.coming_soon_title
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.home_profile
import com.nadi2.client.ui.resources.home_spaces
import com.nadi2.client.ui.resources.invite_open
import com.nadi2.client.ui.resources.meeting_settings
import com.nadi2.client.ui.resources.meeting_title
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.settings_activity_log
import com.nadi2.client.ui.resources.settings_approvals
import com.nadi2.client.ui.resources.settings_billing
import com.nadi2.client.ui.resources.settings_change_password
import com.nadi2.client.ui.resources.settings_computers
import com.nadi2.client.ui.resources.settings_general
import com.nadi2.client.ui.resources.settings_import
import com.nadi2.client.ui.resources.settings_language
import com.nadi2.client.ui.resources.settings_memory
import com.nadi2.client.ui.resources.settings_models
import com.nadi2.client.ui.resources.settings_organization
import com.nadi2.client.ui.resources.settings_sign_out
import com.nadi2.client.ui.resources.settings_signing_out
import com.nadi2.client.ui.resources.settings_storage
import com.nadi2.client.ui.resources.settings_time_zone
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.settings_vault
import com.nadi2.client.ui.resources.settings_licences
import com.nadi2.client.ui.resources.settings_version
import com.nadi2.client.ui.resources.settings_voice
import com.nadi2.client.ui.resources.sharing_title
import com.nadi2.client.ui.resources.spaces_organization
import com.nadi2.client.ui.resources.usage_credit
import com.nadi2.client.ui.spaces.Organizations
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A row of the phone's Settings list. It opens [page], or the Coming soon page where there is none yet;
 * one that [waits] is not listed until there is. App Connect and Boards are pages of their own, outside Settings.
 */
enum class PhoneSettingsRow(val title: StringResource, val icon: ImageVector, val page: SettingsPage? = null, val waits: Boolean = false) {
    GENERAL(Res.string.settings_general, Nadi2Icons.Settings, SettingsPage.GENERAL),
    MODEL(Res.string.settings_models, Nadi2Icons.Cpu, SettingsPage.MODELS),
    APPROVALS(Res.string.settings_approvals, Nadi2Icons.ShieldCheck, SettingsPage.APPROVALS),
    VAULT(Res.string.settings_vault, Nadi2Icons.KeyRound, SettingsPage.VAULT),
    SPACES(Res.string.home_spaces, Nadi2Icons.LayoutGrid, SettingsPage.SPACES),
    ORGANIZATION(Res.string.settings_organization, Nadi2Icons.Building2, SettingsPage.ORGANIZATION, waits = true),
    MEMORY(Res.string.settings_memory, Nadi2Icons.Brain, SettingsPage.MEMORY),
    VOICE(Res.string.settings_voice, Nadi2Icons.Volume, SettingsPage.VOICE),
    COMPUTERS(Res.string.settings_computers, Nadi2Icons.Monitor, SettingsPage.COMPUTERS),
    USAGE(Res.string.rail_usage, Nadi2Icons.Gauge, SettingsPage.USAGE),
    BILLING(Res.string.settings_billing, Nadi2Icons.CreditCard, SettingsPage.BILLING),
    STORAGE(Res.string.settings_storage, Nadi2Icons.Cloud, SettingsPage.STORAGE, waits = true),
    ACTIVITY_LOG(Res.string.settings_activity_log, Nadi2Icons.FileText, SettingsPage.ACTIVITY_LOG),
    APP_CONNECT(Res.string.rail_connect, Nadi2Icons.Blocks),
    ARTIFACTS(Res.string.rail_artifacts, Nadi2Icons.Layers, SettingsPage.ARTIFACTS),
    BOARDS(Res.string.boards_title, Nadi2Icons.SquareKanban),
    IMPORT(Res.string.settings_import, Nadi2Icons.Download, SettingsPage.IMPORT, waits = true),

    /** The person's own row, over the groups. */
    PROFILE(Res.string.home_profile, Nadi2Icons.CircleUser, SettingsPage.ACCOUNT),
}

/** The groups of the phone's Settings, under the profile row, in order: first what the person and their bots work with. */
val PhoneSettingsGroups: List<List<PhoneSettingsRow>> = listOf(
    PhoneSettingsRow.APP_CONNECT..PhoneSettingsRow.IMPORT,
    PhoneSettingsRow.GENERAL..PhoneSettingsRow.COMPUTERS,
    PhoneSettingsRow.USAGE..PhoneSettingsRow.ACTIVITY_LOG,
).map { range -> PhoneSettingsRow.entries.filter { it in range } }

/** The space between the status bar and the sheet. */
internal val SheetGap = 8.dp

/**
 * A phone's Settings: a sheet over the chat list, [height] high but for the status bar. The cross
 * or a swipe down closes it. Its first page has the profile, the sections, Sign out, and the logo
 * with the version; a section's page slides in over it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneSettingsSheet(models: SettingsModels, spaceId: String?, height: Dp, onClosed: () -> Unit) {
    val viewModel = models.settings
    val state by viewModel.state.collectAsStateWithLifecycle()
    val providersState by models.providers.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.openPage, spaceId, providersState.catalog) { if (state.openPage == SettingsPage.MODELS) models.spaceModels.load(spaceId) }
    LaunchedEffect(Unit) { models.usage.readLimits() }
    LaunchedEffect(state.openPage) {
        when (state.openPage) {
            SettingsPage.MODELS -> models.providers.load()
            SettingsPage.BILLING -> models.billing.open()
            SettingsPage.USAGE -> models.usage.open()
            SettingsPage.ACCOUNT -> models.account.load()
            // The time zone may have been set elsewhere since.
            SettingsPage.GENERAL -> viewModel.readAccount()
            else -> Unit
        }
    }
    val meetings = LocalMeetings.current
    val area = models.areas[state.openPage]
    LaunchedEffect(area) { area?.open() }
    DisposableEffect(state.openPage) {
        onDispose {
            models.account.leave()
            area?.leave()
        }
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { if (!sheet.isVisible) onClosed() } }
    val atFirstPage = state.openPage == null && state.openSoon == null
    Nadi2BottomSheet(onClosed, sheetState = sheet, container = Nadi2Theme.colors.background, insets = false, closesOnBack = atFirstPage) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // The handle over the pages is 11 points high.
        Box(Modifier.fillMaxWidth().height(height - top - SheetGap - 11.dp)) {
            val back = {
                val within = when (state.openPage) {
                    SettingsPage.MODELS -> models.providers.back()
                    SettingsPage.BILLING -> models.usage.back() || models.billing.back()
                    SettingsPage.USAGE -> models.usage.back()
                    SettingsPage.ACCOUNT -> models.account.close()
                    SettingsPage.GENERAL -> meetings?.backInSettings() == true || viewModel.closeGeneral()
                    else -> area?.back() == true
                }
                if (!within) viewModel.closePage()
            }
            area?.Questions()
            CallBarUnder(side = 12.dp) { modifier -> Box(modifier) { PhonePages(phoneSettingsPages(models, state, providersState, back, close), onBack = back, inSheet = true) } }
            if (state.openPage == SettingsPage.MODELS && providersState.atRoot) {
                val spaceModelsState by models.spaceModels.state.collectAsStateWithLifecycle()
                KeepOwnNotice(models.spaceModels, spaceModelsState, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun phoneSettingsPages(models: SettingsModels, state: SettingsUiState, providersState: ProvidersUiState, back: () -> Unit, close: () -> Unit): List<PhonePage> = buildList {
    val viewModel = models.settings
    val providers = models.providers
    val billing = models.billing
    val account = models.account
    val spaceModelsState by models.spaceModels.state.collectAsStateWithLifecycle()
    val billingState by billing.state.collectAsStateWithLifecycle()
    val accountState by account.state.collectAsStateWithLifecycle()
    val usage = models.usage
    val usageState by usage.state.collectAsStateWithLifecycle()
    val meetings = LocalMeetings.current
    val areaPages = models.areas[state.openPage]?.let { area -> key(area) { area.pages() } }
    // Over Usage, and over Billing, which leads to it.
    val creditPage = PhonePage(UsagePage.CREDIT) { SheetPage(stringResource(Res.string.usage_credit), onBack = back, onClose = close) { CreditContent(usage, usageState) } }
    add(
        PhonePage("settings") {
            SheetPage(stringResource(Res.string.settings_title), onBack = null, onClose = close, scroll = models.homeScroll ?: rememberScrollState()) {
                SettingsHome(state, usageState, { if (it == PhoneSettingsRow.APP_CONNECT) models.onAppConnect() else if (it == PhoneSettingsRow.BOARDS) models.onBoards() else viewModel.openRow(it) }, viewModel::requestSignOut, models.onInvite, models.organizations)
            }
        },
    )
    val soon = state.openSoon
    when {
        soon != null -> add(
            PhonePage(soon) {
                SheetFrame(stringResource(soon.title), onBack = viewModel::closePage, onClose = close) {
                    Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                        EmptyState(stringResource(Res.string.coming_soon_title), stringResource(Res.string.coming_soon_body), icon = soon.icon)
                    }
                }
            },
        )
        state.openPage == SettingsPage.GENERAL -> {
            add(
                PhonePage(SettingsPage.GENERAL) {
                    SheetPage(stringResource(SettingsPage.GENERAL.title), onBack = back, onClose = close) { PhoneGeneral(state, viewModel) }
                },
            )
            when (state.generalPage) {
                GeneralPage.LANGUAGE -> add(
                    PhonePage(GeneralPage.LANGUAGE) {
                        SheetPage(stringResource(Res.string.settings_language), onBack = back, onClose = close) {
                            LanguageChoices(state.language, state.languages) {
                                viewModel.setLanguage(it)
                                viewModel.closeGeneral()
                            }
                        }
                    },
                )
                GeneralPage.TIME_ZONE -> add(
                    PhonePage(GeneralPage.TIME_ZONE) {
                        SheetFrame(stringResource(Res.string.settings_time_zone), onBack = back, onClose = close) {
                            TimeZoneChoices(state.account.timeZone) {
                                viewModel.setTimeZone(it)
                                viewModel.closeGeneral()
                            }
                        }
                    },
                )
                GeneralPage.LICENCES -> add(PhonePage(GeneralPage.LICENCES) { SheetPage(stringResource(Res.string.settings_licences), onBack = back, onClose = close) { LicencesPage() } })
                null -> Unit
            }
            if (meetings?.listInSettings == true) {
                add(PhonePage("meetings") { SheetPage(stringResource(Res.string.meeting_settings), onBack = back, onClose = close) { AllMeetings(meetings) } })
                meetings.meetingInSettings?.let { add(PhonePage(it) { SheetPage(stringResource(Res.string.meeting_title), onBack = back, onClose = close) { MeetingInSettings(meetings) } }) }
            }
        }
        state.openPage == SettingsPage.ACCOUNT -> {
            add(
                PhonePage(SettingsPage.ACCOUNT) {
                    SheetPage(stringResource(SettingsPage.ACCOUNT.title), onBack = back, onClose = close) {
                        AccountSettings(account, accountState, state.account)
                        AccountQuestions(account, accountState, state.account)
                    }
                },
            )
            val sharing = account.sharing
            if (accountState.step == AccountStep.Sharing && sharing != null) add(
                PhonePage(AccountStep.Sharing) {
                    SheetPage(stringResource(Res.string.sharing_title), onBack = back, onClose = close) { AiSharingPage(sharing) }
                },
            )
            if (accountState.step == AccountStep.Password) add(
                PhonePage(AccountStep.Password) {
                    SheetPage(stringResource(Res.string.settings_change_password), onBack = back, onClose = close) { PasswordPage(account, accountState) }
                },
            )
        }
        state.openPage == SettingsPage.MODELS -> providersState.pages.forEachIndexed { index, page ->
            val shown = providersState.copy(pages = providersState.pages.take(index + 1))
            add(
                PhonePage(page) {
                    SheetPage(providerPageTitle(shown), onBack = back, onClose = close) { ProviderPageContent(providers, shown, onCredit = { viewModel.openPage(SettingsPage.BILLING) }, ownModels = models.ownModels) { SpaceModelsContent(models.spaceModels, spaceModelsState, remember(providers) { ManageModels(providers) }) } }
                },
            )
        }
        state.openPage == SettingsPage.BILLING -> {
            for (page in setOf(BillingPage.PLAN, billingState.page)) add(
                PhonePage(page) {
                    SheetPage(billingPageTitle(billingState, page), onBack = back, onClose = close) { BillingPageContent(billing, billingState, models.showCredit, page = page) }
                },
            )
            if (usageState.page == UsagePage.CREDIT) add(creditPage)
        }
        state.openPage == SettingsPage.ARTIFACTS && models.artifacts != null -> add(
            PhonePage(SettingsPage.ARTIFACTS) {
                SheetFrame(stringResource(SettingsPage.ARTIFACTS.title), onBack = back, onClose = close) { models.artifacts.invoke() }
            },
        )
        areaPages != null -> for (page in areaPages) add(PhonePage(page.id) { SheetPage(page.title, onBack = back, onClose = close) { page.content() } })
        state.openPage == SettingsPage.USAGE -> {
            add(PhonePage(SettingsPage.USAGE) { SheetPage(stringResource(SettingsPage.USAGE.title), onBack = back, onClose = close) { PhoneUsageContent(usage, usageState) } })
            if (usageState.page == UsagePage.CREDIT) add(creditPage)
        }
    }
}

/** A page of the sheet: its header, and [content] that fills the rest. */
@Composable
internal fun SheetFrame(title: String, onBack: (() -> Unit)?, onClose: () -> Unit, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxSize()) {
        // With the handle above it the header is 64 points high, the title a little under its middle.
        Box(Modifier.fillMaxWidth().height(53.dp).padding(horizontal = Nadi2Spacing.lg)) {
            Text(
                title,
                Modifier.align(Alignment.Center).padding(top = 1.dp, start = 52.dp, end = 52.dp).semantics { heading() },
                color = colors.foreground,
                style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (onBack != null) SheetButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), 22.dp, Modifier.align(Alignment.TopStart), onBack)
            SheetButton(Nadi2Icons.X, stringResource(Res.string.common_close), 19.dp, Modifier.align(Alignment.TopEnd), onClose)
        }
        content()
    }
}

/** A [SheetFrame] whose groups scroll. */
@Composable
internal fun SheetPage(title: String, onBack: (() -> Unit)?, onClose: () -> Unit, scroll: ScrollState = rememberScrollState(), content: @Composable () -> Unit) = SheetFrame(title, onBack, onClose) {
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).imePadding().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 6.dp).navigationBarsPadding().padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) { content() }
}

/** A round button in a sheet's header. */
@Composable
internal fun SheetButton(icon: ImageVector, label: String, iconSize: Dp, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier.padding(top = 2.dp).size(Nadi2Layout.touchTarget).alpha(if (pressed) 0.6f else 1f).clip(CircleShape).background(Nadi2Theme.colors.secondary)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Nadi2Icon(icon, iconSize, Nadi2Theme.colors.foreground, contentDescription = label) }
}

/** The first page: who is signed in, the sections, Sign out, and the app with its version. */
@Composable
private fun SettingsHome(state: SettingsUiState, usage: UsageUiState, onOpen: (PhoneSettingsRow) -> Unit, onSignOut: () -> Unit, onInvite: (() -> Unit)?, organizations: Organizations?) {
    val colors = Nadi2Theme.colors
    ProfileCard(state.account) { onOpen(PhoneSettingsRow.PROFILE) }
    organizations?.let { OrganizationSection(it) }
    if (usage.hasLimits) SettingsSection(null) { custom { LimitRows(usage, { onOpen(PhoneSettingsRow.BILLING) }, { onOpen(PhoneSettingsRow.USAGE) }) } }
    PhoneSettingsGroups.forEach { all ->
        val group = all.filter { !it.waits || it.page in state.served }
        val titles = group.map { stringResource(it.title) }
        SettingsSection(null) {
            group.forEachIndexed { i, entry -> row(titles[i], icon = entry.icon, trailing = SettingsTrailing.Chevron, onClick = { onOpen(entry) }) }
        }
    }
    if (onInvite != null) {
        val invite = stringResource(Res.string.invite_open)
        SettingsSection(null) { row(invite, icon = Nadi2Icons.Gift, onClick = onInvite) }
    }
    Nadi2Button(
        stringResource(if (state.signingOut) Res.string.settings_signing_out else Res.string.settings_sign_out),
        onSignOut,
        Modifier.fillMaxWidth(),
        variant = ButtonVariant.SECONDARY,
        enabled = !state.signingOut,
        height = 50.dp,
    )
    Column(Modifier.fillMaxWidth().padding(vertical = Nadi2Spacing.sm), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BrandMark(52.dp, Modifier.clearAndSetSemantics {})
        Text(stringResource(Res.string.settings_version, AppInfo.NAME, appVersion()), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}

/** The organizations to choose from, where there are several. */
@Composable
private fun OrganizationSection(organizations: Organizations) {
    val state by organizations.state.collectAsStateWithLifecycle()
    LaunchedEffect(organizations) { organizations.load() }
    if (state.choices.isNotEmpty()) SettingsSection(stringResource(Res.string.spaces_organization)) {
        for (each in state.choices) {
            val current = each.id == state.active?.id
            choice(each.name, current, unread = each.hasUnread && !current) { organizations.switch(each) }
        }
    }
}

@Composable
private fun ProfileCard(account: Account, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Nadi2Radius.group))
            .background(colors.card)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 76.dp)
            .padding(horizontal = Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PersonAvatar(account.displayName, 52.dp, picture = account.pictureUrl)
        Column(Modifier.weight(1f)) {
            Text(account.displayName, color = colors.foreground, style = type.body.copy(fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            (account.email ?: account.server).takeIf { it != account.displayName }?.let {
                Text(it, color = colors.mutedForeground, style = type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

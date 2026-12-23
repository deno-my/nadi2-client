package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.AppMark
import com.nadi2.client.data.apps.AppsNotice
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.apps.CatalogApp
import com.nadi2.client.data.apps.mark
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.PanelTitleTop
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Chip
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_checked
import com.nadi2.client.ui.resources.account_tools
import com.nadi2.client.ui.resources.app_connected_for_bot
import com.nadi2.client.ui.resources.app_connected_toast
import com.nadi2.client.ui.resources.app_sign_in_cancelled
import com.nadi2.client.ui.resources.apps_all
import com.nadi2.client.ui.resources.apps_connected_tab
import com.nadi2.client.ui.resources.apps_count
import com.nadi2.client.ui.resources.apps_intro
import com.nadi2.client.ui.resources.apps_load_failed
import com.nadi2.client.ui.resources.apps_load_failed_text
import com.nadi2.client.ui.resources.apps_mark_connected
import com.nadi2.client.ui.resources.apps_mark_needs_you
import com.nadi2.client.ui.resources.apps_no_match
import com.nadi2.client.ui.resources.apps_no_match_text
import com.nadi2.client.ui.resources.apps_search
import com.nadi2.client.ui.resources.apps_search_in
import com.nadi2.client.ui.resources.apps_see_all
import com.nadi2.client.ui.resources.apps_skills_tab
import com.nadi2.client.ui.resources.apps_try_again
import com.nadi2.client.ui.resources.connected_accounts
import com.nadi2.client.ui.resources.connected_apps
import com.nadi2.client.ui.resources.connected_browse
import com.nadi2.client.ui.resources.connected_col_account
import com.nadi2.client.ui.resources.connected_col_app
import com.nadi2.client.ui.resources.connected_col_bots
import com.nadi2.client.ui.resources.connected_col_status
import com.nadi2.client.ui.resources.connected_col_tools
import com.nadi2.client.ui.resources.connected_custom
import com.nadi2.client.ui.resources.connected_custom_note
import com.nadi2.client.ui.resources.connected_custom_server
import com.nadi2.client.ui.resources.connected_empty
import com.nadi2.client.ui.resources.connected_empty_text
import com.nadi2.client.ui.resources.connected_summary
import com.nadi2.client.ui.resources.custom_add
import com.nadi2.client.ui.resources.custom_add_from_github
import com.nadi2.client.ui.resources.custom_add_server
import com.nadi2.client.ui.resources.custom_add_skill
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.skills_search
import com.nadi2.client.ui.said
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The narrowest a card of the computer's grid gets: 4 columns at a 1280-point window, 3 when narrower. */
private val CardMinWidth = 250.dp
private val CardGap = 14.dp

/**
 * The computer's App Connect: one page across the panel beside the icon bar. The header has the
 * title, All apps and Connected, and the search; under it each category's first row of cards
 * with See all, or the Connected table. A card opens the app in a sheet over the page.
 */
@Composable
fun AppConnectPage(model: AppsViewModel, bots: List<ChatRow>, modifier: Modifier = Modifier) {
    ReadsAppsOnOpen(model)
    val colors = Nadi2Theme.colors
    val state by model.state.collectAsState()
    val tab by model.tab.collectAsState()
    val category by model.category.collectAsState()
    val open by model.open.collectAsState()
    val search = remember { TextFieldState() }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(search) { snapshotFlow { search.text.toString() }.drop(1).collect { query = it } }
    val shownCategory = state.catalog?.categories?.firstOrNull { it.id == category }
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (shownCategory != null) {
                Row(Modifier.padding(start = 28.dp, top = PanelTitleTop), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { model.showCategory(null); search.clearText() }.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Nadi2Icon(Nadi2Icons.ChevronLeft, 14.dp, colors.mutedForeground)
                        Text(stringResource(Res.string.rail_connect), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                    }
                }
            }
            Header(model, state, tab, search, shownCategory?.name, shownCategory?.let { c -> state.catalog?.apps?.count { it.category == c.id } })
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !state.ready && state.error != null -> LoadFailed(model, Modifier.align(Alignment.Center))
                    !state.ready -> Spinner()
                    tab == AppsTab.SKILLS && shownCategory == null -> SkillCards(model, query)
                    tab == AppsTab.CONNECTED && shownCategory == null -> ConnectedTable(model, state, bots, query, onBrowse = { model.showTab(AppsTab.ALL) })
                    query.isNotBlank() -> {
                        val apps = state.catalog!!.apps.filter { shownCategory == null || it.category == shownCategory.id }.matching(query)
                        if (apps.isEmpty()) NoMatch(query, Modifier.align(Alignment.Center)) else CardGrid(model, state, apps)
                    }
                    shownCategory != null -> CardGrid(model, state, state.catalog!!.apps.filter { it.category == shownCategory.id })
                    else -> Sections(model, state)
                }
            }
        }
        val toastText = toastText(model)
        ArtifactNotice(toastText.first, toastText.second, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))
        AddCustomDialogs(model)
        open?.let { key -> state.subject(key) }?.let { subject ->
            AppSheet(model, subject, bots, onClose = { model.open(null) })
        }
        val skills by model.skills.state.collectAsState()
        open?.let { key -> skills.library?.subject(key) }?.let { skill -> SkillSheet(model, skill, bots, onClose = { model.open(null) }) }
    }
}

/** Reads the catalog and the accounts each time the page shows, and the account again when the window comes back to the front. */
@Composable
internal fun ReadsAppsOnOpen(model: AppsViewModel) {
    androidx.lifecycle.compose.LifecycleResumeEffect(model) {
        model.refresh()
        model.recheck()
        onPauseOrDispose { }
    }
}

/** The line shown for a moment, and how to dismiss it: a connect, a check, a cancelled sign-in or a refusal. */
@Composable
internal fun toastText(model: AppsViewModel): Pair<String?, () -> Unit> {
    val toast by model.toast.collectAsState()
    val state by model.state.collectAsState()
    val mine = when (val t = toast) {
        is AppsToast.Connected -> if (t.botName != null) stringResource(Res.string.app_connected_for_bot, t.appName, t.botName) else stringResource(Res.string.app_connected_toast, t.appName)
        is AppsToast.Working -> stringResource(Res.string.account_checked, t.accountName)
        null -> null
    }
    if (mine != null) return mine to model::dismissToast
    val notice = when (val n = state.notice) {
        AppsNotice.SignInCancelled -> stringResource(Res.string.app_sign_in_cancelled)
        is AppsNotice.Refused -> said(n.message)
        null -> null
    }
    return notice to model::dismissNotice
}

@Composable
private fun Header(model: AppsViewModel, state: AppsState, tab: AppsTab, search: TextFieldState, category: String?, categoryCount: Int?) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = if (category != null) 6.dp else PanelTitleTop, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(category ?: stringResource(Res.string.rail_connect), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.largeTitle, maxLines = 1)
            Spacer(Modifier.width(Nadi2Spacing.lg))
            if (category != null) {
                if (categoryCount != null) Text(pluralStringResource(Res.plurals.apps_count, categoryCount, categoryCount), color = colors.mutedForeground, style = Nadi2Theme.type.body)
            } else {
                AppsTabs(model, state, Modifier.width(if (state.takesServers) 330.dp else 236.dp))
            }
            Spacer(Modifier.weight(1f))
            SearchField(
                search, Modifier.widthIn(max = 330.dp),
                placeholder = if (category != null) stringResource(Res.string.apps_search_in, category) else stringResource(if (tab == AppsTab.SKILLS) Res.string.skills_search else Res.string.apps_search),
                onClear = { search.clearText() },
            )
            if (category == null && state.takesServers) {
                Spacer(Modifier.width(Nadi2Spacing.sm))
                AddCustomButton(model)
            }
        }
        if (tab == AppsTab.ALL && category == null) {
            Spacer(Modifier.height(10.dp))
            Text(stringResource(Res.string.apps_intro), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
    }
}

/** All apps, Connected with their number, and Skills where the server has them. */
@Composable
internal fun AppsTabs(model: AppsViewModel, state: AppsState, modifier: Modifier) {
    val tab by model.tab.collectAsState()
    val connected = state.accounts.mapNotNull { it.appId }.distinct().size + state.custom.size
    SegmentedControl(
        listOfNotNull(
            Segment(AppsTab.ALL, stringResource(Res.string.apps_all)),
            Segment(AppsTab.CONNECTED, "${stringResource(Res.string.apps_connected_tab)}  $connected"),
            Segment(AppsTab.SKILLS, stringResource(Res.string.apps_skills_tab)).takeIf { state.takesServers },
        ),
        tab, model::showTab, modifier,
    )
}

/** "Add custom": what the person can add that the catalog does not have. */
@Composable
internal fun AddCustomButton(model: AppsViewModel) {
    val menus = LocalMenuHost.current
    var anchor by remember { mutableStateOf(Rect.Zero) }
    val title = stringResource(Res.string.custom_add)
    val server = stringResource(Res.string.custom_add_server)
    val fromGitHub = stringResource(Res.string.custom_add_from_github)
    val write = stringResource(Res.string.custom_add_skill)
    val open = {
        menus.open(
            MenuRequest(
                title,
                listOf(
                    MenuItem(server, Nadi2Icons.Plug) { model.add(AddCustom.SERVER) },
                    MenuItem(fromGitHub, Nadi2Icons.Download) { model.add(AddCustom.SKILL_FROM_GITHUB) },
                    MenuItem(write, Nadi2Icons.Pencil) { model.add(AddCustom.SKILL) },
                ),
                // At the end of the page: the menu lines up with the button's end.
                anchor, at = anchor.bottomRight,
            ),
        )
    }
    val at = Modifier.onGloballyPositioned { anchor = it.boundsInRoot() }
    if (Nadi2Theme.isDesktop) Nadi2Button(title, open, at, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Plus)
    else Nadi2IconButton(Nadi2Icons.Plus, title, open, at, iconSize = 24.dp)
}

@Composable
private fun LoadFailed(model: AppsViewModel, modifier: Modifier) {
    EmptyState(
        stringResource(Res.string.apps_load_failed), stringResource(Res.string.apps_load_failed_text), modifier,
        icon = Nadi2Icons.Plug, actionLabel = stringResource(Res.string.apps_try_again), actionIcon = Nadi2Icons.RefreshCw, onAction = model::refresh,
    )
}

@Composable
internal fun NoMatch(query: String, modifier: Modifier) {
    EmptyState(stringResource(Res.string.apps_no_match, query.trim()), stringResource(Res.string.apps_no_match_text), modifier.widthIn(max = 420.dp), icon = Nadi2Icons.SearchX)
}

/** Each category: its name and count, See all, and one row of cards. */
@Composable
private fun Sections(model: AppsViewModel, state: AppsState) {
    val catalog = state.catalog ?: return
    val list = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = columnsFor(maxWidth - 56.dp)
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 28.dp, end = 28.dp, bottom = 28.dp)) {
            catalog.categories.forEach { category ->
                val apps = catalog.apps.filter { it.category == category.id }
                if (apps.isEmpty()) return@forEach
                item(key = "head ${category.id}") { SectionHead(category.name, apps.size) { model.showCategory(category.id) } }
                item(key = "row ${category.id}") { CardRow(model, state, apps.take(columns), columns) }
            }
        }
    }
}

private fun columnsFor(width: androidx.compose.ui.unit.Dp): Int = maxOf(1, ((width + CardGap) / (CardMinWidth + CardGap)).toInt())

@Composable
private fun SectionHead(name: String, count: Int, onSeeAll: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
        Spacer(Modifier.width(Nadi2Spacing.sm))
        Text("$count", color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Spacer(Modifier.weight(1f))
        if (onSeeAll != null) Text(
            stringResource(Res.string.apps_see_all),
            Modifier.clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = onSeeAll).padding(2.dp),
            color = colors.link, style = Nadi2Theme.type.body,
        )
    }
}

@Composable
private fun CardGrid(model: AppsViewModel, state: AppsState, apps: List<CatalogApp>) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = columnsFor(maxWidth - 56.dp)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 28.dp, end = 28.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            items(apps.chunked(columns), key = { row -> row.first().id }) { row -> CardRow(model, state, row, columns) }
        }
    }
}

@Composable
private fun CardRow(model: AppsViewModel, state: AppsState, apps: List<CatalogApp>, columns: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CardGap)) {
        apps.forEach { app -> AppCard(app, state.mark(app.id), { model.open(app.id) }, Modifier.weight(1f)) }
        repeat(columns - apps.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun AppCard(app: CatalogApp, mark: AppMark, onClick: () -> Unit, modifier: Modifier) =
    Card(app.name, app.line, mark, onClick, modifier) { AppLogo(app.name, app.logo, 44.dp, appId = app.id) }

@Composable
private fun Card(name: String, line: String, mark: AppMark, onClick: (() -> Unit)?, modifier: Modifier, tile: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Box(
        modifier.clip(shape).background(colors.dialog).hairline(colors.cardOutline, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).markWords(mark).heightIn(min = 76.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            tile()
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(name, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MarkIcon(mark, Modifier.align(Alignment.TopEnd).padding(10.dp))
    }
}

/** The computer's Skills tab: the person's own first, then the ready-made ones by category. */
@Composable
private fun SkillCards(model: AppsViewModel, query: String) {
    val groups = skillGroups(model, query) ?: return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = columnsFor(maxWidth - 56.dp)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 28.dp, end = 28.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(CardGap)) {
            groups.forEach { group ->
                item(key = "head ${group.title}") { SectionHead(group.title, group.rows.size, onSeeAll = null) }
                items(group.rows.chunked(columns), key = { row -> "${group.title} ${row.first().key}" }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CardGap)) {
                        row.forEach { skill -> Card(skill.name, skill.line, skill.appMark, skill.opens?.let { key -> { model.open(key) } }, Modifier.weight(1f)) { SkillTile(skill.name, skill.mark, 44.dp) } }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** The green check of a connected app, or the amber warning of one that needs the person. Its words are
 *  the row's [markWords], so a screen reader says the app's name first. */
@Composable
internal fun MarkIcon(mark: AppMark, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 15.dp) {
    val colors = Nadi2Theme.colors
    when (mark) {
        AppMark.CONNECTED -> Nadi2Icon(Nadi2Icons.Check, size, colors.success, modifier, contentDescription = null)
        AppMark.NEEDS_YOU -> Nadi2Icon(Nadi2Icons.TriangleAlert, size, colors.warning, modifier, contentDescription = null)
        AppMark.NONE -> Unit
    }
}

/** What a row's mark says, as its state. */
@Composable
internal fun Modifier.markWords(mark: AppMark): Modifier {
    val words = when (mark) {
        AppMark.CONNECTED -> stringResource(Res.string.apps_mark_connected)
        AppMark.NEEDS_YOU -> stringResource(Res.string.apps_mark_needs_you)
        AppMark.NONE -> return this
    }
    return semantics { stateDescription = words }
}

/**
 * The computer's Connected tab: a table with one row per account (App, Account, Status, Bots,
 * Tools), then the custom servers made on the web. A row opens the app's sheet.
 */
@Composable
private fun ConnectedTable(model: AppsViewModel, state: AppsState, bots: List<ChatRow>, query: String, onBrowse: () -> Unit) {
    val colors = Nadi2Theme.colors
    val words = query.trim()
    // Each app's accounts together, by the app's name and then the account's.
    val shown = state.accounts
        .filter { words.isEmpty() || it.name.contains(words, ignoreCase = true) || state.app(it.appId)?.name?.contains(words, ignoreCase = true) == true }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, { a: AppAccount -> state.app(a.appId)?.name ?: a.name }).thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    val custom = state.custom.let { all -> shown.filter { it in all } }
    val accounts = shown.filter { it !in custom }
    if (state.accounts.isNotEmpty() && shown.isEmpty()) {
        Box(Modifier.fillMaxSize()) { NoMatch(words, Modifier.align(Alignment.Center)) }
        return
    }
    if (state.accounts.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            EmptyState(
                stringResource(Res.string.connected_empty), stringResource(Res.string.connected_empty_text), Modifier.align(Alignment.Center),
                icon = Nadi2Icons.Plug, actionLabel = stringResource(Res.string.connected_browse), actionIcon = null, onAction = onBrowse,
            )
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 28.dp, end = 28.dp, bottom = 28.dp)) {
        if (accounts.isNotEmpty()) {
            val apps = accounts.mapNotNull { it.appId }.distinct().size
            TableHead(
                stringResource(Res.string.connected_apps),
                stringResource(
                    Res.string.connected_summary,
                    pluralStringResource(Res.plurals.apps_count, apps, apps),
                    pluralStringResource(Res.plurals.connected_accounts, accounts.size, accounts.size),
                ),
            )
            Table(model, state, accounts, bots, header = true)
        }
        if (custom.isNotEmpty()) {
            Spacer(Modifier.height(Nadi2Spacing.xl))
            TableHead(stringResource(Res.string.connected_custom), "${custom.size}")
            Table(model, state, custom, bots, header = false)
            if (!state.takesServers) Text(stringResource(Res.string.connected_custom_note), Modifier.padding(top = 10.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
    }
}

@Composable
private fun TableHead(title: String, detail: String) {
    val colors = Nadi2Theme.colors
    Row(Modifier.padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
        Spacer(Modifier.width(Nadi2Spacing.sm))
        Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
}

private val ColumnWeights = listOf(0.26f, 0.17f, 0.2f, 0.21f, 0.16f)

@Composable
private fun Table(model: AppsViewModel, state: AppsState, accounts: List<AppAccount>, bots: List<ChatRow>, header: Boolean) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.dialog).hairline(colors.cardOutline, shape)) {
        if (header) {
            Row(Modifier.fillMaxWidth().background(colors.muted.copy(alpha = 0.5f)).padding(horizontal = 18.dp, vertical = 10.dp)) {
                listOf(Res.string.connected_col_app, Res.string.connected_col_account, Res.string.connected_col_status, Res.string.connected_col_bots, Res.string.connected_col_tools)
                    .forEachIndexed { i, res -> Text(stringResource(res), Modifier.weight(ColumnWeights[i]), color = colors.mutedForeground, style = Nadi2Theme.type.secondary) }
                Spacer(Modifier.width(24.dp))
            }
        }
        accounts.forEachIndexed { index, account ->
            if (index > 0 || header) HorizontalDivider(thickness = 0.5.dp, color = colors.cardOutline)
            val app = state.app(account.appId)
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { model.openAccount(account) }.heightIn(min = 56.dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(ColumnWeights[0]), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    AppLogo(app?.name ?: account.name, app?.logo, 30.dp, appId = app?.id, custom = app == null)
                    Text(app?.name ?: account.name, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(if (app == null) stringResource(Res.string.connected_custom_server) else account.name, Modifier.weight(ColumnWeights[1]), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AccountStatusLine(account, Modifier.weight(ColumnWeights[2]), tools = false)
                Row(Modifier.weight(ColumnWeights[3]), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val mine = bots.filter { it.id in account.botIds }
                    if (account.allBots || mine.isEmpty()) {
                        Nadi2Icon(Nadi2Icons.Users, 15.dp, colors.mutedForeground)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { mine.take(3).forEach { BotAvatar(it.color, it.id, 18.dp, logo = it.logoAvatar) } }
                    }
                    Text(botsWords(account, bots), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val tools = account.toolCount?.let { pluralStringResource(Res.plurals.account_tools, it, it) }
                if (tools != null) Text(tools, Modifier.weight(ColumnWeights[4]), color = colors.foreground, style = Nadi2Theme.type.body) else Spacer(Modifier.weight(ColumnWeights[4]))
                Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground, Modifier.width(24.dp))
            }
        }
    }
}

/**
 * One app over the computer's page, about 640 points wide: the logo, name and line, the main
 * button and a close button; under them [AppPageBody]. Esc or the close button goes back.
 */
@Composable
private fun AppSheet(model: AppsViewModel, subject: AppPageSubject, bots: List<ChatRow>, onClose: () -> Unit) {
    val colors = Nadi2Theme.colors
    val uri = LocalUriHandler.current
    val state by model.state.collectAsState()
    val busy by model.busy.collectAsState()
    var keyForm by remember(subject.app?.id) { mutableStateOf(false) }
    val app = subject.app
    val signingIn = state.signingIn?.takeIf { subject.signsIn(it) } != null
    ConnectSheet(onClose, {
        AppLogo(subject.name, app?.logo, 56.dp, appId = app?.id, custom = subject.custom)
        Column(Modifier.weight(1f)) {
            Text(subject.name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app?.line ?: stringResource(Res.string.connected_custom_server), color = colors.mutedForeground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (app != null && !keyForm && !(signingIn && state.signingIn?.inBrowser == true)) {
            Column(horizontalAlignment = Alignment.End) {
                MainButton(model, app, busy, signingIn, newAccount = subject.accounts.isNotEmpty(), onKeyForm = { keyForm = it })
                if (subject.accounts.isEmpty()) UseKeyLink(app, { keyForm = it })
            }
        }
    }) {
        AppPageBody(model, subject, bots, onOpenUrl = { runCatching { uri.openUri(it) } }, header = false, keyForm = keyForm, onKeyForm = { keyForm = it })
    }
}

/** One skill over the computer's page, as an app is. */
@Composable
private fun SkillSheet(model: AppsViewModel, skill: SkillSubject, bots: List<ChatRow>, onClose: () -> Unit) {
    val colors = Nadi2Theme.colors
    ConnectSheet(onClose, {
        SkillTile(skill.name, skill.ready?.mark ?: skill.own?.mark, 56.dp)
        Column(Modifier.weight(1f)) {
            Text(skill.name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Chip(skillKind(skill))
                Text(skill.line, color = colors.mutedForeground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (skill.own == null) AddSkillButton(model.skills, skill)
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { SkillBody(model.skills, skill, bots, header = false, onClosed = onClose) }
    }
}

/** A sheet over the computer's App Connect: [head] beside the close button, and what scrolls under it. */
@Composable
private fun ConnectSheet(onClose: () -> Unit, head: @Composable RowScope.() -> Unit, body: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    CoversNativeViews()
    Box(
        Modifier.fillMaxSize().background(colors.overlay).pointerInput(onClose) { detectTapGestures { onClose() } }
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) { onClose(); true } else false }
            // Esc in a field only leaves it; the sheet takes focus back so the next Esc closes it.
            .onFocusChanged { if (!it.hasFocus) runCatching { focus.requestFocus() } }
            .focusRequester(focus).focusable(),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(Nadi2Radius.dialog)
        Column(
            Modifier.padding(28.dp).widthIn(max = 640.dp).fillMaxWidth().clip(shape).background(colors.dialog).hairline(colors.border, shape)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.Top) {
                Row(Modifier.weight(1f).padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), content = head)
                CloseButton(onClose)
            }
            Column(
                Modifier.fillMaxWidth().heightIn(max = 620.dp).verticalScroll(rememberScrollState()).padding(start = 26.dp, end = 26.dp, top = 16.dp, bottom = 24.dp),
                content = body,
            )
        }
    }
}

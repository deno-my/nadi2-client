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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AppMark
import com.nadi2.client.data.apps.AppsNotice
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.apps.ChatChannel
import com.nadi2.client.data.apps.ChatChannelsState
import com.nadi2.client.data.apps.MoreApp
import com.nadi2.client.data.apps.MoreAppList
import com.nadi2.client.data.apps.MoreAppsState
import com.nadi2.client.data.apps.mark
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.PanelTitleTop
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.components.BusyIcon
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
import com.nadi2.client.ui.needsyou.needsYou
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_checked
import com.nadi2.client.ui.resources.app_connected_for_bot
import com.nadi2.client.ui.resources.app_connected_toast
import com.nadi2.client.ui.resources.app_sign_in_cancelled
import com.nadi2.client.ui.resources.apps_all
import com.nadi2.client.ui.resources.apps_count
import com.nadi2.client.ui.resources.apps_intro
import com.nadi2.client.ui.resources.apps_intro_short
import com.nadi2.client.ui.resources.apps_load_failed
import com.nadi2.client.ui.resources.apps_load_failed_text
import com.nadi2.client.ui.resources.apps_mark_connected
import com.nadi2.client.ui.resources.apps_mark_needs_you
import com.nadi2.client.ui.resources.apps_more_tab
import com.nadi2.client.ui.resources.apps_no_match
import com.nadi2.client.ui.resources.apps_no_match_text
import com.nadi2.client.ui.resources.apps_search
import com.nadi2.client.ui.resources.apps_search_in
import com.nadi2.client.ui.resources.apps_search_space
import com.nadi2.client.ui.resources.apps_see_all
import com.nadi2.client.ui.resources.apps_skills_tab
import com.nadi2.client.ui.resources.apps_try_again
import com.nadi2.client.ui.resources.connected_custom_server
import com.nadi2.client.ui.resources.custom_add
import com.nadi2.client.ui.resources.custom_add_from_github
import com.nadi2.client.ui.resources.custom_add_server
import com.nadi2.client.ui.resources.custom_add_skill
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.place_moved
import com.nadi2.client.ui.resources.place_name_taken
import com.nadi2.client.ui.resources.plugins_added_tab
import com.nadi2.client.ui.resources.plugins_intro
import com.nadi2.client.ui.resources.plugins_intro_pick
import com.nadi2.client.ui.resources.plugins_search
import com.nadi2.client.ui.resources.skills_search
import com.nadi2.client.ui.resources.skills_search_in
import com.nadi2.client.ui.said
import com.nadi2.client.ui.spaces.spaceWords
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
 * title, Added and All apps, and the search; under it each category's first row of cards
 * with See all, or the tables of what was added. A card opens the app in a sheet over the page.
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
    SearchesMoreApps(model, query)
    val more by model.more.state.collectAsState()
    val channels by model.channels.state.collectAsState()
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
            Header(model, state, bots, tab, search, shownCategory?.name, shownCategory?.let { c -> state.catalog?.apps?.count { it.category == c.id } })
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !state.ready && state.error != null -> LoadFailed(model, Modifier.align(Alignment.Center))
                    !state.ready -> Spinner()
                    tab == AppsTab.SKILLS && shownCategory == null -> SkillCards(model, query)
                    tab == AppsTab.CONNECTED && shownCategory == null -> PluginTables(model, bots, query, onBrowse = { model.showTab(AppsTab.ALL) })
                    tab == AppsTab.MORE && more.offered && shownCategory == null -> {
                        val list = if (query.isBlank()) more.all else more.found
                        if (list?.empty == true) NoMatch(query, Modifier.align(Alignment.Center)) else CardGrid(model, emptyList(), list, header = false)
                    }
                    query.isNotBlank() -> {
                        val cards = catalogCards(model, state, channels, shownCategory?.id, query)
                        val found = more.found.takeIf { shownCategory == null }
                        if (cards.isEmpty() && found?.empty != false) NoMatch(query, Modifier.align(Alignment.Center)) else CardGrid(model, cards, found, header = true)
                    }
                    shownCategory != null -> CardGrid(model, catalogCards(model, state, channels, shownCategory.id), null, header = false)
                    else -> Sections(model, state, channels)
                }
            }
        }
        val toastText = toastText(model)
        ArtifactNotice(toastText.first, toastText.second, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))
        AddCustomDialogs(model)
        AddToSpaceDialog(model)
        open?.let { key -> state.subject(key) }?.let { subject ->
            AppSheet(model, subject, bots, onClose = { model.open(null) })
        }
        open?.let { key -> more.subject(key) }?.let { app -> MoreAppSheet(model, app, onClose = { model.open(null) }) }
        open?.let { key -> channels.subject(key) }?.let { channel -> ChannelSheet(model, channel, onClose = { model.open(null) }) }
        val skills by model.skills.state.collectAsState()
        open?.let { key -> skills.library?.subject(key) }?.let { skill -> SkillSheet(model, skill, bots, onClose = { model.open(null) }) }
    }
}

/** Has the server search the apps beyond the catalog for what is typed. */
@Composable
internal fun SearchesMoreApps(model: AppsViewModel, query: String) {
    LaunchedEffect(query) { model.search(query) }
    DisposableEffect(model) { onDispose { model.search("") } }
}

/** The app beyond the catalog, or the chat app, that [AppsViewModel.open] names. */
internal fun MoreAppsState.subject(key: String): MoreApp? = if (key.startsWith(AppsViewModel.MORE_PREFIX)) app(key.removePrefix(AppsViewModel.MORE_PREFIX)) else null

internal fun ChatChannelsState.subject(key: String): ChatChannel? =
    if (key.startsWith(AppsViewModel.CHANNEL_PREFIX)) channels.channel(key.removePrefix(AppsViewModel.CHANNEL_PREFIX)) else null

/** The catalog category the chat apps show in, as on the web. */
private const val CHANNELS_CATEGORY = "productivity"

/** Something App Connect lists: an app, one beyond the catalog, or a chat app. */
internal class ConnectEntry(val key: String, val name: String, val line: String?, val logo: String?, val appId: String?, val tag: ConnectTag?, val mark: AppMark, val open: () -> Unit)

/** The catalog's apps, then the chat apps, in [category] or in all, that match [query]. */
@Composable
internal fun catalogCards(model: AppsViewModel, state: AppsState, channels: ChatChannelsState, category: String?, query: String = ""): List<ConnectEntry> {
    val apps = state.catalog?.apps.orEmpty().filter { category == null || it.category == category }.matching(query)
        .map { app -> ConnectEntry(app.id, app.name, app.line, app.logo, app.id, null, state.mark(app.id)) { model.open(app.id) } }
    if (category != null && category != CHANNELS_CATEGORY) return apps
    val chats = channels.channels.channels.map { channel ->
        ConnectEntry("channel:${channel.provider}", channel.name, channelLine(channel), channel.logo, null, ConnectTag.CHANNEL, channels.mark(channel.provider)) { model.openChannel(channel.provider) }
    }
    val words = query.trim().lowercase().split(Regex("\\s+"))
    return apps + chats.filter { chat -> words.all { it in "${chat.name} ${chat.line}".lowercase() } }
}

internal fun moreEntry(model: AppsViewModel, more: MoreAppsState, app: MoreApp) =
    ConnectEntry("more:${app.id}", app.name, null, app.logo, null, ConnectTag.APP, more.mark(app.id)) { model.openMore(app) }

/** Reads the catalog and the accounts each time the page shows, and the account again when the window comes back to the front. */
@Composable
internal fun ReadsAppsOnOpen(model: AppsViewModel) {
    androidx.lifecycle.compose.LifecycleResumeEffect(model) {
        model.refresh()
        model.recheck()
        onPauseOrDispose { }
    }
    ReadsPlacesAgain(model)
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
    val more by model.more.state.collectAsState()
    val channels by model.channels.state.collectAsState()
    val places by model.places.state.collectAsState()
    when (val problem = places.problem) {
        is PlaceProblem.NameTaken -> return stringResource(Res.string.place_name_taken, problem.name) to model::dismissNotice
        is PlaceProblem.Moved -> {
            val from = LocalNamedSpaces.current?.all?.firstOrNull { it.id == problem.from }?.name
            return (if (from != null) stringResource(Res.string.place_moved, problem.name, from) else said(problem.message)) to model::dismissNotice
        }
        is PlaceProblem.Said -> return said(problem.message) to model::dismissNotice
        null -> Unit
    }
    val notice = when (val n = state.notice ?: more.notice ?: channels.notice) {
        AppsNotice.SignInCancelled -> stringResource(Res.string.app_sign_in_cancelled)
        is AppsNotice.Refused -> said(n.message)
        null -> null
    }
    return notice to model::dismissNotice
}

@Composable
private fun Header(model: AppsViewModel, state: AppsState, bots: List<ChatRow>, tab: AppsTab, search: TextFieldState, category: String?, categoryCount: Int?) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = if (category != null) 6.dp else PanelTitleTop, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(category ?: stringResource(Res.string.rail_connect), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.largeTitle, maxLines = 1)
            Spacer(Modifier.width(Nadi2Spacing.lg))
            if (category != null) {
                if (categoryCount != null) Text(pluralStringResource(Res.plurals.apps_count, categoryCount, categoryCount), color = colors.mutedForeground, style = Nadi2Theme.type.body)
            }
            Box(Modifier.weight(1f).padding(end = Nadi2Spacing.lg)) {
                if (category == null) AppsTabs(model, state, bots, Modifier.widthIn(min = if (state.takesServers) 330.dp else 236.dp))
            }
            SearchField(
                search, Modifier.widthIn(max = 330.dp),
                placeholder = if (category != null) stringResource(Res.string.apps_search_in, category) else appsSearchWords(tab),
                onClear = { search.clearText() },
            )
            if (category == null && state.takesServers) {
                Spacer(Modifier.width(Nadi2Spacing.sm))
                AddCustomButton(model)
            }
        }
        if (tab == AppsTab.CONNECTED && category == null) {
            Spacer(Modifier.height(10.dp))
            val picks = LocalNamedSpaces.current?.chooses == true && model.knowsPlaces()
            Text(stringResource(if (picks) Res.string.plugins_intro_pick else Res.string.plugins_intro), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        if (tab == AppsTab.ALL && category == null) {
            Spacer(Modifier.height(10.dp))
            // An app beyond the catalog is for every bot, and a chat app for one.
            val chooses = !model.more.state.collectAsState().value.offered && model.channels.state.collectAsState().value.channels.channels.isEmpty()
            Text(stringResource(if (chooses) Res.string.apps_intro else Res.string.apps_intro_short), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
    }
}

/** What the search field of each tab says. */
@Composable
internal fun appsSearchWords(tab: AppsTab): String = when (tab) {
    AppsTab.SKILLS -> spaceWords(Res.string.skills_search, Res.string.skills_search_in)
    AppsTab.CONNECTED -> spaceWords(Res.string.plugins_search, Res.string.apps_search_space)
    AppsTab.ALL, AppsTab.MORE -> spaceWords(Res.string.apps_search, Res.string.apps_search_space)
}

/** Added with how many there are, All apps, and Skills and More apps where the server has them. Long words make the row scroll. */
@Composable
internal fun AppsTabs(model: AppsViewModel, state: AppsState, bots: List<ChatRow>, modifier: Modifier) {
    val tab by model.tab.collectAsState()
    val more by model.more.state.collectAsState()
    val added = stringResource(Res.string.plugins_added_tab)
    val count = pluginListOf(model, bots)?.here?.size
    SegmentedControl(
        listOfNotNull(
            Segment(AppsTab.CONNECTED, if (count != null) "$added  $count" else added),
            Segment(AppsTab.ALL, stringResource(Res.string.apps_all)),
            Segment(AppsTab.SKILLS, stringResource(Res.string.apps_skills_tab)).takeIf { state.takesServers },
            Segment(AppsTab.MORE, stringResource(Res.string.apps_more_tab)).takeIf { more.offered },
        ),
        // A server that stops offering more apps shows the catalog.
        if (tab == AppsTab.MORE && !more.offered) AppsTab.ALL else tab, model::showTab, modifier, scrolls = true,
    )
}

/** What the person can add that the catalog does not have. */
@Composable
internal fun addCustomChoices(model: AppsViewModel): List<MenuItem> = listOf(
    MenuItem(stringResource(Res.string.custom_add_server), Nadi2Icons.Plug) { model.add(AddCustom.SERVER) },
    MenuItem(stringResource(Res.string.custom_add_from_github), Nadi2Icons.Download) { model.add(AddCustom.SKILL_FROM_GITHUB) },
    MenuItem(stringResource(Res.string.custom_add_skill), Nadi2Icons.Pencil) { model.add(AddCustom.SKILL) },
)

/** "Add custom", with the [addCustomChoices]. On a phone's Plugins of the home they are in the plus button on top. */
@Composable
internal fun AddCustomButton(model: AppsViewModel) {
    val menus = LocalMenuHost.current
    var anchor by remember { mutableStateOf(Rect.Zero) }
    val title = stringResource(Res.string.custom_add)
    val choices = addCustomChoices(model)
    val open = {
        menus.open(
            MenuRequest(
                title,
                choices,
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
private fun Sections(model: AppsViewModel, state: AppsState, channels: ChatChannelsState) {
    val catalog = state.catalog ?: return
    val list = rememberLazyListState()
    val sections = catalog.categories.map { it to catalogCards(model, state, channels, it.id) }.filter { (_, cards) -> cards.isNotEmpty() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = columnsFor(maxWidth - 56.dp)
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 28.dp, end = 28.dp, bottom = 28.dp)) {
            sections.forEach { (category, cards) ->
                item(key = "head ${category.id}") { SectionHead(category.name, cards.size) { model.showCategory(category.id) } }
                item(key = "row ${category.id}") { CardRow(cards.take(columns), columns) }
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

/** [cards], then the apps beyond the catalog in [more], under their name and number with [header]. The next ones are read near the end. */
@Composable
private fun CardGrid(model: AppsViewModel, cards: List<ConnectEntry>, more: MoreAppList?, header: Boolean) {
    val state by model.more.state.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = columnsFor(maxWidth - 56.dp)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 28.dp, end = 28.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            items(cards.chunked(columns), key = { row -> row.first().key }) { row -> CardRow(row, columns) }
            if (more != null && !more.empty) {
                if (header) item(key = "more") { SectionHead(stringResource(Res.string.apps_more_tab), more.total, onSeeAll = null) }
                items(more.apps.chunked(columns), key = { row -> "more ${row.first().id}" }) { row -> CardRow(row.map { moreEntry(model, state, it) }, columns) }
                item(key = "next") { NextApps(model, more) }
            }
        }
    }
}

/** At the end of the apps read so far: reads the next ones as it comes into view, or says why there are none. */
@Composable
internal fun NextApps(model: AppsViewModel, more: MoreAppList) {
    if (more.nextCursor != null) LaunchedEffect(more.query, more.apps.size) { model.readMore() }
    val error = more.error
    when {
        more.reading || more.nextCursor != null -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { BusyIcon(18.dp, Nadi2Theme.colors.mutedForeground) }
        error != null -> Text(said(error), Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 0.dp else 20.dp, vertical = 8.dp), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.secondary)
    }
}

@Composable
private fun CardRow(cards: List<ConnectEntry>, columns: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CardGap)) {
        cards.forEach { Card(it.name, it.line, it.mark, it.open, Modifier.weight(1f), it.tag) { AppLogo(it.name, it.logo, 44.dp, appId = it.appId) } }
        repeat(columns - cards.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Card(name: String, line: String?, mark: AppMark, onClick: (() -> Unit)?, modifier: Modifier, tag: ConnectTag? = null, tile: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Box(
        modifier.clip(shape).background(colors.dialog).hairline(colors.cardOutline, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).markWords(mark).heightIn(min = 76.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            tile()
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                TaggedName(name, tag, medium = true)
                if (line != null) Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/** The green check of a connected app, or the red hand of one that needs the person. Its words are
 *  the row's [markWords], so a screen reader says the app's name first. */
@Composable
internal fun MarkIcon(mark: AppMark, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 15.dp) {
    val colors = Nadi2Theme.colors
    when (mark) {
        AppMark.CONNECTED -> Nadi2Icon(Nadi2Icons.Check, size, colors.success, modifier, contentDescription = null)
        AppMark.NEEDS_YOU -> Nadi2Icon(Nadi2Icons.Hand, size, colors.needsYou, modifier, contentDescription = null)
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

/** An app beyond the catalog over the computer's page. */
@Composable
private fun MoreAppSheet(model: AppsViewModel, app: MoreApp, onClose: () -> Unit) = ConnectSheet(onClose, {
    AppLogo(app.name, app.logo, 56.dp)
    Text(app.name, Modifier.weight(1f).semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    MoreAppButton(model, app)
}) { MoreAppBody(model, app, header = false) }

/** A chat app over the computer's page. */
@Composable
private fun ChannelSheet(model: AppsViewModel, channel: ChatChannel, onClose: () -> Unit) {
    val colors = Nadi2Theme.colors
    val uri = LocalUriHandler.current
    ConnectSheet(onClose, {
        AppLogo(channel.name, channel.logo, 56.dp)
        Column(Modifier.weight(1f)) {
            Text(channel.name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(channelLine(channel), color = colors.mutedForeground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }) { ChannelBody(model, channel, onOpenUrl = { runCatching { uri.openUri(it) } }, header = false) }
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
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { SkillBody(model.skills, skill, bots, header = false, onClosed = onClose, where = { SkillWorksIn(model, it) }) }
    }
}

internal const val CONNECT_SHEET_TAG = "connect sheet"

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
            Modifier.testTag(CONNECT_SHEET_TAG).padding(28.dp).widthIn(max = 640.dp).fillMaxWidth().clip(shape).background(colors.dialog).hairline(colors.border, shape)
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

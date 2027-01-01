package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.AppMark
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.apps.ChatChannelsState
import com.nadi2.client.data.apps.MoreAppList
import com.nadi2.client.data.apps.MoreAppsState
import com.nadi2.client.data.apps.mark
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.OffersSearch
import com.nadi2.client.ui.PhoneSearch
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.needsYou
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_status_needs_sign_in
import com.nadi2.client.ui.resources.account_status_not_working
import com.nadi2.client.ui.resources.apps_count
import com.nadi2.client.ui.resources.apps_load_failed
import com.nadi2.client.ui.resources.apps_load_failed_text
import com.nadi2.client.ui.resources.apps_more_tab
import com.nadi2.client.ui.resources.apps_search_in
import com.nadi2.client.ui.resources.apps_see_all
import com.nadi2.client.ui.resources.apps_try_again
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.connected_accounts
import com.nadi2.client.ui.resources.connected_apps
import com.nadi2.client.ui.resources.connected_browse
import com.nadi2.client.ui.resources.connected_custom
import com.nadi2.client.ui.resources.connected_custom_row
import com.nadi2.client.ui.resources.connected_custom_server
import com.nadi2.client.ui.resources.connected_empty
import com.nadi2.client.ui.resources.connected_empty_in
import com.nadi2.client.ui.resources.connected_empty_text
import com.nadi2.client.ui.resources.connected_one_all
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A phone's Plugins: All apps and Connected, then each category's first apps as grouped rows with
 * See all. A row pushes the app. It is a place of the home, whose [search] and plus button are in the
 * top bar there, or, with a way [onBack], a page over the chat that led to it, under a large title.
 */
@Composable
internal fun PhoneAppConnectPage(model: AppsViewModel, bots: List<ChatRow>, onBack: (() -> Unit)?, search: PhoneSearch? = null) {
    ReadsAppsOnOpen(model)
    val colors = Nadi2Theme.colors
    val state by model.state.collectAsState()
    val tab by model.tab.collectAsState()
    val typed = remember { TextFieldState() }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(typed) { snapshotFlow { typed.text.toString() }.drop(1).collect { query = it } }
    SearchesMoreApps(model, query)
    if (search != null) OffersSearch(search, typed, appsSearchWords(tab))
    // What is found scrolls by itself, so the apps are where they were once the search ends.
    val list = key(model, tab) { rememberLazyListState() }
    val found = rememberLazyListState()
    val more by model.more.state.collectAsState()
    val channels by model.channels.state.collectAsState()
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            if (onBack != null) TopBar(
                leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) },
                trailing = { if (state.takesServers) AddCustomButton(model) },
            )
            if (onBack != null) Text(
                stringResource(Res.string.rail_connect),
                Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp).semantics { heading() },
                color = colors.foreground, style = Nadi2Theme.type.largeTitle,
            )
            if (onBack != null) SearchField(typed, Modifier.padding(horizontal = Nadi2Spacing.lg), placeholder = appsSearchWords(tab), onClear = { typed.clearText() })
            if (query.isBlank() || tab == AppsTab.SKILLS) {
                AppsTabs(model, state, Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 12.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !state.ready && state.error != null -> PhoneLoadFailed(model, Modifier.align(Alignment.TopCenter).padding(top = 80.dp))
                    !state.ready -> Spinner()
                    tab == AppsTab.SKILLS -> PhoneSkills(model, query, if (query.isBlank()) list else found)
                    query.isNotBlank() -> {
                        val rows = catalogCards(model, state, channels, null, query)
                        val beyond = more.found
                        if (rows.isEmpty() && beyond?.empty != false) {
                            NoMatch(query, Modifier.align(Alignment.TopCenter).padding(top = 60.dp, start = 24.dp, end = 24.dp))
                        } else {
                            val title = stringResource(Res.string.apps_more_tab)
                            LazyColumn(Modifier.fillMaxSize(), found, PaddingValues(top = 16.dp, bottom = LIST_END)) {
                                entryRows("search", null, null, rows)
                                if (beyond != null && !beyond.empty) moreRows(model, more, beyond, title)
                            }
                        }
                    }
                    tab == AppsTab.CONNECTED -> PhoneConnected(model, state, bots, list, onBrowse = { model.showTab(AppsTab.ALL) })
                    tab == AppsTab.MORE && more.offered -> LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 16.dp, bottom = LIST_END)) { moreRows(model, more, more.all, null) }
                    else -> {
                        val sections = state.catalog!!.categories.map { it to catalogCards(model, state, channels, it.id) }.filter { (_, rows) -> rows.isNotEmpty() }
                        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 8.dp, bottom = LIST_END)) {
                            sections.forEach { (category, rows) -> entryRows(category.id, category.name, rows.size, rows.take(4)) { model.showCategory(category.id) } }
                        }
                    }
                }
            }
        }
        AddCustomDialogs(model)
        val toast = toastText(model)
        ArtifactNotice(toast.first, toast.second, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp))
    }
}

/** The room under the last app. */
private val LIST_END = 24.dp

/** A category's apps on a phone, from See all: its name and count, its own search, and every app. */
@Composable
fun PhoneAppCategoryPage(model: AppsViewModel, categoryId: String, onBack: () -> Unit) {
    val colors = Nadi2Theme.colors
    val state by model.state.collectAsState()
    val category = state.catalog?.categories?.firstOrNull { it.id == categoryId }
    val search = remember { TextFieldState() }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(search) { snapshotFlow { search.text.toString() }.drop(1).collect { query = it } }
    val channels by model.channels.state.collectAsState()
    val all = catalogCards(model, state, channels, categoryId)
    val apps = if (query.isBlank()) all else catalogCards(model, state, channels, categoryId, query)
    Column(Modifier.fillMaxSize().background(colors.background)) {
        TopBar(leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) })
        Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Text(category?.name.orEmpty(), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.largeTitle)
            Spacer(Modifier.width(Nadi2Spacing.sm))
            Text(pluralStringResource(Res.plurals.apps_count, all.size, all.size), Modifier.padding(bottom = 4.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        SearchField(search, Modifier.padding(horizontal = Nadi2Spacing.lg), placeholder = stringResource(Res.string.apps_search_in, category?.name.orEmpty()), onClear = { search.clearText() })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (apps.isEmpty() && query.isNotBlank()) {
                NoMatch(query, Modifier.align(Alignment.TopCenter).padding(top = 60.dp, start = 24.dp, end = 24.dp))
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp)) {
                    entryRows(categoryId, null, null, apps)
                }
            }
        }
    }
}

/** One app on a phone: back to Plugins, then [AppPageBody] with its key form in a sheet. */
@Composable
fun PhoneAppPage(model: AppsViewModel, key: String, bots: List<ChatRow>, onBack: () -> Unit) {
    val more by model.more.state.collectAsState()
    val channels by model.channels.state.collectAsState()
    val moreApp = more.subject(key)
    val channel = channels.subject(key)
    val beyond = key.startsWith(AppsViewModel.MORE_PREFIX) || key.startsWith(AppsViewModel.CHANNEL_PREFIX)
    val colors = Nadi2Theme.colors
    val uri = LocalUriHandler.current
    val state by model.state.collectAsState()
    val subject = state.subject(key)
    var keyForm by remember(key) { mutableStateOf(false) }
    val skills by model.skills.state.collectAsState()
    val skill = skills.library?.subject(key)
    // A custom server's page closes once it is disconnected.
    LaunchedEffect(subject == null, state.ready) { if (subject == null && state.ready && !beyond && !key.isSkillKey) onBack() }
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                hairline = true,
                leading = {
                    Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onBack).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Nadi2Icon(Nadi2Icons.ChevronLeft, 26.dp, colors.foreground, Modifier.padding(8.dp))
                        Text(stringResource(Res.string.rail_connect), color = colors.foreground, style = Nadi2Theme.type.body)
                    }
                },
            )
            if (moreApp != null || channel != null) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.lg).padding(top = 12.dp, bottom = 40.dp)) {
                    if (moreApp != null) MoreAppBody(model, moreApp, header = true)
                    if (channel != null) ChannelBody(model, channel, onOpenUrl = { runCatching { uri.openUri(it) } }, header = true)
                }
            } else if (skill != null) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.lg).padding(top = 12.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) { SkillBody(model.skills, skill, bots, header = true, onClosed = onBack) }
            } else if (subject != null) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.lg).padding(top = 12.dp, bottom = 40.dp)) {
                    AppPageBody(model, subject, bots, onOpenUrl = { runCatching { uri.openUri(it) } }, header = true, keyForm = keyForm, onKeyForm = { keyForm = it })
                }
            }
        }
        val toast = toastText(model)
        ArtifactNotice(toast.first, toast.second, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp))
    }
    val app = subject?.app
    if (keyForm && app != null) KeySheet(model, app, newAccount = subject.accounts.isNotEmpty(), bots, onOpenUrl = { runCatching { uri.openUri(it) } }) { keyForm = false }
}

/** The phone's Skills tab: the person's own first, then the ready-made ones by category. */
@Composable
private fun PhoneSkills(model: AppsViewModel, query: String, list: LazyListState) {
    val groups = skillGroups(model, query) ?: return
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 8.dp, bottom = LIST_END)) {
        groups.forEach { group ->
            item(key = "head ${group.title}") { SmallLabel(group.title) }
            itemsIndexed(group.rows, key = { _, row -> "${group.title} ${row.key}" }) { index, row ->
                GroupedRow(index, group.rows.lastIndex) {
                    ConnectRow(row.name, row.line, row.appMark, onClick = row.opens?.let { key -> { model.open(key) } }) { SkillTile(row.name, row.mark, 40.dp) }
                }
            }
        }
    }
}

@Composable
private fun PhoneLoadFailed(model: AppsViewModel, modifier: Modifier) {
    EmptyState(
        stringResource(Res.string.apps_load_failed), stringResource(Res.string.apps_load_failed_text), modifier,
        icon = Nadi2Icons.Plug, actionLabel = stringResource(Res.string.apps_try_again), actionIcon = Nadi2Icons.RefreshCw, onAction = model::refresh,
    )
}

/** A group of app rows under a small label with its count and See all. */
private fun LazyListScope.entryRows(
    id: String,
    label: String?,
    count: Int?,
    rows: List<ConnectEntry>,
    onSeeAll: (() -> Unit)? = null,
) {
    if (label != null) {
        item(key = "head $id") {
            val colors = Nadi2Theme.colors
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.semantics { heading() }, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                if (count != null) Text("  $count", color = colors.faintForeground, style = Nadi2Theme.type.secondary)
                Spacer(Modifier.weight(1f))
                if (onSeeAll != null) {
                    Text(
                        stringResource(Res.string.apps_see_all),
                        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onSeeAll).padding(horizontal = 8.dp, vertical = 4.dp),
                        color = colors.link, style = Nadi2Theme.type.body,
                    )
                }
            }
        }
    }
    itemsIndexed(rows, key = { _, row -> "$id ${row.key}" }) { index, row ->
        GroupedRow(index, rows.lastIndex) {
            AppRow(row.name, row.line, row.logo, row.appId, row.mark, tag = row.tag, onClick = row.open)
        }
    }
}

/** The apps beyond the catalog read so far, under [title] and their number, and the next ones near the end. */
private fun LazyListScope.moreRows(model: AppsViewModel, more: MoreAppsState, list: MoreAppList, title: String?) {
    entryRows("more", title, list.total, list.apps.map { moreEntry(model, more, it) })
    item(key = "next") { NextApps(model, list) }
}

@Composable
private fun GroupedRow(index: Int, last: Int, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val corner = Nadi2Radius.group
    val shape = RoundedCornerShape(
        topStart = if (index == 0) corner else 0.dp, topEnd = if (index == 0) corner else 0.dp,
        bottomStart = if (index == last) corner else 0.dp, bottomEnd = if (index == last) corner else 0.dp,
    )
    Column(Modifier.padding(horizontal = Nadi2Spacing.lg).clip(shape).background(colors.card)) {
        if (index > 0) HorizontalDivider(Modifier.padding(start = 72.dp), thickness = 0.5.dp, color = colors.border)
        content()
    }
}

@Composable
private fun AppRow(name: String, line: String?, logo: String?, appId: String?, mark: AppMark, custom: Boolean = false, lineColor: androidx.compose.ui.graphics.Color? = null, tag: ConnectTag? = null, onClick: () -> Unit) =
    ConnectRow(name, line, mark, lineColor, onClick, tag) { AppLogo(name, logo, 40.dp, appId = appId, custom = custom) }

@Composable
private fun ConnectRow(name: String, line: String?, mark: AppMark, lineColor: androidx.compose.ui.graphics.Color? = null, onClick: (() -> Unit)?, tag: ConnectTag? = null, tile: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).markWords(mark).heightIn(min = 64.dp).padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        tile()
        Column(Modifier.weight(1f)) {
            TaggedName(name, tag, medium = false)
            if (line != null) Text(line, color = lineColor ?: colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MarkIcon(mark, size = 17.dp)
        if (onClick != null) Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

/** One app in the phone's Connected tab, its line in the warning colour when it [needs] the person. */
private class PhoneConnectedApp(val entry: ConnectEntry, val needs: Boolean = false)

/** The phone's Connected tab: each connected app and chat app with its accounts and bots, then the custom servers. */
@Composable
private fun PhoneConnected(model: AppsViewModel, state: AppsState, bots: List<ChatRow>, list: LazyListState, onBrowse: () -> Unit) {
    val more by model.more.state.collectAsState()
    val channels by model.channels.state.collectAsState()
    val apps = connectedApps(model, state, more, channels, bots)
    if (state.accounts.isEmpty() && apps.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            EmptyState(
                spaceWords(Res.string.connected_empty, Res.string.connected_empty_in), stringResource(Res.string.connected_empty_text), Modifier.align(Alignment.TopCenter).padding(top = 80.dp),
                icon = Nadi2Icons.Plug, actionLabel = stringResource(Res.string.connected_browse), actionIcon = null, onAction = onBrowse,
            )
        }
        return
    }
    val colors = Nadi2Theme.colors
    val custom = state.custom
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 8.dp, bottom = LIST_END)) {
        if (apps.isNotEmpty()) {
            item { SmallLabel(stringResource(Res.string.connected_apps)) }
            itemsIndexed(apps, key = { _, app -> "c ${app.entry.key}" }) { index, app ->
                val entry = app.entry
                GroupedRow(index, apps.lastIndex) {
                    AppRow(entry.name, entry.line, entry.logo, entry.appId, entry.mark, lineColor = if (app.needs) colors.needsYou else null, tag = entry.tag, onClick = entry.open)
                }
            }
        }
        if (custom.isNotEmpty()) {
            item { SmallLabel(stringResource(Res.string.connected_custom)) }
            itemsIndexed(custom, key = { _, a -> "x ${a.id}" }) { index, account: AppAccount ->
                GroupedRow(index, custom.lastIndex) {
                    AppRow(account.name, stringResource(if (state.takesServers) Res.string.connected_custom_server else Res.string.connected_custom_row), null, null, if (account.needsYou) AppMark.NEEDS_YOU else AppMark.NONE, custom = true) { model.openAccount(account) }
                }
            }
        }
    }
}

@Composable
private fun connectedApps(model: AppsViewModel, state: AppsState, more: MoreAppsState, channels: ChatChannelsState, bots: List<ChatRow>): List<PhoneConnectedApp> {
    val notWorking = stringResource(Res.string.account_status_not_working)
    val needsSignIn = stringResource(Res.string.account_status_needs_sign_in)
    val oneAll = stringResource(Res.string.connected_one_all)
    val own = state.accounts.groupBy { state.app(it.appId) }.mapNotNull { (app, accounts) ->
        if (app == null) return@mapNotNull null
        val needs = accounts.any { it.needsYou }
        val line = when {
            needs -> if (accounts.any { it.status == AccountStatus.NEEDS_SIGN_IN || it.status == AccountStatus.PENDING || it.status == AccountStatus.NEEDS_CLIENT }) needsSignIn else notWorking
            accounts.size == 1 && accounts.single().allBots -> oneAll
            accounts.size == 1 -> "${accounts.single().name}, ${botsWords(accounts.single(), bots)}"
            else -> pluralStringResource(Res.plurals.connected_accounts, accounts.size, accounts.size)
        }
        PhoneConnectedApp(ConnectEntry(app.id, app.name, line, app.logo, app.id, null, state.mark(app.id)) { model.open(app.id) }, needs)
    }
    val beyond = more.accounts.groupBy { it.appId }.mapNotNull { (appId, accounts) ->
        val app = more.app(appId) ?: return@mapNotNull null
        val needs = accounts.any { !it.connected }
        val line = if (needs) needsSignIn else if (accounts.size == 1) oneAll else pluralStringResource(Res.plurals.connected_accounts, accounts.size, accounts.size)
        PhoneConnectedApp(ConnectEntry("more:$appId", app.name, line, app.logo, null, ConnectTag.APP, more.mark(appId)) { model.openMore(app) }, needs)
    }
    val chats = channels.channels.channels.mapNotNull { channel ->
        val lines = channels.channels.workspacesOf(channel.provider).map { "${it.name}, ${it.botName}" } + channels.channels.linksOf(channel.provider).map { "${it.name}, ${it.botName}" }
        val line = lines.singleOrNull() ?: if (lines.isEmpty()) return@mapNotNull null else pluralStringResource(Res.plurals.connected_accounts, lines.size, lines.size)
        PhoneConnectedApp(ConnectEntry("channel:${channel.provider}", channel.name, line, channel.logo, null, ConnectTag.CHANNEL, channels.mark(channel.provider)) { model.openChannel(channel.provider) })
    }
    return (own + beyond + chats).sortedBy { it.entry.name.lowercase() }
}

@Composable
private fun SmallLabel(text: String) {
    Text(text, Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

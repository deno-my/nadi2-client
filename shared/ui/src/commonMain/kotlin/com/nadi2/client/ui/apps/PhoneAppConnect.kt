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
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.nadi2.client.data.apps.CatalogApp
import com.nadi2.client.data.apps.mark
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_status_needs_sign_in
import com.nadi2.client.ui.resources.account_status_not_working
import com.nadi2.client.ui.resources.apps_count
import com.nadi2.client.ui.resources.apps_load_failed
import com.nadi2.client.ui.resources.apps_load_failed_text
import com.nadi2.client.ui.resources.apps_search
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
import com.nadi2.client.ui.resources.connected_empty_text
import com.nadi2.client.ui.resources.connected_one_all
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.skills_search
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The phone's App Connect, pushed from the chat list: a large title, the search, All apps and
 * Connected, then each category's first apps as grouped rows with See all. A row pushes the app.
 */
@Composable
fun PhoneAppConnectPage(model: AppsViewModel, bots: List<ChatRow>, onBack: () -> Unit) {
    ReadsAppsOnOpen(model)
    val colors = Nadi2Theme.colors
    val state by model.state.collectAsState()
    val tab by model.tab.collectAsState()
    val search = remember { TextFieldState() }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(search) { snapshotFlow { search.text.toString() }.drop(1).collect { query = it } }
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) },
                trailing = { if (state.takesServers) AddCustomButton(model) },
            )
            Text(
                stringResource(Res.string.rail_connect),
                Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp).semantics { heading() },
                color = colors.foreground, style = Nadi2Theme.type.largeTitle,
            )
            SearchField(search, Modifier.padding(horizontal = Nadi2Spacing.lg), placeholder = stringResource(if (tab == AppsTab.SKILLS) Res.string.skills_search else Res.string.apps_search), onClear = { search.clearText() })
            if (query.isBlank() || tab == AppsTab.SKILLS) {
                AppsTabs(model, state, Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg).padding(top = 12.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !state.ready && state.error != null -> PhoneLoadFailed(model, Modifier.align(Alignment.TopCenter).padding(top = 80.dp))
                    !state.ready -> Spinner()
                    tab == AppsTab.SKILLS -> PhoneSkills(model, query)
                    query.isNotBlank() -> {
                        val apps = state.catalog!!.apps.matching(query)
                        if (apps.isEmpty()) {
                            NoMatch(query, Modifier.align(Alignment.TopCenter).padding(top = 60.dp, start = 24.dp, end = 24.dp))
                        } else {
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp)) {
                                appRows("search", null, null, apps, state, model)
                            }
                        }
                    }
                    tab == AppsTab.CONNECTED -> PhoneConnected(model, state, bots, onBrowse = { model.showTab(AppsTab.ALL) })
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)) {
                        val catalog = state.catalog!!
                        catalog.categories.forEach { category ->
                            val apps = catalog.apps.filter { it.category == category.id }
                            if (apps.isNotEmpty()) appRows(category.id, category.name, apps.size, apps.take(4), state, model) { model.showCategory(category.id) }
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

/** A category's apps on a phone, from See all: its name and count, its own search, and every app. */
@Composable
fun PhoneAppCategoryPage(model: AppsViewModel, categoryId: String, onBack: () -> Unit) {
    val colors = Nadi2Theme.colors
    val state by model.state.collectAsState()
    val category = state.catalog?.categories?.firstOrNull { it.id == categoryId }
    val search = remember { TextFieldState() }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(search) { snapshotFlow { search.text.toString() }.drop(1).collect { query = it } }
    val all = state.catalog?.apps.orEmpty().filter { it.category == categoryId }
    val apps = all.matching(query)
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
                    appRows(categoryId, null, null, apps, state, model)
                }
            }
        }
    }
}

/** One app on a phone: back to App Connect, then [AppPageBody] with its key form in a sheet. */
@Composable
fun PhoneAppPage(model: AppsViewModel, key: String, bots: List<ChatRow>, onBack: () -> Unit) {
    val colors = Nadi2Theme.colors
    val uri = LocalUriHandler.current
    val state by model.state.collectAsState()
    val subject = state.subject(key)
    var keyForm by remember(key) { mutableStateOf(false) }
    val skills by model.skills.state.collectAsState()
    val skill = skills.library?.subject(key)
    // A custom server's page closes once it is disconnected.
    LaunchedEffect(subject == null, state.ready) { if (subject == null && state.ready && !key.isSkillKey) onBack() }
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
            if (skill != null) {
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
private fun PhoneSkills(model: AppsViewModel, query: String) {
    val groups = skillGroups(model, query) ?: return
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)) {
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
private fun LazyListScope.appRows(
    id: String,
    label: String?,
    count: Int?,
    apps: List<CatalogApp>,
    state: AppsState,
    model: AppsViewModel,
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
    val last = apps.lastIndex
    itemsIndexed(apps, key = { _, app -> "$id ${app.id}" }) { index, app ->
        GroupedRow(index, last) {
            AppRow(app.name, app.line, app.logo, app.id, state.mark(app.id)) { model.open(app.id) }
        }
    }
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
private fun AppRow(name: String, line: String, logo: String?, appId: String?, mark: AppMark, custom: Boolean = false, lineColor: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) =
    ConnectRow(name, line, mark, lineColor, onClick) { AppLogo(name, logo, 40.dp, appId = appId, custom = custom) }

@Composable
private fun ConnectRow(name: String, line: String, mark: AppMark, lineColor: androidx.compose.ui.graphics.Color? = null, onClick: (() -> Unit)?, tile: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).markWords(mark).heightIn(min = 64.dp).padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        tile()
        Column(Modifier.weight(1f)) {
            Text(name, color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, color = lineColor ?: colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MarkIcon(mark, size = 17.dp)
        if (onClick != null) Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

/** The phone's Connected tab: each connected app with its accounts and bots, then the custom servers. */
@Composable
private fun PhoneConnected(model: AppsViewModel, state: AppsState, bots: List<ChatRow>, onBrowse: () -> Unit) {
    if (state.accounts.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            EmptyState(
                stringResource(Res.string.connected_empty), stringResource(Res.string.connected_empty_text), Modifier.align(Alignment.TopCenter).padding(top = 80.dp),
                icon = Nadi2Icons.Plug, actionLabel = stringResource(Res.string.connected_browse), actionIcon = null, onAction = onBrowse,
            )
        }
        return
    }
    val colors = Nadi2Theme.colors
    val custom = state.custom
    val byApp = state.accounts.filter { it !in custom }.groupBy { it.appId!! }
    val notWorking = stringResource(Res.string.account_status_not_working)
    val needsSignIn = stringResource(Res.string.account_status_needs_sign_in)
    val oneAll = stringResource(Res.string.connected_one_all)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)) {
        if (byApp.isNotEmpty()) {
            item { SmallLabel(stringResource(Res.string.connected_apps)) }
            val entries = byApp.entries.sortedBy { state.app(it.key)?.name?.lowercase() }
            itemsIndexed(entries, key = { _, e -> "c ${e.key}" }) { index, (appId, accounts) ->
                val app = state.app(appId)!!
                val needs = accounts.any { it.needsYou }
                val line = when {
                    needs -> if (accounts.any { it.status == AccountStatus.NEEDS_SIGN_IN || it.status == AccountStatus.PENDING || it.status == AccountStatus.NEEDS_CLIENT }) needsSignIn else notWorking
                    accounts.size == 1 && accounts.single().allBots -> oneAll
                    accounts.size == 1 -> "${accounts.single().name}, ${botsWords(accounts.single(), bots)}"
                    else -> pluralStringResource(Res.plurals.connected_accounts, accounts.size, accounts.size)
                }
                GroupedRow(index, entries.lastIndex) {
                    AppRow(app.name, line, app.logo, app.id, state.mark(app.id), lineColor = if (needs) colors.warning else null) { model.open(app.id) }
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
private fun SmallLabel(text: String) {
    Text(text, Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

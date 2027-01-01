package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.apps.ChatChannelsState
import com.nadi2.client.data.apps.MoreAppsState
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_all_bots
import com.nadi2.client.ui.resources.account_tools
import com.nadi2.client.ui.resources.apps_count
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
import com.nadi2.client.ui.resources.connected_empty_in
import com.nadi2.client.ui.resources.connected_empty_text
import com.nadi2.client.ui.resources.connected_summary
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The computer's Connected tab: a table with one row per account (App, Account, Status, Bots,
 * Tools), with the apps beyond the catalog and the chat apps among them, then the custom servers
 * made on the web. A row opens the app's sheet.
 */
@Composable
internal fun ConnectedTable(model: AppsViewModel, state: AppsState, bots: List<ChatRow>, query: String, onBrowse: () -> Unit) {
    val colors = Nadi2Theme.colors
    val more by model.more.state.collectAsState()
    val channels by model.channels.state.collectAsState()
    // The number of tools of an app beyond the catalog is read with its tools.
    LaunchedEffect(more.connected) { more.connected.forEach { model.readTools(it.id) } }
    val words = query.trim()
    val all = connectedRows(model, state, more, channels, bots)
    // Each app's accounts together, by the app's name and then the account's.
    val shown = all.filter { words.isEmpty() || it.name.contains(words, ignoreCase = true) || it.account?.contains(words, ignoreCase = true) == true }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, ConnectedRow::name).thenBy { it.of }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.account.orEmpty() })
    val (custom, accounts) = shown.partition { it.custom }
    if (all.isNotEmpty() && shown.isEmpty()) {
        Box(Modifier.fillMaxSize()) { NoMatch(words, Modifier.align(Alignment.Center)) }
        return
    }
    if (all.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            EmptyState(
                spaceWords(Res.string.connected_empty, Res.string.connected_empty_in), stringResource(Res.string.connected_empty_text), Modifier.align(Alignment.Center),
                icon = Nadi2Icons.Plug, actionLabel = stringResource(Res.string.connected_browse), actionIcon = null, onAction = onBrowse,
            )
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 28.dp, end = 28.dp, bottom = 28.dp)) {
        if (accounts.isNotEmpty()) {
            val apps = accounts.distinctBy { it.of }.size
            TableHead(
                stringResource(Res.string.connected_apps),
                stringResource(
                    Res.string.connected_summary,
                    pluralStringResource(Res.plurals.apps_count, apps, apps),
                    pluralStringResource(Res.plurals.connected_accounts, accounts.size, accounts.size),
                ),
            )
            Table(accounts, header = true)
        }
        if (custom.isNotEmpty()) {
            Spacer(Modifier.height(Nadi2Spacing.xl))
            TableHead(stringResource(Res.string.connected_custom), "${custom.size}")
            Table(custom, header = false)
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

/** One account in the table. [of] names its app, so accounts of one app count as one. */
private class ConnectedRow(
    val key: String,
    val of: String,
    val name: String,
    val logo: String?,
    val appId: String?,
    val custom: Boolean,
    val tag: ConnectTag?,
    /** Null for a custom server, which is its own account. */
    val account: String?,
    val status: AccountStatus,
    val bots: String,
    /** The bots to draw before [bots]; none when every bot has it. */
    val faces: List<ChatRow>,
    val tools: Int?,
    val open: () -> Unit,
)

@Composable
private fun connectedRows(model: AppsViewModel, state: AppsState, more: MoreAppsState, channels: ChatChannelsState, bots: List<ChatRow>): List<ConnectedRow> {
    val everyBot = stringResource(Res.string.account_all_bots)
    val own = state.accounts.map { account ->
        val app = state.app(account.appId)
        ConnectedRow(
            account.id, app?.id ?: account.id, app?.name ?: account.name, app?.logo, app?.id, custom = app == null, null, account.name.takeIf { app != null }, account.status,
            botsWords(account, bots), if (account.allBots) emptyList() else bots.filter { it.id in account.botIds }, account.toolCount,
        ) { model.openAccount(account) }
    }
    val beyond = more.accounts.mapNotNull { account ->
        val app = more.app(account.appId) ?: return@mapNotNull null
        ConnectedRow(
            account.id, "more:${app.id}", app.name, app.logo, null, custom = false, ConnectTag.APP, account.name, account.status,
            everyBot, emptyList(), more.tools[app.id]?.size?.takeIf { it > 0 },
        ) { model.openMore(app) }
    }
    val chats = channels.channels.channels.flatMap { channel ->
        fun row(id: String, account: String, botId: String, botName: String) = ConnectedRow(
            id, "channel:${channel.provider}", channel.name, channel.logo, null, custom = false, ConnectTag.CHANNEL, account, AccountStatus.CONNECTED,
            botName, bots.filter { it.id == botId }, null,
        ) { model.openChannel(channel.provider) }
        channels.channels.workspacesOf(channel.provider).map { row(it.id, it.name, it.botId, it.botName) } +
            channels.channels.linksOf(channel.provider).map { row(it.id, it.name, it.botId, it.botName) }
    }
    return own + beyond + chats
}

@Composable
private fun Table(rows: List<ConnectedRow>, header: Boolean) {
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
        rows.forEachIndexed { index, row ->
            if (index > 0 || header) HorizontalDivider(thickness = 0.5.dp, color = colors.cardOutline)
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = row.open).heightIn(min = 56.dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(ColumnWeights[0]).padding(end = Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    AppLogo(row.name, row.logo, 30.dp, appId = row.appId, custom = row.custom)
                    TaggedName(row.name, row.tag, medium = true)
                }
                Text(row.account ?: stringResource(Res.string.connected_custom_server), Modifier.weight(ColumnWeights[1]), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AccountStatusLine(row.status, null, Modifier.weight(ColumnWeights[2]))
                Row(Modifier.weight(ColumnWeights[3]), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (row.faces.isEmpty()) {
                        Nadi2Icon(Nadi2Icons.Users, 15.dp, colors.mutedForeground)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { row.faces.take(3).forEach { BotAvatar(it.color, it.id, 18.dp) } }
                    }
                    Text(row.bots, color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val tools = row.tools?.let { pluralStringResource(Res.plurals.account_tools, it, it) }
                if (tools != null) Text(tools, Modifier.weight(ColumnWeights[4]), color = colors.foreground, style = Nadi2Theme.type.body) else Spacer(Modifier.weight(ColumnWeights[4]))
                Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground, Modifier.width(24.dp))
            }
        }
    }
}

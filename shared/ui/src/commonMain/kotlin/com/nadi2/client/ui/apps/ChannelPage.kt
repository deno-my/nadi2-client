package com.nadi2.client.ui.apps

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.data.apps.ChannelBot
import com.nadi2.client.data.apps.ChannelConnect
import com.nadi2.client.data.apps.ChannelLink
import com.nadi2.client.data.apps.ChannelWorkspace
import com.nadi2.client.data.apps.ChatChannel
import com.nadi2.client.data.apps.ChatChannels
import com.nadi2.client.data.apps.LinkingChannel
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_disconnect
import com.nadi2.client.ui.resources.account_disconnect_title
import com.nadi2.client.ui.resources.app_connect
import com.nadi2.client.ui.resources.channel_add_workspace
import com.nadi2.client.ui.resources.channel_bot
import com.nadi2.client.ui.resources.channel_code_address
import com.nadi2.client.ui.resources.channel_code_scan
import com.nadi2.client.ui.resources.channel_code_send
import com.nadi2.client.ui.resources.channel_code_start
import com.nadi2.client.ui.resources.channel_disconnect_text
import com.nadi2.client.ui.resources.channel_install_browser
import com.nadi2.client.ui.resources.channel_install_elsewhere
import com.nadi2.client.ui.resources.channel_line
import com.nadi2.client.ui.resources.channel_link_dms
import com.nadi2.client.ui.resources.channel_no_bots
import com.nadi2.client.ui.resources.channel_open
import com.nadi2.client.ui.resources.channel_qr
import com.nadi2.client.ui.resources.channel_shared
import com.nadi2.client.ui.resources.channel_unlink
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What a chat app is for, which tells it apart from an app of the same name. */
@Composable
internal fun channelLine(channel: ChatChannel): String = stringResource(Res.string.channel_line, channel.name)

/**
 * A chat app the bots are messaged from: the iPhone's pushed page, and the inside of the computer's
 * sheet. Its workspaces and the person's linked accounts, each with the bot that answers, and how to
 * add one: a page in the browser for a workspace, or a code to send.
 */
@Composable
internal fun ChannelBody(model: AppsViewModel, channel: ChatChannel, onOpenUrl: (String) -> Unit, header: Boolean) {
    val state by model.channels.state.collectAsState()
    val all = state.channels
    val workspaces = all.workspacesOf(channel.provider)
    val links = all.linksOf(channel.provider)
    val linking = state.linking?.takeIf { it.provider == channel.provider }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        if (header) PageHead(channel.name, channelLine(channel), channel.logo)
        if (state.installing) BrowserWait(channel.name, stringResource(Res.string.channel_install_browser, channel.name), model::cancelInstall)
        workspaces.forEach { workspace ->
            WorkspaceCard(model, channel, workspace, linked = all.linkedTo(workspace.botId) != null, linking = linking?.takeIf { it.botId == workspace.botId }, state.busy, onOpenUrl)
        }
        links.forEach { LinkCard(model, channel, it, all, state.busy) }
        if (channel.connect == ChannelConnect.WORKSPACE && !state.installing) AddWorkspace(model, channel, all.workspaceBots, first = workspaces.isEmpty())
        // A teammate's workspace: the person's own messages go to a bot they choose.
        if (channel.directMessages) {
            LinkWithCode(model, channel, all, linking?.takeIf { shown -> workspaces.none { it.botId == shown.botId } }, state.busy, stringResource(Res.string.channel_link_dms), onOpenUrl)
        }
        if (channel.connect == ChannelConnect.CODE && links.isEmpty()) LinkWithCode(model, channel, all, linking, state.busy, stringResource(Res.string.app_connect), onOpenUrl)
        LocalTeamChats.current?.let { ChannelConversations(it, channel) }
    }
}

/** A workspace: its name, the bot that answers there, and the person's own direct messages. */
@Composable
private fun WorkspaceCard(model: AppsViewModel, channel: ChatChannel, workspace: ChannelWorkspace, linked: Boolean, linking: LinkingChannel?, busy: Boolean, onOpenUrl: (String) -> Unit) {
    var removing by remember { mutableStateOf(false) }
    ConnectGroup {
        AccountLine(
            workspace.name, channel.name, AccountStatus.CONNECTED, null,
            listOf(MenuItem(stringResource(Res.string.account_disconnect), Nadi2Icons.Trash2, destructive = true) { removing = true }),
        )
        GroupLine()
        BotRow(workspace.bots, workspace.botId, workspace.botName, busy) { model.setBot(workspace, it) }
        if (linking != null) {
            GroupLine()
            CodeToSend(channel, linking, onOpenUrl)
        } else if (workspace.directMessages && !linked) {
            GroupLine()
            GroupLineRow(stringResource(Res.string.channel_link_dms), icon = Nadi2Icons.ChevronRight, action = true, enabled = !busy) { model.link(channel, workspace.botId) }
        }
    }
    if (linking?.code?.shared == true) SharedNote(channel)
    if (removing) ConfirmDialog(
        title = stringResource(Res.string.account_disconnect_title, workspace.name), message = stringResource(Res.string.channel_disconnect_text),
        confirmLabel = stringResource(Res.string.account_disconnect), destructive = true, onDismiss = { removing = false },
        onConfirm = {
            removing = false
            model.remove(workspace)
        },
    )
}

/** The person's own account on the chat app, and the bot that answers it. */
@Composable
private fun LinkCard(model: AppsViewModel, channel: ChatChannel, link: ChannelLink, all: ChatChannels, busy: Boolean) {
    ConnectGroup {
        AccountLine(
            link.name, channel.name, AccountStatus.CONNECTED, null,
            listOf(MenuItem(stringResource(Res.string.channel_unlink), Nadi2Icons.Trash2, destructive = true) { model.unlink(link) }),
        )
        GroupLine()
        BotRow(if (link.canChangeBot) all.free() else emptyList(), link.botId, link.botName, busy) { model.setBot(link, it) }
    }
}

/** The bots without a chat app: a bot has one at a time. */
private fun ChatChannels.free(): List<ChannelBot> = linkableBots.filter { linkedTo(it.id) == null }

@Composable
private fun BotRow(bots: List<ChannelBot>, botId: String, botName: String, busy: Boolean, onPick: (String) -> Unit) {
    // The one that answers now is a choice too, also when it could not be chosen again.
    val picks = (listOf(ChannelBot(botId, botName)).filter { now -> bots.none { it.id == now.id } } + bots).map { Pick(it.id, it.name, it.spaceName) }
    PickerRow(stringResource(Res.string.channel_bot), picks, botId, enabled = !busy) { if (it != botId) onPick(it) }
}

/** Adds the first workspace for a chosen bot, or one more. Where the browser cannot come back it says where to. */
@Composable
private fun AddWorkspace(model: AppsViewModel, channel: ChatChannel, bots: List<ChannelBot>, first: Boolean) {
    if (!model.channels.addsWorkspaces) return PageNote(stringResource(Res.string.channel_install_elsewhere, channel.name))
    val picks = bots.map { Pick(it.id, it.name, it.spaceName) }
    if (first) {
        var chosen by remember { mutableStateOf<String?>(null) }
        val bot = chosen?.takeIf { id -> bots.any { it.id == id } } ?: bots.firstOrNull()?.id
        ConnectGroup { PickerRow(stringResource(Res.string.channel_bot), picks, bot) { chosen = it } }
        ConnectButton(stringResource(Res.string.app_connect), enabled = bot != null, busy = false) { bot?.let { model.addWorkspace(channel, it) } }
        return
    }
    if (bots.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(Nadi2Radius.control)).clickable(role = Role.Button) { if (bots.size == 1) model.addWorkspace(channel, bots.single().id) else open = true }
                .padding(vertical = Nadi2Spacing.xs),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Nadi2Icon(Nadi2Icons.Plus, 15.dp, Nadi2Theme.colors.link)
            Text(stringResource(Res.string.channel_add_workspace), color = Nadi2Theme.colors.link, style = Nadi2Theme.type.body)
        }
        Box(Modifier.align(Alignment.BottomStart)) { PickMenu(open, picks, null, { open = false }) { model.addWorkspace(channel, it) } }
    }
}

/** Links the person's own account: the bot to message, then the code that says so. */
@Composable
private fun LinkWithCode(model: AppsViewModel, channel: ChatChannel, all: ChatChannels, linking: LinkingChannel?, busy: Boolean, action: String, onOpenUrl: (String) -> Unit) {
    val free = all.free()
    if (free.isEmpty()) {
        if (all.linkableBots.isNotEmpty()) PageNote(stringResource(Res.string.channel_no_bots))
        return
    }
    var chosen by remember { mutableStateOf<String?>(null) }
    val bot = linking?.botId ?: chosen?.takeIf { id -> free.any { it.id == id } } ?: free.first().id
    ConnectGroup {
        PickerRow(stringResource(Res.string.channel_bot), free.map { Pick(it.id, it.name, it.spaceName) }, bot, enabled = !busy) {
            if (it != bot) model.channels.stopLinking()
            chosen = it
        }
        if (linking != null) {
            GroupLine()
            CodeToSend(channel, linking, onOpenUrl)
        }
    }
    if (linking == null) ConnectButton(action, enabled = true, busy = busy) { model.link(channel, bot) } else if (linking.code.shared) SharedNote(channel)
}

@Composable
private fun ConnectButton(text: String, enabled: Boolean, busy: Boolean, onClick: () -> Unit) =
    Nadi2Button(text, onClick, if (Nadi2Theme.isDesktop) Modifier else Modifier.fillMaxWidth(), enabled = enabled, busy = busy, pill = !Nadi2Theme.isDesktop)

@Composable
private fun SharedNote(channel: ChatChannel) = PageNote(stringResource(Res.string.channel_shared, channel.name))

/** The code, where to send it, and a button that opens the chat app with it; on a computer also a QR code for a phone. */
@Composable
private fun CodeToSend(channel: ChatChannel, linking: LinkingChannel, onOpenUrl: (String) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val code = linking.code
    val address = code.address
    val url = code.url
    val words = when {
        address == null -> stringResource(Res.string.channel_code_send, code.code, channel.name)
        url == null -> stringResource(Res.string.channel_code_address, code.code, address, channel.name)
        channel.provider.startsWith(TELEGRAM) -> stringResource(Res.string.channel_code_start, code.code, address)
        else -> stringResource(Res.string.channel_code_scan, channel.name, code.code, address)
    }
    val text = @Composable {
        SelectionContainer {
            Text(words, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
        }
    }
    val open = @Composable { modifier: Modifier ->
        if (url != null) Nadi2Button(stringResource(Res.string.channel_open, channel.name), { onOpenUrl(url) }, modifier, icon = Nadi2Icons.ExternalLink, pill = !desktop)
    }
    if (desktop) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            if (url != null) QrCode(url, stringResource(Res.string.channel_qr, channel.name), 116.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                text()
                open(Modifier)
            }
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(Nadi2Spacing.lg)) {
            text()
            if (url != null) Spacer(Modifier.height(Nadi2Spacing.md))
            open(Modifier.fillMaxWidth())
        }
    }
}

private const val TELEGRAM = "telegram"

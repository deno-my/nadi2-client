package com.nadi2.client.ui.groups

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
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.chats.GroupLimits
import com.nadi2.client.data.chats.GroupOutcome
import com.nadi2.client.ui.BotMessage
import com.nadi2.client.ui.ChatAvatar
import com.nadi2.client.ui.FormError
import com.nadi2.client.ui.ProfileBar
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.group_add
import com.nadi2.client.ui.resources.group_add_confirm
import com.nadi2.client.ui.resources.group_bots_changed
import com.nadi2.client.ui.resources.group_delete
import com.nadi2.client.ui.resources.group_delete_body
import com.nadi2.client.ui.resources.group_delete_body_shared
import com.nadi2.client.ui.resources.group_delete_footer
import com.nadi2.client.ui.resources.group_delete_title
import com.nadi2.client.ui.resources.group_min_bots
import com.nadi2.client.ui.resources.group_name
import com.nadi2.client.ui.resources.group_remove_bot
import com.nadi2.client.ui.resources.group_save
import com.nadi2.client.ui.resources.group_settings
import com.nadi2.client.ui.resources.home_delete
import com.nadi2.client.ui.resources.home_working
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** What the group settings change, one thing at a time, and why the last one did not work. */
private class GroupChange(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<BotMessage?>(null)
        private set

    fun forget() {
        error = null
    }

    /** A group that is gone says nothing here: its chat closes, and this with it. */
    fun send(bots: Boolean, onDone: () -> Unit = {}, change: suspend () -> GroupOutcome) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            when (val outcome = change()) {
                is GroupOutcome.Done -> onDone()
                GroupOutcome.BotsChanged -> error = BotMessage.Known(Res.string.group_bots_changed)
                GroupOutcome.Gone -> Unit
                is GroupOutcome.Failed -> error = if (bots) outcome.error.groupBotsText() else outcome.error.groupText()
            }
            busy = false
        }
    }
}

/**
 * The settings of [group]: its name, its bots and Delete group. Beside the chat on a computer and a
 * page on a phone, as a bot's profile is. Without the server's route for a change it can only be read.
 */
@Composable
internal fun GroupSettingsPane(
    store: ChatListStore,
    group: ChatRow,
    space: ChatSpace?,
    routes: Set<ServerRoute>,
    wide: Boolean,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    val scope = rememberCoroutineScope()
    val canChange = ServerRoute.CHANGE_GROUP in routes
    val bots = space?.rows.orEmpty().filter { it.kind == ChatRow.Kind.BOT }
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(group.spaceId) { store.readBots(group.spaceId) }
    Column(modifier.fillMaxSize().background(colors.background)) {
        ProfileBar(stringResource(Res.string.group_settings), wide, onClose, onBack = if (wide) null else onClose)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 20.dp else Nadi2Spacing.lg).padding(top = if (wide) 20.dp else Nadi2Spacing.md, bottom = Nadi2Spacing.xl),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally)) { ChatAvatar(group, if (wide) 64.dp else 76.dp, working = group.working) }
            if (canChange) GroupNameField(store, group, remember { GroupChange(scope) }) else Text(
                group.name, Modifier.fillMaxWidth().padding(top = Nadi2Spacing.lg).semantics { heading() },
                color = colors.foreground, style = Nadi2Theme.type.title, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            GroupMembers(store, group, bots, canChange, onAdd = { adding = true })
            if (group.canDelete && ServerRoute.REMOVE_GROUP in routes) {
                val delete = stringResource(Res.string.group_delete)
                SettingsSection(null, Modifier.padding(top = Nadi2Spacing.xl), footer = stringResource(Res.string.group_delete_footer)) {
                    row(delete, icon = Nadi2Icons.Trash2, titleColor = colors.destructive, iconTint = colors.destructive, onClick = onDelete)
                }
            }
        }
    }
    if (adding) AddBotsFlow(store, group, bots, onDone = { adding = false })
}

/** The name, with Save under it while it is another one. */
@Composable
private fun GroupNameField(store: ChatListStore, group: ChatRow, change: GroupChange) {
    val name = rememberTextFieldState(group.name)
    // A new name given elsewhere shows here too, unless the person is writing one.
    var known by remember { mutableStateOf(group.name) }
    LaunchedEffect(group.name) {
        if (name.text.toString() == known) name.setTextAndPlaceCursorAtEnd(group.name)
        known = group.name
    }
    val typed = name.text.toString().trim()
    val canSave = !change.busy && typed.isNotEmpty() && typed != group.name
    val save = {
        if (canSave) change.send(bots = false, onDone = {
            // Unless more was typed while the server answered.
            if (name.text.toString().trim() == typed) name.setTextAndPlaceCursorAtEnd(typed)
        }) { store.renameGroup(group, typed) }
    }
    val inset = if (Nadi2Theme.isDesktop) 0.dp else 14.dp
    val label = stringResource(Res.string.group_name)
    Text(label, Modifier.padding(start = inset, top = 18.dp, bottom = Nadi2Spacing.sm), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    Nadi2TextField(name, label, inputTransformation = InputTransformation.maxLength(GroupLimits.MAX_NAME), label = label, onKeyboardAction = KeyboardActionHandler { save() })
    FormError(change.error)
    if (canSave || change.busy) Row(Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm), horizontalArrangement = Arrangement.End) {
        Nadi2Button(stringResource(Res.string.group_save), save, size = ButtonSize.SMALL, enabled = canSave)
    }
}

@Composable
private fun GroupMembers(store: ChatListStore, group: ChatRow, bots: List<ChatRow>, canChange: Boolean, onAdd: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val scope = rememberCoroutineScope()
    val change = remember { GroupChange(scope) }
    val removable = canChange && group.memberIds.size > GroupLimits.MIN_BOTS
    GroupBotsLabel(group.memberIds.size, Modifier.padding(horizontal = if (desktop) 0.dp else 14.dp))
    GroupBotsCard(fill = colors.card) {
        group.memberIds.forEachIndexed { i, id ->
            key(id) {
                if (i > 0) GroupBotsLine()
                val bot = bots.firstOrNull { it.id == id }
                val name = bot?.name ?: group.memberNames.getOrNull(i).orEmpty()
                GroupMember(id, name, bot, bot?.color ?: group.memberColors.getOrNull(i)) {
                    if (removable) Nadi2IconButton(
                        Nadi2Icons.X, stringResource(Res.string.group_remove_bot, name),
                        { change.send(bots = true) { store.setGroupBots(group, group.memberIds - id) } },
                        tint = colors.mutedForeground, iconSize = if (desktop) 15.dp else 18.dp, square = desktop, enabled = !change.busy,
                    )
                }
            }
        }
        if (canChange && group.memberIds.size < GroupLimits.MAX_BOTS && bots.any { it.id !in group.memberIds }) {
            GroupBotsLine()
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !change.busy, role = Role.Button) {
                    change.forget()
                    onAdd()
                }.heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = MemberInset),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MemberGap),
            ) {
                Box(Modifier.width(MemberAvatar), contentAlignment = Alignment.Center) { Nadi2Icon(Nadi2Icons.Plus, if (desktop) 16.dp else 20.dp, colors.link) }
                Text(stringResource(Res.string.group_add), color = colors.link, style = Nadi2Theme.type.control)
            }
        }
    }
    FormError(change.error)
    // Why the last two have no button to take them out.
    if (canChange && !removable) GroupFooter(stringResource(Res.string.group_min_bots))
}

private val MemberInset get() = 14.dp
private val MemberGap get() = 14.dp
private val MemberAvatar @Composable get() = if (Nadi2Theme.isDesktop) 28.dp else 36.dp

@Composable
private fun GroupMember(id: String, name: String, bot: ChatRow?, color: String?, action: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (desktop) 52.dp else 66.dp).padding(start = MemberInset, end = if (desktop) Nadi2Spacing.sm else Nadi2Spacing.xs),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MemberGap),
    ) {
        val working = bot?.working == true
        BotAvatar(color, id, MemberAvatar, working = working)
        Column(Modifier.weight(1f)) {
            Text(name, color = colors.foreground, style = if (desktop) type.control.copy(fontWeight = FontWeight.Medium) else type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (working) Text(stringResource(Res.string.home_working), color = colors.statusWorking, style = type.secondary.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
            else if (!bot?.about.isNullOrEmpty()) Text(bot.about, color = colors.mutedForeground, style = type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        action()
    }
}

/** Add bots, from those of the space that are not in the group yet. What was picked stays when the server refuses. */
@Composable
private fun AddBotsFlow(store: ChatListStore, group: ChatRow, bots: List<ChatRow>, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val change = remember { GroupChange(scope) }
    val picks = remember { GroupPicks() }
    val others = rememberInPlace(bots.filter { it.id !in group.memberIds })
    val picked = picks.of(others)
    val count = group.memberIds.size + picked.size
    GroupFormHost(
        title = stringResource(Res.string.group_add),
        confirmLabel = stringResource(Res.string.group_add_confirm),
        canConfirm = !change.busy && picked.isNotEmpty() && count <= GroupLimits.MAX_BOTS,
        busy = change.busy,
        error = change.error,
        onConfirm = { change.send(bots = true, onDone = onDone) { store.setGroupBots(group, group.memberIds + picked.map { it.id }) } },
        onDismiss = onDone,
    ) {
        GroupBotsLabel(count)
        if (others.isNotEmpty()) GroupBotChoices(others, picked, room = count < GroupLimits.MAX_BOTS, enabled = !change.busy) { picks.toggle(it.id) }
    }
}

/**
 * "Delete Penang trip?", before a group is deleted, wherever that is asked from. It stays until the
 * server has deleted it, and says why if it did not.
 */
@Composable
internal fun DeleteGroupDialog(name: String, shared: Boolean, delete: suspend () -> Nadi2Result<Unit>, onDeleted: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<BotMessage?>(null) }
    val dismiss = { if (!busy) onDismiss() }
    Nadi2Dialog(dismiss) {
        ConfirmContent(
            title = stringResource(Res.string.group_delete_title, name),
            message = stringResource(if (shared) Res.string.group_delete_body_shared else Res.string.group_delete_body),
            confirmLabel = stringResource(Res.string.home_delete),
            onConfirm = {
                busy = true
                error = null
                scope.launch {
                    when (val result = delete()) {
                        is Nadi2Result.Success -> onDeleted()
                        is Nadi2Result.Failure -> {
                            error = result.error.groupText()
                            busy = false
                        }
                    }
                }
            },
            onDismiss = dismiss,
            destructive = true,
            busy = busy,
            error = error?.text(),
        )
    }
}

package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.apps.AutomatedSender
import com.nadi2.client.data.apps.ChannelBot
import com.nadi2.client.data.apps.ChatChannel
import com.nadi2.client.data.apps.RepliesTo
import com.nadi2.client.data.apps.SenderMode
import com.nadi2.client.data.apps.SenderPolicy
import com.nadi2.client.data.apps.TeamChat
import com.nadi2.client.data.apps.TeamChatPolicy
import com.nadi2.client.data.apps.TeamChatsState
import com.nadi2.client.data.apps.TeamChatsStore
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.team_chats_act
import com.nadi2.client.ui.resources.team_chats_bot
import com.nadi2.client.ui.resources.team_chats_changed
import com.nadi2.client.ui.resources.team_chats_disconnected
import com.nadi2.client.ui.resources.team_chats_every
import com.nadi2.client.ui.resources.team_chats_every_message
import com.nadi2.client.ui.resources.team_chats_external
import com.nadi2.client.ui.resources.team_chats_group
import com.nadi2.client.ui.resources.team_chats_hours
import com.nadi2.client.ui.resources.team_chats_hours_of
import com.nadi2.client.ui.resources.team_chats_ignore
import com.nadi2.client.ui.resources.team_chats_instructions
import com.nadi2.client.ui.resources.team_chats_mentions
import com.nadi2.client.ui.resources.team_chats_person
import com.nadi2.client.ui.resources.team_chats_remove
import com.nadi2.client.ui.resources.team_chats_remove_failed
import com.nadi2.client.ui.resources.team_chats_remove_text
import com.nadi2.client.ui.resources.team_chats_remove_title
import com.nadi2.client.ui.resources.team_chats_replies
import com.nadi2.client.ui.resources.team_chats_reset
import com.nadi2.client.ui.resources.team_chats_same_as
import com.nadi2.client.ui.resources.team_chats_save
import com.nadi2.client.ui.resources.team_chats_save_failed
import com.nadi2.client.ui.resources.team_chats_saved
import com.nadi2.client.ui.resources.team_chats_senders
import com.nadi2.client.ui.resources.team_chats_title
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The team chats of the Space that shows; null on a server whose settings for them an app cannot change. */
val LocalTeamChats = staticCompositionLocalOf<TeamChatsStore?> { null }

/** What a team chat is called: its name, or that it is from outside. */
@Composable
internal fun TeamChat.title(): String = displayName?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.team_chats_external)

/**
 * The conversations on [channel] a bot takes part in, each opening to how the bot does. Only the
 * person who brought a conversation in changes or removes it; the others only see that it is there.
 */
@Composable
internal fun ChannelConversations(store: TeamChatsStore, channel: ChatChannel) {
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(store) {
        scope.launch { store.refresh() }
        onPauseOrDispose { }
    }
    val chats = state.chatsOf(channel.provider)
    if (chats.isEmpty()) return
    var open by remember(channel.provider) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Text(
            stringResource(Res.string.team_chats_title),
            Modifier.padding(start = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg, top = Nadi2Spacing.sm).semantics { heading() },
            color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
        )
        for (chat in chats) androidx.compose.runtime.key(chat.id) {
            val shown = chat.owned && open == chat.id
            ConnectGroup {
                GroupLineRow(
                    chat.title(), stringResource(Res.string.team_chats_disconnected).takeIf { !chat.connected },
                    icon = if (!chat.owned) null else if (shown) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown,
                    onClick = if (chat.owned) ({
                        store.dismissFailed()
                        open = if (shown) null else chat.id
                    }) else null,
                )
                if (shown) ConversationSettings(store, state, chat, channel)
            }
        }
    }
}

@Composable
private fun ConversationSettings(store: TeamChatsStore, state: TeamChatsState, chat: TeamChat, channel: ChatChannel) {
    val colors = Nadi2Theme.colors
    val scope = rememberCoroutineScope()
    val inset = if (Nadi2Theme.isDesktop) 14.dp else Nadi2Spacing.lg
    // What is being set stays while the list is read again.
    var policy by remember { mutableStateOf(chat.policy) }
    var botId by remember { mutableStateOf(chat.botId) }
    var bots by remember { mutableStateOf<List<ChannelBot>>(emptyList()) }
    var saved by remember { mutableStateOf<Pair<TeamChatPolicy, String>?>(null) }
    var removing by remember { mutableStateOf(false) }
    val instructions = remember { TextFieldState(chat.policy.instructions.orEmpty()) }
    LaunchedEffect(Unit) { (store.api.bots(chat.id) as? Nadi2Result.Success)?.let { bots = it.value } }
    // An emptied field follows the bot again, as its placeholder shows.
    LaunchedEffect(instructions) { snapshotFlow { instructions.text.toString() }.drop(1).collect { policy = policy.copy(instructions = it.ifEmpty { null }) } }
    val bot = state.bot(botId)
    val botName = bot?.name?.ifBlank { null } ?: bots.firstOrNull { it.id == botId }?.name.orEmpty()

    if (chat.participantNames.isNotEmpty()) Text(
        chat.participantNames.joinToString(", "), Modifier.padding(horizontal = inset).padding(bottom = 10.dp),
        color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    GroupLine()
    if (bots.size > 1) {
        PickerRow(stringResource(Res.string.team_chats_bot), bots.map { Pick(it.id, it.name, it.spaceName) }, botId, enabled = !state.busy) { botId = it }
        GroupLine()
    }
    val every = stringResource(Res.string.team_chats_every_message)
    val mentions = stringResource(Res.string.team_chats_mentions)
    PickerRow(
        stringResource(Res.string.team_chats_replies),
        listOf(Pick(RepliesTo.SAME_AS_BOT.name, stringResource(Res.string.team_chats_same_as, botName)), Pick(RepliesTo.EVERY_MESSAGE.name, every), Pick(RepliesTo.MENTIONS.name, mentions)),
        policy.repliesTo.name, enabled = !state.busy,
        // Closed it says what the bot does, also when that comes from the bot.
        shown = when (policy.repliesTo) {
            RepliesTo.EVERY_MESSAGE -> every
            RepliesTo.MENTIONS -> mentions
            RepliesTo.SAME_AS_BOT -> bot?.let { if (it.teamChatAmbientEnabled) every else mentions }
        },
    ) { picked -> policy = policy.copy(repliesTo = RepliesTo.valueOf(picked)) }
    GroupLine()
    Column(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.team_chats_instructions), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body)
            if (policy.instructions != null) {
                Nadi2Button(stringResource(Res.string.team_chats_reset), { instructions.clearText() }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, icon = Nadi2Icons.RotateCcw, enabled = !state.busy)
            }
        }
        Nadi2TextField(
            instructions, bot?.teamChatRules.orEmpty(), Modifier.inGroup(), singleLine = false, minHeight = 96.dp, enabled = !state.busy,
            label = stringResource(Res.string.team_chats_instructions), inputTransformation = InputTransformation.maxLength(TeamChatPolicy.MAX_INSTRUCTIONS),
        )
    }
    val senders = chat.senders(policy)
    if (senders.isNotEmpty()) {
        GroupLine()
        Text(
            stringResource(Res.string.team_chats_senders), Modifier.padding(horizontal = inset).padding(top = 12.dp, bottom = 2.dp).semantics { heading() },
            color = colors.mutedForeground, style = Nadi2Theme.type.secondary,
        )
        for (sender in senders) androidx.compose.runtime.key(sender.id) { SenderRows(sender, policy, enabled = !state.busy) { policy = it } }
    }
    GroupLine()
    val now = policy to botId
    Row(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Nadi2Button(stringResource(Res.string.team_chats_save), {
            scope.launch { if (store.save(chat, now.first, now.second)) saved = now }
        }, enabled = !state.busy, busy = state.busy && !removing)
        // Only for what was saved: a later change is not.
        if (saved == now && !state.busy) {
            Text(stringResource(Res.string.team_chats_saved), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        Spacer(Modifier.weight(1f))
        Nadi2Button(stringResource(Res.string.team_chats_remove), { removing = true }, variant = ButtonVariant.GHOST, ink = colors.destructive, enabled = !state.busy)
    }
    state.failed?.let { failed ->
        val changed = !failed.removing && (failed.error as? Nadi2Error.Http)?.status == 409
        ErrorLine(
            stringResource(if (failed.removing) Res.string.team_chats_remove_failed else if (changed) Res.string.team_chats_changed else Res.string.team_chats_save_failed),
            Modifier.padding(horizontal = inset).padding(bottom = 12.dp),
        )
    }
    if (removing) ConfirmDialog(
        title = stringResource(Res.string.team_chats_remove_title, chat.title()), message = stringResource(Res.string.team_chats_remove_text, channel.name),
        confirmLabel = stringResource(Res.string.team_chats_remove), destructive = true, onDismiss = { removing = false },
        onConfirm = {
            removing = false
            scope.launch { store.remove(chat) }
        },
    )
}

/** A phone's fields have the group's own grey, so in one they need an outline to be seen. */
@Composable
private fun Modifier.inGroup(): Modifier = if (Nadi2Theme.isDesktop) this else hairline(Nadi2Theme.colors.input, RoundedCornerShape(Nadi2Radius.card))

/** What the bot does with one app that writes in the chat by itself, and how often it reads grouped messages. */
@Composable
private fun SenderRows(sender: AutomatedSender, policy: TeamChatPolicy, enabled: Boolean, onChange: (TeamChatPolicy) -> Unit) {
    val labels = mapOf(
        SenderMode.IGNORE to stringResource(Res.string.team_chats_ignore), SenderMode.GROUP to stringResource(Res.string.team_chats_group),
        SenderMode.ACT to stringResource(Res.string.team_chats_act), SenderMode.PERSON to stringResource(Res.string.team_chats_person),
    )
    val set = policy.of(sender)
    PickerRow(sender.name, labels.map { (mode, label) -> Pick(mode.name, label) }, set.mode.name, enabled = enabled) { onChange(policy.with(sender, SenderMode.valueOf(it))) }
    if (set.mode != SenderMode.GROUP) return
    val hours = remember { TextFieldState((set.rollupHours ?: SenderPolicy.DEFAULT_HOURS).toString()) }
    val latest by androidx.compose.runtime.rememberUpdatedState(policy)
    val change by androidx.compose.runtime.rememberUpdatedState(onChange)
    LaunchedEffect(hours) { snapshotFlow { hours.text.toString() }.drop(1).collect { typed -> typed.toDoubleOrNull()?.let { change(latest.withHours(sender, it)) } } }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = if (Nadi2Theme.isDesktop) 14.dp else Nadi2Spacing.lg).padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End),
    ) {
        Text(stringResource(Res.string.team_chats_every), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
        Nadi2TextField(
            hours, "", Modifier.width(72.dp).inGroup(), enabled = enabled, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            inputTransformation = InputTransformation.maxLength(3), label = stringResource(Res.string.team_chats_hours_of, sender.name),
        )
        Text(stringResource(Res.string.team_chats_hours), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
    }
}

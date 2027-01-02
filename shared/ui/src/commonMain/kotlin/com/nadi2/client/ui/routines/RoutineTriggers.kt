@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nadi2.client.ui.routines

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.thread.chatAppName
import com.nadi2.client.data.routines.CronPreset
import com.nadi2.client.data.routines.EventTrigger
import com.nadi2.client.data.routines.RoutineContext
import com.nadi2.client.data.routines.RoutineDraft
import com.nadi2.client.data.routines.cronFromPreset
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.said
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Where a bot's webhook or Git events post. */
fun inboundUrl(origin: String, botId: String, git: Boolean): String = "${origin.trimEnd('/')}/api/v1/bots/$botId/${if (git) "github" else "webhook"}"

/** A card for each trigger that is not a schedule: email, a chat app, webhook, Git and a change watch. */
@Composable
internal fun EventTriggerCards(
    draft: RoutineDraft,
    editable: Boolean,
    canAddInbound: Boolean,
    context: RoutineContext?,
    botName: String,
    viewModel: RoutinesViewModel,
    onDraft: ((RoutineDraft) -> RoutineDraft) -> Unit,
) {
    val colors = Nadi2Theme.colors
    val remove: ((RoutineDraft) -> RoutineDraft) -> (() -> Unit)? = { change -> if (editable) ({ onDraft(change) }) else null }
    if (draft.emailSenders != null) {
        TriggerCard(Nadi2Icons.Mail, stringResource(Res.string.routine_trigger_email_add), remove { it.copy(emailSenders = null, contains = it.contains - EventTrigger.EMAIL).withoutAllWhere(EventTrigger.EMAIL) }) {
            val address = context?.botEmail
            if (address != null) {
                Text(address, color = colors.mutedForeground, style = Nadi2Theme.type.mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (context != null) {
                Text(stringResource(Res.string.routine_email_none), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            }
            val domain = context?.ownerDomain
            if (domain != null) {
                SmallLabel(stringResource(Res.string.routine_email_who))
                SegmentedControl(
                    listOf(Segment("owner", stringResource(Res.string.routine_email_only_me)), Segment("domain", stringResource(Res.string.routine_email_domain, domain))),
                    draft.emailSenders,
                    onSelect = { senders -> if (editable) onDraft { it.copy(emailSenders = senders) } },
                    track = if (Nadi2Theme.isDesktop) colors.muted else colors.background,
                    widthByLabel = true,
                )
            }
            Conditions(draft, EventTrigger.EMAIL, editable, onDraft)
        }
    }
    draft.messageProvider?.let { provider ->
        val app = chatAppName(provider)
        TriggerCard(Nadi2Icons.MessageSquare, stringResource(Res.string.routines_trigger_chat, app), remove { it.withoutChatTrigger() }) {
            Text(stringResource(Res.string.routine_chat_detail, app), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            Conditions(draft, EventTrigger.CHAT, editable, onDraft)
        }
    }
    if (draft.webhookEnabled) {
        InboundCard(git = false, draft, editable, canAddInbound, context, viewModel, onDraft, remove { it.copy(webhookEnabled = false, contains = it.contains - EventTrigger.WEBHOOK).withoutAllWhere(EventTrigger.WEBHOOK) })
    }
    if (draft.githubEnabled) {
        InboundCard(git = true, draft, editable, canAddInbound, context, viewModel, onDraft, remove { it.copy(githubEnabled = false, contains = it.contains - EventTrigger.GIT).withoutAllWhere(EventTrigger.GIT) })
    }
    draft.watch?.let { watch ->
        val title = when (watch.kind) {
            "files" -> stringResource(Res.string.routine_watch_files)
            "command" -> stringResource(Res.string.routine_watch_command)
            "tool" -> stringResource(Res.string.routine_watch_tool)
            "http" -> stringResource(Res.string.routine_watch_http)
            "restock" -> stringResource(Res.string.routine_watch_restock)
            else -> stringResource(Res.string.routine_watch_mcp)
        }
        TriggerCard(Nadi2Icons.Eye, title, remove { it.copy(watch = null) }) {
            val what = watch.paths?.joinToString(", ") ?: watch.command ?: watch.url ?: watch.tool
            if (what != null) Text(what, color = colors.foreground, style = Nadi2Theme.type.mono, maxLines = 3, overflow = TextOverflow.Ellipsis)
            watch.everyMinutes?.let { Text(stringResource(Res.string.routine_watch_every, it.toInt()), color = colors.mutedForeground, style = Nadi2Theme.type.secondary) }
            viewModel.store.state.value.routines.firstOrNull { it.watch == watch }?.watchState?.let { checked ->
                val outcome = checked.restock?.takeIf { checked.outcome != "failed" }?.let {
                    when (it.availability) {
                        "available" -> stringResource(Res.string.routine_watch_in_stock)
                        "unavailable" -> stringResource(Res.string.routine_watch_out_of_stock)
                        else -> stringResource(Res.string.routine_watch_stock_unknown)
                    }
                } ?: when (checked.outcome) {
                    "changed" -> stringResource(Res.string.routine_watch_changed)
                    "failed" -> stringResource(Res.string.routine_watch_failed)
                    else -> stringResource(Res.string.routine_watch_unchanged)
                }
                val at = parseInstant(checked.checkedAt)?.let { com.nadi2.client.ui.formatChatTime(it, kotlin.time.Clock.System.now(), kotlinx.datetime.TimeZone.currentSystemDefault(), com.nadi2.client.ui.chatTimeLabels()) }.orEmpty()
                Text(stringResource(Res.string.routine_watch_last, at, outcome), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            }
            Text(stringResource(Res.string.routine_watch_note, botName), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
    }
}

private fun RoutineDraft.withoutAllWhere(trigger: EventTrigger): RoutineDraft =
    where(trigger).keys.fold(this) { draft, field -> draft.withoutWhere(trigger, field) }

@Composable
private fun SmallLabel(text: String) {
    Text(text, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

/** "Only when it contains", and the conditions the chat set, each with a cross. */
@Composable
private fun Conditions(draft: RoutineDraft, trigger: EventTrigger, editable: Boolean, onDraft: ((RoutineDraft) -> RoutineDraft) -> Unit) {
    val colors = Nadi2Theme.colors
    SmallLabel(stringResource(Res.string.routine_contains))
    val field = rememberSyncedField(draft.contains[trigger].orEmpty()) { text -> onDraft { it.copy(contains = it.contains + (trigger to text)) } }
    Nadi2TextField(
        field,
        stringResource(Res.string.routine_contains_placeholder),
        enabled = editable,
        label = stringResource(Res.string.routine_contains),
        modifier = if (Nadi2Theme.isDesktop) Modifier else Modifier.clip(RoundedCornerShape(12.dp)).background(colors.background),
    )
    draft.where(trigger).forEach { (name, values) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.routine_where_line, name, values.joinToString(", ")), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.secondary)
            if (editable) {
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.routine_remove_condition), { onDraft { it.withoutWhere(trigger, name) } }, tint = colors.mutedForeground, iconSize = 14.dp, square = true)
            }
        }
    }
}

/** A webhook or Git trigger: where to send, the key hidden, and New key for the bot's creator. */
@Composable
private fun InboundCard(
    git: Boolean,
    draft: RoutineDraft,
    editable: Boolean,
    canAddInbound: Boolean,
    context: RoutineContext?,
    viewModel: RoutinesViewModel,
    onDraft: ((RoutineDraft) -> RoutineDraft) -> Unit,
    onRemove: (() -> Unit)?,
) {
    val colors = Nadi2Theme.colors
    var confirming by remember { mutableStateOf(false) }
    var newKey by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    TriggerCard(
        if (git) Nadi2Icons.GitBranch else Nadi2Icons.Globe,
        stringResource(if (git) Res.string.routine_trigger_git_add else Res.string.routine_trigger_webhook_add),
        onRemove,
    ) {
        if (git) Text(stringResource(Res.string.routine_git_detail), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        val url = context?.let { inboundUrl(it.inboundOrigin, viewModel.botId, git) }
        if (url != null) CopyLine(stringResource(Res.string.routine_url), url)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            Text(stringResource(Res.string.routine_key), Modifier.width(44.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            // The mono face has no bullet, so the dots are in the text face.
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Bearer", color = colors.foreground, style = Nadi2Theme.type.mono, maxLines = 1, softWrap = false)
                Text("••••••", color = colors.foreground, style = Nadi2Theme.type.caption.copy(letterSpacing = (-0.5).sp), maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            }
            if (canAddInbound && editable) {
                Nadi2Button(stringResource(Res.string.routine_new_key), { confirming = true }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.KeyRound, pill = !Nadi2Theme.isDesktop)
            }
        }
        failed?.let { Text(said(it), color = colors.destructive, style = Nadi2Theme.type.caption) }
        Conditions(draft, if (git) EventTrigger.GIT else EventTrigger.WEBHOOK, editable, onDraft)
    }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(Res.string.routine_new_key_title),
            message = stringResource(Res.string.routine_new_key_text),
            confirmLabel = stringResource(Res.string.routine_new_key_confirm),
            onConfirm = {
                confirming = false
                failed = null
                viewModel.rotateWebhook(onNewKey = { newKey = it }, onFailed = { failed = it })
            },
            onDismiss = { confirming = false },
            destructive = true,
        )
    }
    newKey?.let { key -> KeyOnceDialog(key) { newKey = null } }
}

/** A label, a value in a mono face cut short, and Copy. */
@Composable
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
private fun CopyLine(label: String, value: String) {
    val colors = Nadi2Theme.colors
    val clipboard = LocalClipboardManager.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(label, Modifier.width(44.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Text(value, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Nadi2IconButton(Nadi2Icons.Copy, stringResource(Res.string.routine_copy), { clipboard.setText(AnnotatedString(value)) }, tint = colors.mutedForeground, iconSize = 16.dp, square = true)
    }
}

/** A new webhook key, shown this once with Copy. */
@Composable
@Suppress("DEPRECATION")
internal fun KeyOnceDialog(key: String, onDone: () -> Unit) {
    val colors = Nadi2Theme.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Nadi2Dialog(onDone) {
        DialogSurface(width = if (Nadi2Theme.isDesktop) 400.dp else null) {
            Text(stringResource(Res.string.routine_key_once_title), color = colors.foreground, style = Nadi2Theme.type.headline)
            Spacer(Modifier.height(Nadi2Spacing.xs))
            Text(stringResource(Res.string.routine_key_once_text), color = colors.warning, style = Nadi2Theme.type.secondary)
            Spacer(Modifier.height(Nadi2Spacing.md))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.muted).padding(Nadi2Spacing.md)) {
                Text(key, color = colors.foreground, style = Nadi2Theme.type.mono)
            }
            Spacer(Modifier.height(Nadi2Spacing.lg))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
                Nadi2Button(
                    stringResource(if (copied) Res.string.routine_copied else Res.string.routine_copy),
                    {
                        clipboard.setText(AnnotatedString(key))
                        copied = true
                    },
                    variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Copy, pill = !Nadi2Theme.isDesktop,
                )
                Nadi2Button(stringResource(Res.string.routine_key_done), onDone, pill = !Nadi2Theme.isDesktop)
            }
        }
    }
}

/** The triggers that can be added: a sheet on a phone, a menu on a computer. */
@Composable
internal fun AddTrigger(
    draft: RoutineDraft,
    canAddInbound: Boolean,
    context: RoutineContext?,
    botName: String,
    viewModel: RoutinesViewModel,
    onDraft: ((RoutineDraft) -> RoutineDraft) -> Unit,
) {
    val desktop = Nadi2Theme.isDesktop
    var open by remember { mutableStateOf(false) }
    var newKey by remember { mutableStateOf<String?>(null) }
    val options = buildList {
        add(TriggerOption(Nadi2Icons.Clock, stringResource(Res.string.routine_trigger_schedule)) { d -> d.copy(crons = d.crons + cronFromPreset(CronPreset())) })
        if (canAddInbound) {
            if (draft.emailSenders == null) add(TriggerOption(Nadi2Icons.Mail, stringResource(Res.string.routine_trigger_email_add)) { it.copy(emailSenders = "owner") })
            if (draft.messageProvider == null) context?.chatApps.orEmpty().forEach { provider ->
                add(TriggerOption(Nadi2Icons.MessageSquare, stringResource(Res.string.routines_trigger_chat, chatAppName(provider))) { it.copy(messageProvider = provider) })
            }
            if (!draft.webhookEnabled) add(TriggerOption(Nadi2Icons.Globe, stringResource(Res.string.routine_trigger_webhook_add), inbound = true) { it.copy(webhookEnabled = true) })
            if (!draft.githubEnabled) add(TriggerOption(Nadi2Icons.GitBranch, stringResource(Res.string.routine_trigger_git_add), inbound = true) { it.copy(githubEnabled = true) })
        }
    }
    val notes = buildList {
        if (!canAddInbound) add(stringResource(Res.string.routine_trigger_creator_only))
        add(stringResource(Res.string.routine_trigger_watch_note, botName))
    }
    val pick: (TriggerOption) -> Unit = { option ->
        open = false
        onDraft(option.change)
        // The first webhook or Git trigger makes the bot's key, which shows this once.
        if (option.inbound && !draft.webhookEnabled && !draft.githubEnabled) viewModel.ensureWebhook { newKey = it }
    }
    Box {
        DashedButton(stringResource(Res.string.routine_add_trigger), { open = true })
        if (desktop) {
            Nadi2Dropdown(open, { open = false }, minWidth = 240.dp) {
                options.forEach { option -> DropdownChoice(option.label, icon = option.icon) { pick(option) } }
                notes.forEach { note ->
                    Text(note, Modifier.padding(horizontal = 8.dp, vertical = 4.dp).width(240.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
                }
            }
        }
    }
    if (!desktop && open) {
        Nadi2BottomSheet({ open = false }) {
            SheetTitle(stringResource(Res.string.routine_add_trigger)) { open = false }
            options.forEach { option -> SheetChoice(option.label, option.icon) { pick(option) } }
            notes.forEach { note ->
                Text(note, Modifier.padding(horizontal = Nadi2Spacing.lg + Nadi2Spacing.xs, vertical = Nadi2Spacing.sm), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
            Spacer(Modifier.height(Nadi2Spacing.md))
        }
    }
    newKey?.let { key -> KeyOnceDialog(key) { newKey = null } }
}

private class TriggerOption(val icon: ImageVector, val label: String, val inbound: Boolean = false, val change: (RoutineDraft) -> RoutineDraft)

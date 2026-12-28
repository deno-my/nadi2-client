package com.nadi2.client.ui.cards

import com.nadi2.client.ui.apps.LocalChatBot
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.BotUndo
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SetupItem
import com.nadi2.client.data.thread.SetupNeed
import com.nadi2.client.data.thread.SetupPlace
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_check_yourself
import com.nadi2.client.ui.resources.card_error_again
import com.nadi2.client.ui.resources.card_error_refused
import com.nadi2.client.ui.resources.card_import_setup
import com.nadi2.client.ui.resources.card_instructions_updated
import com.nadi2.client.ui.resources.card_need_chat_app
import com.nadi2.client.ui.resources.card_need_credentials
import com.nadi2.client.ui.resources.card_need_email
import com.nadi2.client.ui.resources.card_need_env
import com.nadi2.client.ui.resources.card_need_files
import com.nadi2.client.ui.resources.card_need_key
import com.nadi2.client.ui.resources.card_need_paths
import com.nadi2.client.ui.resources.card_need_program
import com.nadi2.client.ui.resources.card_need_requires
import com.nadi2.client.ui.resources.card_need_turn_on
import com.nadi2.client.ui.resources.card_need_webhook
import com.nadi2.client.ui.resources.card_open
import com.nadi2.client.ui.resources.card_open_name
import com.nadi2.client.ui.resources.card_pointed_hide
import com.nadi2.client.ui.resources.card_pointed_show
import com.nadi2.client.ui.resources.card_restored
import com.nadi2.client.ui.resources.card_settings_updated
import com.nadi2.client.ui.resources.card_undo
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What the person pointed at to ask about: the app and the thing, and pressed, what was read there. */
@Composable
internal fun PointedAtCard(part: MessagePart.PointedAt, key: String, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.inset)
    var open by rememberSaveable(key) { mutableStateOf(false) }
    val label = stringResource(if (open) Res.string.card_pointed_hide else Res.string.card_pointed_show)
    Column(
        modifier.widthIn(max = 420.dp).clip(shape).hairline(colors.border, shape)
            .then(if (part.details.isEmpty()) Modifier else Modifier.clickable(onClickLabel = label, role = Role.Button) { open = !open })
            .heightIn(min = if (Nadi2Theme.isDesktop) 30.dp else 44.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Nadi2Icon(Nadi2Icons.MousePointer, 14.dp, colors.mutedForeground)
            Text(part.app, Modifier.widthIn(max = 180.dp), color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(part.label, Modifier.weight(1f, fill = false), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (part.details.isNotEmpty()) Nadi2Icon(if (open) Nadi2Icons.ChevronDown else Nadi2Icons.ChevronRight, 13.dp, colors.mutedForeground)
        }
        if (open) for (line in part.details) Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
}

/** "Instructions updated", with Undo while the chat can still do that. */
@Composable
internal fun BotChangeCard(part: MessagePart.BotChange, messageId: String, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val cards = LocalChatCards.current
    val work = cards?.work(messageId)
    val undone = cards?.isUndone(messageId) == true
    InfoCard(
        Nadi2Icons.SlidersHorizontal,
        stringResource(if (part.undo is BotUndo.Instructions) Res.string.card_instructions_updated else Res.string.card_settings_updated),
        work?.takeIf { it.failed }?.let { failed -> failed.reason?.let { stringResource(Res.string.card_error_refused, it) } ?: stringResource(Res.string.card_error_again) },
        modifier,
        centered = work?.failed != true,
    ) {
        if (undone) {
            Text(stringResource(Res.string.card_restored), color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium))
        } else if (cards != null && work != null) {
            Nadi2Button(stringResource(Res.string.card_undo), { cards.undo(messageId, part) }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = !work.busy)
        }
    }
}

/** A message from a connected chat app, as a quiet line with the app and who wrote it. */
@Composable
internal fun ChannelMessageRow(part: MessagePart.ChannelMessage, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Row(modifier.fillMaxWidth().padding(vertical = Nadi2Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.CenterHorizontally)) {
        Text(part.app, color = colors.foreground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1)
        Text(if (part.from.isBlank()) part.text else "${part.from}: ${part.text}", Modifier.weight(1f, fill = false), color = colors.mutedForeground, style = Nadi2Theme.type.caption, textAlign = TextAlign.Start)
    }
}

/** What is left to do after a bot was brought in: each item, what it needs, and where to do it. */
@Composable
internal fun SetupCard(part: MessagePart.ImportSetup, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val open = LocalChatCards.current?.onOpenPlace
    val botId = LocalChatBot.current
    Column(modifier.widthIn(max = 520.dp).fillMaxWidth().clip(shape).background(colors.card).hairline(colors.border, shape).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2Icon(Nadi2Icons.Wrench, 15.dp, colors.mutedForeground)
            Text(stringResource(Res.string.card_import_setup), color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold))
        }
        for (item in part.items) SetupRow(item, item.place?.let { place -> if (open != null && botId != null) ({ open(botId, place.toCardPlace()) }) else null })
    }
}

@Composable
private fun SetupRow(item: SetupItem, onOpen: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(top = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.name, color = colors.foreground, style = Nadi2Theme.type.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.needs.mapNotNull { needText(it) }.joinToString(", ").takeIf { it.isNotEmpty() }?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
            if (item.checkYourself) Text(stringResource(Res.string.card_check_yourself), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
        if (onOpen != null) {
            val label = stringResource(Res.string.card_open_name, item.name)
            Nadi2Button(stringResource(Res.string.card_open), onOpen, Modifier.semantics { contentDescription = label }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
        }
    }
}

private fun SetupPlace.toCardPlace(): CardPlace = when (this) {
    SetupPlace.Models -> CardPlace.Models
    is SetupPlace.Server -> CardPlace.Server(serverId)
    is SetupPlace.Routine -> CardPlace.Routine(routineId)
}

/** What an item needs, in the app's words; null for a need this version does not know. */
@Composable
private fun needText(need: SetupNeed): String? = when (need.kind) {
    "api_key" -> stringResource(Res.string.card_need_key, need.names)
    "credentials" -> stringResource(Res.string.card_need_credentials, need.names)
    "env" -> stringResource(Res.string.card_need_env, need.names)
    "program" -> stringResource(Res.string.card_need_program, need.names)
    "local_paths" -> stringResource(Res.string.card_need_paths)
    "requires" -> stringResource(Res.string.card_need_requires, need.names)
    "turn_on" -> stringResource(Res.string.card_need_turn_on)
    "webhook" -> stringResource(Res.string.card_need_webhook)
    "email_address" -> stringResource(Res.string.card_need_email)
    "chat_app" -> stringResource(Res.string.card_need_chat_app, need.names)
    "bundled_files" -> stringResource(Res.string.card_need_files)
    else -> null
}

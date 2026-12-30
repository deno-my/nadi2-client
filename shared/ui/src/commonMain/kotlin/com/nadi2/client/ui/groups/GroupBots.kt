package com.nadi2.client.ui.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.GroupLimits
import com.nadi2.client.ui.BotMessage
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.errorCopy
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.group_bot_gone
import com.nadi2.client.ui.resources.group_bot_restricted
import com.nadi2.client.ui.resources.group_bots
import com.nadi2.client.ui.resources.group_bots_count
import com.nadi2.client.ui.resources.group_restricted
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The bots picked for a group, in the order they were picked, which is the order of its picture and its name. */
@Stable
internal class GroupPicks {
    private val ids = mutableStateListOf<String>()

    fun toggle(id: String) {
        if (!ids.remove(id)) ids += id
    }

    /** Those of [bots] that are picked and can still be in a group: one may be restricted, archived or deleted meanwhile. */
    fun of(bots: List<ChatRow>): List<ChatRow> = ids.mapNotNull { id -> bots.firstOrNull { it.id == id && !it.restricted } }
}

/** [bots] in the order they had at first, so that no row moves under the finger as news comes in; those that cannot be picked are last. */
@Composable
internal fun rememberInPlace(bots: List<ChatRow>): List<ChatRow> {
    val order = remember { bots.sortedBy { it.restricted }.mapIndexed { i, bot -> bot.id to i }.toMap() }
    return remember(bots) { bots.sortedBy { order[it.id] ?: Int.MAX_VALUE } }
}

internal val ChatRow.member get() = AvatarMember(id, color)

/** "Bots", and how many of those a group can have it has. */
@Composable
internal fun GroupBotsLabel(count: Int, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = Nadi2Spacing.sm)) {
        Text(stringResource(Res.string.group_bots), Modifier.weight(1f).semantics { heading() }, color = colors.mutedForeground, style = type.secondary)
        Text(stringResource(Res.string.group_bots_count, count, GroupLimits.MAX_BOTS), color = colors.mutedForeground, style = type.secondary)
    }
}

/** The card the bots of a group stand in, one under the other, on [fill] on a phone and outlined on a computer. */
@Composable
internal fun GroupBotsCard(modifier: Modifier = Modifier, fill: Color = Nadi2Theme.colors.muted, content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.card else Nadi2Radius.group)
    Column(modifier.fillMaxWidth().clip(shape).then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(fill)), content = content)
}

/** The line between two rows of a [GroupBotsCard]: under the names on a phone. */
@Composable
internal fun GroupBotsLine() {
    val desktop = Nadi2Theme.isDesktop
    HorizontalDivider(Modifier.padding(start = if (desktop) 0.dp else 66.dp), thickness = Nadi2Layout.hairline, color = if (desktop) Nadi2Theme.colors.cardOutline else Nadi2Theme.colors.border)
}

/**
 * [bots] to pick from, each with a round check. One that only some people can use stays grey and
 * says so. With [room] for no more, those not picked yet cannot be.
 */
@Composable
internal fun GroupBotChoices(bots: List<ChatRow>, picked: List<ChatRow>, room: Boolean, enabled: Boolean, onToggle: (ChatRow) -> Unit) {
    GroupBotsCard {
        bots.forEachIndexed { i, bot ->
            key(bot.id) {
                if (i > 0) GroupBotsLine()
                val checked = picked.any { it.id == bot.id }
                BotChoice(bot, checked, enabled = enabled && !bot.restricted && (checked || room)) { onToggle(bot) }
            }
        }
    }
}

@Composable
private fun BotChoice(bot: ChatRow, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .heightIn(min = if (desktop) 44.dp else 60.dp)
            .padding(horizontal = if (desktop) Nadi2Spacing.md else Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (desktop) Nadi2Spacing.md else 14.dp),
    ) {
        Box(Modifier.alpha(if (bot.restricted) 0.5f else 1f)) { BotAvatar(bot.color, bot.id, if (desktop) 24.dp else 36.dp) }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                bot.name, Modifier.weight(1f, fill = false),
                color = if (bot.restricted) colors.faintForeground else colors.foreground,
                style = if (desktop) type.control.copy(fontWeight = FontWeight.Medium) else type.control,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // A phone has no room for both.
            if (desktop && bot.about.isNotEmpty() && !bot.restricted) Text(bot.about, Modifier.weight(2f, fill = false), color = colors.mutedForeground, style = type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (bot.restricted) Text(stringResource(Res.string.group_restricted), color = colors.mutedForeground, style = type.secondary, maxLines = 1)
        else Box(
            Modifier
                .size(if (desktop) 18.dp else 24.dp)
                .alpha(if (enabled) 1f else 0.4f)
                .clip(CircleShape)
                .then(if (checked) Modifier.background(colors.unread) else Modifier.hairline(if (hovered || focused) colors.foreground else colors.input, CircleShape, 1.5.dp)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Nadi2Icon(Nadi2Icons.Check, if (desktop) 12.dp else 15.dp, Color.White) }
    }
}

/** Why the server did not take the bots of a group: it says so with a status only, and in English. */
internal fun Nadi2Error.groupBotsText(): BotMessage = when ((this as? Nadi2Error.Http)?.status) {
    409 -> BotMessage.Known(Res.string.group_bot_restricted)
    404 -> BotMessage.Known(Res.string.group_bot_gone)
    else -> groupText()
}

internal fun Nadi2Error.groupText(): BotMessage = errorCopy(this)?.let { BotMessage.Known(it) } ?: BotMessage.Server(message)

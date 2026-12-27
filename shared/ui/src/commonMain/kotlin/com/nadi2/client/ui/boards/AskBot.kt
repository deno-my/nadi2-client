package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.artifacts.ArtifactBots
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.ask_add
import com.nadi2.client.ui.resources.ask_add_shown
import com.nadi2.client.ui.resources.ask_bots
import com.nadi2.client.ui.resources.ask_customers_add
import com.nadi2.client.ui.resources.ask_customers_follow
import com.nadi2.client.ui.resources.ask_customers_worth
import com.nadi2.client.ui.resources.ask_due
import com.nadi2.client.ui.resources.ask_foot
import com.nadi2.client.ui.resources.ask_new_other
import com.nadi2.client.ui.resources.ask_new_stock
import com.nadi2.client.ui.resources.ask_new_tasks
import com.nadi2.client.ui.resources.ask_new_title
import com.nadi2.client.ui.resources.ask_prompt
import com.nadi2.client.ui.resources.ask_prompt_new
import com.nadi2.client.ui.resources.ask_prompt_new_stock
import com.nadi2.client.ui.resources.ask_prompt_new_tasks
import com.nadi2.client.ui.resources.ask_sum
import com.nadi2.client.ui.resources.ask_title
import com.nadi2.client.ui.resources.ask_total
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** A question to choose, and the words it puts in the chat. */
private class Example(val shown: String, val asks: String)

/** What can be asked about [board], or about making one. */
@Composable
private fun examples(board: Board?): List<Example> {
    // The words after it are the person's own.
    @Composable
    fun open(text: String) = "$text "
    if (board == null) return listOf(
        Example(stringResource(Res.string.ask_new_tasks), stringResource(Res.string.ask_prompt_new_tasks)),
        Example(stringResource(Res.string.ask_new_stock), stringResource(Res.string.ask_prompt_new_stock)),
        Example(stringResource(Res.string.ask_new_other), open(stringResource(Res.string.ask_prompt_new))),
    )
    @Composable
    fun about(text: String) = Example(text, stringResource(Res.string.ask_prompt, board.name, text))
    val customers = board.icon == "users" || board.columns.any { it.id == "customer" }
    if (customers) return listOf(about(stringResource(Res.string.ask_customers_follow)), about(stringResource(Res.string.ask_customers_worth)), about(stringResource(Res.string.ask_customers_add)))
    val first = when {
        board.hasStatusLook && board.dateColumn != null -> Res.string.ask_due
        board.columns.any { it.type == ColumnType.NUMBER } -> Res.string.ask_total
        else -> null
    }
    return listOfNotNull(first?.let { about(stringResource(it)) }, about(stringResource(Res.string.ask_sum))) +
        Example(stringResource(Res.string.ask_add_shown), open(stringResource(Res.string.ask_prompt, board.name, stringResource(Res.string.ask_add))))
}

/**
 * Asks which bot, and what: about [board], or for a new one where that is null. A card under its
 * button on a computer, a sheet on a phone. [onAsk] opens the bot's chat with the words filled in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AskBot(open: Boolean, onDismiss: () -> Unit, board: Board?, bots: ArtifactBots, onAsk: (ChatRow, String) -> Unit) {
    if (!open || bots.rows.isEmpty()) return
    val ask = { bot: ChatRow, words: String ->
        onDismiss()
        onAsk(bot, words)
    }
    if (Nadi2Theme.isDesktop) Nadi2Dropdown(true, onDismiss) { AskCard(board, bots, ask, Modifier.width(318.dp).padding(6.dp)) }
    else Nadi2BottomSheet(onDismiss) { AskCard(board, bots, ask, Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 20.dp)) }
}

@Composable
private fun AskCard(board: Board?, bots: ArtifactBots, onAsk: (ChatRow, String) -> Unit, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    // The bot that made the board knows it best.
    var chosen by remember { mutableStateOf(bots[board?.createdByBotId] ?: bots.rows.first()) }
    val botsLabel = stringResource(Res.string.ask_bots)
    Column(modifier) {
        Text(
            if (board == null) stringResource(Res.string.ask_new_title) else stringResource(Res.string.ask_title, board.name), Modifier.semantics { heading() },
            color = colors.foreground, style = (if (desktop) type.control else type.body).copy(fontWeight = FontWeight.SemiBold),
        )
        Row(Modifier.padding(top = 10.dp).fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().semantics { contentDescription = botsLabel }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (bot in bots.rows) {
                val on = bot.id == chosen.id
                Row(
                    Modifier.clip(CircleShape).background(if (on) colors.accent else Color.Transparent).hairline(if (on) Color.Transparent else colors.border, CircleShape)
                        .selectable(on, role = Role.RadioButton) { chosen = bot }.height(if (desktop) 28.dp else 36.dp).padding(start = if (desktop) 5.dp else 7.dp, end = if (desktop) 10.dp else 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    BotAvatar(bot.color, bot.id, if (desktop) 18.dp else 22.dp, logo = bot.logoAvatar)
                    Text(bot.name, color = colors.foreground, style = (if (desktop) type.caption else type.controlSmall).copy(fontWeight = FontWeight.Medium), maxLines = 1)
                }
            }
        }
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (example in examples(board)) Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(if (desktop) 8.dp else 12.dp)).background(colors.secondary).clickable(role = Role.Button) { onAsk(chosen, example.asks) }
                    .heightIn(min = if (desktop) 0.dp else 44.dp).padding(horizontal = if (desktop) 10.dp else 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
            ) {
                Text(example.shown, Modifier.weight(1f), color = colors.foreground, style = if (desktop) type.control else type.body)
                Nadi2Icon(Nadi2Icons.ArrowUpRight, if (desktop) 13.dp else 16.dp, colors.mutedForeground)
            }
        }
        Text(stringResource(Res.string.ask_foot), Modifier.padding(top = 10.dp), color = colors.mutedForeground, style = type.caption)
    }
}

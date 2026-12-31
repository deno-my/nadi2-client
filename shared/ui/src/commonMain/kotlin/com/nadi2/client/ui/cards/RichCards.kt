package com.nadi2.client.ui.cards

import com.nadi2.client.ui.appcards.AppCard
import com.nadi2.client.ui.apps.LocalChatBot
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.HelperStatus
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.Product
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.WorkingSpinner
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_add_credit
import com.nadi2.client.ui.resources.card_bug_report_sent
import com.nadi2.client.ui.resources.card_child_archived
import com.nadi2.client.ui.resources.card_child_created
import com.nadi2.client.ui.resources.card_child_deleted
import com.nadi2.client.ui.resources.card_feedback_sent
import com.nadi2.client.ui.resources.card_helper_completed
import com.nadi2.client.ui.resources.card_helper_failed
import com.nadi2.client.ui.resources.card_helper_running
import com.nadi2.client.ui.resources.card_helper_stop
import com.nadi2.client.ui.resources.card_helper_stopped
import com.nadi2.client.ui.resources.card_products_next
import com.nadi2.client.ui.resources.card_products_previous
import com.nadi2.client.ui.resources.card_products_show_photos
import com.nadi2.client.ui.resources.card_pull_request
import com.nadi2.client.ui.resources.card_receipt
import com.nadi2.client.ui.resources.card_routine_created
import com.nadi2.client.ui.resources.card_routine_deleted
import com.nadi2.client.ui.resources.card_routine_disabled
import com.nadi2.client.ui.resources.card_routine_enabled
import com.nadi2.client.ui.resources.card_routine_ended
import com.nadi2.client.ui.resources.card_routine_needs_approval
import com.nadi2.client.ui.resources.card_routine_updated
import com.nadi2.client.ui.resources.card_routine_webhook
import com.nadi2.client.ui.resources.card_status_cancelled
import com.nadi2.client.ui.resources.card_status_done
import com.nadi2.client.ui.resources.card_status_expired
import com.nadi2.client.ui.resources.card_use_web
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * What the chat lets rich cards do: stop a helper (null where the server has no route for it),
 * open its work beside the chat (null where there is no room for that), answer a message, show
 * another one, add credit (null for someone who does not manage billing), open another bot, and
 * offer words for the message box.
 */
class RichCardHost(
    val onStopHelper: ((messageId: String) -> Unit)? = null,
    val onOpenHelper: ((OpenHelper) -> Unit)? = null,
    val onReply: ((messageId: String) -> Unit)? = null,
    val onShowInChat: ((messageId: String) -> Unit)? = null,
    val onAddCredit: (() -> Unit)? = null,
    val onOpenBot: ((botId: String) -> Unit)? = null,
    /** Puts words in the message box for the person to send; null in a chat that is only read. */
    val onOfferWords: ((text: String) -> Unit)? = null,
)

val LocalRichCardHost = staticCompositionLocalOf { RichCardHost() }

/** The parts [RichCard] draws, each on its own under the message's bubble. */
val MessagePart.isRich: Boolean
    get() = this is MessagePart.Chart || this is MessagePart.Products || this is MessagePart.Helper || this is MessagePart.CloudAgent ||
        this is MessagePart.RoutineEvent || this is MessagePart.FeedbackReceipt || this is MessagePart.CreditNotice ||
        this is MessagePart.ChildBot || this is MessagePart.ImportSetup || this is MessagePart.AppCard || this is MessagePart.WebOnly || this is MessagePart.VoiceCall ||
        this is MessagePart.BotChange || this is MessagePart.ChannelMessage

/**
 * One rich part of the bot's message [messageId]: a chart, products, a helper, a notice and so on.
 * [place] counts the message's connected app cards, which can be the same but for that.
 */
@Composable
fun RichCard(part: MessagePart, messageId: String, modifier: Modifier = Modifier, place: Int = 0) {
    when (part) {
        is MessagePart.Chart -> ChartCard(part, modifier)
        is MessagePart.Products -> ProductsCard(part.items, modifier)
        is MessagePart.Helper -> HelperCard(part, messageId, modifier)
        is MessagePart.CloudAgent -> CloudAgentCard(part, modifier)
        is MessagePart.RoutineEvent -> RoutineRow(part, modifier)
        is MessagePart.FeedbackReceipt -> InfoCard(
            Nadi2Icons.FileText,
            stringResource(if (part.bug) Res.string.card_bug_report_sent else Res.string.card_feedback_sent),
            listOfNotNull(part.description.takeIf { it.isNotBlank() }, stringResource(Res.string.card_receipt, part.reportId)).joinToString("\n"),
            modifier,
        )
        is MessagePart.CreditNotice -> CreditNoticeRow(part, modifier)
        is MessagePart.ChildBot -> ChildBotChip(part, modifier)
        is MessagePart.ImportSetup -> SetupCard(part, modifier)
        is MessagePart.BotChange -> BotChangeCard(part, messageId, modifier)
        is MessagePart.ChannelMessage -> ChannelMessageRow(part, modifier)
        is MessagePart.AppCard -> AppCard(part, messageId, place, modifier)
        // The end of a call the person made shows as the call's card. This is the end of one that a bot made.
        is MessagePart.WebOnly, is MessagePart.VoiceCall -> UseWebRow(modifier)
        else -> Unit
    }
}

/** In the place of a card that only the web can show. */
@Composable
internal fun UseWebRow(modifier: Modifier = Modifier) = MutedRow(Nadi2Icons.Globe, stringResource(Res.string.card_use_web), modifier, center = false)

private val cardShape @Composable get() = RoundedCornerShape(Nadi2Radius.card)

/** A white card with an icon tile, a title and lines under it, and something at its right. With [onClick] it opens what [clickLabel] says. */
@Composable
internal fun InfoCard(
    icon: ImageVector,
    title: String,
    detail: String?,
    modifier: Modifier = Modifier,
    detailLines: Int = Int.MAX_VALUE,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    /** Its one line stands in the middle, beside a button. */
    centered: Boolean = false,
    end: @Composable () -> Unit = {},
) {
    val colors = Nadi2Theme.colors
    val shape = cardShape
    Row(
        modifier.widthIn(max = 520.dp).fillMaxWidth().clip(shape).background(colors.card).hairline(colors.border, shape)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = clickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
        verticalAlignment = if (centered) Alignment.CenterVertically else Alignment.Top,
    ) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(colors.muted), contentAlignment = Alignment.Center) {
            Nadi2Icon(icon, 16.dp, colors.mutedForeground)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold))
            if (!detail.isNullOrBlank()) Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = detailLines, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

/** A quiet centred line, such as a routine's change. */
@Composable
private fun MutedRow(icon: ImageVector, text: String, modifier: Modifier = Modifier, center: Boolean = true, fill: Boolean = true) {
    val colors = Nadi2Theme.colors
    Row(
        modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).padding(vertical = Nadi2Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(6.dp, if (center) Alignment.CenterHorizontally else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Nadi2Icon(icon, 14.dp, colors.mutedForeground)
        Text(text, color = colors.mutedForeground, style = Nadi2Theme.type.caption, textAlign = if (center) TextAlign.Center else TextAlign.Start)
    }
}

@Composable
internal fun StatusLine(text: String, color: Color, icon: ImageVector? = null, spinning: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (spinning) WorkingSpinner(12.dp, color, 1.5.dp)
        icon?.let { Nadi2Icon(it, 13.dp, color) }
        Text(text, color = color, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

@Composable
private fun CloudAgentCard(agent: MessagePart.CloudAgent, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val uri = LocalUriHandler.current
    // The whole card opens the pull request, or the agent's own page while there is none.
    val page = listOfNotNull(agent.prUrl, agent.url).firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
    InfoCard(Nadi2Icons.Terminal, agent.title, agent.branch, modifier, onClick = page?.let { { runCatching { uri.openUri(it) } } }) {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (agent.status) {
                "running" -> StatusLine(stringResource(Res.string.card_helper_running), colors.mutedForeground, spinning = true)
                "finished" -> StatusLine(stringResource(Res.string.card_status_done), colors.success, Nadi2Icons.CircleCheck)
                "cancelled" -> StatusLine(stringResource(Res.string.card_status_cancelled), colors.mutedForeground)
                "expired" -> StatusLine(stringResource(Res.string.card_status_expired), colors.mutedForeground)
                else -> StatusLine(stringResource(Res.string.card_helper_failed), colors.destructive, Nadi2Icons.CircleAlert)
            }
            if (agent.prUrl != null) Text(stringResource(Res.string.card_pull_request), color = colors.link, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium))
        }
    }
}

@Composable
private fun RoutineRow(event: MessagePart.RoutineEvent, modifier: Modifier) {
    val words: StringResource = when (event.change) {
        "created" -> Res.string.card_routine_created
        "enabled" -> Res.string.card_routine_enabled
        "disabled" -> Res.string.card_routine_disabled
        "deleted" -> Res.string.card_routine_deleted
        "ended" -> Res.string.card_routine_ended
        else -> Res.string.card_routine_updated
    }
    val change = stringResource(words, event.name)
    val cards = LocalChatCards.current
    val botId = LocalChatBot.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        MutedRow(Nadi2Icons.RefreshCw, if (event.needsApproval) stringResource(Res.string.card_routine_needs_approval, change) else change, Modifier.weight(1f, fill = false), fill = false)
        val open = cards?.onOpenPlace
        if (event.webhook && open != null && botId != null) {
            Nadi2IconButton(Nadi2Icons.KeyRound, stringResource(Res.string.card_routine_webhook), { open(botId, CardPlace.Routines) }, tint = Nadi2Theme.colors.mutedForeground, iconSize = 14.dp, size = if (Nadi2Theme.isDesktop) 26.dp else 44.dp)
        }
    }
}

@Composable
private fun CreditNoticeRow(notice: MessagePart.CreditNotice, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val tone = if (notice.low) colors.warning else colors.destructive
    val shape = cardShape
    val add = LocalRichCardHost.current.onAddCredit
    Row(
        modifier.fillMaxWidth().clip(shape).background(tone.copy(alpha = 0.1f)).hairline(tone.copy(alpha = 0.4f), shape).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(if (notice.low) Nadi2Icons.Clock else Nadi2Icons.CircleAlert, 16.dp, tone)
        Text(notice.text, Modifier.weight(1f), color = tone, style = Nadi2Theme.type.secondary)
        if (add != null) Nadi2Button(stringResource(Res.string.billing_add_credit), add, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
    }
}

@Composable
private fun ChildBotChip(child: MessagePart.ChildBot, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val open = LocalRichCardHost.current.onOpenBot?.takeIf { child.status == "created" }
    val status = when (child.status) {
        "archived" -> Res.string.card_child_archived
        "deleted" -> Res.string.card_child_deleted
        else -> Res.string.card_child_created
    }
    Row(
        modifier
            .clip(CircleShape)
            .background(colors.card)
            .hairline(colors.border, CircleShape)
            .then(if (open != null) Modifier.clickable(role = Role.Button) { open(child.botId) } else Modifier)
            .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(colors.muted), contentAlignment = Alignment.Center) {
            Nadi2Icon(Nadi2Icons.Bot, 13.dp, colors.mutedForeground)
        }
        Text(stringResource(status, child.name), color = colors.foreground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

/** Products side by side, scrolling sideways; a tap opens the product's page in the browser. */
@Composable
private fun ProductsCard(items: List<Product>, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val atEnd by remember(state) { derivedStateOf { !state.canScrollForward } }
    val atStart by remember(state) { derivedStateOf { !state.canScrollBackward } }
    val images = LocalRemoteImages.current
    val held = items.mapNotNull { it.image }.filter { isHeld(it) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Box(Modifier.fillMaxWidth()) {
            LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                items(items) { ProductTile(it, if (desktop) 176.dp else 168.dp) }
            }
            if (!atStart) {
                Nadi2IconButton(
                    Nadi2Icons.ChevronLeft, stringResource(Res.string.card_products_previous),
                    { scope.launch { state.animateScrollToItem((state.firstVisibleItemIndex - 1).coerceAtLeast(0)) } },
                    Modifier.align(Alignment.CenterStart).clip(CircleShape).background(colors.popover).hairline(colors.border, CircleShape),
                    size = 32.dp, iconSize = 16.dp,
                )
            }
            if (!atEnd) {
                Nadi2IconButton(
                    Nadi2Icons.ChevronRight, stringResource(Res.string.card_products_next),
                    { scope.launch { state.animateScrollToItem(state.firstVisibleItemIndex + 1) } },
                    Modifier.align(Alignment.CenterEnd).clip(CircleShape).background(colors.popover).hairline(colors.border, CircleShape),
                    size = 32.dp, iconSize = 16.dp,
                )
            }
        }
        if (held.isNotEmpty()) Nadi2Button(stringResource(Res.string.card_products_show_photos), { held.forEach { images?.ask(it) } }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, icon = Nadi2Icons.Image)
    }
}

@Composable
private fun ProductTile(product: Product, width: androidx.compose.ui.unit.Dp) {
    val colors = Nadi2Theme.colors
    val uri = LocalUriHandler.current
    val shape = cardShape
    val href = product.href?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    Column(
        Modifier
            .width(width)
            .clip(shape)
            .background(colors.card)
            .hairline(colors.border, shape)
            .then(if (href != null) Modifier.clickable(role = Role.Button) { runCatching { uri.openUri(href) } } else Modifier),
    ) {
        Box {
            RemoteImage(product.image, Modifier.fillMaxWidth().aspectRatio(1.45f))
            product.badge?.let {
                Text(
                    it,
                    Modifier.padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).padding(horizontal = 7.dp, vertical = 3.dp),
                    color = Color(0xFF111111),
                    style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(product.title, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
            product.price?.let { Text(it, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold), maxLines = 1) }
            product.store?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            product.rating?.let { rating ->
                val stars = ((rating * 10).toLong() / 10.0).toString()
                Text("★ $stars" + (product.reviews?.let { " (${formatCount(it)})" } ?: ""), color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
            }
        }
    }
}

/** 2310 reads "2,310". */
internal fun formatCount(n: Int): String = n.toString().reversed().chunked(3).joinToString(",").reversed()

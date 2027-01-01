package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.BotTag
import com.nadi2.client.ui.drawings.INLINE_CONTENT_TAG
import com.nadi2.client.ui.theme.Nadi2Theme

/** Marks a bot's name in the text of a sent message, with its place among the names there. */
private const val NAMED_BOT = "nadi2.bot."

private val NAME_PADDING = 6.dp
private val AVATAR = 15.dp
private val AVATAR_GAP = 4.dp

/** A longer name ends in an ellipsis, so that it fits a phone's bubble. */
private val WIDEST_NAME = 236.dp

/** Adds the name [written] in a message as something [namedBots] draws. The text itself stays as it was written, to copy, quote and find. */
internal fun AnnotatedString.Builder.appendNamedBot(index: Int, written: String) = appendInlineContent(NAMED_BOT + index, written)

/**
 * How the bots named in [text] by [tags] are drawn: the avatar and the name on a pill in [ink],
 * the colour of the words around it. A press opens the bot, where [onOpen] can.
 */
@Composable
internal fun namedBots(text: AnnotatedString, tags: List<BotTag>, ink: Color, onOpen: ((botId: String) -> Unit)?): Map<String, InlineTextContent> {
    if (tags.isEmpty()) return emptyMap()
    val style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium)
    val desktop = Nadi2Theme.isDesktop
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val lineHeight = style.lineHeight
    // Where each name is drawn, which is not where it was written after a link to a page.
    val places = remember(text) { text.getStringAnnotations(INLINE_CONTENT_TAG, 0, text.length).associateBy { it.item } }
    return tags.withIndex().mapNotNull { (index, tag) ->
        val place = places[NAMED_BOT + index] ?: return@mapNotNull null
        // The find bar's marks on the name are kept. A phone shows the avatar in place of the sign.
        val marked = remember(text, place) { text.subSequence(place.start, place.end) }
        val label = remember(marked, desktop) { buildAnnotatedString { append(marked.text); marked.spanStyles.forEach { addStyle(it.item, it.start, it.end) } }.let { if (desktop) it else it.subSequence(1, it.length) } }
        val width = remember(label, style, density) {
            with(density) { (measurer.measure(label.text, style, maxLines = 1, softWrap = false).size.width + (NAME_PADDING * 2 + AVATAR + AVATAR_GAP).toPx() + 1f).coerceAtMost(WIDEST_NAME.toPx()).toSp() }
        }
        NAMED_BOT + index to InlineTextContent(Placeholder(width, lineHeight, PlaceholderVerticalAlign.TextCenter)) { written ->
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val open = onOpen?.let { { it(tag.bot.botId) } }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        .height(with(density) { lineHeight.toDp() } - 2.dp)
                        .clip(CircleShape)
                        .background(ink.copy(alpha = if (hovered && open != null) 0.25f else 0.15f))
                        .then(if (open == null) Modifier else Modifier.hoverable(interaction).pointerHoverIcon(PointerIcon.Hand).clickable(interaction, indication = null, onClick = open))
                        .clearAndSetSemantics {
                            contentDescription = written
                            if (open != null) {
                                role = Role.Button
                                onClick { open(); true }
                            }
                        }
                        .padding(horizontal = NAME_PADDING),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AVATAR_GAP),
                ) {
                    BotAvatar(tag.bot.color, tag.bot.botId, AVATAR)
                    // The pill is lower than the line, and the name stays level with the words beside it.
                    Text(label, Modifier.weight(1f, fill = false).wrapContentHeight(unbounded = true), color = ink, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }.toMap()
}

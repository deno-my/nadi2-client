package com.nadi2.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.linksAsLabels
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.QuotedPassage
import com.nadi2.client.data.thread.ReplyQuote
import com.nadi2.client.data.thread.copyText
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.onLongPress
import com.nadi2.client.ui.components.pageLinksAsTitles
import com.nadi2.client.ui.components.quotable
import com.nadi2.client.ui.components.rememberQuotable
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberMedia
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.quotes.TextPlace
import com.nadi2.client.ui.quotes.passagesOf
import com.nadi2.client.ui.quotes.placed
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_remove_quote
import com.nadi2.client.ui.resources.pins_picture
import com.nadi2.client.ui.resources.quote_chip
import com.nadi2.client.ui.resources.quote_closed
import com.nadi2.client.ui.resources.quote_open
import com.nadi2.client.ui.resources.quote_show_in_chat
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

internal const val QUOTE_TAG = "quote"

private val MARKS = Regex("""\*\*|__|[*`]""")

/**
 * What quoting the [selected] texts of the message answers: a passage of each of its parts they are
 * from, or the message itself when none of them can be quoted.
 */
internal fun ChatMessage.quotes(selected: List<AnnotatedString>): List<ReplyQuote> {
    val passages = passagesOf(selected) { part ->
        // Your own message is quoted as it is written.
        if (role == MessageRole.USER) emptyList() else (parts.getOrNull(part) as? MessagePart.Text)?.let { markdownServerTexts(it.text) }.orEmpty()
    }
    return passages.map { ReplyQuote(id, it) }.ifEmpty { listOfNotNull(quote()) }
}

/** Answers the message itself: its first line, or its first picture when it says nothing. Null when it has neither. */
internal fun ChatMessage.quote(): ReplyQuote? {
    val said = parts.copyText().ifBlank { quotes.firstOrNull()?.let { it.comment ?: it.text }.orEmpty() }
        .ifBlank { parts.firstNotNullOfOrNull { it as? MessagePart.Helper }?.name.orEmpty() }
    val line = said.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        ?: return parts.firstNotNullOfOrNull { it as? MessagePart.Image }?.let { ReplyQuote(id, "", whole = true, picture = it) }
    val shown = if (role == MessageRole.BOT) line.trimStart('#', '>', ' ').linksAsLabels().replace(MARKS, "") else pageLinksAsTitles(line)
    return ReplyQuote(id, shown, whole = true)
}

/** The picture a quote is of, small, where it can be read. */
@Composable
private fun QuotedPicture(picture: MessagePart.Image, size: Dp) {
    val files = LocalChatFiles.current ?: return
    val target = LocalChatFileHost.current?.target ?: return
    val id = picture.artifactId.ifEmpty { return }
    val small = rememberMedia(id, files, cached = { files.cachedThumbnail(id) }, load = { files.thumbnail(id, target) }).value
    Box(Modifier.size(size).clip(RoundedCornerShape(Nadi2Radius.mark)).background(Nadi2Theme.colors.accent)) {
        small?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** What the quote says: its text, with a page by its title, or that it is a picture, as the pinned messages say it. */
@Composable
internal fun ReplyQuote.line(): String = if (picture == null) pageLinksAsTitles(text) else stringResource(Res.string.pins_picture)

/** The passage or the picture the next message answers, over the composer, with a button that takes it off. */
@Composable
internal fun ComposerQuote(text: String, picture: MessagePart.Image? = null, onRemove: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.control)).background(colors.muted).height(IntrinsicSize.Min).padding(start = Nadi2Spacing.sm, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Box(Modifier.padding(vertical = 4.dp).width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(colors.mutedForeground))
        picture?.let { QuotedPicture(it, 32.dp) }
        Text(text, Modifier.weight(1f).testTag(QUOTE_TAG), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.chat_remove_quote), onRemove, tint = colors.mutedForeground, iconSize = 15.dp, size = if (Nadi2Theme.isDesktop) 28.dp else 40.dp)
    }
}

/** In a sent message's bubble: each passage it quotes, opened by a press, with its comment under it. */
@Composable
internal fun QuotedPassages(quotes: List<QuotedPassage>, ink: Color, onShowInChat: ((messageId: String) -> Unit)?) {
    val type = Nadi2Theme.type
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((index, quote) in quotes.withIndex()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            var open by remember(quote) { mutableStateOf(false) }
            val state = stringResource(if (open) Res.string.quote_open else Res.string.quote_closed)
            val words = remember(quote) { pageLinksAsTitles(quote.text) }
            val said = stringResource(Res.string.quote_chip, words)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.weight(1f, fill = false).clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button) { open = !open }.semantics {
                        contentDescription = said
                        stateDescription = state
                    },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Nadi2Icon(Nadi2Icons.Quote, 13.dp, ink.copy(alpha = 0.85f), Modifier.padding(top = 3.dp))
                    Text(
                        if (open) words else words.replace(SPACES, " "), Modifier.weight(1f, fill = false).testTag(QUOTE_TAG),
                        color = ink, style = type.secondary, maxLines = if (open) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
                    )
                    Nadi2Icon(if (open) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, 13.dp, ink.copy(alpha = 0.85f), Modifier.padding(top = 3.dp))
                }
                if (open && onShowInChat != null) {
                    Nadi2IconButton(Nadi2Icons.CornerUpLeft, stringResource(Res.string.quote_show_in_chat), { onShowInChat(quote.messageId) }, tint = ink, iconSize = 14.dp, size = 22.dp)
                }
            }
            quote.comment?.let {
                val comment = AnnotatedString(it).placed(TextPlace(0, index)).findMarked(0)
                val spot = rememberQuotable(comment)
                Text(comment, Modifier.quotable(spot), color = ink, style = type.body, onTextLayout = { spot?.layout = it })
            }
        }
    }
}

private val SPACES = Regex("""\s+""")

/**
 * Over a sent message: the passage or the picture it answers. All of it is one button that shows
 * that message with [onShow]; without it the line is only read.
 */
@Composable
internal fun AnsweredQuote(quote: ReplyQuote, modifier: Modifier = Modifier, onShow: (() -> Unit)? = null) {
    val colors = Nadi2Theme.colors
    val line = quote.line()
    Row(modifier.then(if (onShow == null) Modifier else Modifier.showsAnswered(line, onShow)).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = if (quote.picture == null) Alignment.Top else Alignment.CenterVertically) {
        Nadi2Icon(Nadi2Icons.Reply, 14.dp, colors.faintForeground, if (quote.picture == null) Modifier.padding(top = 2.dp) else Modifier)
        quote.picture?.let { QuotedPicture(it, 28.dp) }
        Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Modifier.showsAnswered(line: String, onShow: () -> Unit): Modifier {
    val name = "$line, ${stringResource(Res.string.quote_show_in_chat)}"
    return clip(RoundedCornerShape(4.dp))
        .pointerHoverIcon(PointerIcon.Hand)
        // A finger that rests on the line, as on a message for its menu, does not jump when it lets go.
        .then(if (Nadi2Theme.isDesktop) Modifier else Modifier.onLongPress {})
        .clickable(role = Role.Button, onClick = onShow)
        .semantics { contentDescription = name }
}

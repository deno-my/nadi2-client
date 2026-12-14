package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ReplyQuote
import com.nadi2.client.data.thread.copyText
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_remove_quote
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

internal const val QUOTE_TAG = "quote"

private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
private val MARKS = Regex("""\*\*|__|[*`]""")

/** Quotes [selected], or the message itself when nothing in it is selected. Null when it says nothing. */
internal fun ChatMessage.quote(selected: String?): ReplyQuote? {
    if (!selected.isNullOrBlank()) return ReplyQuote(id, selected.trim())
    val line = parts.copyText().lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
    val shown = if (role == MessageRole.BOT) line.trimStart('#', '>', ' ').replace(LINK, "$1").replace(MARKS, "") else line
    return ReplyQuote(id, shown, whole = true)
}

/** The passage the next message answers, over the composer, with a button that takes it off. */
@Composable
internal fun ComposerQuote(text: String, onRemove: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.control)).background(colors.muted).height(IntrinsicSize.Min).padding(start = Nadi2Spacing.sm, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Box(Modifier.padding(vertical = 4.dp).width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(colors.mutedForeground))
        Text(text, Modifier.weight(1f).testTag(QUOTE_TAG), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.chat_remove_quote), onRemove, tint = colors.mutedForeground, iconSize = 15.dp, size = if (Nadi2Theme.isDesktop) 28.dp else 40.dp)
    }
}

/** Over a sent message: the passage it answers. */
@Composable
internal fun AnsweredQuote(text: String, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Row(modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Nadi2Icon(Nadi2Icons.Reply, 14.dp, colors.faintForeground, Modifier.padding(top = 2.dp))
        Text(text, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

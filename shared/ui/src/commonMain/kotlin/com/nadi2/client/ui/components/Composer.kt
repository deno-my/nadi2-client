package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_attach
import com.nadi2.client.ui.resources.chat_dictate
import com.nadi2.client.ui.resources.chat_remove_attachment
import com.nadi2.client.ui.resources.chat_send
import com.nadi2.client.ui.resources.chat_stop
import com.nadi2.client.ui.resources.chat_uploading
import org.jetbrains.compose.resources.stringResource

/** A file waiting in the composer. */
data class ComposerAttachment(
    val name: String,
    /** Draws the 28-point thumbnail or file tile at the chip's start. */
    val thumbnail: @Composable () -> Unit = { FileTile() },
)

/**
 * The message composer: attach on the left, the text, then dictation and send on the right. It
 * sits on the glass fill with a hairline and composer corners (22). While a reply is [streaming]
 * the send button becomes a stop button. Files waiting to go out show as chips above it, and
 * [uploading] adds an "Uploading" note after them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Composer(
    state: TextFieldState,
    placeholder: String,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    /** Null hides the attach button. */
    onAttach: (() -> Unit)? = {},
    onDictate: (() -> Unit)? = {},
    streaming: Boolean = false,
    onStop: () -> Unit = {},
    attachments: List<ComposerAttachment> = emptyList(),
    onRemoveAttachment: (ComposerAttachment) -> Unit = {},
    uploading: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Radius.composer)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (attachments.isNotEmpty() || uploading) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                attachments.forEach { AttachmentChip(it, onRemove = { onRemoveAttachment(it) }) }
                if (uploading) {
                    Row(
                        Modifier.align(Alignment.CenterVertically).padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Nadi2Icon(Nadi2Icons.RefreshCw, 13.dp, colors.mutedForeground)
                        Text(stringResource(Res.string.chat_uploading), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
                    }
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(shape)
                .background(colors.glassFill)
                .hairline(colors.glassStroke, shape)
                .padding(if (desktop) 6.dp else 5.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (onAttach != null) {
                Nadi2IconButton(
                    Nadi2Icons.Plus, stringResource(Res.string.chat_attach), onAttach,
                    size = if (desktop) 32.dp else 36.dp, iconSize = if (desktop) 19.dp else 22.dp,
                )
            } else {
                Spacer(Modifier.width(6.dp))
            }
            PlainTextField(
                state, placeholder, Nadi2Theme.type.body,
                Modifier.weight(1f).heightIn(min = if (desktop) 32.dp else 36.dp).padding(horizontal = if (desktop) 4.dp else 2.dp, vertical = if (desktop) 6.dp else 7.dp),
                singleLine = false,
            )
            if (streaming) {
                SendButton(Nadi2Icons.Square, stringResource(Res.string.chat_stop), onStop, iconSize = 18.dp, filledIcon = true)
            } else {
                if (onDictate != null) {
                    Nadi2IconButton(
                        Nadi2Icons.Mic, stringResource(Res.string.chat_dictate), onDictate, tint = colors.mutedForeground,
                        size = if (desktop) 32.dp else 34.dp, iconSize = if (desktop) 17.dp else 19.dp,
                    )
                }
                SendButton(
                    Nadi2Icons.ArrowUp, stringResource(Res.string.chat_send), onSend,
                    enabled = state.text.isNotBlank() || attachments.isNotEmpty(),
                    iconSize = if (desktop) 17.dp else 18.dp,
                )
            }
        }
    }
}

/** A file in the composer: its thumbnail, its name and a remove button, on a pill. */
@Composable
fun AttachmentChip(attachment: ComposerAttachment, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        modifier
            .clip(CircleShape)
            .background(colors.card)
            .hairline(colors.border, CircleShape)
            .padding(start = if (desktop) 5.dp else 6.dp, end = if (desktop) 4.dp else 6.dp, top = if (desktop) 5.dp else 6.dp, bottom = if (desktop) 5.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        attachment.thumbnail()
        Text(
            attachment.name,
            Modifier.widthIn(max = 140.dp),
            color = colors.foreground,
            style = Nadi2Theme.type.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.chat_remove_attachment, attachment.name), onRemove, tint = colors.mutedForeground, iconSize = 14.dp, size = 20.dp)
    }
}

/** A 28-point file tile for a chip or a list. */
@Composable
fun FileTile(modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Box(modifier.size(28.dp).clip(RoundedCornerShape(Nadi2Radius.mark)).background(colors.muted), contentAlignment = Alignment.Center) {
        Nadi2Icon(Nadi2Icons.FileText, 15.dp, colors.mutedForeground)
    }
}

package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_attach
import com.nadi2.client.ui.resources.chat_dictate
import com.nadi2.client.ui.resources.chat_send
import com.nadi2.client.ui.resources.chat_stop
import org.jetbrains.compose.resources.stringResource

/**
 * The message composer: attach on the left, the text, then dictation and send on the right. It
 * sits on the glass fill with a hairline and composer corners (22). While a reply is [streaming]
 * a stop button stands before the send button. [above] draws over it, such as the files waiting to go
 * out; [hasFiles] lets a message of only files be sent. [attachMenu] is drawn beside the attach
 * button, so a menu it opens hangs from the button.
 */
@Composable
fun Composer(
    state: TextFieldState,
    placeholder: String,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    /** Null hides the attach button. */
    onAttach: (() -> Unit)? = {},
    onDictate: (() -> Unit)? = {},
    focus: FocusRequester = remember { FocusRequester() },
    streaming: Boolean = false,
    onStop: () -> Unit = {},
    hasFiles: Boolean = false,
    attachMenu: @Composable () -> Unit = {},
    above: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Radius.composer)
    // Derived, so typing recomposes the composer only when the text becomes blank or stops being blank.
    val hasText by remember(state) { derivedStateOf { state.text.isNotBlank() } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        above()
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
                Box {
                    Nadi2IconButton(
                        Nadi2Icons.Plus, stringResource(Res.string.chat_attach), onAttach,
                        size = if (desktop) 32.dp else 36.dp, iconSize = if (desktop) 19.dp else 22.dp,
                    )
                    attachMenu()
                }
            } else {
                Spacer(Modifier.width(6.dp))
            }
            PlainTextField(
                state, placeholder, Nadi2Theme.type.body,
                Modifier.weight(1f).focusRequester(focus).heightIn(min = if (desktop) 32.dp else 36.dp).padding(horizontal = if (desktop) 4.dp else 2.dp, vertical = if (desktop) 6.dp else 7.dp),
                singleLine = false,
            )
            if (onDictate != null && !streaming) {
                Nadi2IconButton(
                    Nadi2Icons.Mic, stringResource(Res.string.chat_dictate), onDictate, tint = colors.mutedForeground,
                    size = if (desktop) 32.dp else 34.dp, iconSize = if (desktop) 17.dp else 19.dp,
                )
            }
            if (streaming) SendButton(Nadi2Icons.Square, stringResource(Res.string.chat_stop), onStop, iconSize = 18.dp, filledIcon = true, quiet = true)
            SendButton(
                Nadi2Icons.ArrowUp, stringResource(Res.string.chat_send), onSend,
                enabled = hasText || hasFiles,
                iconSize = if (desktop) 17.dp else 18.dp,
            )
        }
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

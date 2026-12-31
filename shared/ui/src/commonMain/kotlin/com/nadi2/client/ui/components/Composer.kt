package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.call_button
import com.nadi2.client.ui.resources.chat_attach
import com.nadi2.client.ui.resources.chat_dictate
import com.nadi2.client.ui.resources.chat_send
import com.nadi2.client.ui.resources.chat_stop
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * The message composer: the text, and under it attach and the bot's [model] on the left, dictation
 * and send on the right. It sits on the glass fill with a hairline and composer corners (22). While a reply is [streaming]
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
    /** The controls that stand in place of the others while a message is dictated. */
    dictation: (@Composable RowScope.() -> Unit)? = null,
    focus: FocusRequester = remember { FocusRequester() },
    /** Calls the bot: the send button of an empty box does that instead. Null while nobody can be called. */
    onCall: (() -> Unit)? = null,
    streaming: Boolean = false,
    onStop: () -> Unit = {},
    hasFiles: Boolean = false,
    /** Another text field in place of the plain one, given its modifier: the chat's, with quoted passages in it. */
    field: (@Composable (Modifier) -> Unit)? = null,
    /** Just before the send button, such as how much of a limit is used. */
    beforeSend: @Composable () -> Unit = {},
    attachMenu: @Composable () -> Unit = {},
    /** The button that shows and changes the bot's model; a group has none. */
    model: @Composable () -> Unit = {},
    /** What [model] opens, drawn over the row of buttons so that it starts at the box's edge. */
    modelMenu: @Composable () -> Unit = {},
    above: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Radius.composer)
    // Derived, so typing recomposes the composer only when the text becomes blank or stops being blank.
    val hasText by remember(state) { derivedStateOf { state.text.isNotBlank() } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        above()
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.composerFill)
                .hairline(colors.composerStroke, shape)
                .padding(if (desktop) 6.dp else 5.dp),
            verticalArrangement = Arrangement.spacedBy(if (desktop) 2.dp else 0.dp),
        ) {
            val fieldModifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .padding(horizontal = if (desktop) 8.dp else 10.dp)
                .padding(top = if (desktop) 6.dp else 7.dp, bottom = if (desktop) 2.dp else 4.dp)
            if (field != null) field(fieldModifier) else PlainTextField(state, placeholder, Nadi2Theme.type.body, fieldModifier, singleLine = false)
            Box {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (dictation != null) dictation() else if (onAttach != null) {
                        Box {
                            Nadi2IconButton(
                                Nadi2Icons.Plus, stringResource(Res.string.chat_attach), onAttach,
                                size = if (desktop) 32.dp else 36.dp, iconSize = if (desktop) 18.dp else 21.dp,
                            )
                            attachMenu()
                        }
                    }
                    if (dictation == null) Box(Modifier.weight(1f)) { model() }
                    if (onDictate != null && dictation == null) {
                        Nadi2IconButton(
                            Nadi2Icons.Mic, stringResource(Res.string.chat_dictate), onDictate, tint = colors.mutedForeground,
                            size = if (desktop) 32.dp else 34.dp, iconSize = if (desktop) 17.dp else 19.dp,
                        )
                    }
                    beforeSend()
                    // Send stays beside Stop, so a message can go to a bot while it works.
                    if (streaming) SendButton(Nadi2Icons.Square, stringResource(Res.string.chat_stop), onStop, iconSize = 18.dp, filledIcon = true, quiet = true)
                    if (onCall != null && !streaming && !hasText && !hasFiles && dictation == null) SendButton(Nadi2Icons.AudioLines, stringResource(Res.string.call_button), onCall, iconSize = if (desktop) 17.dp else 18.dp)
                    else SendButton(
                        Nadi2Icons.ArrowUp, stringResource(Res.string.chat_send), onSend,
                        enabled = hasText || hasFiles || dictation != null,
                        iconSize = if (desktop) 17.dp else 18.dp,
                    )
                }
                modelMenu()
            }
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

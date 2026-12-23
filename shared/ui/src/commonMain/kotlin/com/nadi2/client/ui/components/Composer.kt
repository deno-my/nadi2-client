package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.InputTransformation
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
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
    focus: FocusRequester = remember { FocusRequester() },
    streaming: Boolean = false,
    onStop: () -> Unit = {},
    hasFiles: Boolean = false,
    /** The on-screen keyboard's return key sends. */
    returnSends: Boolean = false,
    /** Sees every edit of the text before it is made. */
    inputTransformation: InputTransformation? = null,
    /** Styles the text as shown, such as the names of picked apps. */
    outputTransformation: OutputTransformation? = null,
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
                .background(colors.glassFill)
                .hairline(colors.glassStroke, shape)
                .padding(if (desktop) 6.dp else 5.dp),
            verticalArrangement = Arrangement.spacedBy(if (desktop) 2.dp else 0.dp),
        ) {
            PlainTextField(
                state, placeholder, Nadi2Theme.type.body,
                Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .padding(horizontal = if (desktop) 8.dp else 10.dp)
                    .padding(top = if (desktop) 6.dp else 7.dp, bottom = if (desktop) 2.dp else 4.dp),
                singleLine = false,
                inputTransformation = inputTransformation,
                outputTransformation = outputTransformation,
                keyboardOptions = if (returnSends) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
                onKeyboardAction = if (returnSends) KeyboardActionHandler { onSend() } else null,
            )
            Box {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (onAttach != null) {
                        Box {
                            Nadi2IconButton(
                                Nadi2Icons.Plus, stringResource(Res.string.chat_attach), onAttach,
                                size = if (desktop) 32.dp else 36.dp, iconSize = if (desktop) 18.dp else 21.dp,
                            )
                            attachMenu()
                        }
                    }
                    Box(Modifier.weight(1f)) { model() }
                    if (onDictate != null && !streaming) {
                        Nadi2IconButton(
                            Nadi2Icons.Mic, stringResource(Res.string.chat_dictate), onDictate, tint = colors.mutedForeground,
                            size = if (desktop) 32.dp else 34.dp, iconSize = if (desktop) 17.dp else 19.dp,
                        )
                    }
                    // Send stays beside Stop, so a message can go to a bot while it works.
                    if (streaming) SendButton(Nadi2Icons.Square, stringResource(Res.string.chat_stop), onStop, iconSize = 18.dp, filledIcon = true, quiet = true)
                    SendButton(
                        Nadi2Icons.ArrowUp, stringResource(Res.string.chat_send), onSend,
                        enabled = hasText || hasFiles,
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

package com.nadi2.client.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** The longest name the server takes for a space or a section. */
private const val MAX_NAME = 60

/** Asks for a name: for a new section or space, or a new one for a section. Return confirms. [error] says why the last try failed. */
@Composable
fun NameDialog(
    title: String,
    label: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    message: String? = null,
    initial: String = "",
    busy: Boolean = false,
    error: String? = null,
    maxLength: Int = MAX_NAME,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val name = rememberTextFieldState(initial, TextRange(0, initial.length))
    val focus = remember { FocusRequester() }
    val ready = name.text.isNotBlank() && !busy
    val confirm = { if (ready) onConfirm(name.text.toString().trim()) }
    Nadi2Dialog(onDismiss) {
        FocusOnOpen(focus)
        DialogSurface(width = if (desktop) 360.dp else null) {
            Text(title, Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            if (message != null) Text(message, Modifier.padding(top = Nadi2Spacing.xs), color = colors.mutedForeground, style = if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary)
            Spacer(Modifier.height(Nadi2Spacing.md))
            Nadi2TextField(
                name, label,
                Modifier.focusRequester(focus).onPreviewKeyEvent {
                    if (it.key != Key.Enter && it.key != Key.NumPadEnter) return@onPreviewKeyEvent false
                    if (it.type == KeyEventType.KeyDown) confirm()
                    true
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                inputTransformation = InputTransformation.maxLength(maxLength),
                label = label,
                onKeyboardAction = KeyboardActionHandler { confirm() },
            )
            if (error != null) Text(error, Modifier.padding(top = Nadi2Spacing.sm), color = colors.destructive, style = Nadi2Theme.type.caption)
            Spacer(Modifier.height(Nadi2Spacing.lg))
            DialogButtons(confirmLabel, confirm, onDismiss, enabled = ready)
        }
    }
}

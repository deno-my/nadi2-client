package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_search
import com.nadi2.client.ui.resources.models_search_clear
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * The search field at the top of a list: a magnifier and "Search". 40 points tall
 * with row corners on touch, 34 with inset corners on desktop. [fill] is for a field on the page; one in a dialog
 * or a menu, which is white too, takes [searchFillInDialog].
 */
@Composable
fun SearchField(state: TextFieldState, modifier: Modifier = Modifier, placeholder: String = stringResource(Res.string.home_search), /** Shows a button that clears the field while it has text. */ onClear: (() -> Unit)? = null, fill: Color = Nadi2Theme.colors.searchFill) {
    val colors = Nadi2Theme.colors
    val dimens = Nadi2Theme.dimens
    val desktop = Nadi2Theme.isDesktop
    Row(
        modifier
            .fillMaxWidth()
            .height(dimens.searchHeight)
            .clip(RoundedCornerShape(dimens.searchRadius))
            .background(fill)
            .padding(horizontal = if (desktop) 10.dp else Nadi2Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Nadi2Icon(Nadi2Icons.Search, if (desktop) 15.dp else 17.dp, colors.mutedForeground)
        PlainTextField(state, placeholder, Nadi2Theme.type.control, Modifier.weight(1f), placeholderColor = colors.mutedForeground)
        if (onClear != null && state.text.isNotEmpty()) {
            Nadi2IconButton(
                Nadi2Icons.CircleX, stringResource(Res.string.models_search_clear), onClear, tint = colors.faintForeground,
                iconSize = if (desktop) 14.dp else 17.dp, size = if (desktop) 22.dp else 32.dp,
            )
        }
    }
}

/** What a [SearchField] in a dialog or a menu is filled with, so that it shows on their white. */
internal val searchFillInDialog: Color
    @Composable get() = if (Nadi2Theme.isDesktop) Nadi2Theme.colors.accent else Nadi2Theme.colors.searchFill

/**
 * A text field. On touch it is a filled box with card corners (the phone style); on desktop a
 * 1-point outline in the input colour with control corners (the web style).
 */
@Composable
fun Nadi2TextField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    textStyle: TextStyle = Nadi2Theme.type.control,
    minHeight: androidx.compose.ui.unit.Dp = 0.dp,
    inputTransformation: InputTransformation? = null,
    /** The field's name for screen readers, when its label is drawn apart from it. */
    label: String? = null,
    /** How many lines of a longer text it grows to before it scrolls. */
    maxLines: Int = FIELD_LINES,
    /** What Return on the keyboard of a phone does, when it is not to close the keyboard only. */
    onKeyboardAction: KeyboardActionHandler? = null,
    /** The text can be selected and copied, but not changed. It is not dimmed, as it is there to be read. */
    readOnly: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Theme.dimens.controlRadius else Nadi2Radius.card)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .then(if (desktop) Modifier.hairline(colors.input, shape) else Modifier.background(colors.muted))
            .padding(Nadi2Theme.dimens.fieldPadding)
            .alpha(if (enabled) 1f else 0.6f),
    ) {
        PlainTextField(state, placeholder, textStyle, Modifier.fillMaxWidth(), enabled, singleLine, keyboardOptions, inputTransformation = inputTransformation, label = label, onKeyboardAction = onKeyboardAction, maxLines = maxLines, readOnly = readOnly)
    }
}

/**
 * An unstyled text field with a placeholder, the core the other fields wrap. Screen readers name the
 * field by [label], or else by its placeholder, which is drawn apart from it and not read again.
 */
@Composable
internal fun PlainTextField(
    state: TextFieldState,
    placeholder: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    placeholderColor: androidx.compose.ui.graphics.Color = Nadi2Theme.colors.faintForeground,
    inputTransformation: InputTransformation? = null,
    label: String? = null,
    onKeyboardAction: KeyboardActionHandler? = null,
    maxLines: Int = FIELD_LINES,
    readOnly: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    // Derived, so typing recomposes the field only when it becomes empty or stops being empty.
    val isEmpty by remember(state) { derivedStateOf { state.text.isEmpty() } }
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        if (isEmpty) Text(placeholder, Modifier.clearAndSetSemantics {}, color = placeholderColor, style = style, maxLines = if (singleLine) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
        BasicTextField(
            state = state,
            enabled = enabled,
            readOnly = readOnly,
            inputTransformation = inputTransformation,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            textStyle = style.copy(color = colors.foreground),
            cursorBrush = SolidColor(colors.foreground),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label ?: placeholder },
        )
    }
}

private const val FIELD_LINES = 8

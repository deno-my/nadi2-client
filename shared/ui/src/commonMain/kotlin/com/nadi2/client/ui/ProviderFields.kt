package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.currentClientKind
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.searchFillInDialog
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.models_search
import com.nadi2.client.ui.resources.provider_key_hide
import com.nadi2.client.ui.resources.provider_key_show
import com.nadi2.client.ui.resources.provider_paste
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Code and ids, in the platform's monospace font at the size of a field's text. */
@Composable
internal fun monoField(): TextStyle = (if (Nadi2Theme.isDesktop) sized(13, 20) else sized(15, 22)).copy(fontFamily = FontFamily.Monospace)

/** A label over [content], and under it an error in red or a note. */
@Composable
internal fun LabelledField(label: String, modifier: Modifier = Modifier, help: String? = null, error: String? = null, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (desktop) 6.dp else 8.dp)) {
        Text(label, color = colors.mutedForeground, style = (if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary).copy(fontWeight = FontWeight.Medium))
        content()
        if (error != null) {
            Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Nadi2Icon(Nadi2Icons.CircleAlert, if (desktop) 14.dp else 16.dp, colors.destructive, Modifier.padding(top = 1.dp))
                Text(said(error), color = colors.destructive, style = Nadi2Theme.type.caption)
            }
        } else if (help != null) {
            Text(help, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
    }
}

/** Who sees what is typed over it, or where it goes: small, beside a lock. */
@Composable
internal fun LockNote(text: String) {
    val colors = Nadi2Theme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Nadi2Icon(Nadi2Icons.Lock, if (Nadi2Theme.isDesktop) 12.dp else 14.dp, colors.mutedForeground, Modifier.padding(top = 1.dp))
        Text(text, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}

/** A one-line field of the provider forms. A [secret] shows dots until the eye is pressed. */
@Composable
internal fun ProviderField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    secret: Boolean = false,
    /** Offers to paste while the field is empty. */
    pastes: Boolean = secret,
    mono: Boolean = false,
    enabled: Boolean = true,
    failed: Boolean = false,
    number: Boolean = false,
    /** A number that can have a decimal point, such as an amount. */
    decimal: Boolean = false,
    /** Takes the cursor when its page opens. */
    focuses: Boolean = false,
    /** Plain words, such as a name, which the keyboard may capitalize and correct. */
    words: Boolean = false,
    inputTransformation: InputTransformation? = null,
    onSubmit: (() -> Unit)? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    var shown by remember { mutableStateOf(false) }
    val empty = state.text.isEmpty()
    // A field emptied after a save starts hidden again.
    LaunchedEffect(empty) { if (empty) shown = false }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    if (focuses) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val style = (if (mono) monoField() else Nadi2Theme.type.body).copy(color = colors.foreground)
    val hidden = secret && !shown
    FieldBox(modifier, focused, failed, enabled) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (empty && placeholder.isNotEmpty()) Text(placeholder, color = if (desktop) colors.faintForeground else colors.mutedForeground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val input = Modifier.fillMaxWidth().focusRequester(focus).semantics {
                contentDescription = label
                if (hidden) {
                    // The field itself gives assistive technology the value behind the dots.
                    val dots = AnnotatedString("•".repeat(state.text.length))
                    editableText = dots
                    inputText = dots
                }
            }
            val action = KeyboardActionHandler { move -> if (onSubmit != null) onSubmit() else move() }
            val ime = if (onSubmit != null) ImeAction.Done else ImeAction.Next
            if (secret) {
                BasicSecureTextField(
                    state, input, enabled = enabled, textStyle = style,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ime),
                    onKeyboardAction = action, interactionSource = interaction, cursorBrush = SolidColor(colors.link),
                    textObfuscationMode = if (hidden) TextObfuscationMode.Hidden else TextObfuscationMode.Visible,
                )
            } else {
                BasicTextField(
                    state, input, enabled = enabled, textStyle = style,
                    inputTransformation = inputTransformation,
                    keyboardOptions = if (words) KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ime)
                    else KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = if (decimal) KeyboardType.Decimal else if (number) KeyboardType.Number else KeyboardType.Ascii, imeAction = ime),
                    onKeyboardAction = action, lineLimits = TextFieldLineLimits.SingleLine, interactionSource = interaction, cursorBrush = SolidColor(colors.link),
                )
            }
        }
        when {
            empty && pastes && enabled -> PasteLink { state.setTextAndPlaceCursorAtEnd(it) }
            !empty && secret -> Nadi2IconButton(
                if (shown) Nadi2Icons.EyeOff else Nadi2Icons.Eye, stringResource(if (shown) Res.string.provider_key_hide else Res.string.provider_key_show), { shown = !shown },
                tint = colors.mutedForeground, iconSize = if (desktop) 16.dp else 20.dp, size = if (desktop) 24.dp else 32.dp,
            )
        }
    }
}

@Composable
private fun FieldBox(modifier: Modifier, focused: Boolean, failed: Boolean, enabled: Boolean, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.control else Nadi2Radius.card)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (desktop) 36.dp else 48.dp)
            .clip(shape)
            .background(if (desktop) colors.dialog else colors.secondary)
            .then(
                when {
                    failed -> Modifier.border(1.5.dp, colors.destructive, shape)
                    focused -> Modifier.border(1.5.dp, if (desktop) colors.link else colors.foreground, shape)
                    desktop -> Modifier.hairline(colors.input, shape)
                    else -> Modifier
                },
            )
            .padding(horizontal = if (desktop) 10.dp else 16.dp, vertical = if (desktop) 5.dp else 8.dp)
            .alpha(if (enabled) 1f else 0.55f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** "Paste", which puts the clipboard's text in the field. A browser does not let the page read it. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun PasteLink(onText: (String) -> Unit) {
    if (currentClientKind() == "web") return
    val clipboard = LocalClipboardManager.current
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button) { clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let(onText) }
            .padding(horizontal = 4.dp, vertical = if (desktop) 2.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Nadi2Icon(Nadi2Icons.Clipboard, if (desktop) 14.dp else 17.dp, Nadi2Theme.colors.link)
        Text(stringResource(Res.string.provider_paste), color = Nadi2Theme.colors.link, style = (if (desktop) sized(13, 18) else sized(15, 20)).copy(fontWeight = FontWeight.Medium))
    }
}

/** One choice of a [SelectField]; [detail] follows its label in a quieter colour. */
internal data class SelectOption(val value: String, val label: String, val detail: String? = null) {
    val words: String get() = listOfNotNull(label, detail).joinToString(" ")

    @Composable
    fun text(): AnnotatedString = AnnotatedString(words, listOf(AnnotatedString.Range(SpanStyle(Nadi2Theme.colors.mutedForeground), label.length, words.length)))
}

/**
 * A field whose value comes from a menu; a long menu can be searched, with [search] in its empty search
 * field. With [blankWhenEmpty] it draws no word for an empty [value], which the menu still offers. Until
 * one of [options] is chosen it says [hint], which the menu does not offer.
 */
@Composable
internal fun SelectField(label: String, options: List<SelectOption>, value: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, mono: Boolean = false, search: String = stringResource(Res.string.models_search), blankWhenEmpty: Boolean = false, hint: String? = null) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    var open by remember { mutableStateOf(false) }
    val query = rememberTextFieldState()
    val chosen = options.firstOrNull { it.value == value }
    val shown = chosen ?: SelectOption(value, hint ?: value)
    val style = if (mono) monoField() else Nadi2Theme.type.body
    Box(modifier) {
        FieldBox(
            Modifier
                .clickable(enabled = enabled, role = Role.DropdownList) {
                    query.clearText()
                    open = true
                }
                .semantics {
                    contentDescription = label
                    stateDescription = shown.words
                },
            focused = false, failed = false, enabled = enabled,
        ) {
            Text(if (blankWhenEmpty && value.isEmpty()) AnnotatedString("") else shown.text(), Modifier.weight(1f), color = if (chosen == null && hint != null) colors.mutedForeground else colors.foreground, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Nadi2Icon(Nadi2Icons.ChevronDown, if (desktop) 15.dp else 18.dp, colors.mutedForeground)
        }
        SelectMenu(open, query, options, value, onSelect, onClose = { open = false }, search, style)
    }
}

/** The menu of a [SelectField], or of another control that picks one of [options]. */
@Composable
internal fun SelectMenu(open: Boolean, query: TextFieldState, options: List<SelectOption>, value: String, onSelect: (String) -> Unit, onClose: () -> Unit, search: String, style: TextStyle = Nadi2Theme.type.body) {
    val colors = Nadi2Theme.colors
    DropdownMenu(open, onDismissRequest = onClose, Modifier.widthIn(min = 260.dp).heightIn(max = 360.dp), containerColor = colors.dialog) {
        val searchable = options.size > SEARCHABLE
        if (searchable) SearchField(query, Modifier.padding(horizontal = 10.dp, vertical = 4.dp).widthIn(max = 320.dp), placeholder = search, onClear = { query.clearText() }, fill = searchFillInDialog)
        val words = query.text.toString()
        // The chosen one stays in sight at the top of a menu cut short.
        val matches = (if (searchable) options.sortedByDescending { it.value == value } else options).filter { it.words.contains(words.trim(), ignoreCase = true) || it.value.contains(words.trim(), ignoreCase = true) }
        matches.take(MENU_ROWS).forEach { option ->
            DropdownMenuItem(
                text = { Text(option.text(), color = colors.foreground, style = style) },
                onClick = {
                    onClose()
                    onSelect(option.value)
                },
                modifier = Modifier.semantics { selected = option.value == value },
                trailingIcon = if (option.value == value) ({ Nadi2Icon(Nadi2Icons.Check, 16.dp, colors.link) }) else null,
            )
        }
    }
}

private const val SEARCHABLE = 12
private const val MENU_ROWS = 60

/** A link-coloured action in a line of text's place. */
@Composable
internal fun LinkText(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = if (Nadi2Theme.isDesktop) 2.dp else 8.dp),
        color = Nadi2Theme.colors.link,
        style = (if (Nadi2Theme.isDesktop) sized(13, 18) else sized(15, 20)).copy(fontWeight = FontWeight.Medium),
    )
}

/** A line that opens what most people never need, such as "Advanced". */
@Composable
internal fun Disclosure(title: String, open: Boolean, onOpen: (Boolean) -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { onOpen(!open) }.heightIn(min = if (desktop) 24.dp else 44.dp).padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nadi2Icon(if (open) Nadi2Icons.ChevronDown else Nadi2Icons.ChevronRight, if (desktop) 16.dp else 18.dp, colors.mutedForeground)
        Text(title, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium))
    }
}

/** A coloured notice: an icon, what happened, what it means, and what to do. */
@Composable
internal fun ProviderNotice(icon: ImageVector, color: Color, title: String, body: String, action: @Composable () -> Unit = {}) {
    val desktop = Nadi2Theme.isDesktop
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(if (desktop) 14.dp else 16.dp)).background(color.copy(alpha = 0.1f)).padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(if (desktop) 10.dp else 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Nadi2Icon(icon, if (desktop) 17.dp else 20.dp, color, Modifier.padding(top = 1.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = Nadi2Theme.colors.foreground, style = (if (desktop) sized(14, 19) else sized(16, 21)).copy(fontWeight = FontWeight.SemiBold))
                Text(body, color = Nadi2Theme.colors.mutedForeground, style = if (desktop) sized(13, 18) else sized(15, 20))
            }
        }
        action()
    }
}

/** A provider's logo, or its first letter, on a round tile. */
@Composable
internal fun ProviderTile(provider: String, name: String, size: Dp, modifier: Modifier = Modifier) = LogoTile(size, modifier) { AccountMark(provider, name, it) }

/** A model's logo on the same tile. */
@Composable
internal fun ModelTile(model: ModelChoice, size: Dp, modifier: Modifier = Modifier) = LogoTile(size, modifier) { ModelLogo(model, it) }

@Composable
private fun LogoTile(size: Dp, modifier: Modifier, logo: @Composable (Dp) -> Unit) =
    Box(modifier.size(size).clip(CircleShape).background(Nadi2Theme.colors.secondary), contentAlignment = Alignment.Center) { logo(size * 0.54f) }

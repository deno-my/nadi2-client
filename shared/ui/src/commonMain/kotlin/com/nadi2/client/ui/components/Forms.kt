package com.nadi2.client.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.SignInSky
import com.nadi2.client.ui.WindowClouds
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.signin_password_hide
import com.nadi2.client.ui.resources.signin_password_show
import com.nadi2.client.ui.said
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/*
 * The parts of the pages before the app itself: signing in, and a new account's first steps. They
 * are larger than the app's own controls, as each page has one thing to do.
 */

/** A computer's card in the middle of the sky, [width] wide. It scrolls when the window is low. */
@Composable
fun SkyCard(width: Dp, corner: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    Box(Modifier.fillMaxSize().background(colors.background)) {
        SignInSky(Modifier.fillMaxSize(), orbEnd = 120.dp, orbTop = 60.dp, clouds = WindowClouds)
        // The top of the window drags it, as a title bar would.
        LocalWindowChrome.current.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight)) {}
        val shape = RoundedCornerShape(Nadi2Radius.sheet)
        Box(Modifier.fillMaxSize().padding(top = 44.dp, bottom = 16.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .width(width)
                    .dropShadow(shape, Shadow(radius = 30.dp, color = Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = 0.06f))
                    .clip(shape)
                    .background(colors.dialog)
                    .hairline(colors.border, shape)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 32.dp, end = 32.dp, top = 30.dp, bottom = 24.dp),
                content = content,
            )
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 16.dp)) { corner() }
    }
}

@Composable
fun FormTitle(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center) {
    val desktop = Nadi2Theme.isDesktop
    Text(
        text,
        modifier.fillMaxWidth().semantics { heading() },
        color = Nadi2Theme.colors.foreground,
        style = Nadi2Theme.type.title.copy(
            fontSize = if (desktop) 24.sp else 26.sp,
            lineHeight = if (desktop) 30.sp else 32.sp,
            letterSpacing = if (desktop) (-0.015).em else (-0.018).em,
            fontWeight = FontWeight.SemiBold,
        ),
        textAlign = align,
    )
}

private const val DISABLED = 0.4f

/** The page's main button, or with [primary] off an outlined one beside it. */
@Composable
fun FormButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    busy: Boolean = false,
    mark: ImageVector? = null,
    tintMark: Boolean = true,
    /** A few quiet words at the end, such as "Last used". */
    note: String? = null,
    /** What a screen reader says while it is [busy]. */
    busyLabel: String? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val active = pressed || hovered
    val shape = RoundedCornerShape(if (desktop) 8.dp else 14.dp)
    val ink = if (primary) colors.primaryForeground else colors.foreground
    Box(
        modifier
            .fillMaxWidth()
            .then(if (focused) Modifier.hairline(colors.foreground, RoundedCornerShape(if (desktop) 11.dp else 17.dp), 2.dp).padding(3.dp) else Modifier)
            .height(if (desktop) 42.dp else 50.dp)
            // A layer that stays: with `alpha` the button's colour was not drawn again once it could be pressed.
            .graphicsLayer { alpha = if (enabled) 1f else DISABLED }
            .clip(shape)
            .background(if (primary) (if (active) colors.primaryHover else colors.primary) else if (active) colors.accent else colors.dialog)
            .then(if (primary) Modifier else Modifier.hairline(colors.input, shape))
            .clickable(interaction, indication = null, enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .then(if (busy && busyLabel != null) Modifier.semantics { stateDescription = busyLabel; liveRegion = LiveRegionMode.Polite } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(if (desktop) 9.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val markSize = if (tintMark) 20.dp else 18.dp
            when {
                busy -> BusyIcon(18.dp, ink)
                mark != null && tintMark -> Nadi2Icon(mark, markSize, ink)
                mark != null -> Image(mark, contentDescription = null, Modifier.size(markSize))
            }
            Text(label, color = ink, style = formText(FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (note != null) Text(note, Modifier.align(Alignment.CenterEnd).padding(end = 14.dp), color = if (primary) ink.copy(alpha = 0.75f) else colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
    }
}

/** 17 over 22 on a phone, 14 over 20 on a computer. */
@Composable
private fun formText(weight: FontWeight = FontWeight.Normal): TextStyle {
    val desktop = Nadi2Theme.isDesktop
    return Nadi2Theme.type.body.copy(fontSize = if (desktop) 14.sp else 17.sp, lineHeight = if (desktop) 20.sp else 22.sp, fontWeight = weight)
}

/** A quiet line of text that leads to another page: [before] in grey, then [label]. */
@Composable
fun FormLink(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, before: String? = null, quiet: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val style = Nadi2Theme.type.body.copy(fontSize = if (desktop) 14.sp else 15.sp, lineHeight = 20.sp)
    Row(
        modifier.then(if (desktop && before == null && !quiet) Modifier else Modifier.fillMaxWidth()),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (before != null) Text(before, color = colors.mutedForeground, style = style)
        Box(
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .heightIn(min = if (desktop) 20.dp else Nadi2Layout.touchTarget)
                .alpha(if (pressed) 0.6f else 1f),
            contentAlignment = Alignment.Center,
        ) { Text(label, color = if (quiet) colors.mutedForeground else colors.foreground, style = if (quiet) style else style.copy(fontWeight = FontWeight.SemiBold)) }
    }
}

enum class FormFieldKind { NAME, EMAIL, PASSWORD, NEW_PASSWORD, TEXT, LONG_TEXT }

/**
 * A field of a form. On a computer its [label] stands over it and [hint] is in it while it is
 * empty; on a phone the label itself is in it. [label] null leaves the naming to the question over
 * the field, which is then [description].
 */
@Composable
fun FormField(
    state: TextFieldState,
    label: String?,
    hint: String,
    kind: FormFieldKind,
    description: String = label.orEmpty(),
    maxLength: Int = 320,
    /** Return in the last field presses the page's button. */
    onDone: (() -> Unit)? = null,
    /** Whether the field has the keyboard, each time that changes. */
    onFocus: ((Boolean) -> Unit)? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val password = kind == FormFieldKind.PASSWORD || kind == FormFieldKind.NEW_PASSWORD
    val long = kind == FormFieldKind.LONG_TEXT
    var shown by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    if (onFocus != null) {
        var had by remember { mutableStateOf(false) }
        LaunchedEffect(focused) {
            if (focused != had) onFocus(focused)
            had = focused
        }
    }
    if (desktop && label != null) {
        Text(label, Modifier.padding(top = 14.dp, bottom = 6.dp), color = colors.mutedForeground, style = Nadi2Theme.type.body.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium))
    }
    // The page's button stays in view with the last field, so the keyboard does not cover it.
    val view = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    val keyboardHeight = WindowInsets.ime.getBottom(density)
    LaunchedEffect(focused, keyboardHeight) {
        if (focused && onDone != null && keyboardHeight > 0) with(density) { view.bringIntoView(Rect(0f, 0f, 1f, 130.dp.toPx())) }
    }
    val shape = RoundedCornerShape(if (desktop) 8.dp else 13.dp)
    val style = formText().copy(color = colors.foreground)
    val keyboard = KeyboardOptions(
        capitalization = if (kind == FormFieldKind.NAME) KeyboardCapitalization.Words else if (kind == FormFieldKind.TEXT || long) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
        autoCorrectEnabled = kind == FormFieldKind.TEXT || long,
        keyboardType = if (kind == FormFieldKind.EMAIL) KeyboardType.Email else if (password) KeyboardType.Password else KeyboardType.Text,
        imeAction = if (long) ImeAction.Default else if (onDone != null) ImeAction.Go else ImeAction.Next,
    )
    val onKeyboard = KeyboardActionHandler { default -> if (onDone != null) onDone() else default() }
    val named = Modifier.fillMaxWidth().semantics {
        contentDescription = description
        when (kind) {
            FormFieldKind.EMAIL -> contentType = ContentType.EmailAddress + ContentType.Username
            FormFieldKind.PASSWORD -> contentType = ContentType.Password
            FormFieldKind.NEW_PASSWORD -> contentType = ContentType.NewPassword
            FormFieldKind.NAME -> contentType = ContentType.PersonFullName
            else -> Unit
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(view)
            .height(if (long) (if (desktop) 76.dp else 92.dp) else if (desktop) 40.dp else 50.dp)
            .clip(shape)
            .background(colors.dialog)
            .hairline(if (focused) colors.foreground else colors.input, shape, if (focused) 1.5.dp else 1.dp)
            .padding(start = if (desktop) 12.dp else 16.dp, end = if (password) (if (desktop) 6.dp else 4.dp) else if (desktop) 12.dp else 16.dp)
            .then(if (long) Modifier.padding(vertical = if (desktop) 9.dp else 13.dp) else Modifier),
        verticalAlignment = if (long) Alignment.Top else Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (state.text.isEmpty()) Text(if (desktop || label == null) hint else label, color = colors.faintForeground, style = formText(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (password) {
                BasicSecureTextField(
                    state, named, textStyle = style, keyboardOptions = keyboard, onKeyboardAction = onKeyboard, interactionSource = interaction,
                    cursorBrush = SolidColor(colors.foreground), textObfuscationMode = if (shown) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                )
            } else {
                BasicTextField(
                    state, named, textStyle = style, keyboardOptions = keyboard, onKeyboardAction = if (long) null else onKeyboard, interactionSource = interaction,
                    inputTransformation = InputTransformation.maxLength(maxLength), cursorBrush = SolidColor(colors.foreground),
                    lineLimits = if (long) TextFieldLineLimits.MultiLine() else TextFieldLineLimits.SingleLine,
                )
            }
        }
        if (password) {
            Nadi2IconButton(
                if (shown) Nadi2Icons.EyeOff else Nadi2Icons.Eye,
                stringResource(if (shown) Res.string.signin_password_hide else Res.string.signin_password_show),
                { shown = !shown },
                tint = colors.mutedForeground, iconSize = if (desktop) 16.dp else 20.dp, size = if (desktop) 28.dp else 44.dp,
            )
        }
    }
}

/** Between two fields. On a computer a field's label already stands clear of the one before. */
@Composable
fun FieldGap() = Spacer(Modifier.height(if (Nadi2Theme.isDesktop) 0.dp else 10.dp))

/** What went wrong, in red, read out as it appears. */
@Composable
fun ErrorLine(text: String, modifier: Modifier = Modifier) = Text(
    said(text),
    modifier.fillMaxWidth().padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
    color = Nadi2Theme.colors.destructive,
    style = Nadi2Theme.type.caption,
    textAlign = TextAlign.Center,
)

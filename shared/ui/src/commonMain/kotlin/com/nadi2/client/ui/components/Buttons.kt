package com.nadi2.client.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme

/** A Lucide icon from [com.nadi2.client.ui.icons.Nadi2Icons], tinted. */
@Composable
fun Nadi2Icon(icon: ImageVector, size: Dp, tint: Color, modifier: Modifier = Modifier, contentDescription: String? = null) {
    Icon(icon, contentDescription, modifier.size(size), tint = tint)
}

/** What a button means, which sets its colours. */
enum class ButtonVariant {
    /** The one main action: foreground-coloured fill. */
    PRIMARY,

    /** Everything else: a quiet translucent fill. */
    SECONDARY,

    /** Deleting or signing out: the destructive fill under white text. */
    DESTRUCTIVE,

    /** A second choice on a card: the dialog colour with a thin outline. */
    OUTLINE,

    /** Text only, for Cancel and links that act like buttons. */
    GHOST,
}

/** Button sizes: default for page actions, small inside rows, cards and banners. */
enum class ButtonSize { DEFAULT, SMALL }

/**
 * A text button, optionally with a leading icon. Touch buttons are 48 points tall with 14-point
 * corners; desktop buttons are 28 points (24 when small) with 6-point corners. [pill] rounds the ends fully,
 * [plain] sets the words in the regular weight and [ink] in another colour.
 */
@Composable
fun Nadi2Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.PRIMARY,
    size: ButtonSize = ButtonSize.DEFAULT,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    pill: Boolean = false,
    height: Dp? = null,
    plain: Boolean = false,
    ink: Color? = null,
    /** Work is under way: a turning circle takes the icon's place and it cannot be pressed. */
    busy: Boolean = false,
    /** Long words go on to more lines, where cutting them off would hide what the button does. */
    wrap: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    val dimens = Nadi2Theme.dimens
    val type = Nadi2Theme.type
    val haptics = LocalHaptics.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val active = (hovered || pressed) && enabled
    val (fill, variantInk) = when (variant) {
        ButtonVariant.PRIMARY -> (if (!enabled) colors.primaryDisabled else if (active) colors.primaryHover else colors.primary) to colors.primaryForeground
        ButtonVariant.SECONDARY -> (if (active) colors.accent else colors.secondary) to colors.foreground
        ButtonVariant.DESTRUCTIVE -> colors.destructiveFill to colors.destructiveForeground
        ButtonVariant.OUTLINE -> (if (active) colors.accent else colors.dialog) to colors.foreground
        ButtonVariant.GHOST -> (if (active) colors.accent else Color.Transparent) to colors.foreground
    }
    val textInk = ink ?: variantInk
    val animatedFill by animateColorAsState(fill, tween(Nadi2Motion.COLOR_MS))
    val small = size == ButtonSize.SMALL
    val shape = if (pill) CircleShape else RoundedCornerShape(dimens.buttonRadius)
    val textStyle = (if (small) type.controlSmall else type.control).copy(fontWeight = if (plain) FontWeight.Normal else FontWeight.Medium)
    Row(
        modifier
            .then((height ?: if (small) dimens.buttonSmallHeight else dimens.buttonHeight).let { if (wrap) Modifier.heightIn(min = it) else Modifier.height(it) })
            .clip(shape)
            .background(animatedFill)
            .then(if (variant == ButtonVariant.OUTLINE) Modifier.hairline(colors.cardOutline, shape) else Modifier)
            .hoverable(interaction, enabled)
            .clickable(interaction, indication = null, enabled = enabled && !busy, role = Role.Button) {
                haptics.perform(HapticMoment.IMPACT)
                onClick()
            }
            .padding(horizontal = if (small) dimens.buttonSmallPadding else dimens.buttonPadding, vertical = if (wrap) 4.dp else 0.dp)
            .alpha(if (enabled || variant == ButtonVariant.PRIMARY) 1f else 0.5f),
        horizontalArrangement = Arrangement.spacedBy(com.nadi2.client.ui.theme.Nadi2Spacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val iconSize = if (small) dimens.buttonIcon - (if (Nadi2Theme.isDesktop) 1.dp else 3.dp) else dimens.buttonIcon
        if (busy) BusyIcon(iconSize, textInk) else if (icon != null) Nadi2Icon(icon, iconSize, textInk)
        Text(text, color = textInk, style = textStyle, textAlign = if (wrap) TextAlign.Center else null, maxLines = if (wrap) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * An icon-only button: round on touch (44 points), and on desktop a 28-point square with
 * control corners when [square] is set, as in toolbars.
 */
@Composable
fun Nadi2IconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Nadi2Theme.colors.foreground,
    iconSize: Dp = Nadi2Theme.dimens.icon,
    size: Dp = Nadi2Theme.dimens.iconButton,
    square: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = if (square) RoundedCornerShape(Nadi2Theme.dimens.controlRadius) else CircleShape
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(if ((hovered || pressed) && enabled) colors.accent else Color.Transparent)
            .hoverable(interaction, enabled)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) { Nadi2Icon(icon, iconSize, tint, contentDescription = contentDescription) }
}

/**
 * The round send or stop button of the composer: foreground fill, page-coloured glyph. It fades
 * to 35% while there is nothing to send. A [quiet] one has a grey fill, as Stop does beside Send.
 */
@Composable
fun SendButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = Nadi2Theme.dimens.buttonIcon,
    filledIcon: Boolean = false,
    quiet: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    val ink = if (quiet) colors.foreground else colors.primaryForeground
    Box(
        modifier
            .size(com.nadi2.client.ui.theme.Nadi2Layout.controlHeight)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .background(if (quiet) colors.accent else colors.primary)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (filledIcon) {
            // The stop glyph is a filled rounded square, which a stroked icon cannot draw.
            Box(
                Modifier
                    .size(iconSize * 0.62f)
                    .clip(RoundedCornerShape(iconSize * 0.12f))
                    .background(ink)
                    .semantics { this.contentDescription = contentDescription },
            )
        } else {
            Nadi2Icon(icon, iconSize, ink, contentDescription = contentDescription)
        }
    }
}

/** A turning circle, for work that takes a moment. */
@Composable
fun BusyIcon(size: Dp, tint: Color) {
    val turn by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)))
    Nadi2Icon(Nadi2Icons.LoaderCircle, size, tint, Modifier.graphicsLayer { rotationZ = turn })
}

/** A thin outline, for cards and fields that sit on the page. */
fun Modifier.hairline(color: Color, shape: androidx.compose.ui.graphics.Shape, width: Dp = com.nadi2.client.ui.theme.Nadi2Layout.hairline): Modifier =
    border(width, color, shape)

/** Keeps a control at least as large as a fingertip on touch screens. */
@Composable
fun Modifier.minTouchTarget(): Modifier =
    if (Nadi2Theme.isDesktop) this else defaultMinSize(com.nadi2.client.ui.theme.Nadi2Layout.touchTarget, com.nadi2.client.ui.theme.Nadi2Layout.touchTarget)

/** A surface floating over the page: its own fill, a hairline and a soft shadow. */
@Composable
fun Modifier.glass(shape: Shape): Modifier {
    val colors = Nadi2Theme.colors
    val shade = Color.Black.copy(alpha = if (colors.isDark) 0.45f else 0.10f)
    return dropShadow(shape, Shadow(radius = 10.dp, color = shade, offset = DpOffset(0.dp, 2.dp)))
        .clip(shape)
        .background(colors.glassFill)
        .hairline(colors.glassStroke, shape)
}

/** How strong a [GlassButton]'s icon is while it is pressed. */
internal const val GLASS_PRESSED_ALPHA = 0.6f

/** A round button floating over the phone's page, such as the menu button over the chat list. */
@Composable
fun GlassButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 44.dp, iconSize: Dp = 22.dp) =
    GlassButton(onClick, modifier, size) { Nadi2Icon(icon, iconSize, Nadi2Theme.colors.foreground, contentDescription = contentDescription) }

/** A [GlassButton] with its own content, which names it for a screen reader. */
@Composable
fun GlassButton(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 44.dp, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier.size(size).glass(CircleShape).clickable(interaction, indication = null, role = Role.Button, onClick = onClick).alpha(if (pressed) GLASS_PRESSED_ALPHA else 1f),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** One of a row of filters above a list; the [chosen] one is filled. */
@Composable
internal fun FilterPill(label: String, chosen: Boolean, onClick: () -> Unit) =
    Nadi2Button(label, onClick, Modifier.semantics { selected = chosen }, variant = if (chosen) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY, size = ButtonSize.SMALL, pill = true)

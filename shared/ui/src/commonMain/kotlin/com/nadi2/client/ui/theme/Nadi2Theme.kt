package com.nadi2.client.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/** The palette of the current theme. */
val LocalNadi2Colors = staticCompositionLocalOf { LightColors }

/** The text styles of the current theme. */
val LocalNadi2TextStyles = staticCompositionLocalOf { Nadi2Type.Touch.toTextStyles(androidx.compose.ui.text.font.FontFamily.Default) }

/** The control sizes of the current theme. */
val LocalNadi2Dimens = staticCompositionLocalOf { Nadi2DimensSets.Touch }

/** The form factor of the current theme. */
val LocalNadi2FormFactor = staticCompositionLocalOf { Nadi2FormFactor.TOUCH }

/** Shortcuts for the current theme inside a composable. */
object Nadi2Theme {
    val colors: Nadi2Colors
        @Composable get() = LocalNadi2Colors.current

    val type: Nadi2TextStyles
        @Composable get() = LocalNadi2TextStyles.current

    val dimens: Nadi2Dimens
        @Composable get() = LocalNadi2Dimens.current

    val formFactor: Nadi2FormFactor
        @Composable get() = LocalNadi2FormFactor.current

    /** True on a computer: pointer-sized controls and the desktop type scale. */
    val isDesktop: Boolean
        @Composable get() = LocalNadi2FormFactor.current == Nadi2FormFactor.DESKTOP
}

/**
 * The few shadows the design allows. Surfaces are separated by colour and a hairline, so only
 * floating menus and a selected segment cast one.
 */
object Nadi2Elevation {
    /** Menus and popovers: one soft shadow, darker in dark mode. */
    fun menu(dark: Boolean) = Shadow(radius = 24.dp, color = Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = if (dark) 0.45f else 0.14f)

    /** The selected segment of a segmented control, light mode only. */
    val segment = Shadow(radius = 2.dp, color = Color.Black, offset = DpOffset(0.dp, 1.dp), alpha = 0.08f)

    /** The phone's chat screen while it is moved aside and the menu shows behind it: wide and soft, the same on every side. */
    fun movedScreen(dark: Boolean): List<Shadow> =
        if (dark) {
            listOf(Shadow(radius = 48.dp, color = Color.Black, alpha = 0.7f))
        } else {
            listOf(Shadow(radius = 48.dp, color = Color.Black, alpha = 0.16f), Shadow(radius = 8.dp, color = Color.Black, alpha = 0.04f))
        }

    /** The line around that screen in dark mode, where a shadow hardly shows. */
    val movedScreenEdge: Color = tokenColor("#FCFCFC1F")
}

/** Casts a menu's shadow under a shape. */
@Composable
fun Modifier.menuShadow(shape: Shape): Modifier = dropShadow(shape, Nadi2Elevation.menu(Nadi2Theme.colors.isDark))

/** Material roles mapped onto the token palette, so stock Material components match. */
fun Nadi2Colors.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = primaryForeground,
        primaryContainer = secondary,
        onPrimaryContainer = secondaryForeground,
        inversePrimary = primaryForeground,
        secondary = secondary,
        onSecondary = secondaryForeground,
        secondaryContainer = accent,
        onSecondaryContainer = accentForeground,
        tertiary = Nadi2Brand.accent,
        onTertiary = Nadi2Brand.ink,
        background = background,
        onBackground = foreground,
        surface = background,
        onSurface = foreground,
        surfaceVariant = muted,
        onSurfaceVariant = mutedForeground,
        surfaceTint = Color.Transparent,
        inverseSurface = primary,
        inverseOnSurface = primaryForeground,
        surfaceBright = dialog,
        surfaceDim = background,
        surfaceContainer = popover,
        surfaceContainerHigh = dialog,
        surfaceContainerHighest = dialog,
        surfaceContainerLow = dialog,
        surfaceContainerLowest = background,
        error = destructive,
        onError = destructiveForeground,
        errorContainer = destructiveFill,
        onErrorContainer = destructiveForeground,
        outline = input,
        outlineVariant = border,
        scrim = overlay,
    )
}

/** Material type roles mapped onto the token type scale. */
fun Nadi2TextStyles.toTypography(): Typography = Typography().let { t ->
    t.copy(
        displayLarge = largeTitle,
        displayMedium = largeTitle,
        displaySmall = largeTitle,
        headlineLarge = largeTitle,
        headlineMedium = title,
        headlineSmall = headline,
        titleLarge = title,
        titleMedium = headline,
        titleSmall = cardTitle,
        bodyLarge = body,
        bodyMedium = secondary,
        bodySmall = caption,
        labelLarge = secondary.copy(fontWeight = FontWeight.Medium),
        labelMedium = caption,
        labelSmall = footnote,
    )
}

/** Material shapes mapped onto the token radii. */
val Nadi2Shapes = Shapes(
    extraSmall = RoundedCornerShape(Nadi2Radius.mark),
    small = RoundedCornerShape(Nadi2Radius.control),
    medium = RoundedCornerShape(Nadi2Radius.card),
    large = RoundedCornerShape(Nadi2Radius.dialog),
    extraLarge = RoundedCornerShape(Nadi2Radius.sheet),
)

/**
 * Light and dark themes from the design tokens; follows the system setting by default. The
 * [formFactor] picks the type scale and control sizes; it defaults to the platform's own. Nothing
 * decorative moves while [reduceMotion] is set, by default as the system says.
 */
@Composable
fun Nadi2Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    formFactor: Nadi2FormFactor = platformFormFactor,
    reduceMotion: Boolean = systemReducesMotion(),
    content: @Composable () -> Unit,
) {
    val colors = nadi2Colors(darkTheme, formFactor)
    val family = interFontFamily()
    val styles = remember(family, formFactor) { Nadi2Type.scale(formFactor).toTextStyles(family) }
    CompositionLocalProvider(
        LocalNadi2Colors provides colors,
        LocalNadi2TextStyles provides styles,
        LocalNadi2Dimens provides Nadi2DimensSets.of(formFactor),
        LocalNadi2FormFactor provides formFactor,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(colorScheme = colors.toColorScheme(), typography = styles.toTypography(), shapes = Nadi2Shapes) {
            CompositionLocalProvider(
                LocalContentColor provides colors.foreground,
                LocalTextStyle provides styles.body,
                LocalTextSelectionColors provides TextSelectionColors(handleColor = colors.link, backgroundColor = colors.link.copy(alpha = 0.35f)),
                content = content,
            )
        }
    }
}

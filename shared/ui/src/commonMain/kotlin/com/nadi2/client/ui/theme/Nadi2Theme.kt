package com.nadi2.client.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

/** The palette of the current theme. */
val LocalNadi2Colors = staticCompositionLocalOf { LightColors }

/** Shortcut for the current palette inside a composable. */
object Nadi2Theme {
    val colors: Nadi2Colors
        @Composable get() = LocalNadi2Colors.current
}

/** A Compose text style from a token style, in the given colour slot's hands. */
fun Nadi2TextStyle.toTextStyle(): TextStyle = TextStyle(
    fontSize = sizeSp,
    lineHeight = lineHeightSp,
    fontWeight = FontWeight(fontWeight),
)

/** Material roles mapped onto the token palette, so stock Material components match. */
fun Nadi2Colors.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = primaryForeground,
        primaryContainer = secondary,
        onPrimaryContainer = secondaryForeground,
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
        surfaceContainer = card,
        surfaceContainerHigh = dialog,
        surfaceContainerHighest = dialog,
        surfaceContainerLow = sidebar,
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
val Nadi2Typography: Typography = Typography().let { t ->
    t.copy(
        titleLarge = Nadi2Type.title.toTextStyle(),
        titleMedium = Nadi2Type.headline.toTextStyle(),
        titleSmall = Nadi2Type.cardTitle.toTextStyle(),
        bodyLarge = Nadi2Type.body.toTextStyle(),
        bodyMedium = Nadi2Type.secondary.toTextStyle(),
        bodySmall = Nadi2Type.caption.toTextStyle(),
        labelLarge = Nadi2Type.secondary.toTextStyle().copy(fontWeight = FontWeight.Medium),
        labelMedium = Nadi2Type.caption.toTextStyle(),
        labelSmall = Nadi2Type.footnote.toTextStyle(),
    )
}

/** Light and dark themes from the design tokens; follows the system setting by default. */
@Composable
fun Nadi2Theme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkColors else LightColors
    CompositionLocalProvider(LocalNadi2Colors provides colors) {
        MaterialTheme(colorScheme = colors.toColorScheme(), typography = Nadi2Typography, content = content)
    }
}

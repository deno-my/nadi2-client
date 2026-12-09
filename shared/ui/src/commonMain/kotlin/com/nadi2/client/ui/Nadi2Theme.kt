package com.nadi2.client.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Strict black and white palette. Every role maps to black or white. */
val Nadi2ColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color.White,
    onPrimaryContainer = Color.Black,
    secondary = Color.White,
    onSecondary = Color.Black,
    secondaryContainer = Color.White,
    onSecondaryContainer = Color.Black,
    tertiary = Color.White,
    onTertiary = Color.Black,
    tertiaryContainer = Color.White,
    onTertiaryContainer = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color.Black,
    onSurfaceVariant = Color.White,
    surfaceTint = Color.White,
    inverseSurface = Color.White,
    inverseOnSurface = Color.Black,
    inversePrimary = Color.Black,
    error = Color.White,
    onError = Color.Black,
    errorContainer = Color.White,
    onErrorContainer = Color.Black,
    outline = Color.White,
    outlineVariant = Color.White,
    scrim = Color.Black,
)

@Composable
fun Nadi2Theme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Nadi2ColorScheme, content = content)
}

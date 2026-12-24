package com.nadi2.client.ui.apps

import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density

/** Compose reads no SVG on Android, so the app's first letter shows. */
internal actual fun svgPainter(bytes: ByteArray, density: Density): Painter? = null

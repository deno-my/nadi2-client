package com.nadi2.client.ui.apps

import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density

/** Null: neither Android nor Compose resources can draw an SVG file at run time there. */
internal actual fun decodeSvg(bytes: ByteArray, density: Density): Painter? = null

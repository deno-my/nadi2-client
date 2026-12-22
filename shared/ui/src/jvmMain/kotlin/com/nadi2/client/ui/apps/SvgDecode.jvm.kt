package com.nadi2.client.ui.apps

import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density
import org.jetbrains.compose.resources.decodeToSvgPainter

/** Drawn by Skia. */
internal actual fun decodeSvg(bytes: ByteArray, density: Density): Painter? = bytes.decodeToSvgPainter(density)

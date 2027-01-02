package com.nadi2.client.ui.files

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import org.jetbrains.compose.resources.decodeToImageBitmap

/** Left to the system here, which frees the pixels with the picture. */
internal actual fun freePixels(image: ImageBitmap) = Unit

internal actual fun freeCanvas(canvas: Canvas) = Unit

private val lock = Any()

internal actual fun <T> oneAtATime(work: () -> T): T = synchronized(lock, work)

internal actual fun decodedPicture(bytes: ByteArray): ImageBitmap = bytes.decodeToImageBitmap()

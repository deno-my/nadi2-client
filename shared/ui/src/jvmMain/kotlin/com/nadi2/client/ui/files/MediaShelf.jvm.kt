package com.nadi2.client.ui.files

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.nativeCanvas
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use

internal actual fun freePixels(image: ImageBitmap) {
    val bitmap = image.asSkiaBitmap()
    if (!bitmap.isClosed) bitmap.close()
}

internal actual fun freeCanvas(canvas: Canvas) {
    val skia = canvas.nativeCanvas
    if (!skia.isClosed) skia.close()
}

private val lock = Any()

internal actual fun <T> oneAtATime(work: () -> T): T = synchronized(lock, work)

internal actual fun decodedPicture(bytes: ByteArray): ImageBitmap = Image.makeFromEncoded(bytes).use { image ->
    val bitmap = Bitmap()
    bitmap.allocPixels(ImageInfo.makeN32(image.width, image.height, if (image.isOpaque) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL))
    // Not drawn, as Skia then keeps the whole decoded picture a second time for another drawing.
    check(image.readPixels(null, bitmap, 0, 0, false)) { "The picture could not be read." }
    bitmap.setImmutable().asComposeImageBitmap()
}

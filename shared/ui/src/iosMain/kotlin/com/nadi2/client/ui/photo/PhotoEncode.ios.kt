package com.nadi2.client.ui.photo

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/** Skia's WebP keeps the transparent corners; PNG when this Skia build has no WebP encoder. */
internal actual fun encodeAvatarImage(image: ImageBitmap, quality: Int): EncodedImage? {
    val skia = Image.makeFromBitmap(image.asSkiaBitmap())
    skia.encodeToData(EncodedImageFormat.WEBP, quality)?.let { return EncodedImage(it.bytes, "image/webp") }
    return skia.encodeToData(EncodedImageFormat.PNG)?.let { EncodedImage(it.bytes, "image/png") }
}

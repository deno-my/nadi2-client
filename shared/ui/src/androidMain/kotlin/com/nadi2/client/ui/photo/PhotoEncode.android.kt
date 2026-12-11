package com.nadi2.client.ui.photo

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream

internal actual fun encodeAvatarImage(image: ImageBitmap, quality: Int): EncodedImage? {
    val out = ByteArrayOutputStream()
    if (!image.asAndroidBitmap().compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)) return null
    return EncodedImage(out.toByteArray(), "image/webp")
}

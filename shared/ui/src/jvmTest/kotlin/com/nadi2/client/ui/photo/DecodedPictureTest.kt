package com.nadi2.client.ui.photo

import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.ui.files.decodedPicture
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** The app's own reading of a picture, which leaves nothing in memory, gives the very pixels Compose's gives. */
class DecodedPictureTest {
    private fun encoded(format: EncodedImageFormat, alpha: ColorAlphaType, space: ColorSpace): ByteArray {
        val bitmap = Bitmap().apply { allocPixels(ImageInfo(60, 40, ColorType.N32, alpha, space)) }
        for (x in 0 until 60 step 4) for (y in 0 until 40 step 4) {
            bitmap.erase(Color.makeARGB(if (alpha == ColorAlphaType.OPAQUE) 255 else x * 4, 255 - x * 4, y * 6, 90), org.jetbrains.skia.IRect.makeXYWH(x, y, 4, 4))
        }
        return Image.makeFromBitmap(bitmap.setImmutable()).encodeToData(format, 90)!!.bytes
    }

    private fun ImageBitmap.pixels() = IntArray(width * height).also { readPixels(it) }

    @Test
    fun itsPixelsAreTheSame() {
        for (format in listOf(EncodedImageFormat.PNG, EncodedImageFormat.JPEG, EncodedImageFormat.WEBP)) {
            for (alpha in listOf(ColorAlphaType.OPAQUE, ColorAlphaType.PREMUL)) for (space in listOf(ColorSpace.sRGB, ColorSpace.displayP3)) {
                val bytes = encoded(format, alpha, space)
                val (own, compose) = decodedPicture(bytes) to bytes.decodeToImageBitmap()
                val what = "$format $alpha ${space === ColorSpace.sRGB}"
                assertEquals(compose.width to compose.height, own.width to own.height, what)
                assertContentEquals(compose.pixels(), own.pixels(), what)
                assertEquals(compose.config, own.config, what)
            }
        }
    }

    @Test
    fun bytesThatAreNoPictureFailAsBefore() {
        assertFails { decodedPicture("hello".encodeToByteArray()) }
    }
}

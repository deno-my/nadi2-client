package com.nadi2.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asSkiaBitmap
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BOT_PHOTO_MAX_LENGTH
import com.nadi2.client.ui.photo.BotPhotos
import com.nadi2.client.ui.photo.CROP_MAX_ZOOM
import com.nadi2.client.ui.photo.EncodedImage
import com.nadi2.client.ui.photo.PhotoCrop
import com.nadi2.client.ui.photo.avatarDataUrl
import com.nadi2.client.ui.photo.decodePhoto
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoCropTest {
    @Test
    fun atFirstTheCircleTakesTheMiddleSquareOfTheShortSide() {
        val rect = PhotoCrop().sourceRect(width = 400, height = 200, circle = 100f)
        assertEquals(Rect(100f, 0f, 300f, 200f), rect)
    }

    @Test
    fun zoomingInTakesASmallerSquare() {
        val rect = PhotoCrop(zoom = 2f).sourceRect(400, 200, 100f)
        assertEquals(100f, rect.width)
        assertEquals(Offset(200f, 100f), rect.center)
    }

    @Test
    fun thePhotoAlwaysCoversTheCircle() {
        // Dragged far to the left and down: stops where the photo's edges meet the circle.
        val crop = PhotoCrop(zoom = 1f, offset = Offset(-10_000f, 10_000f)).clamped(400, 200, 100f)
        assertEquals(Offset(-50f, 0f), crop.offset)
        val rect = crop.sourceRect(400, 200, 100f)
        assertEquals(400f, rect.right)
        assertEquals(0f, rect.top)
    }

    @Test
    fun zoomStaysInRange() {
        assertEquals(1f, PhotoCrop(zoom = 0.2f).clamped(10, 10, 10f).zoom)
        assertEquals(CROP_MAX_ZOOM, PhotoCrop(zoom = 99f).clamped(10, 10, 10f).zoom)
    }
}

class AvatarDataUrlTest {
    private val photo: ImageBitmap by lazy { noise(600, 400) }

    @Test
    fun aPhotoIsSavedAsASmallWebpCircle() = graphics {
        val url = assertNotNull(avatarDataUrl(photo, Rect(100f, 0f, 500f, 400f)))
        assertTrue(url.startsWith("data:image/webp;base64,"), url.take(40))
        assertTrue(url.length <= BOT_PHOTO_MAX_LENGTH)
        val decoded = assertNotNull(decodePhoto(Base64.decode(url.substringAfter(","))))
        assertEquals(256, decoded.width)
        assertEquals(256, decoded.height)
    }

    @Test
    fun itShrinksUntilItFitsTheServersLimit() = graphics {
        val sizes = mutableListOf<Pair<Int, Int>>()
        // A fake encoder whose output only fits at the smallest size and the lowest quality.
        val url = avatarDataUrl(photo, Rect(0f, 0f, 400f, 400f), maxLength = 1_000) { image, quality ->
            sizes += image.width to quality
            EncodedImage(ByteArray(if (image.width == 128 && quality == 60) 100 else 5_000), "image/webp")
        }
        assertNotNull(url)
        assertEquals(256 to 90, sizes.first())
        assertEquals(128 to 60, sizes.last())
    }

    @Test
    fun aPhotoThatNeverFitsGivesNothing() = graphics {
        assertNull(avatarDataUrl(photo, Rect(0f, 0f, 400f, 400f), maxLength = 10))
    }
}

class BotPhotosTest {
    @Test
    fun aServerPhotoIsReadOnceAndKept() = graphics { runBlocking {
        var reads = 0
        val png = pngBytes()
        val photos = BotPhotos { reads++; Nadi2Result.Success(png) }
        val path = "/api/v1/bot-avatars/s1/b1/0123456789abcdef0123456789abcdef"
        assertNull(photos.cached(path))
        assertNotNull(photos.image(path))
        assertNotNull(photos.image(path))
        assertNotNull(photos.cached(path))
        assertEquals(1, reads)
    } }

    @Test
    fun aDataUrlIsDecodedWithoutTheServer() = graphics { runBlocking {
        val photos = BotPhotos { error("no read expected") }
        val url = "data:image/png;base64," + Base64.encode(pngBytes())
        assertNotNull(photos.image(url))
    } }

    @Test
    fun aColourIsNotAPhoto() = runTest {
        val photos = BotPhotos { error("no read expected") }
        assertNull(photos.image("#3EC5A8"))
    }

    private fun pngBytes(): ByteArray {
        val image = org.jetbrains.skia.Image.makeFromBitmap(noise(8, 8).asSkiaBitmap())
        return image.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
    }
}

/** A picture of random dots, which compresses badly, like a real photo. */
private fun noise(width: Int, height: Int): ImageBitmap {
    val image = ImageBitmap(width, height)
    val canvas = Canvas(image)
    val paint = Paint()
    val random = Random(7)
    for (y in 0 until height step 4) for (x in 0 until width step 4) {
        paint.color = Color(random.nextInt() or 0xFF000000.toInt())
        canvas.drawRect(x.toFloat(), y.toFloat(), x + 4f, y + 4f, paint)
    }
    return image
}

/** Runs [block] where Compose graphics work, as they do in the app. */
@OptIn(ExperimentalTestApi::class)
private fun graphics(block: () -> Unit) = runComposeUiTest { block() }

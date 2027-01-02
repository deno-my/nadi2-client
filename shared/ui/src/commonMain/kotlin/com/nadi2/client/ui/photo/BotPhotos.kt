package com.nadi2.client.ui.photo

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BOT_PHOTO_MAX_LENGTH
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.ui.files.decodedPicture
import com.nadi2.client.ui.files.freeCanvas
import com.nadi2.client.ui.files.made
import com.nadi2.client.ui.files.pixelBytes
import com.nadi2.client.ui.files.shrunk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** An image as encoded bytes and their type, such as `image/webp`. */
class EncodedImage(val bytes: ByteArray, val mimeType: String)

/**
 * Encodes [image] for a bot photo, keeping its transparent corners: WebP at [quality] (0 to 100)
 * where the platform can, PNG otherwise. Null when the platform cannot encode at all.
 */
internal expect fun encodeAvatarImage(image: ImageBitmap, quality: Int): EncodedImage?

/**
 * Reads picked bytes as a picture, or null when they are not one this platform can open.
 *
 * On the Mac and iPhone (Skia) a photo is turned upright by its EXIF orientation as it is read, so
 * callers must not turn it again (RotatedPhotoChecks). Android's decoder does not do this.
 */
fun decodePhoto(bytes: ByteArray): ImageBitmap? = try {
    decodedPicture(bytes)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/** How far the crop view can zoom in, from a photo that just covers the circle. */
const val CROP_MAX_ZOOM: Float = 4f

/** The circle's width as a part of the crop view's square. */
const val CROP_CIRCLE_FRACTION: Float = 0.84f

/** The sides, in pixels, a bot photo is saved at, largest first: a photo shrinks until it fits. */
internal val AVATAR_SIZES: List<Int> = listOf(256, 192, 128)

/** The WebP qualities tried at each size, best first. */
internal val AVATAR_QUALITIES: List<Int> = listOf(90, 80, 70, 60)

/**
 * The crop of a photo: [zoom] from 1 (the photo just covers the circle) to [CROP_MAX_ZOOM], and
 * how far its centre is moved from the circle's centre, in view pixels.
 */
data class PhotoCrop(val zoom: Float = 1f, val offset: Offset = Offset.Zero) {
    /** View pixels per photo pixel, for a circle [circle] view pixels wide. */
    fun scale(width: Int, height: Int, circle: Float): Float = circle / min(width, height) * zoom

    /** This crop with [zoom] and [offset] kept where the photo still covers the whole circle. */
    fun clamped(width: Int, height: Int, circle: Float): PhotoCrop {
        val zoom = zoom.coerceIn(1f, CROP_MAX_ZOOM)
        val scale = circle / min(width, height) * zoom
        val maxX = max(0f, (width * scale - circle) / 2)
        val maxY = max(0f, (height * scale - circle) / 2)
        return PhotoCrop(zoom, Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY)))
    }

    /** The square of the photo, in photo pixels, that shows inside the circle. */
    fun sourceRect(width: Int, height: Int, circle: Float): Rect {
        val crop = clamped(width, height, circle)
        val scale = crop.scale(width, height, circle)
        val side = circle / scale
        val centerX = width / 2f - crop.offset.x / scale
        val centerY = height / 2f - crop.offset.y / scale
        return Rect(centerX - side / 2, centerY - side / 2, centerX + side / 2, centerY + side / 2)
    }
}

/** The [source] square of [image] drawn into a [size]-pixel circle, transparent outside it. */
fun renderCircle(image: ImageBitmap, source: Rect, size: Int): ImageBitmap {
    val out = ImageBitmap(size, size)
    val canvas = Canvas(out)
    canvas.clipPath(Path().apply { addOval(Rect(0f, 0f, size.toFloat(), size.toFloat())) })
    val left = source.left.roundToInt().coerceIn(0, image.width - 1)
    val top = source.top.roundToInt().coerceIn(0, image.height - 1)
    val side = source.width.roundToInt().coerceAtLeast(1)
    canvas.drawImageRect(
        image,
        srcOffset = IntOffset(left, top),
        srcSize = IntSize(min(side, image.width - left), min(side, image.height - top)),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(size, size),
        paint = Paint().apply {
            isAntiAlias = true
            filterQuality = FilterQuality.High
        },
    )
    freeCanvas(canvas)
    return out
}

/**
 * The cropped photo as a `data:` URL the server takes for a bot (at most [BOT_PHOTO_MAX_LENGTH]
 * characters). It is drawn as a circle at 256 pixels, then made smaller or lower in quality until it
 * fits, as the web app saves photos. Null when even the smallest does not fit or cannot be encoded.
 */
fun avatarDataUrl(
    image: ImageBitmap,
    source: Rect,
    maxLength: Int = BOT_PHOTO_MAX_LENGTH,
    encode: (ImageBitmap, Int) -> EncodedImage? = ::encodeAvatarImage,
): String? {
    for (size in AVATAR_SIZES) {
        val circle = renderCircle(image, source, size)
        for (quality in AVATAR_QUALITIES) {
            val encoded = encode(circle, quality) ?: return null
            val url = "data:${encoded.mimeType};base64," + Base64.encode(encoded.bytes)
            if (url.length <= maxLength) return url
            // Only WebP gets smaller at a lower quality.
            if (encoded.mimeType != "image/webp") break
        }
    }
    return null
}

/**
 * Bot photos for display, kept in memory by value: a `data:` URL is decoded here, a server path is
 * read with the session's token through [load]. A photo that fails to load is tried again next time.
 */
@Stable
class BotPhotos(private val load: suspend (String) -> Nadi2Result<ByteArray>) {
    private val images = LinkedHashMap<String, ImageBitmap>()
    private val lock = Mutex()

    /** The photo if it is already loaded, so a list draws it at once. */
    fun cached(value: String): ImageBitmap? = images[value]

    /** The photo [value] names (a `data:` URL or the server's photo path); null for a colour or a failed read. */
    suspend fun image(value: String): ImageBitmap? {
        if (!isBotPhoto(value)) return null
        images[value]?.let { return it }
        return lock.withLock {
            images[value] ?: read(value)?.also { image ->
                images[value] = image
                // Keep the most recent photos; a space rarely has more bots than this. Lists draw them all the time.
                while (images.size > 1 && images.values.sumOf { it.pixelBytes } > MAX_BYTES) images.remove(images.keys.first())
            }
        }
    }

    private suspend fun read(value: String): ImageBitmap? {
        val bytes = if (value.startsWith("data:")) {
            runCatching { Base64.decode(value.substringAfter("base64,", "")) }.getOrNull()
        } else {
            (load(value) as? Nadi2Result.Success)?.value
        }
        return bytes?.let { made { decodePhoto(it)?.let { photo -> shrunk(photo, PHOTO_EDGE) } } }
    }

    private companion object {
        const val MAX_BYTES = 32_000_000L

        /** Longest edge of a photo in memory: sharp at 3x where a bot's photo is largest. */
        const val PHOTO_EDGE = 512
    }
}

/** The bot photos of the signed-in session; null in previews, which then draw the bodies. */
val LocalBotPhotos = staticCompositionLocalOf<BotPhotos?> { null }

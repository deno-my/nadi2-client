package com.nadi2.client.ui.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.nadi2.client.ui.LocalChatChoices
import com.nadi2.client.ui.files.made
import com.nadi2.client.ui.files.pixelBytes
import com.nadi2.client.ui.files.shrunk
import com.nadi2.client.ui.photo.decodePhoto
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pictures from the web that cards show, such as products', kept in memory once loaded. Only
 * https addresses are fetched, and a picture over 5 MB is left out.
 */
class RemoteImages(private val fetch: suspend (String) -> ByteArray?) {
    private val cache = LinkedHashMap<String, ImageBitmap?>()
    private val lock = Mutex()
    private val asked = mutableStateMapOf<String, Unit>()

    /** Lets [url] load though pictures wait to be asked for; it stays so until the app closes. */
    fun ask(url: String) {
        asked[url] = Unit
    }

    fun isAsked(url: String): Boolean = url in asked

    suspend fun image(url: String): ImageBitmap? {
        if (!url.startsWith("https://")) return null
        lock.withLock { if (url in cache) return cache[url] }
        val image = runCatching { fetch(url) }.getOrNull()?.takeIf { it.size <= MAX_BYTES }?.let { made { decodePhoto(it)?.let { picture -> shrunk(picture, LONGEST_EDGE) } } }
        lock.withLock {
            cache[url] = image
            while (cache.size > 1 && (cache.size > MAX_IMAGES || cache.values.sumOf { it?.pixelBytes ?: 0 } > KEPT_BYTES)) cache.remove(cache.keys.first())
        }
        return image
    }

    companion object {
        private const val MAX_BYTES = 5 * 1024 * 1024
        private const val MAX_IMAGES = 60

        /** What decoded pictures may take, and the longest edge of one: sharp at 3x for a card. */
        private const val KEPT_BYTES = 32_000_000L
        private const val LONGEST_EDGE = 1280

        /** Fetches with the platform's own HTTP client, sending no account or cookie. */
        val web: RemoteImages by lazy {
            val client = HttpClient()
            RemoteImages { url -> client.get(url).takeIf { it.status.isSuccess() }?.readRawBytes() }
        }
    }
}

/** Where cards get pictures from the web; null shows their grey place instead, as tests do. */
val LocalRemoteImages = staticCompositionLocalOf<RemoteImages?> { RemoteImages.web }

/** Whether [url] waits for the person to ask for it: a bot wrote the address, and loading it tells its host. */
@Composable
internal fun isHeld(url: String): Boolean =
    url.startsWith("https://") && !LocalChatChoices.current.webImages && LocalRemoteImages.current?.isAsked(url) == false

/** A picture from [url], cropped to fill; a grey box until it loads or if it cannot. */
@Composable
fun RemoteImage(url: String?, modifier: Modifier) {
    val images = LocalRemoteImages.current
    val held = url != null && isHeld(url)
    val image by produceState<ImageBitmap?>(null, url, images, held) { value = url?.takeIf { !held }?.let { images?.image(it) } }
    Box(modifier.background(Nadi2Theme.colors.muted)) {
        image?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}

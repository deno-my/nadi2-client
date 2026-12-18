package com.nadi2.client.ui.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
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

    suspend fun image(url: String): ImageBitmap? {
        if (!url.startsWith("https://")) return null
        lock.withLock { if (url in cache) return cache[url] }
        val image = runCatching { fetch(url) }.getOrNull()?.takeIf { it.size <= MAX_BYTES }?.let(::decodePhoto)
        lock.withLock {
            cache[url] = image
            while (cache.size > MAX_IMAGES) cache.remove(cache.keys.first())
        }
        return image
    }

    companion object {
        private const val MAX_BYTES = 5 * 1024 * 1024
        private const val MAX_IMAGES = 60

        /** Fetches with the platform's own HTTP client, sending no account or cookie. */
        val web: RemoteImages by lazy {
            val client = HttpClient()
            RemoteImages { url -> client.get(url).takeIf { it.status.isSuccess() }?.readRawBytes() }
        }
    }
}

/** Where cards get pictures from the web; null shows their grey place instead, as tests do. */
val LocalRemoteImages = staticCompositionLocalOf<RemoteImages?> { RemoteImages.web }

/** A picture from [url], cropped to fill; a grey box until it loads or if it cannot. */
@Composable
fun RemoteImage(url: String?, modifier: Modifier) {
    val images = LocalRemoteImages.current
    val image by produceState<ImageBitmap?>(null, url, images) { value = url?.let { images?.image(it) } }
    Box(modifier.background(Nadi2Theme.colors.muted)) {
        image?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}

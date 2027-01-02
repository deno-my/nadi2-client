package com.nadi2.client.ui.files

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import com.nadi2.client.data.thread.FileSource
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.ComposerFilesState
import com.nadi2.client.ui.photo.decodePhoto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where the viewer has its pictures from, each by its id and held for the caller. The cached ones are there at once. */
internal interface ViewerPictures {
    fun cachedImage(id: String): Held<ImageBitmap>?

    suspend fun image(id: String): Held<ImageBitmap>?

    /** The picture's own pixels, where [image] is a smaller copy of it; null when that is not known. */
    fun ownSize(id: String): IntSize? = null

    fun cachedThumbnail(id: String): Held<ImageBitmap>?

    suspend fun thumbnail(id: String): Held<ImageBitmap>?
}

/** The pictures of a chat's messages or of the Space's Artifacts. */
internal class SentPictures(private val files: ChatFiles, private val source: FileSource?) : ViewerPictures {
    override fun cachedImage(id: String) = files.cachedImage(id)

    override suspend fun image(id: String) = files.image(id, source)

    override fun ownSize(id: String) = files.ownSize(id)

    override fun cachedThumbnail(id: String) = files.cachedThumbnail(id)

    override suspend fun thumbnail(id: String) = files.thumbnail(id, source)
}

/** The pictures waiting in a composer, read from this device as they will be sent. They are in memory only while shown. */
@Stable
class UnsentPictures(internal val files: ComposerFiles) : ViewerPictures {
    private val whole = MediaShelf<String, ImageBitmap>(spareBytes = 0, bytesOf = { it.pixelBytes }, free = ::freePixels)
    private val small = MediaShelf<String, ImageBitmap>(SPARE_SMALL_BYTES, bytesOf = { it.pixelBytes }, free = ::freePixels)
    private val decodeLock = Mutex()

    /** How many pictures are in memory whole, for tests. */
    internal val held: Int get() = whole.size

    // Kept by what is read, as marks put on a picture give it another look.
    override fun cachedImage(id: String): Held<ImageBitmap>? = whole.hold(files.shownKey(id))

    override suspend fun image(id: String): Held<ImageBitmap>? = decodeLock.withLock {
        val key = files.shownKey(id)
        whole.hold(key) ?: decoded(files.readShown(id))?.let { whole.put(key, it) }
    }

    /** The picture without the marks on it. */
    internal suspend fun original(id: String): Held<ImageBitmap>? = decodeLock.withLock { decoded(files.read(id))?.let { Held(it, ::freePixels) } }

    private suspend fun decoded(bytes: ByteArray?): ImageBitmap? = bytes?.let { made { decodePhoto(it)?.let { picture -> shrunk(picture, ChatFiles.VIEWER_EDGE) } } }

    override fun cachedThumbnail(id: String): Held<ImageBitmap>? = small.hold(files.shownKey(id))

    override suspend fun thumbnail(id: String): Held<ImageBitmap>? {
        val key = files.shownKey(id)
        small.hold(key)?.let { return it }
        // The picker made one for most pictures.
        val bytes = files.state.value.files.firstOrNull { it.id == id }?.thumbnail
        val made = bytes?.let { made { decodePhoto(it) } } ?: image(id)?.let { shown ->
            try {
                made { shrunkCopy(shown.value, STRIP_EDGE) }
            } finally {
                shown.letGo()
            }
        }
        return made?.let { small.put(key, it) }
    }

    private companion object {
        const val SPARE_SMALL_BYTES = 4_000_000L
        const val STRIP_EDGE = 160
    }
}

/** The pictures among a composer's files, in their order. */
internal fun ComposerFilesState.viewerImages(): List<ViewerImage> = files.filter { it.image }.map { ViewerImage(it.id, it.name) }

/** Opens the picture [id] of those waiting in the composer. */
internal fun ImageViewerHost.openUnsent(files: ComposerFiles, id: String) {
    val images = files.state.value.viewerImages()
    val start = images.indexOfFirst { it.artifactId == id }
    if (start >= 0) open(ViewerRequest(images, start, source = null, unsent = UnsentPictures(files)))
}

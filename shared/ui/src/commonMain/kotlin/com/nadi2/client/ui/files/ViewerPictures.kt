package com.nadi2.client.ui.files

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import com.nadi2.client.data.thread.FileSource
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.ComposerFilesState
import com.nadi2.client.ui.photo.decodePhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the viewer has its pictures from, each by its id. The cached ones are there at once. */
internal interface ViewerPictures {
    fun cachedImage(id: String): ImageBitmap?

    suspend fun image(id: String): ImageBitmap?

    /** The picture's own pixels, where [image] is a smaller copy of it; null when that is not known. */
    fun ownSize(id: String): IntSize? = null

    fun cachedThumbnail(id: String): ImageBitmap?

    suspend fun thumbnail(id: String): ImageBitmap?
}

/** The pictures of a chat's messages or of the Space's Artifacts. */
internal class SentPictures(private val files: ChatFiles, private val source: FileSource?) : ViewerPictures {
    override fun cachedImage(id: String) = files.cachedImage(id)

    override suspend fun image(id: String) = files.image(id, source)

    override fun ownSize(id: String) = files.ownSize(id)

    override fun cachedThumbnail(id: String) = files.cachedThumbnail(id)

    override suspend fun thumbnail(id: String) = files.thumbnail(id, source)
}

/**
 * The pictures waiting in a composer, read from this device as they will be sent. Only the ones
 * looked at last are kept whole.
 */
@Stable
class UnsentPictures(internal val files: ComposerFiles) : ViewerPictures {
    private val whole = Lru<String, ImageBitmap>(MAX_WHOLE)
    private val small = HashMap<String, ImageBitmap>()
    private val decodeLock = Mutex()

    /** How many pictures are held whole, for tests. */
    internal val held: Int get() = whole.size

    // Kept by what is read, as marks put on a picture give it another look.
    override fun cachedImage(id: String): ImageBitmap? = whole[files.shownKey(id)]

    override suspend fun image(id: String): ImageBitmap? = decodeLock.withLock {
        val key = files.shownKey(id)
        whole[key] ?: decoded(files.readShown(id))?.also { whole[key] = it }
    }

    /** The picture without the marks on it. */
    internal suspend fun original(id: String): ImageBitmap? = decodeLock.withLock { decoded(files.read(id)) }

    private suspend fun decoded(bytes: ByteArray?): ImageBitmap? =
        bytes?.let { withContext(Dispatchers.Default) { decodePhoto(it)?.let { picture -> shrink(picture, ChatFiles.VIEWER_EDGE) } } }

    override fun cachedThumbnail(id: String): ImageBitmap? = small[files.shownKey(id)]

    override suspend fun thumbnail(id: String): ImageBitmap? {
        val key = files.shownKey(id)
        small[key]?.let { return it }
        // The picker made one for most pictures.
        val bytes = files.state.value.files.firstOrNull { it.id == id }?.thumbnail
        val made = bytes?.let { withContext(Dispatchers.Default) { decodePhoto(it) } }
            ?: image(id)?.let { withContext(Dispatchers.Default) { shrink(it, STRIP_EDGE) } }
        return made?.also { small[key] = it }
    }

    private companion object {
        /** The one shown and those beside it, which the viewer has ready. */
        const val MAX_WHOLE = 3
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

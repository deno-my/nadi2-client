package com.nadi2.client.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.artifacts.FileWords
import com.nadi2.client.data.artifacts.TableText
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.FileCacheDisk
import com.nadi2.client.data.thread.FileSource
import com.nadi2.client.ui.photo.decodePhoto
import com.nadi2.client.ui.video.VideoPoster
import com.nadi2.client.ui.video.videoPoster
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The chat files of the signed-in session: each file read once and kept on disk by id
 * ([ChatFileCache]), and pictures decoded for the chat (small) and the viewer (whole), the most
 * recent kept in memory.
 */
@Stable
class ChatFiles(val cache: ChatFileCache) {
    private val small = Lru<String, ImageBitmap>(MAX_SMALL)
    private val whole = Lru<String, ImageBitmap>(MAX_WHOLE)
    private val posters = Lru<String, VideoPoster>(MAX_POSTERS)
    private val decodeLock = Mutex()

    /** The pixels of each picture read so far, before it was shrunk. Kept for all of them, so a row that comes back has its size at once. */
    private val sizes = mutableStateMapOf<String, IntSize>()

    /** The picture's own width and height; null until it has been read once, as the server does not say it with the message. */
    fun ownSize(artifactId: String): IntSize? = sizes[artifactId]

    /** The picture for a chat bubble, at most [THUMBNAIL_EDGE] pixels on its longest edge, if already decoded. */
    fun cachedThumbnail(artifactId: String): ImageBitmap? = small[artifactId]

    /** The picture for the viewer, if already decoded. */
    fun cachedImage(artifactId: String): ImageBitmap? = whole[artifactId]

    /** The picture for a chat bubble; null when it cannot be read or is not a picture. */
    suspend fun thumbnail(artifactId: String, source: FileSource?): ImageBitmap? {
        small[artifactId]?.let { return it }
        val image = whole[artifactId] ?: decoded(artifactId, source) ?: return null
        val thumb = withContext(Dispatchers.Default) { shrink(image, THUMBNAIL_EDGE) }
        small[artifactId] = thumb
        return thumb
    }

    /** The whole picture for the viewer, at most [VIEWER_EDGE] pixels on its longest edge. */
    suspend fun image(artifactId: String, source: FileSource?): ImageBitmap? {
        whole[artifactId]?.let { return it }
        val image = decoded(artifactId, source) ?: return null
        whole[artifactId] = image
        return image
    }

    /** A video's poster, if already read. */
    fun cachedPoster(artifactId: String): VideoPoster? = posters[artifactId]

    /** The first picture and length of the video [name]; null when it cannot be read or played here. */
    suspend fun poster(artifactId: String, name: String, mimeType: String, source: FileSource?): VideoPoster? {
        posters[artifactId]?.let { return it }
        val path = (cache.file(artifactId, source) as? Nadi2Result.Success)?.value ?: return null
        return videoPoster(path, openFileName(name, mimeType, fallback = "video"))?.also { posters[artifactId] = it }
    }

    /** Where the file is on this device, reading it first when needed. */
    suspend fun path(artifactId: String, source: FileSource?): Nadi2Result<String> = cache.file(artifactId, source)

    /** The whole file as it was sent, reading it first when needed; null when it cannot be read. */
    suspend fun bytes(artifactId: String, source: FileSource?): ByteArray? {
        val path = (cache.file(artifactId, source) as? Nadi2Result.Success)?.value ?: return null
        return withContext(Dispatchers.Default) { cache.read(path) }
    }

    /** The name to open, save or share the file stored at [path] under, see [openFileName]. */
    suspend fun openName(path: String, name: String, mimeType: String): String {
        val head = if (needsBytesToName(name, mimeType)) withContext(Dispatchers.Default) { cache.read(path, FILE_HEAD_BYTES) } else null
        return openFileName(name, mimeType, head)
    }

    /** The CSV or TSV file at [path] as a table; null when it cannot be shown as one. Only its start is read. */
    suspend fun table(path: String, tabs: Boolean): TableText? = withContext(Dispatchers.Default) { cache.read(path, TableText.MAX_BYTES)?.let { TableText.read(it, tabs) } }

    /** The text file at [path]; null when it is no text. Only its start is read when it is large. */
    suspend fun words(path: String): FileWords? = withContext(Dispatchers.Default) { cache.read(path, FileWords.READ_BYTES)?.let(FileWords::read) }

    /** Forgets every file and picture, as signing out does. */
    fun clear() {
        small.clear()
        whole.clear()
        posters.clear()
        sizes.clear()
        cache.clear()
    }

    private suspend fun decoded(artifactId: String, source: FileSource?): ImageBitmap? {
        val path = (cache.file(artifactId, source) as? Nadi2Result.Success)?.value ?: return null
        // One big decode at a time keeps memory steady when a chat opens with many pictures.
        return decodeLock.withLock {
            withContext(Dispatchers.Default) {
                cache.read(path)?.let(::decodePhoto)?.let {
                    sizes[artifactId] = IntSize(it.width, it.height)
                    shrink(it, VIEWER_EDGE)
                }
            }
        }
    }

    companion object {
        /** Longest edge of a picture in a chat bubble: sharp at 2x for the largest tile. */
        const val THUMBNAIL_EDGE: Int = 640

        /** Longest edge of a picture in the viewer. */
        const val VIEWER_EDGE: Int = 4096

        private const val MAX_SMALL = 80
        private const val MAX_WHOLE = 4
        private const val MAX_POSTERS = 24
    }
}

/** [image] drawn smaller so its longest edge is at most [edge]; the same image when it already fits. */
fun shrink(image: ImageBitmap, edge: Int): ImageBitmap {
    val longest = max(image.width, image.height)
    if (longest <= edge) return image
    val scale = edge.toFloat() / longest
    val width = (image.width * scale).roundToInt().coerceAtLeast(1)
    val height = (image.height * scale).roundToInt().coerceAtLeast(1)
    val out = ImageBitmap(width, height)
    Canvas(out).drawImageRect(
        image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(width, height),
        paint = Paint().apply {
            isAntiAlias = true
            filterQuality = FilterQuality.High
        },
    )
    return out
}

/** A small map that forgets its least recently used entry past [capacity]. */
internal class Lru<K, V>(private val capacity: Int) {
    private val map = LinkedHashMap<K, V>()

    val size: Int get() = map.size

    operator fun get(key: K): V? = map.remove(key)?.also { map[key] = it }

    operator fun set(key: K, value: V) {
        map.remove(key)
        map[key] = value
        while (map.size > capacity) map.remove(map.keys.first())
    }

    fun clear() = map.clear()
}

/** The chat files of the signed-in session; null in previews and tests, which then show file cards. */
val LocalChatFiles = staticCompositionLocalOf<ChatFiles?> { null }

/** The app's cache folder for chat files on this platform; null where there is none yet. */
expect fun platformFileCacheDisk(): FileCacheDisk?

/** How a save ended, for the line the app shows after it. */
enum class SaveOutcome { SAVED, SAVED_TO_PHOTOS, PHOTOS_DENIED, CANCELLED, FAILED }

/**
 * How a save ended, and [savedAs], the name the person chose in the save dialog when it is known.
 * It can differ from the name the app offered.
 */
data class SaveResult(val outcome: SaveOutcome, val savedAs: String? = null)

/** How saving several files ended, and how many of them were [saved]. */
data class SaveAllResult(val outcome: SaveOutcome, val saved: Int)

/** A stored file, and the name to give a copy of it. */
data class NamedFile(val path: String, val name: String)

/** What the platform does with a stored file: open it in its own app, save a copy, share it. */
@Stable
interface FileActions {
    /** Whether [share] opens the platform's share sheet here. */
    val canShare: Boolean

    /** Opens the file at [path] in the app the system picks for it, under its [name]. */
    fun open(path: String, name: String, onFailed: () -> Unit)

    /**
     * Saves a copy under [name]: a save dialog on a computer; on a phone a picture goes to Photos
     * and any other file to the Files app.
     */
    fun save(path: String, name: String, picture: Boolean, done: (SaveResult) -> Unit)

    /**
     * Saves copies of several pictures: on a computer into one folder, which it asks for once and where
     * it replaces no file; on a phone to Photos. One that cannot be saved leaves the others.
     */
    fun saveAll(pictures: List<NamedFile>, done: (SaveAllResult) -> Unit) = saveFrom(pictures, 0, 0, done)

    private fun saveFrom(pictures: List<NamedFile>, at: Int, saved: Int, done: (SaveAllResult) -> Unit) {
        val next = pictures.getOrNull(at) ?: return done(SaveAllResult(if (saved > 0) SaveOutcome.SAVED_TO_PHOTOS else SaveOutcome.FAILED, saved))
        save(next.path, next.name, picture = true) { result ->
            when (result.outcome) {
                SaveOutcome.SAVED, SaveOutcome.SAVED_TO_PHOTOS -> saveFrom(pictures, at + 1, saved + 1, done)
                SaveOutcome.FAILED -> saveFrom(pictures, at + 1, saved, done)
                // Neither would go better for the next one.
                SaveOutcome.PHOTOS_DENIED, SaveOutcome.CANCELLED -> done(SaveAllResult(result.outcome, saved))
            }
        }
    }

    /**
     * Opens the share sheet for the file. On a computer the share menu opens below [anchor]: the
     * Share button, in dp from the top left of the window's content. Null opens it unanchored where
     * the platform allows.
     */
    fun share(path: String, name: String, anchor: Rect?)

    /** Opens the share sheet for the web address [url]. Only on a phone with [canShare]; a computer copies links. */
    fun shareLink(url: String) = Unit
}

/** The platform's [FileActions]. */
@Composable
fun rememberFileActions(): FileActions = LocalFileActions.current ?: rememberPlatformFileActions()

@Composable
internal expect fun rememberPlatformFileActions(): FileActions

/** In place of the platform's, for tests. */
internal val LocalFileActions = staticCompositionLocalOf<FileActions?> { null }

private const val MAX_FILE_NAME = 120
private const val MAX_FILE_NAME_BYTES = 200

/** A safe file name from [name]: no folders, no control characters, not empty. */
fun safeFileName(name: String, fallback: String = "file"): String {
    val clean = name.substringAfterLast('/').substringAfterLast('\\')
        .filter { it >= ' ' && it != ':' && it.code != 0x7f }
        .trim().trimStart('.')
    if (clean.isEmpty()) return fallback
    // A long name is cut before its ending, which says what the file is. The disk counts a name's bytes, not its letters.
    val ending = clean.substringAfterLast('.', "").takeIf { it.length in 1..8 }?.let { ".$it" }.orEmpty()
    var base = clean.removeSuffix(ending).take(MAX_FILE_NAME - ending.length)
    while (base.encodeToByteArray().size > MAX_FILE_NAME_BYTES) base = base.dropLast(if (base.last().isLowSurrogate()) 2 else 1)
    return base + ending
}

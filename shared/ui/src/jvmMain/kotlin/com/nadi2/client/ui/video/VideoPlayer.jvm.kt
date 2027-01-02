package com.nadi2.client.ui.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.window.WindowPlacement
import com.nadi2.client.ui.appWindow
import com.nadi2.client.ui.files.namedCopy
import com.nadi2.client.ui.photo.decodePhoto
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.impl.use

/** Videos play through macOS's own player. Other computers open them in the system's. */
actual val videoPlaybackAvailable: Boolean get() = MacVideo.available

actual suspend fun videoPoster(path: String, name: String): VideoPoster? = withContext(Dispatchers.IO) {
    // The stored file is named by its id alone, and the system tells a video by its file name.
    runCatching {
        val video = namedCopy(path, name)
        keptPoster(video) ?: MacVideo.poster(video.path)?.also { keepPoster(video, it) }
    }.getOrNull()
}

private const val POSTER = ".poster-"

/**
 * The poster kept beside [video], whose folder is its own and goes when signing out. It is read each time
 * its message comes into view, and making it opens the whole video.
 */
internal fun keptPoster(video: File): VideoPoster? {
    val file = video.parentFile.listFiles { f -> f.name.startsWith(POSTER) && f.name.endsWith(".png") }?.firstOrNull() ?: return null
    val millis = file.name.removePrefix(POSTER).removeSuffix(".png").toLongOrNull() ?: return null
    return decodePhoto(file.readBytes())?.let { VideoPoster(it, millis) }
}

internal fun keepPoster(video: File, poster: VideoPoster) {
    val bytes = Image.makeFromBitmap(poster.image.asSkiaBitmap()).use { image -> image.encodeToData(EncodedImageFormat.PNG)?.use { it.bytes } } ?: return
    // Whole or not at all, as another may be reading it.
    val part = File.createTempFile("poster", ".part", video.parentFile)
    part.writeBytes(bytes)
    if (!part.renameTo(File(video.parentFile, "$POSTER${poster.durationMillis}.png"))) part.delete()
}

actual fun videoPlayer(path: String, name: String): VideoPlayer = MacVideoPlayer(runCatching { namedCopy(path, name).path }.getOrDefault(path))

@Composable
actual fun WholeScreen(wide: Boolean) {
    DisposableEffect(Unit) {
        val window = appWindow()
        val before = window?.placement
        window?.placement = WindowPlacement.Fullscreen
        onDispose { if (before != null && window.placement == WindowPlacement.Fullscreen) window.placement = before }
    }
}

package com.nadi2.client.ui.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.files.safeFileName

/** Whether videos play in the app here. Elsewhere a video is a file like any other. */
expect val videoPlaybackAvailable: Boolean

/** A video's first picture, and how long it runs. */
class VideoPoster(val image: ImageBitmap, val durationMillis: Long)

/** Reads the poster of the video stored at [path] under its own [name]; null when it is not a video this system plays. */
expect suspend fun videoPoster(path: String, name: String): VideoPoster?

/** The system's player for one stored video. Its values are read often while it shows; call it from the main thread. */
@Stable
interface VideoPlayer {
    /** How long the video runs; 0 until that is known. */
    val durationMillis: Long
    val positionMillis: Long
    val playing: Boolean

    /** The system cannot play this video. */
    val failed: Boolean

    /** Width by height; 0 until that is known. */
    val aspect: Float

    fun play()

    fun pause()

    fun seek(millis: Long)

    fun setMuted(muted: Boolean)

    fun setSpeed(speed: Float)

    fun close()

    /** The moving picture, filling [modifier]'s box. */
    @Composable
    fun Picture(modifier: Modifier)
}

/** Opens the video stored at [path] under its own [name]. */
expect fun videoPlayer(path: String, name: String): VideoPlayer

/** While in the composition, the window takes the whole screen; a phone turns on its side for a [wide] video. */
@Composable
expect fun WholeScreen(wide: Boolean)

/** Holds the video that is open over the window, if any. */
@Stable
class VideoHost {
    var request: VideoRequest? by mutableStateOf(null)
        private set

    fun open(file: MessagePart.File, target: ChatTarget?) {
        request = VideoRequest(file, target)
    }

    fun close() {
        request = null
    }
}

data class VideoRequest(val file: MessagePart.File, val target: ChatTarget?)

/** The window's video player; null where there is none, and a video is then a file card. */
val LocalVideoHost = staticCompositionLocalOf<VideoHost?> { null }

val MessagePart.File.isVideo: Boolean get() = mimeType.startsWith("video/", ignoreCase = true)

/** File name endings the systems' players know as videos. */
private val VIDEO_ENDINGS = setOf("mp4", "m4v", "mov", "qt", "3gp", "3gpp", "3g2", "webm", "mkv", "avi", "mpg", "mpeg", "ts")

/**
 * The name to keep a video under on this device. A bot may name one "Jetty walk" with no ending,
 * and the systems' players tell a video by its ending alone, so it gets the one [mimeType] says.
 */
internal fun videoFileName(name: String, mimeType: String): String {
    val safe = safeFileName(name, "video")
    if (safe.substringAfterLast('.', "").lowercase() in VIDEO_ENDINGS) return safe
    val ending = when (mimeType.lowercase().substringBefore(';').trim()) {
        "video/quicktime" -> "mov"
        "video/3gpp" -> "3gp"
        "video/webm" -> "webm"
        "video/x-matroska" -> "mkv"
        "video/x-m4v" -> "m4v"
        else -> "mp4"
    }
    return "$safe.$ending"
}

/** [millis] as a player writes it: `0:42`, `12:05`, `1:02:03`. */
fun clock(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    fun two(n: Long) = n.toString().padStart(2, '0')
    val hours = seconds / 3600
    return if (hours > 0) "$hours:${two(seconds / 60 % 60)}:${two(seconds % 60)}" else "${seconds / 60}:${two(seconds % 60)}"
}

/** The speeds the player's button goes through, and what each reads. */
internal val SPEEDS = listOf(1f to "1x", 1.25f to "1.25x", 1.5f to "1.5x", 2f to "2x")

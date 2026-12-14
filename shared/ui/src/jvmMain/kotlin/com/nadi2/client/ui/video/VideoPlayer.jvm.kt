package com.nadi2.client.ui.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import com.nadi2.client.ui.files.namedCopy
import java.awt.Window
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Videos play through macOS's own player. Other computers open them in the system's. */
actual val videoPlaybackAvailable: Boolean get() = MacVideo.available

actual suspend fun videoPoster(path: String, name: String): VideoPoster? = withContext(Dispatchers.IO) {
    // The stored file is named by its id alone, and the system tells a video by its file name.
    runCatching { MacVideo.poster(namedCopy(path, name).path) }.getOrNull()
}

actual fun videoPlayer(path: String, name: String): VideoPlayer = MacVideoPlayer(runCatching { namedCopy(path, name).path }.getOrDefault(path))

@Composable
actual fun WholeScreen(wide: Boolean) {
    DisposableEffect(Unit) {
        val window = Window.getWindows().filterIsInstance<ComposeWindow>().firstOrNull { it.isShowing }
        val before = window?.placement
        window?.placement = WindowPlacement.Fullscreen
        onDispose { if (before != null && window.placement == WindowPlacement.Fullscreen) window.placement = before }
    }
}

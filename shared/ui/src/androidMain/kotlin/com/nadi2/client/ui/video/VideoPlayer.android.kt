package com.nadi2.client.ui.video

import androidx.compose.runtime.Composable

/** Chat files are not kept on this platform yet, so there is no video to play. */
actual val videoPlaybackAvailable: Boolean = false

actual suspend fun videoPoster(path: String, name: String): VideoPoster? = null

actual fun videoPlayer(path: String, name: String): VideoPlayer = error("Videos do not play on this platform yet.")

@Composable
actual fun WholeScreen(wide: Boolean) = Unit

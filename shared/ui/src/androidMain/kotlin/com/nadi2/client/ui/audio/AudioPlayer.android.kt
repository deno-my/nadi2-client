package com.nadi2.client.ui.audio

/** Sound files are files like any other on Android for now: they open in the system's app. */
actual val audioPlaybackAvailable: Boolean = false

actual suspend fun openAudio(path: String, kind: AudioKind): AudioPlayer? = null

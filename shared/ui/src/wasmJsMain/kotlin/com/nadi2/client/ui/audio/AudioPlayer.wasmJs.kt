package com.nadi2.client.ui.audio

/** Sound files are files like any other in the web app for now: they are downloaded. */
actual val audioPlaybackAvailable: Boolean = false

actual suspend fun openAudio(path: String, kind: AudioKind): AudioPlayer? = null

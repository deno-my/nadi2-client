package com.nadi2.client.ui.speech

import com.nadi2.client.data.thread.AudioClip

/** Replies are not read aloud on this platform yet. */
actual val speechPlaybackAvailable: Boolean = false

actual suspend fun playClip(clip: AudioClip, speed: () -> Float): ClipEnd = ClipEnd.FAILED

actual fun speechEnded() = Unit

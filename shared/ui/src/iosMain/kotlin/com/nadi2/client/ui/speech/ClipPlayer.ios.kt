@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.speech

import com.nadi2.client.data.thread.AudioClip
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes

actual val speechPlaybackAvailable: Boolean = true

actual suspend fun playClip(clip: AudioClip, speed: () -> Float): ClipEnd = withContext(Dispatchers.Main) {
    if (clip.bytes.isEmpty()) return@withContext ClipEnd.FAILED
    // Speech plays with the phone's switch on silent, as videos do.
    val session = AVAudioSession.sharedInstance()
    session.setCategory(AVAudioSessionCategoryPlayback, null)
    session.setActive(true, null)
    val data = clip.bytes.usePinned { NSData.dataWithBytes(it.addressOf(0), clip.bytes.size.toULong()) }
    val player = AVAudioPlayer(data = data, error = null)
    player.enableRate = true
    player.rate = speed()
    if (player.duration <= 0.0 || !player.play()) return@withContext ClipEnd.FAILED
    try {
        while (player.playing) {
            if (player.rate != speed()) player.rate = speed()
            delay(40)
        }
        // A player that reached the end is back at its start; one that was interrupted is not.
        if (player.currentTime == 0.0) ClipEnd.PLAYED else ClipEnd.INTERRUPTED
    } finally {
        player.stop()
    }
}

actual fun speechEnded() {
    AVAudioSession.sharedInstance().setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null)
}

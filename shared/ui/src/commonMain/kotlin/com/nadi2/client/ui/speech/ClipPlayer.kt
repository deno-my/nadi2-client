package com.nadi2.client.ui.speech

import com.nadi2.client.data.thread.AudioClip

/** Whether spoken replies play in the app here. */
expect val speechPlaybackAvailable: Boolean

enum class ClipEnd {
    PLAYED,

    /** Something else took the sound, such as a call. */
    INTERRUPTED,

    /** The system cannot play it. */
    FAILED,
}

/** Plays [clip] to its end; cancelling cuts it off. */
expect suspend fun playClip(clip: AudioClip): ClipEnd

/** Told once a reading is over, so other apps' sound can go on. */
expect fun speechEnded()

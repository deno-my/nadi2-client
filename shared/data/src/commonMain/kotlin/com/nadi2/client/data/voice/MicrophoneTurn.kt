package com.nadi2.client.data.voice

import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What in the app listens to the microphone. */
enum class MicrophoneUser {
    DICTATION,
    MEETING,

    /** The message the iPhone's Action button records. */
    VOICE_MESSAGE,

    /** A call with a bot, also while the person is muted. */
    CALL,
}

/** Who has the microphone. One at a time: another waits until it is given back. */
class MicrophoneTurn {
    private val mutableUser = MutableStateFlow<MicrophoneUser?>(null)

    val user: StateFlow<MicrophoneUser?> = mutableUser.asStateFlow()

    /** What took it last for dictation: a chat can, and so can what is asked from other apps. For the main thread. */
    @Volatile
    var dictation: Any? = null

    /** Takes the microphone for [user]. False when it is taken. */
    fun take(user: MicrophoneUser): Boolean = mutableUser.compareAndSet(null, user)

    fun giveBack(user: MicrophoneUser) {
        mutableUser.compareAndSet(user, null)
    }

    companion object {
        /** This device's own microphone. */
        val device = MicrophoneTurn()
    }
}

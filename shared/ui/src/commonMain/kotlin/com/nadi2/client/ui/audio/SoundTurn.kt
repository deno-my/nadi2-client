package com.nadi2.client.ui.audio

/** Something in the app that plays sound, and stops when another takes the turn. */
fun interface SoundHolder {
    fun yieldSound()
}

/** Who plays sound. One at a time: taking the turn stops whoever had it. For the main thread. */
class SoundTurn {
    var holder: SoundHolder? = null
        private set

    fun take(taker: SoundHolder) {
        val before = holder
        holder = taker
        if (before != null && before !== taker) before.yieldSound()
    }

    fun giveBack(giver: SoundHolder) {
        if (holder === giver) holder = null
    }

    companion object {
        /** This device's speakers, in every window. */
        val device = SoundTurn()
    }
}

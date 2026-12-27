package com.nadi2.client.ui.meetings

import com.nadi2.client.data.meetings.MeetingSound
import com.nadi2.client.ui.speech.decibels
import com.nadi2.client.ui.speech.shownLevel
import kotlin.math.abs

/** Cuts 16-bit samples into the lengths AAC takes, and has [encode] make packets of each. */
internal class PackedSound(private val encode: (ByteArray) -> List<ByteArray>, private val onSound: (MeetingSound) -> Unit) {
    private val held = ByteArray(BYTES)
    private var size = 0

    fun add(samples: ByteArray, count: Int = samples.size) {
        var at = 0
        while (at < count) {
            val taken = minOf(count - at, BYTES - size)
            samples.copyInto(held, size, at, at + taken)
            size += taken
            at += taken
            if (size == BYTES) pack()
        }
    }

    /** The rest, filled up with silence. */
    fun finish() {
        if (size == 0) return
        held.fill(0, size)
        pack()
    }

    private fun pack() {
        size = 0
        var peak = 0
        for (i in 0 until BYTES step 2) peak = maxOf(peak, abs((held[i + 1].toInt() shl 8) or (held[i].toInt() and 0xFF)))
        val level = shownLevel(decibels(held, BYTES))
        for (packet in encode(held)) onSound(MeetingSound(packet, peak, level))
    }

    companion object {
        /** The samples of one packet, in bytes. */
        const val BYTES = 2_048
    }
}

package com.nadi2.client.data.meetings

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class MeetingAudioTest {
    private val packets = listOf(ByteArray(10) { 1 }, ByteArray(300) { 2 }, ByteArray(5) { 3 })
    private val stored = packets.map(MeetingAudio::adts).reduce { all, one -> all + one }

    @Test
    fun whatIsOnTheDiskIsReadPacketByPacket() {
        assertEquals(listOf(10, 300, 5), MeetingAudio.sizes(stored))
        assertContentEquals(packets.reduce { all, one -> all + one }, MeetingAudio.body(stored))
    }

    @Test
    fun aPieceCutShortKeepsWhatIsWhole() {
        assertEquals(listOf(10, 300), MeetingAudio.sizes(stored.copyOf(stored.size - 2)))
        assertEquals(emptyList(), MeetingAudio.sizes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9)))
    }

    @Test
    fun theFileSaysWhereItsSoundBegins() {
        val file = MeetingAudio.m4a(stored)
        fun int(at: Int) = (0..3).fold(0) { all, i -> (all shl 8) or (file[at + i].toInt() and 0xFF) }
        val names = file.decodeToString()
        val place = int(file.size - 315 - 8)
        assertEquals(315 + 8, place, "the length of the sound's own box")
        assertEquals("M4A ", names.substring(8, 12))
        // The last number of the index is where the first packet is.
        assertEquals(file.size - 315, int(file.size - 315 - 8 - 4))
    }
}

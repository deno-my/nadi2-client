package com.nadi2.client.data.meetings

/**
 * The sound of a recording: AAC-LC, 16 kHz, one channel, about 48 kbps. On the disk each packet has
 * an ADTS header, so a piece can be read by itself whatever became of the others. What goes to the
 * server or out of the app is an M4A file made of the same packets.
 */
object MeetingAudio {
    const val SAMPLE_RATE = 16_000
    const val BIT_RATE = 48_000

    /** The samples in one packet. */
    const val PACKET_SAMPLES = 1_024
    const val PACKET_MILLIS = 64L
    const val M4A = "audio/m4a"

    private const val HEADER = 7

    /** [packet] as the encoder gave it, with the header it has on the disk. */
    fun adts(packet: ByteArray): ByteArray {
        val length = packet.size + HEADER
        val out = ByteArray(length)
        out[0] = 0xFF.toByte()
        out[1] = 0xF1.toByte()
        // AAC-LC, 16 kHz, one channel.
        out[2] = 0x60
        out[3] = (0x40 or (length shr 11)).toByte()
        out[4] = (length shr 3).toByte()
        out[5] = (((length and 7) shl 5) or 0x1F).toByte()
        out[6] = 0xFC.toByte()
        packet.copyInto(out, HEADER)
        return out
    }

    /** Where the packets are in [bytes], without their headers. What follows a broken one is left out. */
    fun packets(bytes: ByteArray): List<IntRange> = buildList {
        var at = 0
        while (at + HEADER <= bytes.size) {
            if (bytes[at] != 0xFF.toByte() || bytes[at + 1].toInt() and 0xF6 != 0xF0) break
            val length = (bytes[at + 3].toInt() and 3 shl 11) or (bytes[at + 4].toInt() and 0xFF shl 3) or (bytes[at + 5].toInt() and 0xFF shr 5)
            if (length <= HEADER || at + length > bytes.size) break
            add(at + HEADER until at + length)
            at += length
        }
    }

    /** The packets in [bytes] one after the other, as the body of an M4A file has them. */
    fun body(bytes: ByteArray): ByteArray {
        val packets = packets(bytes)
        val out = ByteArray(packets.sumOf { it.last - it.first + 1 })
        var at = 0
        for (one in packets) {
            bytes.copyInto(out, at, one.first, one.last + 1)
            at += one.last - one.first + 1
        }
        return out
    }

    fun sizes(bytes: ByteArray): List<Int> = packets(bytes).map { it.last - it.first + 1 }

    /** One M4A file of the pieces [bytes]. */
    fun m4a(bytes: ByteArray): ByteArray = m4aHead(sizes(bytes)) + body(bytes)

    /** All of an M4A file before its packets, which have [sizes] and follow it in order. */
    fun m4aHead(sizes: List<Int>): ByteArray {
        val kind = box("ftyp") { text("M4A "); int(0x200); text("M4A isommp42") }
        // The place of the first packet is in the index itself, whose length does not depend on it.
        val start = kind.size + index(sizes, 0).size + 8
        return kind + index(sizes, start) + Bytes().apply { int(sizes.sum() + 8); text("mdat") }.done()
    }

    private fun index(sizes: List<Int>, start: Int): ByteArray {
        val length = sizes.size * PACKET_SAMPLES
        val upright = listOf(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000)
        return box("moov") {
            box("mvhd") {
                ints(0, 0, 0, SAMPLE_RATE, length, 0x10000)
                short(0x100); short(0); ints(0, 0)
                upright.forEach(::int)
                ints(0, 0, 0, 0, 0, 0, 2)
            }
            box("trak") {
                box("tkhd") {
                    ints(7, 0, 0, 1, 0, length, 0, 0)
                    short(0); short(0); short(0x100); short(0)
                    upright.forEach(::int)
                    ints(0, 0)
                }
                box("mdia") {
                    box("mdhd") { ints(0, 0, 0, SAMPLE_RATE, length); short(0x55C4); short(0) }
                    box("hdlr") { ints(0, 0); text("soun"); ints(0, 0, 0); byte(0) }
                    box("minf") {
                        box("smhd") { ints(0, 0) }
                        box("dinf") { box("dref") { ints(0, 1); box("url ") { int(1) } } }
                        box("stbl") {
                            box("stsd") {
                                ints(0, 1)
                                box("mp4a") {
                                    int(0); short(0); short(1); ints(0, 0)
                                    short(1); short(16); short(0); short(0); int(SAMPLE_RATE shl 16)
                                    box("esds") {
                                        int(0)
                                        byte(3); byte(25); short(1); byte(0)
                                        byte(4); byte(17); byte(0x40); byte(0x15); byte(0); short(0x1800)
                                        ints(BIT_RATE, BIT_RATE)
                                        byte(5); byte(2); byte(0x14); byte(0x08)
                                        byte(6); byte(1); byte(2)
                                    }
                                }
                            }
                            box("stts") { ints(0, 1, sizes.size, PACKET_SAMPLES) }
                            box("stsc") { ints(0, 1, 1, sizes.size, 1) }
                            box("stsz") { ints(0, 0, sizes.size); sizes.forEach(::int) }
                            box("stco") { ints(0, 1, start) }
                        }
                    }
                }
            }
        }
    }

    private fun box(name: String, fill: Bytes.() -> Unit): ByteArray = Bytes().apply { box(name, fill) }.done()

    /** Bytes as they are added, the high ones first. */
    private class Bytes {
        private var held = ByteArray(1_024)
        private var size = 0

        fun byte(value: Int) {
            if (size == held.size) held = held.copyOf(size * 2)
            held[size++] = value.toByte()
        }

        fun short(value: Int) {
            byte(value shr 8)
            byte(value)
        }

        fun int(value: Int) {
            short(value shr 16)
            short(value)
        }

        fun ints(vararg values: Int) = values.forEach(::int)

        fun text(value: String) = value.forEach { byte(it.code) }

        fun box(name: String, fill: Bytes.() -> Unit) {
            val start = size
            int(0)
            text(name)
            fill()
            val length = size - start
            for (i in 0..3) held[start + i] = (length shr (24 - 8 * i)).toByte()
        }

        fun done(): ByteArray = held.copyOf(size)
    }
}

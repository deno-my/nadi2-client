package com.nadi2.client.ui.meetings

import com.nadi2.client.data.meetings.MeetingAudio
import com.nadi2.client.ui.onMac
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference

/** macOS's own AAC encoder, given one packet's samples at a time. Used from one thread at a time. */
internal class AacEncoder private constructor(private val converter: Pointer) : AutoCloseable {
    private val input = Memory(PackedSound.BYTES.toLong())
    private val output = Memory(MAX_PACKET.toLong())

    /** An `AudioBufferList` of one buffer. */
    private val buffers = Memory(24)

    /** An `AudioStreamPacketDescription`. */
    private val description = Memory(16)
    private var waiting = false

    // Kept here, as the native side does not keep it from being collected.
    private val feed = object : Feed {
        override fun invoke(converter: Pointer?, packets: Pointer, data: Pointer, descriptions: Pointer?, user: Pointer?): Int {
            if (!waiting) {
                packets.setInt(0, 0)
                return NOTHING_NOW
            }
            waiting = false
            packets.setInt(0, MeetingAudio.PACKET_SAMPLES)
            data.setInt(0, 1)
            data.setInt(8, 1)
            data.setInt(12, PackedSound.BYTES)
            data.setPointer(16, input)
            return 0
        }
    }

    /** The packets that [samples], one packet's worth, complete. The first time there may be none yet. */
    fun encode(samples: ByteArray): List<ByteArray> {
        input.write(0, samples, 0, PackedSound.BYTES)
        waiting = true
        val made = mutableListOf<ByteArray>()
        while (true) {
            buffers.setInt(0, 1)
            buffers.setInt(8, 1)
            buffers.setInt(12, MAX_PACKET)
            buffers.setPointer(16, output)
            val count = IntByReference(1)
            val status = tools!!.AudioConverterFillComplexBuffer(converter, feed, null, count, buffers, description)
            if (count.value == 1) made += MeetingAudio.adts(output.getByteArray(description.getLong(0), description.getInt(12)))
            if (status != 0 || count.value == 0) return made
        }
    }

    override fun close() {
        tools!!.AudioConverterDispose(converter)
    }

    private interface Feed : Callback {
        fun invoke(converter: Pointer?, packets: Pointer, data: Pointer, descriptions: Pointer?, user: Pointer?): Int
    }

    @Suppress("FunctionName")
    private interface AudioTools : Library {
        fun AudioConverterNew(from: Pointer, to: Pointer, converter: PointerByReference): Int
        fun AudioConverterSetProperty(converter: Pointer, property: Int, size: Int, value: Pointer): Int
        fun AudioConverterFillComplexBuffer(converter: Pointer, feed: Feed, user: Pointer?, packets: IntByReference, buffers: Pointer, descriptions: Pointer): Int
        fun AudioConverterDispose(converter: Pointer): Int
    }

    companion object {
        private const val MAX_PACKET = 1_536

        /** Any status but zero: there is no more for now, and the converter stays as it is. */
        private const val NOTHING_NOW = 1

        private val tools: AudioTools? by lazy {
            if (!onMac) null else try {
                Native.load("AudioToolbox", AudioTools::class.java)
            } catch (_: UnsatisfiedLinkError) {
                null
            }
        }

        val available: Boolean get() = tools != null

        fun create(): AacEncoder? {
            val tools = tools ?: return null
            // Signed 16-bit samples, packed.
            val from = format("lpcm", flags = 0xC, packetBytes = 2, packetFrames = 1, frameBytes = 2, bits = 16)
            val to = format("aac ", flags = 0, packetBytes = 0, packetFrames = MeetingAudio.PACKET_SAMPLES, frameBytes = 0, bits = 0)
            val made = PointerByReference()
            if (tools.AudioConverterNew(from, to, made) != 0) return null
            val converter = made.value ?: return null
            tools.AudioConverterSetProperty(converter, code("brat"), 4, Memory(4).apply { setInt(0, MeetingAudio.BIT_RATE) })
            return AacEncoder(converter)
        }

        /** An `AudioStreamBasicDescription`. */
        private fun format(kind: String, flags: Int, packetBytes: Int, packetFrames: Int, frameBytes: Int, bits: Int) = Memory(40).apply {
            setDouble(0, MeetingAudio.SAMPLE_RATE.toDouble())
            listOf(code(kind), flags, packetBytes, packetFrames, frameBytes, 1, bits, 0).forEachIndexed { i, value -> setInt(8L + 4 * i, value) }
        }

        private fun code(name: String) = name.fold(0) { all, char -> (all shl 8) or char.code }
    }
}

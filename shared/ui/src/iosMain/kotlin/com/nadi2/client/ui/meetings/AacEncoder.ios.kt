@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.meetings

import com.nadi2.client.data.meetings.MeetingAudio
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.convert
import kotlinx.cinterop.free
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.plus
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.refTo
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import platform.AudioToolbox.AudioConverterDispose
import platform.AudioToolbox.AudioConverterFillComplexBuffer
import platform.AudioToolbox.AudioConverterNew
import platform.AudioToolbox.AudioConverterRef
import platform.AudioToolbox.AudioConverterRefVar
import platform.AudioToolbox.AudioConverterSetProperty
import platform.AudioToolbox.kAudioConverterEncodeBitRate
import platform.CoreAudioTypes.AudioBufferList
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.AudioStreamPacketDescription
import platform.CoreAudioTypes.kAudioFormatFlagIsPacked
import platform.CoreAudioTypes.kAudioFormatFlagIsSignedInteger
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.darwin.OSStatus
import platform.darwin.UInt32Var
import platform.posix.memcpy

/** The phone's own AAC encoder, given one packet's samples at a time. Used from one thread at a time, and closed once. */
internal class AacEncoder private constructor(private val converter: AudioConverterRef) {
    private val input = nativeHeap.allocArray<ByteVar>(PackedSound.BYTES)
    private val output = nativeHeap.allocArray<ByteVar>(MAX_PACKET)
    private val self = StableRef.create(this)
    private var waiting = false

    /** The packets that [samples], one packet's worth, complete. The first time there may be none yet. */
    fun encode(samples: ByteArray): List<ByteArray> = memScoped {
        memcpy(input, samples.refTo(0), PackedSound.BYTES.convert())
        waiting = true
        val made = mutableListOf<ByteArray>()
        val count = alloc<UInt32Var>()
        val buffers = alloc<AudioBufferList>()
        val description = alloc<AudioStreamPacketDescription>()
        while (true) {
            buffers.mNumberBuffers = 1u
            buffers.mBuffers[0].apply {
                mNumberChannels = 1u
                mDataByteSize = MAX_PACKET.convert()
                mData = output
            }
            count.value = 1u
            val status = AudioConverterFillComplexBuffer(converter, feed, self.asCPointer(), count.ptr, buffers.ptr, description.ptr)
            if (count.value == 1u) made += MeetingAudio.adts((output + description.mStartOffset)!!.readBytes(description.mDataByteSize.convert()))
            if (status != 0 || count.value == 0u) break
        }
        made
    }

    private fun give(packets: CPointer<UInt32Var>, data: CPointer<AudioBufferList>): OSStatus {
        if (!waiting) {
            packets.pointed.value = 0u
            return NOTHING_NOW
        }
        waiting = false
        packets.pointed.value = MeetingAudio.PACKET_SAMPLES.convert()
        data.pointed.mNumberBuffers = 1u
        data.pointed.mBuffers[0].apply {
            mNumberChannels = 1u
            mDataByteSize = PackedSound.BYTES.convert()
            mData = input
        }
        return 0
    }

    fun close() {
        AudioConverterDispose(converter)
        self.dispose()
        nativeHeap.free(input)
        nativeHeap.free(output)
    }

    companion object {
        private const val MAX_PACKET = 1_536

        /** Any status but zero: there is no more for now, and the converter stays as it is. */
        private const val NOTHING_NOW = 1

        private val feed = staticCFunction { _: AudioConverterRef?, packets: CPointer<UInt32Var>?, data: CPointer<AudioBufferList>?, _: CPointer<CPointerVar<AudioStreamPacketDescription>>?, user: COpaquePointer? ->
            user!!.asStableRef<AacEncoder>().get().give(packets!!, data!!)
        }

        fun create(): AacEncoder? = memScoped {
            val from = alloc<AudioStreamBasicDescription>().apply { samples() }
            val to = alloc<AudioStreamBasicDescription>().apply {
                mSampleRate = MeetingAudio.SAMPLE_RATE.toDouble()
                mFormatID = kAudioFormatMPEG4AAC
                mFormatFlags = 0u
                mBytesPerPacket = 0u
                mFramesPerPacket = MeetingAudio.PACKET_SAMPLES.convert()
                mBytesPerFrame = 0u
                mChannelsPerFrame = 1u
                mBitsPerChannel = 0u
                mReserved = 0u
            }
            val made = alloc<AudioConverterRefVar>()
            if (AudioConverterNew(from.ptr, to.ptr, made.ptr) != 0) return null
            val converter = made.value ?: return null
            val rate = alloc<UInt32Var>().apply { value = MeetingAudio.BIT_RATE.convert() }
            AudioConverterSetProperty(converter, kAudioConverterEncodeBitRate, sizeOf<UInt32Var>().convert(), rate.ptr)
            AacEncoder(converter)
        }
    }
}

/** 16-bit samples of one channel, as the encoder takes them. */
@OptIn(ExperimentalForeignApi::class)
internal fun AudioStreamBasicDescription.samples() {
    mSampleRate = MeetingAudio.SAMPLE_RATE.toDouble()
    mFormatID = kAudioFormatLinearPCM
    mFormatFlags = kAudioFormatFlagIsSignedInteger or kAudioFormatFlagIsPacked
    mBytesPerPacket = 2u
    mFramesPerPacket = 1u
    mBytesPerFrame = 2u
    mChannelsPerFrame = 1u
    mBitsPerChannel = 16u
    mReserved = 0u
}

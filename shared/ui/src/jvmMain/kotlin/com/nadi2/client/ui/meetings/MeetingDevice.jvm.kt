package com.nadi2.client.ui.meetings

import com.nadi2.client.data.meetings.MeetingMicrophone
import com.nadi2.client.data.meetings.MeetingSound
import com.nadi2.client.data.meetings.MicrophoneEnd
import com.nadi2.client.ui.files.CACHE_DIR_PROPERTY
import com.nadi2.client.ui.offline.FolderOfflineDisk
import com.nadi2.client.ui.onMac
import com.nadi2.client.ui.speech.decibels
import com.nadi2.client.ui.speech.openMicrophone
import com.nadi2.client.ui.speech.shownLevel
import com.nadi2.client.ui.speech.systemRecorder
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

actual fun meetingDevice(): MeetingDevice? {
    if (!onMac || !AacEncoder.available) return null
    val folder = meetingFolder(System::getProperty) ?: return null
    return MeetingDevice(MacMeetingMicrophone, FolderOfflineDisk(folder), ::keepMacAwake)
}

/** Names the folder for recordings. */
internal const val MEETINGS_DIR_PROPERTY = "nadi2.meetingsDir"

/**
 * `Application Support` rather than `Caches`, which macOS may empty. A run with a cache folder of its
 * own, as the tests have, records nothing unless it names this one too.
 */
internal fun meetingFolder(property: (String) -> String?): File? {
    property(MEETINGS_DIR_PROPERTY)?.takeIf { it.isNotBlank() }?.let { return File(it) }
    if (!property(CACHE_DIR_PROPERTY).isNullOrBlank()) return null
    return File(property("user.home") ?: return null, "Library/Application Support/Nadi2/meetings")
}

/** A Mac left alone goes to sleep in the middle of a meeting. macOS's own tool prevents that for as long as it runs, and ends with this app at the latest. */
internal fun keepMacAwake(): () -> Unit {
    val awake = try {
        ProcessBuilder("/usr/bin/caffeinate", "-i", "-w", ProcessHandle.current().pid().toString())
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
    } catch (_: IOException) {
        null
    }
    return { awake?.destroy() }
}

private object MacMeetingMicrophone : MeetingMicrophone {
    /** Longer than any pause of this app, so that no sound is lost to one. */
    private const val BUFFER_BYTES = 128_000

    override suspend fun allowed(): Boolean = systemRecorder().allowed()

    override suspend fun listen(stop: Deferred<Unit>, onSound: (MeetingSound) -> Unit): MicrophoneEnd = withContext(Dispatchers.IO) {
        val encoder = AacEncoder.create() ?: return@withContext MicrophoneEnd.FAILED
        val line = openMicrophone(BUFFER_BYTES) ?: return@withContext MicrophoneEnd.FAILED.also { encoder.close() }
        try {
            val packed = PackedSound(encoder, onSound)
            val part = ByteArray(PackedSound.BYTES)
            while (true) {
                // Read before looking at the stop, so that the last words are in it.
                val stopped = stop.isCompleted
                while (line.available() >= 2) packed.add(part, line.read(part, 0, minOf(part.size, line.available() and 1.inv())))
                if (stopped) break
                // Where the microphone went away without a word, the recording notices that nothing comes.
                if (!line.isOpen) return@withContext MicrophoneEnd.INTERRUPTED
                delay(20)
            }
            packed.finish()
            MicrophoneEnd.STOPPED
        } finally {
            line.close()
            encoder.close()
        }
    }
}

/** Cuts 16-bit samples into the lengths AAC takes, and has [encoder] make a packet of each. */
internal class PackedSound(private val encoder: AacEncoder, private val onSound: (MeetingSound) -> Unit) {
    private val held = ByteArray(BYTES)
    private var size = 0

    fun add(samples: ByteArray, count: Int) {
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
        for (packet in encoder.encode(held)) onSound(MeetingSound(packet, peak, level))
    }

    companion object {
        const val BYTES = 2_048
    }
}

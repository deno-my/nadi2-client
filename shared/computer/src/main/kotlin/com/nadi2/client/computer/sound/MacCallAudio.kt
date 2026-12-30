package com.nadi2.client.computer.sound

import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.AudioListener
import com.nadi2.client.data.calls.AudioNews
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.calls.LineEvent
import com.nadi2.client.data.thread.AudioClip
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

/**
 * The sound of a call on a Mac, through the helper program in `shared/computer/mac/call-sound`, as Java cannot take
 * the bot's voice out of what the microphone hears. One process for each call holds the microphone and ends with
 * it. The process also ends by itself when this app does, however that happens. Its messages are described in its
 * `main.swift`.
 */
class MacCallAudio internal constructor(private val command: List<String>) : CallAudio {
    constructor(program: Path) : this(listOf(program.toString()))

    /** What the helper is told, also before it runs. */
    private val orders = Channel<ByteArray>(Channel.UNLIMITED)
    private val closed = CompletableDeferred<Unit>()

    override suspend fun allowed(): Boolean = withContext(Dispatchers.IO) {
        val process = start("ask") ?: return@withContext false
        try {
            runInterruptible { process.waitFor() } == 0
        } finally {
            process.destroyForcibly()
        }
    }

    override suspend fun run(listener: AudioListener): AudioEnd = withContext(Dispatchers.IO) {
        if (closed.isCompleted) return@withContext AudioEnd.CLOSED
        val process = start() ?: return@withContext AudioEnd.FAILED
        coroutineScope {
            val writing = launch { write(process.outputStream) }
            val reading = async { read(DataInputStream(process.inputStream.buffered()), listener) }
            try {
                select {
                    closed.onAwait { AudioEnd.CLOSED }
                    reading.onAwait { it }
                }
            } finally {
                process.destroyForcibly()
                // The microphone is closed once the process is gone, and not before.
                withContext(NonCancellable) { process.waitFor() }
                writing.cancel()
            }
        }
    }

    override fun close() {
        closed.complete(Unit)
    }

    override fun play(sound: LineEvent.Sound) {
        val pause = sound.pause.inWholeMilliseconds.coerceIn(0, 0xFFFF).toInt()
        order('S', byteArrayOf(pause.toByte(), (pause shr 8).toByte()) + sound.pcm)
    }

    override fun play(clip: AudioClip) = order('C', clip.bytes)

    override fun flush() = order('F')

    override fun mute(muted: Boolean) = order('M', yes(muted))

    override fun speed(speed: Float) {
        val percent = (speed * 100).roundToInt().coerceIn(50, 300)
        order('V', byteArrayOf(percent.toByte(), (percent shr 8).toByte()))
    }

    override fun ring(on: Boolean) = order('R', yes(on))

    private fun yes(yes: Boolean) = byteArrayOf(if (yes) 1 else 0)

    private fun order(letter: Char, content: ByteArray = ByteArray(0)) {
        if (closed.isCompleted) return
        orders.trySend(ByteBuffer.allocate(5 + content.size).order(ByteOrder.LITTLE_ENDIAN).put(letter.code.toByte()).putInt(content.size).put(content).array())
    }

    private fun start(vararg arguments: String): Process? = try {
        ProcessBuilder(command + arguments).redirectError(ProcessBuilder.Redirect.DISCARD).apply { environment().keys.retainAll(PASSED_ON) }.start()
    } catch (_: IOException) {
        null
    }

    private suspend fun write(to: OutputStream) {
        try {
            for (order in orders) {
                to.write(order)
                to.flush()
            }
        } catch (_: IOException) {
            // It ended, which the reader sees too.
        }
    }

    private fun read(from: DataInputStream, listener: AudioListener): AudioEnd {
        try {
            while (true) {
                val letter = from.readByte().toInt().toChar()
                val length = Integer.reverseBytes(from.readInt())
                if (length !in 0..LONGEST) return AudioEnd.FAILED
                val content = ByteArray(length).also(from::readFully)
                when (letter) {
                    'O' -> listener.told(AudioNews.Open)
                    'H' -> listener.heard(content)
                    'P' -> listener.told(AudioNews.Playing(content.single() == 1.toByte()))
                    'D' -> listener.told(AudioNews.Finished)
                    'X' -> listener.told(AudioNews.Unplayable)
                    'G' -> ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN).let { listener.told(AudioNews.Gap(silence = it.getInt().milliseconds, late = it.getInt().milliseconds)) }
                    'E' -> return ENDS[content.decodeToString()] ?: AudioEnd.FAILED
                    else -> return AudioEnd.FAILED
                }
            }
        } catch (_: IOException) {
            // It ended without a word.
            return AudioEnd.FAILED
        }
    }

    private companion object {
        const val LONGEST = 1024 * 1024

        /** The helper gets these and nothing else of the app's environment, which can hold secrets. */
        val PASSED_ON = setOf("HOME", "USER", "LANG", "LC_ALL", "TMPDIR")

        val ENDS = mapOf("microphone_refused" to AudioEnd.MICROPHONE_REFUSED, "no_microphone" to AudioEnd.NO_MICROPHONE)
    }
}

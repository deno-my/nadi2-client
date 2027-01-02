package com.nadi2.client.ui.audio

import com.nadi2.client.ui.video.MacVideo
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.File
import java.io.RandomAccessFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** macOS's own player, with real files. On other computers, and Intel Macs, there is none and these say nothing. */
class MacAudioPlayerTest {
    /** The file as the app keeps it: named by its id alone, with no ending. */
    private fun stored(name: String): String {
        val copy = File.createTempFile("art_", "")
        copy.deleteOnExit()
        copy.writeBytes(javaClass.getResourceAsStream("/audio/$name")!!.readBytes())
        return copy.path
    }

    private fun open(path: String, kind: AudioKind): MacAudioPlayer? = MacAudioPlayer.open(path, kind)?.also { it.mute() }

    private fun waitFor(what: String, check: () -> Boolean) = runBlocking {
        withTimeout(5_000) { while (!check()) delay(20) }
        assertTrue(check(), what)
    }

    @Test
    fun anMp3AnM4aAndAWavPlaySeekAndChangeSpeed() {
        if (!MacVideo.available) return
        val before = MacAudioPlayer.live.get()
        for ((name, kind) in listOf("clip.mp3" to AudioKind.MP3, "clip.m4a" to AudioKind.M4A, "clip.wav" to AudioKind.WAV)) {
            val player = assertNotNull(open(stored(name), kind), name)
            assertEquals(5_000.0, player.durationMillis.toDouble(), 60.0, name)
            assertEquals(0, player.positionMillis)
            assertTrue(player.play(), name)
            waitFor("$name plays on") { player.playing && player.positionMillis > 150 }
            player.seek(3_000)
            assertTrue(player.positionMillis in 3_000..3_400, "$name jumped to ${player.positionMillis}")
            player.setSpeed(2f)
            val at = player.positionMillis
            Thread.sleep(400)
            val moved = player.positionMillis - at
            assertTrue(moved in 600..1_100, "$name at twice the speed moved $moved ms in 400 ms")
            player.pause()
            assertFalse(player.playing)
            val paused = player.positionMillis
            Thread.sleep(200)
            assertEquals(paused, player.positionMillis, "$name stays where it was paused")
            player.close()
            player.close()
        }
        assertEquals(before, MacAudioPlayer.live.get(), "every player was let go")
    }

    @Test
    fun aClipPlayedToItsEndStopsAtItsStart() {
        if (!MacVideo.available) return
        val player = assertNotNull(open(stored("clip.m4a"), AudioKind.M4A))
        player.play()
        player.seek(4_700)
        waitFor("it ends") { !player.playing }
        assertEquals(0, player.positionMillis)
        player.close()
    }

    @Test
    fun aFileThatIsNoSoundOrIsMissingHasNoPlayer() {
        if (!MacVideo.available) return
        val before = MacAudioPlayer.live.get()
        assertNull(open(stored("not-sound.mp3"), AudioKind.MP3))
        assertNull(open(File(System.getProperty("java.io.tmpdir"), "no-such-clip").path, AudioKind.MP3))
        assertEquals(before, MacAudioPlayer.live.get())
    }

    /** Why an Ogg file keeps the plain file card: macOS's player reads its length, then will not play it. */
    @Test
    fun oggOpensButDoesNotPlayOnAMac() {
        if (!MacVideo.available) return
        val objc = Native.load("objc", MacAudioPlayer.AudioObjC::class.java)
        fun yes(p: Pointer, selector: String) = Pointer.nativeValue(MacVideo.send(p, selector)) and 0xff != 0L
        for (name in listOf("vorbis.ogg", "opus.ogg")) {
            val made = assertNotNull(MacVideo.pool { objc.objc_msgSend(MacVideo.send(MacVideo.cls("AVAudioPlayer"), "alloc"), MacVideo.sel("initWithContentsOfURL:fileTypeHint:error:"), MacVideo.url(stored(name)), null, null) }, name)
            MacVideo.o.objc_msgSend(made, MacVideo.sel("setVolume:"), 0f)
            assertEquals(5.0, MacVideo.number(made, "duration"), 0.05, name)
            assertFalse(yes(made, "prepareToPlay"), name)
            assertFalse(yes(made, "play"), name)
            MacVideo.send(made, "release")
            assertNull(open(stored(name), AudioKind.OGG), name)
        }
        assertFalse(playsHere(AudioKind.OGG))
    }

    /** The player reads the file as it plays: a file of 200 MB does not make the app 200 MB larger. */
    @Test
    fun aLargeFileIsNotReadIntoMemory() {
        if (!MacVideo.available) return
        val file = File.createTempFile("art_", "").apply { deleteOnExit() }
        writeSilentWav(file, seconds = 1_300)
        assertTrue(file.length() > 200_000_000)
        val before = residentMegabytes()
        val player = assertNotNull(open(file.path, AudioKind.WAV))
        player.play()
        player.seek(1_000_000)
        Thread.sleep(500)
        val during = residentMegabytes()
        player.close()
        val megabytes = file.length() / 1_000_000
        file.delete()
        println("Resident memory before: $before MB, while a $megabytes MB file plays: $during MB")
        assertTrue(during - before < 40, "grew by ${during - before} MB")
    }

    /** 44.1 kHz stereo 16-bit silence, written a piece at a time. */
    private fun writeSilentWav(file: File, seconds: Int) {
        val data = seconds * 44_100L * 4
        RandomAccessFile(file, "rw").use { out ->
            fun int(v: Long) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun short(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            out.writeBytes("RIFF"); int(36 + data); out.writeBytes("WAVEfmt "); int(16); short(1); short(2); int(44_100); int(44_100L * 4); short(4); short(16)
            out.writeBytes("data"); int(data)
            out.setLength(44 + data)
        }
    }
}

/** This process's resident memory, as the system counts it. */
internal fun residentMegabytes(): Long {
    val pid = ProcessHandle.current().pid()
    val rss = ProcessBuilder("ps", "-o", "rss=", "-p", pid.toString()).start().inputStream.bufferedReader().readText().trim().toLong()
    return rss / 1024
}

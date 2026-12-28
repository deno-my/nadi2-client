package com.nadi2.client.ui.meetings

import com.nadi2.client.data.meetings.MeetingAudio
import com.nadi2.client.data.meetings.MeetingSound
import com.nadi2.client.ui.onMac
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** What a Mac does for a recording, but for the microphone itself. */
class MacRecordingTest {
    /** [seconds] of a tone and noise, as the microphone gives them. */
    private fun tone(seconds: Int) = ByteArray(seconds * 32_000).also { all ->
        val noise = Random(1)
        for (i in 0 until all.size / 2) (sin(2 * PI * 440 * i / 16_000) * 6_000 + noise.nextInt(-6_000, 6_000)).toInt().let {
            all[i * 2] = it.toByte()
            all[i * 2 + 1] = (it shr 8).toByte()
        }
    }

    private fun run(vararg command: String): Pair<Int, String> {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val said = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS))
        return process.exitValue() to said
    }

    @Test
    fun recordingsStayOutOfTimeMachine() {
        assumeTrue(onMac)
        val home = Files.createTempDirectory(File("build/tmp").apply { mkdirs() }.toPath(), "backup").toFile()
        try {
            val folder = File(home, "Nadi Bot/meetings")
            assertTrue(meetingDisk(folder).write("a/b.json", byteArrayOf(1)))
            // Its own mark, as a folder of a build can be left out with all that is around it.
            assertTrue("com_apple_backup_excludeItem" in run("/usr/bin/xattr", folder.path).second)
            assertTrue("[Excluded]" in run("/usr/bin/tmutil", "isexcluded", folder.path).second)
        } finally {
            home.deleteRecursively()
        }
    }

    @Test
    fun soundBecomesAFileThatMacOsPlays() {
        assumeTrue(onMac)
        val sounds = mutableListOf<MeetingSound>()
        assertNotNull(AacEncoder.create()).use { encoder ->
            val packed = PackedSound(encoder::encode, sounds::add)
            // In lengths that have nothing to do with a packet's.
            val all = tone(20)
            for (at in all.indices step 3_002) packed.add(all.copyOfRange(at, minOf(all.size, at + 3_002)), minOf(3_002, all.size - at))
            packed.finish()
        }
        assertTrue(sounds.size in 311..314, "${sounds.size} packets for 312.5")
        assertTrue(sounds.all { it.peak in 11_000..12_100 && it.level > 0.5f })
        val stored = sounds.map { it.bytes }.reduce { all, one -> all + one }
        assertTrue(stored.size * 8 / 20 in 40_000..56_000, "about 48 kbps, not ${stored.size * 8 / 20}")

        val folder = Files.createTempDirectory(File("build/tmp").apply { mkdirs() }.toPath(), "meeting").toFile()
        try {
            val file = File(folder, "all.m4a").apply { writeBytes(MeetingAudio.m4a(stored)) }
            val (_, info) = run("/usr/bin/afinfo", file.path)
            assertTrue("16000 Hz" in info && "aac" in info, info)
            val wav = File(folder, "all.wav")
            val (status, said) = run("/usr/bin/afconvert", "-f", "WAVE", "-d", "LEI16@16000", file.path, wav.path)
            assertEquals(0, status, said)
            assertTrue(wav.length() in 620_000L..660_000L, "all 20 seconds are there: ${wav.length()}")
            // A piece from the middle is a file by itself, as the words are asked for by piece.
            val piece = File(folder, "piece.m4a").apply { writeBytes(MeetingAudio.m4a(sounds.subList(78, 156).map { it.bytes }.reduce { all, one -> all + one })) }
            assertEquals(0, run("/usr/bin/afconvert", "-f", "WAVE", "-d", "LEI16@16000", piece.path, wav.path).first)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun theMacStaysAwakeOnlyWhileItRecords() {
        assumeTrue(onMac)
        val mine = "caffeinate -i -w ${ProcessHandle.current().pid()}"
        fun held() = run("/bin/ps", "-axo", "command").second.lines().any { it.endsWith(mine) }
        val release = keepMacAwake()
        try {
            assertTrue(held())
        } finally {
            release()
        }
        repeat(50) { if (held()) Thread.sleep(50) }
        assertTrue(!held())
    }

    @Test
    fun recordingsAreInTheirOwnFolderThatOnlyThePersonOpens() {
        val home = mapOf("user.home" to "/Users/a")
        assertEquals(File("/Users/a/Library/Application Support/Nadi Bot/meetings"), meetingFolder(home::get))
        assertNull(meetingFolder((home + ("nadi2.cacheDir" to "x"))::get), "a test run keeps none by itself")
        assumeTrue(onMac)
        val root = File(Files.createTempDirectory(File("build/tmp").apply { mkdirs() }.toPath(), "own").toFile(), "meetings")
        try {
            assertTrue(com.nadi2.client.ui.offline.FolderOfflineDisk(root).write("a/b", byteArrayOf(1)))
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(root.toPath())))
        } finally {
            root.parentFile.deleteRecursively()
        }
    }
}

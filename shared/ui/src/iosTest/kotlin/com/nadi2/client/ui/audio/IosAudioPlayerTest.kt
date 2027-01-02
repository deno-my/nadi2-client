@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.AVFAudio.AVAudioPlayer
import platform.Foundation.NSFileManager
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID

/**
 * The iPhone's own player with real files, on a simulator. A test runs as a program of its own and
 * not as an app, and there the player reads how long a file is but plays none, not even a WAV: these
 * try what does not need sound. The Mac's tests play the same files.
 */
class IosAudioPlayerTest {
    /** The test files of the JVM tests: this runs from shared/ui/build/bin/iosSimulatorArm64/debugTest. */
    private fun stored(name: String): String {
        val binary = NSProcessInfo.processInfo.arguments.first() as String
        val source = binary.substringBefore("/build/bin/") + "/src/jvmTest/resources/audio/$name"
        assertTrue(NSFileManager.defaultManager.fileExistsAtPath(source), source)
        // As the app keeps a chat's file: named by its id alone.
        val copy = NSTemporaryDirectory() + "art_" + NSUUID().UUIDString
        assertTrue(NSFileManager.defaultManager.copyItemAtPath(source, copy, null))
        return copy
    }

    @Test
    fun theFilesAreReadWhereTheyLieWithoutAnEnding() {
        for ((name, kind) in listOf("clip.mp3" to AudioKind.MP3, "clip.m4a" to AudioKind.M4A, "clip.wav" to AudioKind.WAV)) {
            val player = AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(stored(name)), fileTypeHint = kind.appleType, error = null)
            assertEquals(5.0, player.duration, 0.06, name)
            player.stop()
        }
    }

    @Test
    fun aFileThatIsNoSoundOrIsMissingHasNoPlayerAndNothingIsLeft() = runBlocking {
        val before = IosAudioPlayer.live.value
        // The initializer answers nil for the first, which the constructor throws: it is caught.
        assertNull(openAudio(stored("not-sound.mp3"), AudioKind.MP3))
        assertNull(openAudio(NSTemporaryDirectory() + "no-such-clip", AudioKind.MP3))
        repeat(50) { openAudio(stored("clip.m4a"), AudioKind.M4A)?.close() }
        assertEquals(before, IosAudioPlayer.live.value)
    }

    @Test
    fun oggVorbisIsNotEvenRead() {
        assertNull(runCatching { AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(stored("vorbis.ogg")), fileTypeHint = null, error = null) }.getOrNull())
        assertFalse(playsHere(AudioKind.OGG))
    }
}

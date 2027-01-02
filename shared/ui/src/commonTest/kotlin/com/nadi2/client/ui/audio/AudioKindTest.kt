package com.nadi2.client.ui.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class AudioKindTest {
    @Test
    fun theTypeDecidesFirst() {
        assertEquals(AudioKind.MP3, audioKindOf("voice.bin", "audio/mpeg"))
        assertEquals(AudioKind.WAV, audioKindOf("take", "audio/x-wav"))
        assertEquals(AudioKind.M4A, audioKindOf("memo.dat", "audio/mp4; codecs=mp4a.40.2"))
        assertEquals(AudioKind.OGG, audioKindOf("note", "Audio/OGG"))
        // A type that says what the file is wins over its name.
        assertNull(audioKindOf("notes.mp3", "text/plain"))
        assertNull(audioKindOf("song.mp3", "audio/flac"))
        assertNull(audioKindOf("clip.mp3", "video/mp4"))
    }

    @Test
    fun theEndingDecidesWhereTheTypeSaysNothing() {
        assertEquals(AudioKind.MP3, audioKindOf("launch-voiceover.MP3", "application/octet-stream"))
        assertEquals(AudioKind.M4A, audioKindOf("memo.m4a", ""))
        assertEquals(AudioKind.WAV, audioKindOf("a.b.wav", "binary/octet-stream"))
        assertEquals(AudioKind.OGG, audioKindOf("note.ogg", "application/octet-stream"))
        assertNull(audioKindOf("song.flac", "application/octet-stream"))
        assertNull(audioKindOf("mp3", ""))
    }

    @Test
    fun theCardSaysTheKindAsPeopleKnowIt() {
        assertEquals(listOf("MP3", "WAV", "M4A", "OGG"), AudioKind.entries.map { it.label })
    }

    @Test
    fun oggNeverGetsAPlayButton() {
        assertFalse(playsHere(AudioKind.OGG))
        assertEquals(audioPlaybackAvailable, playsHere(AudioKind.MP3))
    }

    @Test
    fun takingTheTurnStopsWhoeverHadIt() {
        val turn = SoundTurn()
        val stopped = mutableListOf<String>()
        val a = SoundHolder { stopped += "a" }
        val b = SoundHolder { stopped += "b" }
        turn.take(a)
        turn.take(a)
        assertEquals(emptyList(), stopped)
        turn.take(b)
        assertEquals(listOf("a"), stopped)
        turn.giveBack(a)
        assertEquals(b, turn.holder, "only the one who has it gives it back")
        turn.giveBack(b)
        assertNull(turn.holder)
    }
}

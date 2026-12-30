package com.nadi2.client.data.calls

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.AudioClip
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** A voice whose parts are the words before each `|`. A clip plays until the test lets it end. */
class FakeVoice : CallVoice {
    val prepared = mutableListOf<String>()
    val fetched = mutableListOf<String>()
    val played = mutableListOf<String>()
    val playing = mutableListOf<CompletableDeferred<Nadi2Error?>>()
    var silenced = 0
    var noVoice = false
    val broken = mutableMapOf<String, Nadi2Error>()

    override suspend fun prepare(text: String): Nadi2Result<List<String>?> {
        prepared += text
        broken[text]?.let { return Nadi2Result.Failure(it) }
        return Nadi2Result.Success(if (noVoice) null else text.split('|'))
    }

    override suspend fun clip(part: String): Nadi2Result<AudioClip> {
        fetched += part
        return broken["clip $part"]?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(AudioClip(part.encodeToByteArray(), null))
    }

    override suspend fun play(clip: AudioClip): Nadi2Error? {
        played += clip.bytes.decodeToString()
        val end = CompletableDeferred<Nadi2Error?>().also { playing += it }
        try {
            return end.await()
        } finally {
            if (!end.isCompleted) silenced++
        }
    }

    fun ends(error: Nadi2Error? = null) {
        playing.last().complete(error)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechQueueTest {
    private val voice = FakeVoice()
    private val offline = Nadi2Error.Network("offline")

    private fun TestScope.end(error: Nadi2Error? = null) {
        voice.ends(error)
        runCurrent()
    }

    @Test
    fun textsAreSaidInOrderAndOnePartIsFetchedAhead() = runTest {
        val queue = SpeechQueue(backgroundScope, voice)
        val first = queue.say("One.|Two.|Three.")
        val second = queue.say("Four.")
        runCurrent()
        assertEquals(listOf("One.") to listOf("One.", "Two."), voice.played to voice.fetched)
        end()
        assertEquals(listOf("One.", "Two.") to listOf("One.", "Two.", "Three."), voice.played to voice.fetched)
        end()
        assertFalse(first.isCompleted)
        assertEquals("Three.", voice.played.last())
        end()
        assertNull(first.await())
        assertFalse(second.isCompleted)
        end()
        assertNull(second.await())
        val later = queue.say("Five.")
        runCurrent()
        end()
        assertNull(later.await())
        assertEquals(listOf("One.", "Two.", "Three.", "Four.", "Five."), voice.played)
    }

    @Test
    fun theNextSentenceIsFetchedWhileOnePlays() = runTest {
        val queue = SpeechQueue(backgroundScope, voice)
        val texts = listOf("One.", "Two.", "Three.").map { queue.say(it) }
        runCurrent()
        assertEquals(listOf("One.") to listOf("One.", "Two."), voice.played to voice.fetched)
        assertFalse(texts[0].isCompleted)
        end()
        assertEquals(listOf(true, false, false), texts.map { it.isCompleted })
        assertEquals(listOf("One.", "Two.") to listOf("One.", "Two.", "Three."), voice.played to voice.fetched)
    }

    @Test
    fun stoppingIsSilentAtOnce() = runTest {
        val queue = SpeechQueue(backgroundScope, voice)
        val texts = listOf(queue.say("One."), queue.say("Two."))
        runCurrent()
        queue.stop()
        runCurrent()
        assertEquals(1, voice.silenced)
        assertEquals(listOf(null, null, null), (texts + queue.say("Three.")).map { it.await() })
        assertEquals(listOf("One."), voice.played)
    }

    @Test
    fun whatCameBeforeAFailureIsStillSaid() = runTest {
        voice.broken["Two."] = offline
        val queue = SpeechQueue(backgroundScope, voice)
        val (first, second, third) = listOf(queue.say("One."), queue.say("Two."), queue.say("Three."))
        runCurrent()
        assertFalse(second.isCompleted)
        end()
        assertNull(first.await())
        assertEquals(offline, second.await())
        assertEquals(offline, third.await())
        assertEquals(offline, queue.say("Four.").await())
    }

    @Test
    fun aPartThatCannotBeFetchedOrPlayedFails() = runTest {
        voice.broken["clip One."] = offline
        assertEquals(offline, SpeechQueue(backgroundScope, voice).say("One.|Two.").await())
        assertEquals(listOf("One."), voice.fetched)
        val playing = SpeechQueue(backgroundScope, voice).say("Three.")
        runCurrent()
        end(offline)
        assertEquals(offline, playing.await())
        voice.noVoice = true
        assertTrue(SpeechQueue(backgroundScope, voice).say("Four.").await() is Nadi2Error.Unexpected)
    }
}

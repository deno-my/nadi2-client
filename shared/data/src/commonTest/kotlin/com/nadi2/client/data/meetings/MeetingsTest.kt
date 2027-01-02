package com.nadi2.client.data.meetings

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.voice.MicrophoneUser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class MeetingsTest {
    private val offline = Nadi2Error.Network("Could not reach the server.")

    private fun bench(disk: MemoryOfflineDisk = MemoryOfflineDisk(), server: FakeMeetingServer = FakeMeetingServer(), test: suspend MeetingBench.() -> Unit) = runTest {
        MeetingBench(this, disk, server).apply { signIn() }.test()
    }

    /** Starts recording, with one packet heard. */
    private suspend fun MeetingBench.begin(chat: MeetingChat = NADI): Meeting {
        val started = test.async { meetings.start(chat) }
        test.runCurrent()
        microphone.speak(1)
        test.runCurrent()
        assertNull(started.await())
        return assertNotNull(meetings.current.value)
    }

    private val Meeting.now get() = state.value

    private suspend fun MeetingBench.end(meeting: Meeting, send: Boolean = false) {
        meeting.stop(send)
        test.runCurrent()
    }

    @Test
    fun aMeetingIsRecordedHeardAndSentToItsChat() = bench {
        val meeting = begin()
        assertEquals(MeetingState.Phase.RECORDING, meeting.now.phase)
        assertEquals(1, awake)
        speak(3)
        assertEquals("w0 w1", meeting.now.text, "the words come while it records")
        assertEquals(235 * 64L, meeting.now.millis)
        microphone.speak(20)
        end(meeting, send = true)
        assertEquals("w0 w1 w3", meeting.now.text)
        assertTrue(meeting.now.record.sent && meeting.now.record.ended && !meeting.now.record.interrupted)
        assertEquals(listOf(Triple(NADI, "w0 w1 w3", meeting.id)), server.sent)
        assertEquals(0, awake)
        assertNull(turn.user.value)
        assertEquals(listOf(meeting.id to 255 * 64L), meetings.saved.value?.map { it.record.id to it.millis })
    }

    @Test
    fun stopAndSaveSendsNothing() = bench {
        val meeting = begin()
        speak()
        end(meeting)
        assertTrue(meeting.now.complete && meeting.now.canSend)
        assertEquals(emptyList(), server.sent)
        meetings.seen(meeting)
        assertNull(meetings.current.value)
    }

    @Test
    fun aCrashLosesSecondsAndNotTheMeeting() = runTest {
        val disk = MemoryOfflineDisk()
        val crashed = MeetingBench(this, disk).apply { signIn() }
        val was = crashed.begin()
        crashed.server.hold = CompletableDeferred()
        crashed.speak(4)
        // Nothing is stopped or closed here: another run of the app finds what the disk has.
        val again = MeetingBench(this, disk).apply { signIn() }
        val saved = assertNotNull(again.meetings.saved.value).single()
        assertEquals(was.id, saved.record.id)
        assertTrue(saved.record.interrupted && saved.record.ended)
        assertEquals(4 * 78 * 64L, saved.millis)
        val meeting = assertNotNull(again.meetings.open(was.id))
        assertEquals(TranscriptionPause.NotFinished, meeting.now.pause)
        assertTrue(again.server.heard.isEmpty(), "nothing is asked by itself")
        meeting.retry()
        runCurrent()
        assertTrue(meeting.now.complete)
        assertEquals("w0", meeting.now.text)
    }

    @Test
    fun aFullDiskKeepsWhatItTook() = bench {
        val meeting = begin()
        speak(2)
        disk.capacity = disk.size
        speak(1)
        assertFalse(meeting.now.live)
        assertTrue(meeting.now.record.storageFailed)
        assertFalse(microphone.listening)
        assertEquals(2 * 78 * 64L, meeting.now.millis, "what the disk has, not what was heard")
    }

    @Test
    fun aPhoneCallEndsItAndKeepsTheSound() = bench {
        val meeting = begin()
        speak(1)
        microphone.speak(20)
        microphone.takeAway()
        test.runCurrent()
        assertTrue(meeting.now.record.interrupted)
        assertEquals(99 * 64L, meeting.now.millis)
        assertNotNull(meetings.current.value, "the chats still tell of it")
        assertEquals(0, awake)
    }

    @Test
    fun aMicrophoneThatFallsSilentForGoodIsLost() = bench {
        val meeting = begin()
        speak(1)
        test.advanceTimeBy(4_000)
        assertTrue(meeting.now.live)
        test.advanceTimeBy(3_000)
        test.runCurrent()
        assertFalse(meeting.now.live)
        assertTrue(meeting.now.record.interrupted)
    }

    @Test
    fun aMicrophoneThatDoesNotOpenLeavesNothing() = bench {
        microphone.opens = false
        assertEquals(StartProblem.NoMicrophone, meetings.start(NADI))
        test.runCurrent()
        assertNull(meetings.current.value)
        assertNull(turn.user.value)
        assertEquals(emptyList(), meetings.saved.value)
    }

    @Test
    fun aFailurePausesTheWordsAndNeverTheRecording() = bench {
        val meeting = begin()
        speak(1)
        server.failure = offline
        speak(2)
        assertEquals(TranscriptionPause.Refused(offline), meeting.now.pause)
        speak(3)
        assertEquals(MeetingState.Phase.RECORDING, meeting.now.phase)
        server.failure = null
        meeting.retry()
        test.runCurrent()
        assertNull(meeting.now.pause)
        assertEquals("w0 w1", meeting.now.text)
        end(meeting)
        // Every piece was heard once, and in order. The last packet is too short for a word.
        assertEquals(listOf(0, 78), server.heard)
        assertTrue(meeting.now.complete)
    }

    @Test
    fun wordsThatCouldNotBeSavedAreNotAskedForAgain() = bench {
        val meeting = begin()
        val room = disk.capacity
        server.hold = CompletableDeferred()
        speak(1)
        disk.capacity = disk.size
        server.hold?.complete(Unit)
        test.runCurrent()
        assertEquals(TranscriptionPause.Storage, meeting.now.pause)
        disk.capacity = room
        meeting.retry()
        test.runCurrent()
        assertEquals("w0", meeting.now.text)
        assertEquals(listOf(0), server.heard)
    }

    @Test
    fun aPauseTakesBackStopAndSend() = bench {
        val meeting = begin()
        server.failure = offline
        speak(1)
        end(meeting, send = true)
        assertFalse(meeting.now.sendWhenDone)
        server.failure = null
        meeting.retry()
        test.runCurrent()
        assertTrue(meeting.now.complete)
        assertEquals(emptyList(), server.sent)
    }

    @Test
    fun stopAndSendCanBeTakenBackWhileTheWordsCome() = bench {
        val meeting = begin()
        server.hold = CompletableDeferred()
        speak(1)
        end(meeting, send = true)
        assertTrue(meeting.now.sendWhenDone)
        meeting.cancelSend()
        server.hold?.complete(Unit)
        test.runCurrent()
        assertTrue(meeting.now.complete)
        assertEquals(emptyList(), server.sent)
    }

    @Test
    fun silenceIsNeverSentAnywhere() = bench {
        val meeting = begin()
        speak(2, peak = 0)
        assertTrue(meeting.now.quiet)
        speak(2, peak = 0)
        assertEquals(listOf(0), server.heard, "only the piece with the first word")
        speak(1)
        assertFalse(meeting.now.quiet)
        end(meeting, send = true)
    }

    @Test
    fun aRetrySendsOnlyThePartsTheChatDoesNotHave() = bench {
        val words = List(30_000) { "word$it" }.joinToString(" ")
        server.words = { words }
        val meeting = begin()
        speak(1)
        server.sendAnswers.addAll(listOf(null, offline))
        end(meeting, send = true)
        assertEquals(SendProblem.Refused(offline), meeting.now.sendProblem)
        assertFalse(meeting.now.record.sent)
        meeting.send()
        test.runCurrent()
        assertTrue(meeting.now.record.sent)
        val nonces = server.sent.map { it.third }
        assertEquals(meeting.id, nonces[0])
        assertEquals(nonces[1], nonces[2], "the part whose answer was lost has the same nonce")
        assertEquals(nonces.size - 1, nonces.toSet().size)
        assertEquals(meeting.now.text, server.sent.distinctBy { it.third }.joinToString("") { it.second })
    }

    @Test
    fun itGoesToNoOtherChat() = bench {
        val meeting = begin()
        speak(1)
        end(meeting)
        for (other in listOf(NADI.copy(threadId = "another"), NADI.copy(privacy = ChatPrivacy.SHARED), NADI.copy(privacy = null))) {
            server.now = Nadi2Result.Success(other)
            meeting.send()
            test.runCurrent()
            assertEquals(SendProblem.ChatMoved(maybeSent = false), meeting.now.sendProblem)
        }
        assertEquals(emptyList(), server.sent)
        server.now = null
        server.sendAnswers += Nadi2Error.Http(409, "", "CHAT_MOVED")
        meeting.send()
        test.runCurrent()
        assertEquals(SendProblem.ChatMoved(maybeSent = false), meeting.now.sendProblem)
        assertEquals(1, meetings.saved.value?.size, "the recording stays")
    }

    @Test
    fun aChatThatMovedAfterALostAnswerMayHaveTheTranscript() = bench {
        val meeting = begin()
        speak(1)
        server.sendAnswers += offline
        end(meeting, send = true)
        assertEquals(SendProblem.Refused(offline), meeting.now.sendProblem)
        // The server checks the chat before it looks whether it has the message.
        server.sendAnswers += Nadi2Error.Http(409, "", "CHAT_MOVED")
        meeting.send()
        test.runCurrent()
        assertEquals(SendProblem.ChatMoved(maybeSent = true), meeting.now.sendProblem)
        // Also in another run of the app, and when the app sees by itself that the chat moved.
        val later = MeetingBench(test, disk, server).apply { signIn() }
        val again = assertNotNull(later.meetings.open(meeting.id))
        server.now = Nadi2Result.Success(NADI.copy(threadId = "another"))
        again.send()
        test.runCurrent()
        assertEquals(SendProblem.ChatMoved(maybeSent = true), again.now.sendProblem)
    }

    @Test
    fun aChatThatChangedSinceThePersonAgreedIsShownAgainFirst() = bench {
        val shared = NADI.copy(privacy = ChatPrivacy.SHARED, threadId = "thread-shared")
        server.now = Nadi2Result.Success(shared)
        assertEquals(StartProblem.ChatChanged(shared), meetings.start(NADI))
        assertNull(turn.user.value)
        assertEquals(shared, begin(shared).now.record.chat)
    }

    @Test
    fun nothingIsSentWhenWhoReadsTheChatIsNotKnown() = bench {
        val meeting = NADI.copy(privacy = null).let { server.now = Nadi2Result.Success(it); begin(it) }
        speak(1)
        end(meeting, send = true)
        assertTrue(meeting.now.complete)
        assertFalse(meeting.now.canSend)
        meeting.send()
        test.runCurrent()
        assertEquals(emptyList(), server.sent)
    }

    @Test
    fun consentIsAskedBeforeTheMicrophone() = bench {
        server.consent = Nadi2Error.Http(403, AiConsent.NEEDED, AiConsent.CODE)
        assertEquals(StartProblem.NoConsent, meetings.start(NADI))
        assertEquals(0, microphone.asked)
        assertNull(turn.user.value)
        // Without a connection there is nobody to ask, and the meeting would be lost.
        server.consent = offline
        begin()
    }

    @Test
    fun oneThingListensAtATime() = bench {
        assertTrue(turn.take(MicrophoneUser.DICTATION))
        assertEquals(StartProblem.MicrophoneInUse, meetings.start(NADI))
        turn.giveBack(MicrophoneUser.DICTATION)
        val meeting = begin()
        assertFalse(turn.take(MicrophoneUser.DICTATION))
        assertEquals(StartProblem.MicrophoneInUse, meetings.start(NADI.copy(botId = "other")))
        assertEquals(meeting, meetings.current.value)
        end(meeting)
        assertTrue(turn.take(MicrophoneUser.DICTATION))
    }

    @Test
    fun signingOutKeepsRecordingsForTheSamePersonOnTheSameServer() = bench {
        val meeting = begin()
        speak(2)
        meetings.signedOut()
        assertFalse(microphone.listening)
        assertNull(meetings.saved.value)
        assertNull(meetings.current.value)

        server.user = Nadi2Result.Success("someone else")
        signIn("t2")
        assertEquals(emptyList(), meetings.saved.value)
        assertNull(meetings.open(meeting.id))
        meetings.signedOut()

        server.user = Nadi2Result.Success("me")
        signIn("t3", at = "https://two.test")
        assertEquals(emptyList(), meetings.saved.value)
        meetings.signedOut()

        signIn("t4")
        assertEquals(listOf(meeting.id), meetings.saved.value?.map { it.record.id })
        assertFalse(meetings.saved.value!!.single().record.interrupted, "it was stopped, not cut off")
    }

    @Test
    fun recordingsMadeAtTheFormerAddressAreThereAtTheNewOne() = bench {
        meetings.signedOut()
        signIn("old", at = "https://nadi2.com")
        val meeting = begin()
        speak(1)
        end(meeting)
        meetings.signedOut()

        server.user = Nadi2Result.Success("someone else")
        signIn("t2", at = "https://nadi.bot")
        assertEquals(emptyList(), meetings.saved.value)
        meetings.signedOut()

        server.user = Nadi2Result.Success("me")
        signIn("t3", at = "https://nadi2.com.evil.test")
        assertEquals(emptyList(), meetings.saved.value)
        meetings.signedOut()

        signIn("t4", at = "https://nadi.bot")
        val newer = begin()
        speak(1)
        end(newer)
        assertEquals(listOf(newer.id, meeting.id), meetings.saved.value?.map { it.record.id })
        assertEquals("w0", assertNotNull(meetings.open(meeting.id)).now.text)

        // Also in the next run, which asks nobody whose they are.
        val later = MeetingBench(test, disk, FakeMeetingServer().apply { user = Nadi2Result.Failure(offline) }).apply { signIn("t4", at = "https://nadi.bot") }
        later.meetings.delete(assertNotNull(later.meetings.open(meeting.id)))
        test.runCurrent()
        assertEquals(listOf(newer.id), later.meetings.saved.value?.map { it.record.id })
        assertFalse(disk.paths.any { meeting.id in it })
    }

    @Test
    fun aKnownSignInFindsItsRecordingsWithoutAConnection() = runTest {
        val disk = MemoryOfflineDisk()
        MeetingBench(this, disk).run {
            signIn()
            val meeting = begin()
            speak(1)
            end(meeting)
        }
        val later = MeetingBench(this, disk, FakeMeetingServer().apply { user = Nadi2Result.Failure(offline) }).apply { signIn() }
        assertEquals(1, later.meetings.saved.value?.size)
        assertEquals(StartProblem.Refused(offline), MeetingBench(this, disk, FakeMeetingServer().apply { user = Nadi2Result.Failure(offline) }).apply { signIn("other") }.meetings.start(NADI))
    }

    @Test
    fun aStartThatIsGivenUpNeverListens() = bench {
        server.holdLook = CompletableDeferred()
        val start = test.launch { meetings.start(NADI) }
        test.runCurrent()
        start.cancel()
        server.holdLook?.complete(Unit)
        test.runCurrent()
        assertFalse(microphone.listening)
        assertNull(turn.user.value)
        server.holdLook = null

        // The microphone is open already, and was not heard yet.
        val late = test.launch { meetings.start(NADI) }
        test.runCurrent()
        assertTrue(microphone.listening)
        late.cancel()
        test.runCurrent()
        assertFalse(microphone.listening)
        assertNull(meetings.current.value)
        assertNull(turn.user.value)
        assertEquals(1, disk.paths.size, "the account's card")
        end(begin().also { speak(1) })
    }

    @Test
    fun aStartThatOutlastsItsAccountRecordsForNobody() = bench {
        server.holdLook = CompletableDeferred()
        val start = test.async { meetings.start(NADI) }
        test.runCurrent()
        meetings.signedOut()
        server.user = Nadi2Result.Success("other")
        signIn("t2")
        server.holdLook?.complete(Unit)
        test.runCurrent()
        assertFalse(microphone.listening)
        assertEquals(StartProblem.Refused(Nadi2Error.Unauthorized()), start.await())
        assertNull(meetings.current.value)
        assertNull(turn.user.value)
        assertTrue(disk.paths.all { it.endsWith("account.json") }, "${disk.paths}")
    }

    @Test
    fun aNewPasswordWhileItStartsChangesNothing() = bench {
        server.holdLook = CompletableDeferred()
        val start = test.async { meetings.start(NADI) }
        test.runCurrent()
        signIn("t2")
        server.holdLook?.complete(Unit)
        test.runCurrent()
        microphone.speak(1)
        test.runCurrent()
        assertNull(start.await())
        assertTrue(microphone.listening)
    }

    @Test
    fun aNewPasswordDoesNotStopTheMeeting() = bench {
        val meeting = begin()
        signIn("t2")
        speak(1)
        assertTrue(meeting.now.live)
        assertEquals(meeting, meetings.current.value)
        end(meeting)
        assertEquals(1, meetings.saved.value?.size)
    }

    @Test
    fun deletingTheAccountDeletesItsRecordingsAndNoOthers() = bench {
        end(begin().also { speak(1) })
        meetings.signedOut()
        server.user = Nadi2Result.Success("other")
        signIn("t2")
        begin()
        speak(1)
        meetings.deleteAll()
        assertFalse(microphone.listening)
        signIn("t2")
        assertEquals(emptyList(), meetings.saved.value)
        meetings.signedOut()
        server.user = Nadi2Result.Success("me")
        signIn("t3")
        assertEquals(1, meetings.saved.value?.size)
    }

    @Test
    fun aDeletedRecordingLeavesNothing() = bench {
        val meeting = begin()
        speak(3)
        end(meeting)
        assertNotNull(meeting.export(EXPORTED))
        meetings.delete(meeting)
        test.runCurrent()
        assertEquals(emptyList(), meetings.saved.value)
        assertEquals(1, disk.paths.size, "the account's card")
    }

    @Test
    fun theExportIsAllOfTheSound() = bench {
        val meeting = begin()
        speak(3)
        end(meeting)
        val path = assertNotNull(meeting.export(EXPORTED)).removePrefix("offline:")
        assertTrue(path.endsWith("/${meeting.id}/export/$EXPORTED"), "under its own name, so that nobody copies it to hand it on: $path")
        val file = assertNotNull(disk.read(path))
        assertEquals("ftyp", file.decodeToString(4, 8))
        assertEquals(235 * 4 + MeetingAudio.m4aHead(List(235) { 4 }).size, file.size)
    }

    private companion object {
        const val EXPORTED = "Meeting 2026-12-27 09.00.m4a"
    }
}

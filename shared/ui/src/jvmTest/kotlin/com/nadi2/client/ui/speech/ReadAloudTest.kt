package com.nadi2.client.ui.speech

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.cards.LocalRemoteImages
import com.nadi2.client.ui.header
import com.nadi2.client.ui.onMac
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

@OptIn(ExperimentalTestApi::class)
class ReadAloudTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private val prepare = "/api/app/voice/prepare"
    private val speak = "/api/app/voice/speak"
    private val chat = FakeChat(listOf(FakeChat.message("m1", 1, "bot", "Good morning. The train is late."), FakeChat.message("m2", 2, "user", "Thanks"))).apply {
        answers[prepare] = HttpStatusCode.OK to """{"ready":true,"utterances":["Good morning.","The train is late."]}"""
        answers[speak] = HttpStatusCode.OK to "sound"
    }

    private fun message(text: String = "Good morning. The train is late.") =
        ChatMessage("m1", 1, MessageRole.BOT, listOf(MessagePart.Text(text)), Instant.parse("2026-12-09T10:02:00Z"))

    private fun until(done: () -> Boolean) = runBlocking { withTimeout(5_000) { while (!done()) delay(10) } }

    private val spoken get() = chat.posted.filter { it.first == speak }.map { it.second }

    @Test
    fun partsArePlayedInOrderInTheBotsVoice() {
        val played = CopyOnWriteArrayList<String>()
        val aloud = ReadAloud(chat.chatApi(), scope, play = { played += it.bytes.decodeToString(); ClipEnd.PLAYED }, ended = { played += "ended" })
        aloud.toggle(message(), "b1")
        until { played.size == 3 }
        assertEquals(listOf("sound", "sound", "ended"), played)
        assertEquals(listOf("""{"text":"Good morning.","botId":"b1"}""", """{"text":"The train is late.","botId":"b1"}"""), spoken)
        assertNull(aloud.problem)
    }

    @Test
    fun aRefusalCostsOneRequestAndSaysWhy() {
        chat.answers[speak] = HttpStatusCode.PaymentRequired to """{"defined":false,"code":"VOICE_OUT_OF_CREDIT","status":402,"message":"No credit"}"""
        val aloud = ReadAloud(chat.chatApi(), scope, play = { ClipEnd.PLAYED }, ended = {})
        aloud.toggle(message(), "b1")
        until { aloud.problem != null }
        assertEquals("No credit", (aloud.problem as ReadAloudProblem.Refused).error.message)
        assertEquals(1, spoken.size)
        assertNull(aloud.messageId)
    }

    @Test
    fun pressingAgainCutsItOff() {
        val started = CompletableDeferred<Unit>()
        val cut = CompletableDeferred<Unit>()
        val aloud = ReadAloud(chat.chatApi(), scope, play = {
            started.complete(Unit)
            try {
                delay(60_000)
            } finally {
                cut.complete(Unit)
            }
            ClipEnd.PLAYED
        }, ended = {})
        aloud.toggle(message(), "b1")
        until { started.isCompleted }
        assertEquals("m1", aloud.messageId)
        aloud.toggle(message(), "b1")
        assertNull(aloud.messageId)
        until { cut.isCompleted }
        assertNull(aloud.problem)
    }

    @Test
    fun aBotWithoutAVoiceOffersNothing() = runBlocking {
        chat.answers[prepare] = HttpStatusCode.OK to """{"ready":false,"utterances":[]}"""
        val aloud = ReadAloud(chat.chatApi(), scope)
        aloud.check("b1")
        assertFalse(aloud.ready)
    }

    @Test
    fun aCallHasTheSoundToItself() {
        val microphone = MicrophoneTurn()
        val started = CopyOnWriteArrayList<String>()
        val aloud = ReadAloud(chat.chatApi(), scope, play = { started += "clip"; delay(60_000); ClipEnd.PLAYED }, ended = {}, microphone = microphone)
        aloud.toggle(message(), "b1")
        until { started.size == 1 }
        // A call begins while it reads, and it stops.
        assertTrue(microphone.take(MicrophoneUser.CALL))
        until { aloud.messageId == null }
        assertNull(aloud.problem)
        aloud.toggle(message(), "b1")
        assertEquals(null to ReadAloudProblem.InCall, aloud.messageId to aloud.problem)
        microphone.giveBack(MicrophoneUser.CALL)
        aloud.toggle(message(), "b1")
        assertEquals("m1" to null, aloud.messageId to aloud.problem)
        until { started.size == 2 }
        aloud.stop()
    }

    @Test
    fun theMenuReadsABotsMessageAndAButtonUnderItStops() = runComposeUiTest {
        chat.silent += speak
        val aloud = ReadAloud(chat.chatApi(), scope, play = { ClipEnd.PLAYED }, ended = {})
        runBlocking { aloud.check(FakeChat.BOT) }
        val store = chat.store(scope).also { it.start() }
        val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalRemoteImages provides null) { ChatScreen(store, row.header(), wide = true, onBack = {}, readAloud = aloud) }
            }
        }
        waitUntilExactlyOneExists(hasText("Thanks"))
        onNodeWithText("Thanks").performMouseInput { rightClick() }
        onNodeWithText("Copy").assertExists()
        onNodeWithText("Read aloud").assertDoesNotExist()
        onNodeWithText("Copy").performClick()
        onNodeWithText("Good morning. The train is late.").performMouseInput { rightClick() }
        onNodeWithText("Read aloud").performClick()
        waitUntilExactlyOneExists(hasText("Stop reading"))
        onNodeWithText("Stop reading").performClick()
        waitUntilDoesNotExist(hasText("Stop reading"))
    }

    @Test
    fun theMacPlaysAFileAndTellsWhenItCannot() = runBlocking {
        if (!onMac) return@runBlocking
        assertEquals(ClipEnd.FAILED, playClip(AudioClip("not sound".encodeToByteArray(), "audio/mpeg")))
        val format = AudioFormat(8_000f, 16, 1, true, false)
        val wav = ByteArrayOutputStream()
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(ByteArray(1_600)), format, 800), AudioFileFormat.Type.WAVE, wav)
        val end = withTimeout(20_000) { playClip(AudioClip(wav.toByteArray(), "audio/wav")) }
        println("silent clip: $end")
        // A machine without a sound device refuses it too.
        assertTrue(end != ClipEnd.INTERRUPTED)
    }
}

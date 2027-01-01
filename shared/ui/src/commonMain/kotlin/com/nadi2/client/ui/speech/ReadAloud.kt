package com.nadi2.client.ui.speech

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.speech
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Why a message could not be read aloud. */
sealed interface ReadAloudProblem {
    /** The server has no voice for this bot. */
    data object NoVoice : ReadAloudProblem

    data object CannotPlay : ReadAloudProblem

    /** A call has the sound. */
    data object InCall : ReadAloudProblem

    data class Refused(val error: Nadi2Error) : ReadAloudProblem
}

/** Reads a chat's messages aloud in their bot's voice, one message at a time. Used from the main thread. */
@Stable
class ReadAloud(
    private val api: ChatApi,
    private val scope: CoroutineScope,
    speed: () -> Float = { 1f },
    private val play: suspend (AudioClip) -> ClipEnd = { playClip(it, speed) },
    private val ended: () -> Unit = ::speechEnded,
    private val microphone: MicrophoneTurn = MicrophoneTurn.device,
) {
    /** A voice is set up for the chat's bot. Until that is known, nothing offers to read. */
    var ready by mutableStateOf(false)
        private set

    /** The message being read. */
    var messageId: String? by mutableStateOf(null)
        private set

    /** The last reading stopped because of this. */
    var problem: ReadAloudProblem? by mutableStateOf(null)
        private set
    private var reading: Job? = null

    /** Asks whether [botId] has a voice, by preparing a word for it. */
    suspend fun check(botId: String?) {
        ready = api.prepareSpeech("OK", botId).getOrNull() != null
    }

    /** Reads [message], or stops when it is the one being read. */
    fun toggle(message: ChatMessage, botId: String?) {
        if (messageId == message.id) stop() else say(message.id, message.speech, botId)
    }

    /** Reads [text], which goes by [id], in place of what is being read. */
    fun say(id: String, text: String, botId: String?) {
        stop()
        if (text.isEmpty()) return
        if (microphone.user.value == MicrophoneUser.CALL) {
            problem = ReadAloudProblem.InCall
            return
        }
        problem = null
        messageId = id
        val dictating = microphone.user.value == MicrophoneUser.DICTATION
        reading = scope.launch {
            val call = launch {
                // Dictation that begins outside this chat must not hear it either.
                microphone.user.first { it == MicrophoneUser.CALL || it == MicrophoneUser.DICTATION && !dictating }
                stop()
            }
            val failure = read(text, botId)
            call.cancel()
            messageId = null
            problem = failure
            ended()
        }
    }

    fun stop() {
        val was = reading ?: return
        reading = null
        messageId = null
        if (was.isActive) {
            was.cancel()
            ended()
        }
    }

    fun problemShown() {
        problem = null
    }

    private suspend fun read(text: String, botId: String?): ReadAloudProblem? = coroutineScope {
        val parts = when (val prepared = api.prepareSpeech(text, botId)) {
            is Nadi2Result.Failure -> return@coroutineScope ReadAloudProblem.Refused(prepared.error)
            is Nadi2Result.Success -> prepared.value ?: return@coroutineScope ReadAloudProblem.NoVoice
        }
        var next: Deferred<Nadi2Result<AudioClip>>? = null
        for ((i, part) in parts.withIndex()) {
            val clip = when (val made = next?.await() ?: api.speak(part, botId)) {
                is Nadi2Result.Failure -> return@coroutineScope ReadAloudProblem.Refused(made.error)
                is Nadi2Result.Success -> made.value
            }
            // The next one is made while this one plays, and only now: a refusal costs one request.
            next = parts.getOrNull(i + 1)?.let { async { api.speak(it, botId) } }
            when (play(clip)) {
                ClipEnd.PLAYED -> Unit
                ClipEnd.INTERRUPTED -> {
                    next?.cancel()
                    return@coroutineScope null
                }
                ClipEnd.FAILED -> {
                    next?.cancel()
                    return@coroutineScope ReadAloudProblem.CannotPlay
                }
            }
        }
        null
    }
}

/** The open chat's [ReadAloud]; null where messages are not read. */
val LocalReadAloud = staticCompositionLocalOf<ReadAloud?> { null }

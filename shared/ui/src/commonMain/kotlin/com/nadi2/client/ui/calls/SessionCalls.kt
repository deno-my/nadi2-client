package com.nadi2.client.ui.calls

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.calls.CallApi
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.calls.Calls
import com.nadi2.client.data.calls.ChatCallWork
import com.nadi2.client.data.calls.TurnCall
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.VoiceApi
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject

/**
 * The calls of who is signed in to [session], which go turn by turn. [audio] makes the sound of one call. They run
 * in [scope], which has one thread and lasts as long as the app, so that no screen that closes ends them.
 */
internal class SessionCalls(
    private val session: SessionManager,
    scope: CoroutineScope,
    private val microphone: MicrophoneTurn,
    private val longestSilence: Duration = CallSession.LONGEST_SILENCE,
    private val audio: () -> CallAudio,
) : CallStarter {
    private val calls = Calls(scope)

    /** Who made the newest call. */
    private var caller: SessionState.SignedIn? = null

    override suspend fun start(bot: ChatRow, chat: ThreadStore, home: CallNeeds): CallStart {
        // The call stays in this space, also when the person looks into another organization.
        val space = bot.spaceId ?: session.homeSpace.value
        val transport = session.appTransport { space }
        val speech = ChatApi(transport)
        val voice = VoiceApi(transport)
        when (val word = speech.prepareSpeech("OK", bot.id)) {
            is Nadi2Result.Failure -> return CallStart.Refused(word.error)
            is Nadi2Result.Success -> if (word.value == null) return CallStart.NoVoice
        }
        when (val settings = voice.settings(ofSpace = true)) {
            is Nadi2Result.Failure -> return CallStart.Refused(settings.error)
            is Nadi2Result.Success -> if (!settings.value.transcribe) return CallStart.NoVoice
        }
        // Before the microphone: who does not want to share their voice is not asked for it.
        session.consent.check(transport, space, "POST", "/voice/transcribe", JsonObject(emptyMap()))?.let { return CallStart.Refused(it) }
        val sound = audio()
        if (!sound.allowed()) return CallStart.NoMicrophone
        val id = CallApi.newCallId()
        val turns = TurnCall(sound, voice, speech, bot.id, id, home.speed, home.language)
        val call = CallSession(
            id, chat.state, ChatCallWork(session.appApi { space }, CallApi(transport), bot.id, id) { chat.threadId },
            voice = turns, ears = turns, tell = home.tell, device = turns, microphone = microphone, longestSilence = longestSilence,
        )
        caller = session.state.value as? SessionState.SignedIn
        calls.start(call)
        return CallStart.Began(call)
    }

    override val busy: Boolean get() = calls.busy

    override suspend fun hangUpFirst() = calls.hangUpFirst()

    override fun leave() {
        val before = caller ?: return
        val now = session.state.value as? SessionState.SignedIn
        // Somebody else may be next here, and nothing of this call may be sent as theirs.
        val same = now != null && now.config == before.config && (now.token == before.token || now.replaces == before.token)
        if (same) calls.current.value?.hangUp() else calls.drop()
    }
}

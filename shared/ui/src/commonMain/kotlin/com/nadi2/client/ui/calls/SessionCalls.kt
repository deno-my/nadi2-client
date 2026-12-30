package com.nadi2.client.ui.calls

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.calls.CallApi
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.calls.Calls
import com.nadi2.client.data.calls.ChatCallWork
import com.nadi2.client.data.calls.LiveLine
import com.nadi2.client.data.calls.TurnCall
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.VoiceApi
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject

/**
 * The calls of who is signed in to [session]. One is live when the voice in the settings can do that, and goes turn
 * by turn otherwise. [audio] makes the sound of one call. They run in [scope], which has one thread and lasts as
 * long as the app, so that no screen that closes ends them.
 */
internal class SessionCalls(
    private val session: SessionManager,
    scope: CoroutineScope,
    private val microphone: MicrophoneTurn,
    private val longestSilence: Duration = CallSession.LONGEST_SILENCE,
    private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic,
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
        // Read for each call, so that a voice chosen meanwhile is the voice of the next one.
        val settings = when (val read = voice.settings(ofSpace = true)) {
            is Nadi2Result.Failure -> return CallStart.Refused(read.error)
            is Nadi2Result.Success -> read.value
        }
        val live = settings.live && space != null
        if (!live && !settings.transcribe) return CallStart.NoVoice
        // Before the microphone: who does not want to share their voice is not asked for it.
        session.consent.check(transport, space, "POST", if (live) "/calls/ticket" else "/voice/transcribe", JsonObject(emptyMap()))?.let { return CallStart.Refused(it) }
        val sound = audio()
        if (!sound.allowed()) return CallStart.NoMicrophone
        val id = CallApi.newCallId()
        val calling = CallApi(transport)
        val turns = TurnCall(sound, voice, speech, bot.id, id, home.speed, home.language)
        val line = if (live && space != null) LiveLine(calling.door(bot.id, space, id, home.language()), time) else null
        val call = CallSession(
            id, chat.state, ChatCallWork(session.appApi { space }, calling, bot.id, id) { chat.threadId },
            voice = turns, ears = turns.takeIf { settings.transcribe }, tell = home.tell, line = line, sound = sound, device = turns, microphone = microphone, time = time, longestSilence = longestSilence,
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

package com.nadi2.client.ui.speech

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.auth.AiRecipient
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.VoiceRecording
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Voice typing with a made-up microphone and server, for what is asked from other apps. */
internal class FakeVoiceTyping(val microphone: MicrophoneTurn = MicrophoneTurn()) {
    var allowed = true
    var consents = true
    var answer: Nadi2Result<String> = Nadi2Result.Success("in May?")

    /** What was heard is written down only once this is there, whether or not anybody still waits for it. */
    var late: CompletableDeferred<Unit>? = null
    val heard = mutableListOf<VoiceRecording>()
    val recorders = mutableListOf<FakeRecorder>()
    val opened = mutableListOf<String>()
    val listening: Boolean get() = recorders.any { it.open }

    fun typing(scope: CoroutineScope): VoiceTyping {
        val consent = AiConsent()
        val recorder = FakeRecorder(allowed).also(recorders::add)
        val dictation = Dictation(
            scope, { Nadi2Result.Success(true) },
            consent = { if (consents || consent.ask(AiRecipient("v1", "Example Voice", AiRecipient.VOICE))) null else Nadi2Error.Http(403, AiConsent.NEEDED, AiConsent.CODE) },
            transcribe = { recording ->
                heard += recording
                withContext(NonCancellable) { late?.await() }
                answer
            },
            recorder, turn = microphone,
        )
        return VoiceTyping(dictation, consent, openVoice = { opened += "voice" })
    }
}

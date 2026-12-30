package com.nadi2.client.data.calls

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.AudioClip
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** The bot's voice, one step at a time. */
interface CallVoice {
    /** The parts [text] is said in; null when the bot has no voice. */
    suspend fun prepare(text: String): Nadi2Result<List<String>?>

    suspend fun clip(part: String): Nadi2Result<AudioClip>

    /** Plays [clip] to its end. What it answers is why it could not. */
    suspend fun play(clip: AudioClip): Nadi2Error?
}

/** Says texts one after the other. While one part plays the next one is fetched, and no more, as each costs. */
class SpeechQueue(scope: CoroutineScope, private val voice: CallVoice) {
    private class Text(val text: String) {
        val said = CompletableDeferred<Nadi2Error?>()
    }

    private sealed interface Step {
        class Play(val clip: AudioClip) : Step

        /** All of [text] was played, or [error] is why not. */
        class End(val text: Text, val error: Nadi2Error?) : Step
    }

    private val work = CoroutineScope(scope.coroutineContext + Job(scope.coroutineContext.job))
    private val texts = Channel<Text>(Channel.UNLIMITED)
    private val steps = Channel<Step>(Channel.RENDEZVOUS)
    private val waiting = ArrayList<Text>()

    /** Why nothing more is said. */
    private var failure: Nadi2Error? = null

    init {
        work.launch { for (text in texts) steps.send(Step.End(text, fetch(text))) }
        work.launch {
            for (step in steps) {
                when (step) {
                    is Step.Play -> voice.play(step.clip)?.let { fail(it) }
                    is Step.End -> if (step.error != null) fail(step.error) else {
                        waiting -= step.text
                        step.text.said.complete(null)
                    }
                }
            }
        }
    }

    /** Says [text] after all before it. The answer comes once it was said: null, also when it was stopped, or why it was not. */
    fun say(text: String): Deferred<Nadi2Error?> {
        val next = Text(text)
        if (work.coroutineContext.job.isCancelled) {
            next.said.complete(failure)
        } else {
            waiting += next
            texts.trySend(next)
        }
        return next.said
    }

    /** Silent at once. */
    fun stop() = close(null)

    private suspend fun fetch(text: Text): Nadi2Error? {
        val parts = when (val prepared = voice.prepare(text.text)) {
            is Nadi2Result.Failure -> return prepared.error
            is Nadi2Result.Success -> prepared.value ?: return Nadi2Error.Unexpected("This bot has no voice.")
        }
        for (part in parts) {
            when (val clip = voice.clip(part)) {
                is Nadi2Result.Failure -> return clip.error
                is Nadi2Result.Success -> steps.send(Step.Play(clip.value))
            }
        }
        return null
    }

    private fun fail(error: Nadi2Error) {
        failure = error
        close(error)
    }

    private fun close(error: Nadi2Error?) {
        work.cancel()
        waiting.forEach { it.said.complete(error) }
        waiting.clear()
    }
}

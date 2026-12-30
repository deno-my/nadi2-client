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
        /** The text [ends] with this one, or goes on when that is null. */
        class Play(val clip: AudioClip, val ends: Text?) : Step

        class Silent(val text: Text) : Step

        class Failed(val error: Nadi2Error) : Step
    }

    private val work = CoroutineScope(scope.coroutineContext + Job(scope.coroutineContext.job))
    private val texts = Channel<Text>(Channel.UNLIMITED)
    private val steps = Channel<Step>(Channel.RENDEZVOUS)
    private val waiting = ArrayList<Text>()

    /** Why nothing more is said. */
    private var failure: Nadi2Error? = null

    init {
        work.launch { for (text in texts) fetch(text)?.let { steps.send(Step.Failed(it)) } }
        work.launch {
            for (step in steps) {
                when (step) {
                    is Step.Play -> {
                        val error = voice.play(step.clip)
                        if (error != null) fail(error) else step.ends?.let(::said)
                    }
                    is Step.Silent -> said(step.text)
                    is Step.Failed -> fail(step.error)
                }
            }
        }
    }

    private fun said(text: Text) {
        waiting -= text
        text.said.complete(null)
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
        if (parts.isEmpty()) steps.send(Step.Silent(text))
        for ((i, part) in parts.withIndex()) {
            when (val clip = voice.clip(part)) {
                is Nadi2Result.Failure -> return clip.error
                // The end goes with the last part, so that the next text is fetched while that one plays.
                is Nadi2Result.Success -> steps.send(Step.Play(clip.value, text.takeIf { i == parts.lastIndex }))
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

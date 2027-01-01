package com.nadi2.client.ui.speech

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.data.voice.VoiceRecording
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.dictate_cancel
import com.nadi2.client.ui.resources.dictate_stop
import com.nadi2.client.ui.resources.dictate_writing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Why nothing was dictated. */
sealed interface DictationProblem {
    /** Nothing on the server transcribes yet. */
    data object NoVoice : DictationProblem

    /** A meeting is being recorded. */
    data object InUse : DictationProblem

    data object NotAllowed : DictationProblem

    /** The microphone could not be opened. */
    data object NoMicrophone : DictationProblem

    /** The system's own recognition is refused, and nothing else transcribes. */
    data object SpeechNotAllowed : DictationProblem

    data object NothingHeard : DictationProblem

    data class Refused(val error: Nadi2Error) : DictationProblem
}

/**
 * Types what the person says into the message box: a tap listens, another one writes the words. The [system]
 * writes them down itself where it can; else what is said is recorded, and the server transcribes it. Used
 * from the main thread.
 */
@Stable
class Dictation(
    private val scope: CoroutineScope,
    /** Whether the server transcribes now. */
    private val ready: suspend () -> Nadi2Result<Boolean>,
    /** Asks before a recording may go to the voice service; the error when it may not. */
    private val consent: suspend () -> Nadi2Error?,
    private val transcribe: suspend (VoiceRecording) -> Nadi2Result<String>,
    private val recorder: VoiceRecorder = systemRecorder(),
    private val system: SystemSpeech? = null,
    /** What the person speaks to the [system]. */
    private val language: () -> String = { "en" },
    private val turn: MicrophoneTurn = MicrophoneTurn.device,
) {
    enum class Status { IDLE, STARTING, LISTENING, TRANSCRIBING }

    var status by mutableStateOf(Status.IDLE)
        private set

    var problem: DictationProblem? by mutableStateOf(null)
        private set

    /** How loud it was, 0 to 1, the newest last. */
    val levels = mutableStateListOf<Float>()

    val active: Boolean get() = status != Status.IDLE

    private var work: Job? = null
    private var stop = CompletableDeferred<Unit>()
    private var then: (() -> Unit)? = null

    /** Listens, and gives [onWords] what was said. */
    fun start(onWords: (String) -> Unit) {
        if (active) return
        problem = null
        // It may still be closing after the last time, which is no reason to wait.
        val other = (turn.dictation as? Dictation)?.takeIf { it !== this && it.active }
        if (!turn.take(MicrophoneUser.DICTATION) && (turn.user.value != MicrophoneUser.DICTATION || other != null)) {
            problem = DictationProblem.InUse
            return
        }
        turn.dictation = this
        then = null
        levels.clear()
        val stopped = CompletableDeferred<Unit>().also { stop = it }
        status = Status.STARTING
        val listening = scope.launch(start = CoroutineStart.LAZY) {
            // Thrown away, no words arrive any more, and what comes next is not touched.
            val failure = listen(stopped) { if (isActive) onWords(it) }
            ensureActive()
            val next = then
            end()
            problem = failure.takeUnless { ((it as? DictationProblem.Refused)?.error as? Nadi2Error.Http)?.code == AiConsent.CODE }
            if (failure == null) next?.invoke()
        }
        work = listening
        listening.invokeOnCompletion { if (turn.dictation === this && (work == null || work === listening)) turn.giveBack(MicrophoneUser.DICTATION) }
        listening.start()
    }

    private suspend fun listen(stopped: CompletableDeferred<Unit>, onWords: (String) -> Unit): DictationProblem? {
        val heard = system?.listen(language(), stopped) { level -> show(level, stopped) } ?: return record(stopped, onWords, otherwise = DictationProblem.NoVoice)
        val words = heard.words.trim()
        val problem = when (heard.problem) {
            null -> DictationProblem.NothingHeard
            SpeechProblem.MICROPHONE_REFUSED -> DictationProblem.NotAllowed
            SpeechProblem.NO_MICROPHONE -> DictationProblem.NoMicrophone
            SpeechProblem.SPEECH_REFUSED, SpeechProblem.UNAVAILABLE -> if (stopped.isCompleted) {
                DictationProblem.NothingHeard
            } else {
                // The recording goes on from what was understood until then.
                status = Status.STARTING
                val otherwise = if (heard.problem == SpeechProblem.SPEECH_REFUSED) DictationProblem.SpeechNotAllowed else DictationProblem.NoVoice
                record(stopped, { onWords(if (words.isEmpty()) it else "$words ${it.trim()}") }, otherwise) ?: return null
            }
        }
        if (words.isEmpty()) return problem
        onWords(words)
        return null
    }

    /** [otherwise] is what is wrong where the server does not transcribe. */
    private suspend fun record(stopped: CompletableDeferred<Unit>, onWords: (String) -> Unit, otherwise: DictationProblem): DictationProblem? {
        when (val answer = ready()) {
            is Nadi2Result.Failure -> return DictationProblem.Refused(answer.error)
            is Nadi2Result.Success -> if (!answer.value) return otherwise
        }
        consent()?.let { return DictationProblem.Refused(it) }
        if (!recorder.allowed()) return DictationProblem.NotAllowed
        status = Status.LISTENING
        var loudest = 0f
        val recording = recorder.record(stopped) { level ->
            loudest = maxOf(loudest, level)
            show(level, stopped)
        } ?: return DictationProblem.NoMicrophone
        // Silence is not sent.
        if (loudest == 0f) return DictationProblem.NothingHeard
        status = Status.TRANSCRIBING
        return when (val words = transcribe(recording)) {
            is Nadi2Result.Failure -> DictationProblem.Refused(words.error)
            is Nadi2Result.Success -> if (words.value.isBlank()) DictationProblem.NothingHeard else null.also { onWords(words.value) }
        }
    }

    /** The first level says that the microphone is open. */
    private fun show(level: Float, of: CompletableDeferred<Unit>) {
        scope.launch {
            if (stop !== of || !active) return@launch
            if (status == Status.STARTING && !of.isCompleted) status = Status.LISTENING
            levels += level
            if (levels.size > MAX_LEVELS) levels.removeAt(0)
        }
    }

    /** Stops listening and writes the words, then runs [next]. Before the microphone is open there are none to wait for. */
    fun finish(next: () -> Unit = {}) {
        when (status) {
            Status.IDLE -> next()
            Status.STARTING -> {
                cancel()
                next()
            }
            Status.LISTENING, Status.TRANSCRIBING -> {
                then = next
                status = Status.TRANSCRIBING
                stop.complete(Unit)
            }
        }
    }

    /** Throws away what was said. */
    fun cancel() {
        work?.cancel()
        end()
    }

    /** The chat or the app went out of sight: the microphone closes, but words on their way still arrive. */
    fun leave() {
        if (status == Status.STARTING || status == Status.LISTENING) cancel()
    }

    fun problemShown() {
        problem = null
    }

    private fun end() {
        work = null
        then = null
        status = Status.IDLE
    }

    private companion object {
        const val MAX_LEVELS = 300
    }
}

/** Writes [words] that were said after what is there. */
internal fun TextFieldState.addSaid(words: String) = edit { append(if (length == 0 || asCharSequence().last().isWhitespace()) words else " $words") }

/** What records here; a test or a picture gives its own. */
val LocalVoiceRecorder = staticCompositionLocalOf { systemRecorder() }

/** What stands in the message box's row while it listens: throw away, how loud it is, and stop. */
@Composable
internal fun RowScope.DictationBar(dictation: Dictation) {
    val colors = Nadi2Theme.colors
    val size = if (Nadi2Theme.isDesktop) 32.dp else 36.dp
    Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.dictate_cancel), dictation::cancel, size = size, iconSize = 18.dp)
    if (dictation.status == Dictation.Status.LISTENING) Levels(dictation, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
    if (dictation.status == Dictation.Status.LISTENING) {
        Nadi2IconButton(Nadi2Icons.Square, stringResource(Res.string.dictate_stop), { dictation.finish() }, size = size, iconSize = 16.dp)
    } else {
        val writing = stringResource(Res.string.dictate_writing)
        Box(Modifier.size(size).semantics { contentDescription = writing }, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(16.dp), color = colors.mutedForeground, strokeWidth = 2.dp)
        }
    }
}

/** The newest level at the end; a place not reached yet is a dot, so an open microphone shows in silence too. */
@Composable
private fun Levels(dictation: Dictation, modifier: Modifier) = BoxWithConstraints(modifier.height(20.dp).clearAndSetSemantics { }) {
    val colors = Nadi2Theme.colors
    val places = (maxWidth / 6.dp).toInt()
    val shown = dictation.levels.takeLast(places)
    Row(Modifier.matchParentSize(), Arrangement.spacedBy(3.dp, Alignment.End), Alignment.CenterVertically) {
        for (place in 0 until places) {
            val level = shown.getOrNull(place - (places - shown.size))
            Box(Modifier.width(3.dp).height((20.dp * (level ?: 0f)).coerceAtLeast(3.dp)).background(if (level == null) colors.faintForeground else colors.foreground, CircleShape))
        }
    }
}

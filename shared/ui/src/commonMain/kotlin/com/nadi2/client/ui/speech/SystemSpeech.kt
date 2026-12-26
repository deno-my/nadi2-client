package com.nadi2.client.ui.speech

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.Deferred

/** The system's own speech recognition, which writes down what is said with no service connected. */
interface SystemSpeech {
    /** Where the person lets the app use it, in the system's settings. */
    val settings: String?

    /**
     * Listens in [language], such as `ms`, until [stop] completes, and answers what was said. [onLevel] gets
     * how loud it is, 0 to 1, a few times a second once the microphone is open. Asks the person the first
     * time. Cancelling throws it away.
     */
    suspend fun listen(language: String, stop: Deferred<Unit>, onLevel: (Float) -> Unit): HeardSpeech
}

/** What the system understood; with a [problem] what it understood before that. */
data class HeardSpeech(val words: String, val problem: SpeechProblem? = null)

enum class SpeechProblem {
    MICROPHONE_REFUSED,
    NO_MICROPHONE,

    /** The person does not let the app use the recognition, but maybe the microphone. */
    SPEECH_REFUSED,

    /** Not this language, or not now. */
    UNAVAILABLE,
}

/** The system's recognition where the app has it; null where what is said is recorded for the server. */
val LocalSystemSpeech = staticCompositionLocalOf<SystemSpeech?> { null }

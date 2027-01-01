package com.nadi2.client.ui.speech

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.ui.AiConsentQuestion
import com.nadi2.client.ui.DictationProblems

/** The [dictation] of a bot's chat for a window of its own, with what has to be asked there and not in the app's window. */
@Stable
class VoiceTyping(
    val dictation: Dictation,
    /** What [dictation] asks before it may send a recording. Only this window shows it. */
    val consent: AiConsent,
    private val speech: SystemSpeech? = null,
    /** Shows where a voice is connected; null where that cannot be changed. */
    private val openVoice: (() -> Unit)? = null,
    /** Does what shows something else, which this window could cover. */
    internal val outside: (show: () -> Unit) -> Unit = { it() },
) {
    /** Whether the person is asked something, or told what to allow. */
    val asks: Boolean get() = dictation.problem != null || consent.questions.value.isNotEmpty()

    /** The same, where [openVoice] and the system's settings are shown by way of [outside]. */
    fun with(showApp: () -> Unit, outside: (show: () -> Unit) -> Unit) = VoiceTyping(dictation, consent, speech, openVoice?.let { open -> { showApp(); open() } }, outside)

    /** Asks and tells, over the window it is in. [notice] gets what is only to be read. */
    @Composable
    internal fun Questions(notice: (String) -> Unit) {
        val browser = LocalUriHandler.current
        val around = remember(this, browser) {
            object : UriHandler {
                override fun openUri(uri: String) = outside { runCatching { browser.openUri(uri) } }
            }
        }
        CompositionLocalProvider(LocalUriHandler provides around, LocalSystemSpeech provides speech) {
            AiConsentQuestion(consent)
            DictationProblems(dictation, openVoice?.let { open -> { outside(open) } }, notice)
        }
    }
}

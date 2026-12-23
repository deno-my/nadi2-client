package com.nadi2.client.ui

import com.nadi2.client.data.auth.KeychainSecureStore
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.UserDefaultsLocalPreferences
import com.nadi2.client.data.siri.SiriBot
import com.nadi2.client.data.siri.SiriChats
import com.nadi2.client.data.siri.SiriFile
import com.nadi2.client.data.siri.SiriOutcome
import com.nadi2.client.data.siri.SiriRoutine
import com.nadi2.client.data.siri.SiriRoutines
import com.nadi2.client.data.siri.SiriSession
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.sharing_needed
import com.nadi2.client.ui.resources.siri_bot_gone
import com.nadi2.client.ui.resources.siri_failed
import com.nadi2.client.ui.resources.siri_gone
import com.nadi2.client.ui.resources.siri_needs_you
import com.nadi2.client.ui.resources.siri_no_chat
import com.nadi2.client.ui.resources.siri_offline
import com.nadi2.client.ui.resources.siri_reply_later
import com.nadi2.client.ui.resources.siri_sent
import com.nadi2.client.ui.resources.siri_signed_out
import com.nadi2.client.ui.resources.siri_started
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSData
import platform.posix.memcpy

/** What Siri says, or shows as the reason a shortcut stopped when it [failed]. [reply] is the bot's own words, when it has said some. */
class SiriAnswer(val text: String, val failed: Boolean = false, val reply: String = "")

/**
 * Siri and Shortcuts' way into the app's session, for the App Intents in the app's Swift code. They
 * run in the app's own process, so this reads the same Keychain token and what the app showed last.
 * Each answer may come on any thread.
 */
object SiriBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val session by lazy { SiriSession(SessionTokenStore(KeychainSecureStore()), defaultConfig(), { UserDefaultsLocalPreferences().string(SPACE_KEY) }) }
    private val routines by lazy { SiriRoutines(session) }
    private val chats by lazy { SiriChats(session) { UserDefaultsLocalPreferences().string(LAST_CHAT_KEY)?.ifEmpty { null } } }

    /** The routines Siri can offer, or only those with [ids] when given. Empty when signed out or offline. */
    fun routines(ids: List<String>?, done: (List<SiriRoutine>) -> Unit) {
        scope.launch { done(runCatching { if (ids == null) routines.routines() else routines.routines(ids) }.getOrDefault(emptyList())) }
    }

    /** The same for bots. */
    fun bots(ids: List<String>?, done: (List<SiriBot>) -> Unit) {
        scope.launch { done(runCatching { if (ids == null) chats.bots() else chats.bots(ids) }.getOrDefault(emptyList())) }
    }

    /** Runs the routine [id] now. */
    fun run(id: String, done: (SiriAnswer) -> Unit) = answer(done, Res.string.siri_started, Res.string.siri_gone) { routines.run(id) }

    /** Sends [text] to the bot [id], or without one to the bot of the chat opened last. */
    fun message(id: String?, text: String, fileName: String?, fileType: String?, file: NSData?, done: (SiriAnswer) -> Unit) =
        answer(done, Res.string.siri_sent, Res.string.siri_bot_gone) { chats.message(id, text, siriFile(fileName, fileType, file)) }

    /** The same, and answers with the bot's reply when it comes soon. */
    fun ask(id: String?, text: String, fileName: String?, fileType: String?, file: NSData?, done: (SiriAnswer) -> Unit) =
        answer(done, Res.string.siri_sent, Res.string.siri_bot_gone) { chats.ask(id, text, siriFile(fileName, fileType, file)) }

    /** Opens the chat of the bot [id], once the app is there. */
    fun openChat(id: String) = IosPush.commands.send(AppCommand.OpenChat(id.substringAfter('/'), spaceId = id.substringBefore('/')))

    private fun answer(done: (SiriAnswer) -> Unit, started: StringResource, gone: StringResource, work: suspend () -> SiriOutcome) {
        scope.launch {
            suspend fun refused(why: StringResource) = SiriAnswer(getString(why), failed = true)
            done(
                when (val outcome = runCatching { work() }.getOrDefault(SiriOutcome.Failed)) {
                    SiriOutcome.Started -> SiriAnswer(getString(started))
                    SiriOutcome.ReplyLater -> SiriAnswer(getString(Res.string.siri_reply_later))
                    is SiriOutcome.Reply -> SiriAnswer(outcome.text, reply = outcome.text)
                    SiriOutcome.SignedOut -> refused(Res.string.siri_signed_out)
                    SiriOutcome.Offline -> refused(Res.string.siri_offline)
                    SiriOutcome.Gone -> refused(gone)
                    SiriOutcome.NoChat -> refused(Res.string.siri_no_chat)
                    SiriOutcome.NeedsConsent -> refused(Res.string.sharing_needed)
                    SiriOutcome.NeedsYou -> refused(Res.string.siri_needs_you)
                    SiriOutcome.Failed -> refused(Res.string.siri_failed)
                    is SiriOutcome.Refused -> SiriAnswer(outcome.message, failed = true)
                },
            )
        }
    }

    @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
    private fun siriFile(name: String?, type: String?, data: NSData?): SiriFile? {
        if (name == null || data == null) return null
        val bytes = ByteArray(data.length.toInt())
        if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return SiriFile(name, type, bytes)
    }
}

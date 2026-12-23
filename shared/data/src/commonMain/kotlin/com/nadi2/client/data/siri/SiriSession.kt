package com.nadi2.client.data.siri

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.auth.AiSharingApi
import com.nadi2.client.data.auth.SessionTokenStore
import io.ktor.client.engine.HttpClientEngine
import kotlinx.serialization.json.JsonObject

/** What came of asking Siri to do something that only has to begin. */
sealed interface SiriOutcome {
    data object Started : SiriOutcome

    /** No one is signed in on this device. */
    data object SignedOut : SiriOutcome

    /** The server could not be reached. */
    data object Offline : SiriOutcome

    /** The bot or routine is gone, or not in a Space this account can see any more. */
    data object Gone : SiriOutcome

    /** No bot was chosen, and no chat was opened yet. */
    data object NoChat : SiriOutcome

    /** An AI service the person has not allowed yet would get their words. Only the app can ask. */
    data object NeedsConsent : SiriOutcome

    /** The bot could not finish, without a reason. */
    data object Failed : SiriOutcome

    /** The bot waits for something only the app can give it. */
    data object NeedsYou : SiriOutcome

    /** The server refused, with its own sentence (a paused Space, no credit). */
    data class Refused(val message: String) : SiriOutcome

    /** The bot is still at work; its reply will be in the app. */
    data object ReplyLater : SiriOutcome

    data class Reply(val text: String) : SiriOutcome
}

/**
 * The session the app keeps in the secure store, for Siri and Shortcuts, so Swift never holds a
 * token or makes a request.
 *
 * @param shownSpace the Space the app showed last, or null to use the account's current one.
 */
class SiriSession(
    private val tokens: SessionTokenStore,
    private val defaultConfig: Nadi2Config,
    val shownSpace: () -> String?,
    private val engine: HttpClientEngine? = null,
) {
    /** Requests in [spaceId] as whoever is signed in; null when nobody is. */
    internal suspend fun transport(spaceId: String?): AppApiTransport? {
        val config = tokens.lastServer()?.let { runCatching { Nadi2Config.fromUserInput(it) }.getOrNull() } ?: defaultConfig
        val token = tokens.token(config) ?: return null
        return AppApiTransport(config, token = { token }, spaceId = { spaceId }, engine = engine, before = { method, path, body -> unanswered(this, method, path, body) })
    }

    internal suspend fun api(spaceId: String?): Nadi2AppApi? = transport(spaceId)?.let(::Nadi2AppApi)

    /** The Space the app showed last, or else the account's own; null when it cannot be read. */
    internal suspend fun currentSpace(): String? = shownSpace() ?: (api(null)?.me() as? Nadi2Result.Success)?.value?.spaceId

    /** The app asks before a service first gets the person's words. Siri cannot ask, so it sends nothing then, and answers nothing for them. */
    private suspend fun unanswered(transport: AppApiTransport, method: String, path: String, body: JsonObject): Nadi2Error? {
        val need = AiConsent.needOf(method, path, body) ?: return null
        return when (val read = AiSharingApi(transport).read(need.uses, need.target)) {
            // A server that does not ask yet.
            is Nadi2Result.Failure -> read.error.takeUnless { (it as? Nadi2Error.Http)?.status == 404 }
            is Nadi2Result.Success -> Nadi2Error.Http(403, AiConsent.NEEDED, AiConsent.CODE)
                .takeIf { read.value.recipients.any { it.use in need.uses && !it.allowed && !(it.optional && it.declined) } }
        }
    }
}

internal fun Nadi2Error.toSiri(): SiriOutcome = when (this) {
    is Nadi2Error.Network -> SiriOutcome.Offline
    // Only a 401: the session ended.
    is Nadi2Error.Unauthorized -> SiriOutcome.SignedOut
    is Nadi2Error.Http -> if (code == AiConsent.CODE) SiriOutcome.NeedsConsent else if (status == 404) SiriOutcome.Gone else SiriOutcome.Refused(message)
    else -> SiriOutcome.Refused(message)
}

/** An id as Siri and Shortcuts keep it: `spaceId/id`, so a shortcut finds the same thing after the app shows another Space. */
internal fun siriId(spaceId: String, id: String) = "$spaceId/$id"

internal fun spaceOf(siriId: String): String? = siriId.substringBefore('/', "").ifEmpty { null }

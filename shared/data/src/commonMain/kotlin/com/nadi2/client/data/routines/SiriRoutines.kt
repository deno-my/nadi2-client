package com.nadi2.client.data.routines

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.RoutinesTestRunRequest
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SessionTokenStore
import io.ktor.client.engine.HttpClientEngine
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * A routine as Siri and Shortcuts offer it. [id] is `spaceId/routineId`, so a shortcut keeps
 * running the same routine after the app shows another Space.
 */
data class SiriRoutine(val id: String, val name: String, val botName: String, val active: Boolean)

/** What came of asking Siri to run a routine. */
sealed interface SiriOutcome {
    data object Started : SiriOutcome

    /** No one is signed in on this device. */
    data object SignedOut : SiriOutcome

    /** The server could not be reached. */
    data object Offline : SiriOutcome

    /** The routine is gone, or not in a Space this account can see any more. */
    data object Gone : SiriOutcome

    /** The server refused, with its own sentence (a paused Space, no credit, a routine gone). */
    data class Refused(val message: String) : SiriOutcome
}

/**
 * The routines Siri can run: those of the Space the app showed last, read with the session the
 * app keeps in the secure store, so Swift never holds a token or makes a request.
 *
 * @param shownSpace the Space the app showed last, or null to use the account's current one.
 */
class SiriRoutines(
    private val tokens: SessionTokenStore,
    private val defaultConfig: Nadi2Config,
    private val shownSpace: () -> String?,
    private val engine: HttpClientEngine? = null,
) {
    private suspend fun api(spaceId: String?): Nadi2AppApi? {
        val config = tokens.lastServer()?.let { runCatching { Nadi2Config.fromUserInput(it) }.getOrNull() } ?: defaultConfig
        val token = tokens.token(config) ?: return null
        return Nadi2AppApi(AppApiTransport(config, token = { token }, spaceId = { spaceId }, engine = engine))
    }

    /** Every routine of the shown Space's bots, by bot then name; empty when signed out or offline. */
    suspend fun routines(): List<SiriRoutine> {
        val shown = shownSpace()
        val api = api(shown) ?: return emptyList()
        val spaceId = shown ?: (api.me() as? Nadi2Result.Success)?.value?.spaceId ?: return emptyList()
        val bots = (api.botsList() as? Nadi2Result.Success)?.value.orEmpty()
        if (bots.isEmpty()) return emptyList()
        val names = bots.associate { it.id to it.name }
        return bots.map { it.id }.chunked(BATCH).flatMap { ids ->
            (api.routinesListForMentions(ids.joinToString(",")) as? Nadi2Result.Success)?.value.orEmpty()
        }.flatMap { bot ->
            bot.routines.map { SiriRoutine("$spaceId/${it.id}", it.name, names[bot.botId].orEmpty(), it.active) }
        }.sortedWith(compareBy({ it.botName.lowercase() }, { it.name.lowercase() }))
    }

    /** The routines with these [ids], for a shortcut that names them. */
    suspend fun routines(ids: List<String>): List<SiriRoutine> = routines().filter { it.id in ids }

    /** Runs the routine [id] (`spaceId/routineId`) now, in its own Space. */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun run(id: String): SiriOutcome {
        val spaceId = id.substringBefore('/', "").ifEmpty { null }
        val routineId = id.substringAfter('/')
        val api = api(spaceId) ?: return SiriOutcome.SignedOut
        val nonce = "siri:${Uuid.random()}"
        return when (val ran = api.routinesTestRun(RoutinesTestRunRequest(clientNonce = nonce), routineId)) {
            is Nadi2Result.Success -> SiriOutcome.Started
            is Nadi2Result.Failure -> when (val error = ran.error) {
                is Nadi2Error.Network -> SiriOutcome.Offline
                // Only a 401: the session ended.
                is Nadi2Error.Unauthorized -> SiriOutcome.SignedOut
                is Nadi2Error.Http -> if (error.status == 404) SiriOutcome.Gone else SiriOutcome.Refused(error.message)
                else -> SiriOutcome.Refused(error.message)
            }
        }
    }

    private companion object {
        /** The most bots one routines call takes. */
        const val BATCH = 100
    }
}

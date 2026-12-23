package com.nadi2.client.data.siri

import com.nadi2.client.api.app.RoutinesTestRunRequest
import com.nadi2.client.core.Nadi2Result
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * A routine as Siri and Shortcuts offer it. [id] is `spaceId/routineId`, so a shortcut keeps
 * running the same routine after the app shows another Space.
 */
data class SiriRoutine(val id: String, val name: String, val botName: String, val active: Boolean)

/** The routines Siri can run: those of the Space the app showed last. */
class SiriRoutines(private val session: SiriSession) {
    /** Every routine of the shown Space's bots, by bot then name; empty when signed out or offline. */
    suspend fun routines(): List<SiriRoutine> = session.currentSpace()?.let { routinesOf(it) }.orEmpty()

    /** The routines with these [ids], for a shortcut that names them, each looked for in its own Space. */
    suspend fun routines(ids: List<String>): List<SiriRoutine> = ids.mapNotNull(::spaceOf).distinct().flatMap { routinesOf(it) }.filter { it.id in ids }

    private suspend fun routinesOf(spaceId: String): List<SiriRoutine> {
        val api = session.api(spaceId) ?: return emptyList()
        val bots = (api.botsList() as? Nadi2Result.Success)?.value.orEmpty()
        val names = bots.associate { it.id to it.name }
        return bots.map { it.id }.chunked(BATCH).flatMap { ids ->
            (api.routinesListForMentions(ids.joinToString(",")) as? Nadi2Result.Success)?.value.orEmpty()
        }.flatMap { bot ->
            bot.routines.map { SiriRoutine(siriId(spaceId, it.id), it.name, names[bot.botId].orEmpty(), it.active) }
        }.sortedWith(compareBy({ it.botName.lowercase() }, { it.name.lowercase() }))
    }

    /** Runs the routine [id] (`spaceId/routineId`) now, in its own Space. */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun run(id: String): SiriOutcome {
        val api = session.api(spaceOf(id)) ?: return SiriOutcome.SignedOut
        return when (val ran = api.routinesTestRun(RoutinesTestRunRequest(clientNonce = "siri:${Uuid.random()}"), id.substringAfter('/'))) {
            is Nadi2Result.Success -> SiriOutcome.Started
            is Nadi2Result.Failure -> session.outcomeOf(ran.error)
        }
    }

    private companion object {
        /** The most bots one routines call takes. */
        const val BATCH = 100
    }
}

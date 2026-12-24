package com.nadi2.client.data.models

import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.nameOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A bot, or one of its routines, that runs on a [model] chosen for it and not on the Space's. */
data class OwnModel(
    val botId: String,
    val botName: String,
    /** The model by name, or one made from its id when nothing lists it any more. */
    val model: String,
    val routineId: String? = null,
    val routineName: String? = null,
)

/** One Space's, each bot followed by its routines. */
data class SpaceOwnModels(val spaceId: String, val spaceName: String, val rows: List<OwnModel>)

/** What of every Space could be read, and why the rest could not. */
data class OwnModels(val spaces: List<SpaceOwnModels>, val error: Nadi2Error? = null) {
    val count: Int get() = spaces.sumOf { it.rows.size }
}

/**
 * Finds every bot and routine with a model of its own, in all the person's [spaces]. A Space with
 * none is left out. One that cannot be read does not hide the others.
 */
class OwnModelsReader(
    /** Each Space's id and name, in the order they are shown. */
    private val spaces: () -> List<Pair<String, String>>,
    private val apiIn: (spaceId: String) -> Nadi2AppApi,
    private val modelsIn: suspend (spaceId: String) -> Nadi2Result<ModelCatalog>,
) {
    suspend fun read(): OwnModels = coroutineScope {
        val read = spaces().map { (id, name) -> async { space(id, name) } }.awaitAll()
        OwnModels(
            read.mapNotNull { (it as? Nadi2Result.Success)?.value }.filter { it.rows.isNotEmpty() },
            read.firstNotNullOfOrNull { (it as? Nadi2Result.Failure)?.error },
        )
    }

    private suspend fun space(spaceId: String, spaceName: String): Nadi2Result<SpaceOwnModels> = coroutineScope {
        val api = apiIn(spaceId)
        val catalog = async { modelsIn(spaceId).getOrNull() }
        val bots = when (val read = api.botsList()) {
            is Nadi2Result.Success -> read.value.filter { it.archivedAt == null }
            is Nadi2Result.Failure -> return@coroutineScope read
        }
        val routines = bots.map { it.id }.chunked(BATCH).map { ids -> async { api.routinesListForMentions(ids.joinToString(",")) } }.awaitAll().flatMap {
            when (it) {
                is Nadi2Result.Success -> it.value
                is Nadi2Result.Failure -> return@coroutineScope it
            }
        }.associate { it.botId to it.routines }
        suspend fun name(provider: String, model: String) = (catalog.await() ?: ModelCatalog.EMPTY).nameOf(provider, model)
        val rows = mutableListOf<OwnModel>()
        for (bot in bots.sortedBy { it.name.lowercase() }) {
            whole(bot.modelProvider, bot.modelId)?.let { (provider, model) -> rows += OwnModel(bot.id, bot.name, name(provider, model)) }
            for (routine in routines[bot.id].orEmpty().sortedBy { it.name.lowercase() }) {
                whole(routine.modelProvider, routine.modelId)?.let { (provider, model) -> rows += OwnModel(bot.id, bot.name, name(provider, model), routine.id, routine.name) }
            }
        }
        Nadi2Result.Success(SpaceOwnModels(spaceId, spaceName, rows))
    }

    /** Half a choice is none, as the server runs the Space's model then. */
    private fun whole(provider: String?, model: String?) = if (provider != null && model != null) provider to model else null

    private companion object {
        /** The most bots one call may name. */
        const val BATCH = 100
    }
}

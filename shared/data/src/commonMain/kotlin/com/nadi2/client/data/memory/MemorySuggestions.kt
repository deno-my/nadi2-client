package com.nadi2.client.data.memory

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Something a bot of a shared Space heard and would like to remember for everyone. */
@Serializable
data class MemorySuggestion(
    val id: String,
    val content: String,
    /** It came from this person's own chat. */
    val mine: Boolean = false,
    val createdAt: String = "",
) {
    companion object {
        const val MAX_LENGTH = 1_000
    }
}

/** What waits for a bot. Only a person who [canReview] may decide; others see their own. */
@Serializable
data class MemorySuggestions(val canReview: Boolean = false, val suggestions: List<MemorySuggestion> = emptyList())

/** Reads what the bots suggest to remember, and sends what the person decides. */
class MemorySuggestionsApi(private val transport: AppApiTransport) {
    suspend fun list(botId: String): Nadi2Result<MemorySuggestions> = transport.get(path(botId), emptyList(), MemorySuggestions.serializer())

    /** Keeps the suggestion, in the words of [changed] when the person wrote others. */
    suspend fun approve(botId: String, id: String, changed: String? = null): Nadi2Result<Unit> = decide(botId, id, "approve", changed)

    suspend fun reject(botId: String, id: String): Nadi2Result<Unit> = decide(botId, id, "reject", null)

    private suspend fun decide(botId: String, id: String, decision: String, content: String?): Nadi2Result<Unit> = transport.send(
        "POST", "${path(botId)}/${id.encodeURLPathPart()}", emptyList(),
        JsonObject(listOfNotNull("decision" to JsonPrimitive(decision), content?.let { "content" to JsonPrimitive(it) }).toMap()), JsonObject.serializer(), JsonElement.serializer(),
    ).map { }

    private fun path(botId: String) = "/bots/${botId.encodeURLPathPart()}/memory-suggestions"
}

package com.nadi2.client.data.offline

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.api.app.SpacesListResponse
import com.nadi2.client.data.chats.ChatRow
import kotlin.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The chat list as it is kept: the server's answer for the organization [home] opens, and the chats in it. */
class KeptList(private val store: OfflineStore, private val home: String?, private val fill: OfflineFill? = null) {
    private val listName = "list:${home.orEmpty()}"
    private val chatsName = "chats:${home.orEmpty()}"

    suspend fun open(): Kept? = store.read {
        // The first list of all was read before the organization had a name here.
        val list = list(listName) ?: list("list:")?.takeIf { unnamed -> unnamed.spaces.any { it.id == home } } ?: return@read null
        Kept(list, names(value(ROUTES)), questions = (value(QUESTIONS) as? JsonObject).orEmpty().mapValues { (_, read) -> names(read).let { it.getOrNull(0) to it.getOrNull(1).orEmpty() } })
    }

    private fun AccountFolder.list(name: String): SpacesListResponse? =
        OfflineStore.guarded { value(name)?.let { Nadi2Json.decodeFromJsonElement(SpacesListResponse.serializer(), it) } }

    /** [questions] are the previews of chats the server gives none for, by bot id, each with when it was read at. */
    class Kept(val list: SpacesListResponse, val routes: List<String>, val questions: Map<String, Pair<String?, String>>)

    fun loaded(list: SpacesListResponse, rows: List<ChatRow>) {
        val now = rows.map { KeptChat.idOf(it.offlineKey) }
        store.write {
            val before = names(value(chatsName))
            // Read before the organization had a name here.
            val unnamed = if (home == null) emptyList() else names(value("chats:"))
            keep(listName, cleanPreviews(Nadi2Json.encodeToJsonElement(SpacesListResponse.serializer(), list)))
            keep(chatsName, array(now))
            dropChats(if (unnamed.any { it in now }) before + unnamed else before, now.toSet())
            if (unnamed.isNotEmpty()) {
                dropValue("chats:")
                dropValue("list:")
            }
        }
        fill?.listed(rows)
    }

    fun routes(names: List<String>) = store.keep(ROUTES, array(names))

    fun questions(read: Map<String, Pair<Instant?, String>>) =
        store.keep(QUESTIONS, JsonObject(read.mapValues { (_, asked) -> array(listOf(asked.first.toString(), asked.second)) }))

    private fun cleanPreviews(of: JsonElement): JsonElement = when (of) {
        is JsonArray -> JsonArray(of.map(::cleanPreviews))
        is JsonObject -> JsonObject(of.mapValues { (key, value) -> if (key == "preview" && value is JsonPrimitive && value.isString) JsonPrimitive(SecretMask.preview(value.content)) else cleanPreviews(value) })
        else -> of
    }

    private fun array(of: List<String>) = JsonArray(of.map { JsonPrimitive(it) })

    private fun names(of: JsonElement?) = (of as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }

    private companion object {
        const val ROUTES = "routes"
        const val QUESTIONS = "questions"
    }
}

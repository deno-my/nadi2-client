package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiException
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.SseItem
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A routine a page's button names, as it stands. [revision] names exactly this one: a changed routine is not run. */
@Serializable
data class RoutinePreview(val name: String, val revision: String)

@Serializable
data class RoutineStarted(val runId: String)

/** A value of a live source, and when it was read. */
@Serializable
data class SourceValue(val value: JsonElement, val asOf: String? = null)

/** The server says to read a source again. It carries no value. */
@Serializable
data class SourceTick(val type: String, val everySeconds: Int? = null)

/** The server says a board of a page may have changed. It does not say how. */
@Serializable
data class RecordsTick(val type: String)

@Serializable
internal data class AskEvent(val kind: String, val text: String? = null, val message: String? = null)

/** Who may open a page, and the address to give them. */
@Serializable
data class PageSharing(val visibility: PageVisibility, val shareUrl: String? = null, val owner: PagePerson? = null)

@Serializable
data class PagePerson(val name: String = "", val email: String = "")

/** Someone a page was shared with. */
@Serializable
data class PageGrant(val id: String, val email: String, val name: String? = null)

/** What an open page asks of the server, and who may open it. */
class PagesApi(private val transport: AppApiTransport) {
    /** The pages of the Space, or those with [query] in their title. */
    suspend fun list(query: String = "", cursor: String? = null, limit: Int = PAGE): Nadi2Result<PageList> =
        transport.get("/pages", listOf("query" to query.ifBlank { null }, "cursor" to cursor, "limit" to limit.toString()), PageList.serializer())

    /** Deletes the page, its versions and its comments. */
    suspend fun remove(pageId: String): Nadi2Result<Unit> = send("/pages/$pageId/remove", JsonElement.serializer()).map { }.orGone()

    /** What the routine named by a page's button is called now. */
    suspend fun routine(pageId: String, version: Int, routineId: String): Nadi2Result<RoutinePreview> =
        send("/pages/$pageId/routine-action", RoutinePreview.serializer(), "version" to JsonPrimitive(version), "routineId" to JsonPrimitive(routineId))

    /** Runs the routine as [preview] showed it. The same [nonce] runs it once, however often it is sent. */
    suspend fun runRoutine(pageId: String, version: Int, routineId: String, preview: RoutinePreview, nonce: String): Nadi2Result<RoutineStarted> = send(
        "/pages/$pageId/routine-action/run", RoutineStarted.serializer(),
        "version" to JsonPrimitive(version), "routineId" to JsonPrimitive(routineId), "revision" to JsonPrimitive(preview.revision), "clientNonce" to JsonPrimitive(nonce),
    )

    /** Reads a live source as the viewer. Which app and what it is asked for are in the saved page, not here. */
    suspend fun source(pageId: String, version: Int, sourceId: String): Nadi2Result<SourceValue> =
        send("/pages/$pageId/source", SourceValue.serializer(), "version" to JsonPrimitive(version), "sourceId" to JsonPrimitive(sourceId))

    fun sourceTicks(pageId: String, version: Int, sourceId: String): Flow<SseItem<SourceTick>> =
        transport.events("/pages/$pageId/source/events", listOf("version" to version.toString(), "sourceId" to sourceId), SourceTick.serializer())

    /** The records of a board the page shows, as the page itself takes them. The server knows the board by the page's [source]. */
    suspend fun records(pageId: String, source: String, cursor: String?): Nadi2Result<JsonObject> =
        transport.get("/pages/$pageId/records", listOf("sourceId" to source, "cursor" to cursor), JsonObject.serializer())

    /** Adds, changes, deletes or brings back one record. A [change] that adds one has a nonce of the page's, which adds it once. */
    suspend fun changeRecord(pageId: String, source: String, change: JsonObject): Nadi2Result<JsonObject> =
        send("/pages/$pageId/records", JsonObject.serializer(), "sourceId" to JsonPrimitive(source), "change" to change)

    /** Ticks as it opens, and whenever a board of the page may have changed. */
    fun recordTicks(pageId: String): Flow<SseItem<RecordsTick>> = transport.events("/pages/$pageId/records/events", emptyList(), RecordsTick.serializer())

    /** Asks the page's bot in its chat and waits for the answer; null when none came. */
    suspend fun ask(pageId: String, text: String, nonce: String): String? = try {
        transport.sendForEvents("/pages/$pageId/ask", body("text" to JsonPrimitive(text), "clientNonce" to JsonPrimitive(nonce)), JsonObject.serializer(), AskEvent.serializer())
            .mapNotNull { (it as? SseItem.Event)?.value }.firstOrNull { it.kind != "working" }?.takeIf { it.kind == "answer" }?.text
    } catch (_: AppApiException) {
        null
    }

    /** Keeps [values] for this reader of the page. */
    suspend fun saveState(pageId: String, values: JsonObject): Nadi2Result<Unit> =
        send("/page-reviews/$pageId/state", JsonElement.serializer(), "values" to values).map { }

    suspend fun sharing(pageId: String): Nadi2Result<PageSharing> = transport.get("/pages/$pageId/visibility", emptyList(), PageSharing.serializer())

    suspend fun setVisibility(pageId: String, visibility: PageVisibility): Nadi2Result<PageSharing> =
        send("/pages/$pageId/visibility", PageSharing.serializer(), "visibility" to JsonPrimitive(visibility.name.lowercase()))

    suspend fun grants(pageId: String): Nadi2Result<List<PageGrant>> =
        transport.get("/page-reviews/$pageId/grants", emptyList(), kotlinx.serialization.builtins.ListSerializer(PageGrant.serializer()))

    suspend fun grant(pageId: String, email: String): Nadi2Result<PageGrant> = send("/page-reviews/$pageId/grants", PageGrant.serializer(), "email" to JsonPrimitive(email))

    suspend fun revoke(pageId: String, grantId: String): Nadi2Result<Unit> =
        send("/page-reviews/$pageId/grants/remove", JsonElement.serializer(), "grantId" to JsonPrimitive(grantId)).map { }

    /** Makes a private page of one reply, and answers its id. */
    suspend fun fromReply(botId: String?, groupId: String?, messageId: String): Nadi2Result<String> = send(
        "/thread/reply-page", ReplyPage.serializer(),
        *listOfNotNull(botId?.let { "botId" to JsonPrimitive(it) }, groupId?.let { "groupId" to JsonPrimitive(it) }, "messageId" to JsonPrimitive(messageId)).toTypedArray(),
    ).map { it.pageId }

    @Serializable
    private data class ReplyPage(val pageId: String)

    private fun body(vararg fields: Pair<String, JsonElement>) = JsonObject(mapOf(*fields))

    private suspend fun <T> send(path: String, answer: KSerializer<T>, vararg fields: Pair<String, JsonElement>): Nadi2Result<T> =
        transport.send("POST", path, emptyList(), body(*fields), JsonObject.serializer(), answer)

    companion object {
        const val PAGE: Int = 30

        /** The most the server lists at a time. */
        const val MOST: Int = 60
    }
}

/** The server may or may not have done it: its answer was lost or could not be read. */
val Nadi2Error.unsure: Boolean get() = this is Nadi2Error.Network || this is Nadi2Error.Unexpected || this is Nadi2Error.Http && status >= 500

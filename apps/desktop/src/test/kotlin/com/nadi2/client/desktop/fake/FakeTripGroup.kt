package com.nadi2.client.desktop.fake

import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The group [FakeNadi2Server.TRIP], as the routes under `/groups` make, change and delete it. */
class FakeTripGroup(private val server: FakeNadi2Server) {
    var name = FakeNadi2Server.TRIP
    var bots = listOf(FakeBots.TRAVEL, FakeBots.RESEARCHER, FakeBots.WRITER)
    var preview = "Two days in Penang, ferry, old streets and good food. Are you in?"
    var pinned = false
    var section: String? = null
    var status = "idle"
    var snoozed = false

    /** The person may delete it. */
    var mine = true

    /** The bots only some people may use, which no group takes. */
    var restricted: Set<String> = emptySet()

    /** The status and code every change is refused with, or null while the server takes them. */
    var refusal: Pair<Int, String>? = null

    /** Status and answer for [path] below `/api/app`, or null for one that is not about groups. */
    fun answer(path: String, body: String): Pair<Int, String>? {
        if (path != "groups" && !path.startsWith("groups/")) return null
        refusal?.let { (status, code) -> return status to """{"code":"$code","status":$status,"message":"Refused"}""" }
        if (path.endsWith("/remove")) {
            server.trip = false
            return 200 to """{"ok":true}"""
        }
        if (path == "groups") preview = ""
        val sent = Json.parseToJsonElement(body).jsonObject
        sent["botIds"]?.let { ids -> bots = ids.jsonArray.map { it.jsonPrimitive.content } }
        sent["name"]?.let { name = it.jsonPrimitive.content.ifBlank { bots.joinToString(", ", transform = ::nameOf) } }
        sent["pinned"]?.let { pinned = it.jsonPrimitive.boolean }
        server.trip = true
        return 200 to json()
    }

    fun json(): String {
        val members = bots.joinToString(",") { """{"botId":"$it","name":${JsonPrimitive(nameOf(it))},"color":"${server.bots[it]?.color}"}""" }
        return """{"id":"${FakeNadi2Server.TRIP}","spaceId":"personal","name":${JsonPrimitive(name)},"pinned":$pinned,"sectionId":${section?.let { "\"$it\"" }},"members":[$members],
            "preview":${JsonPrimitive(preview)},"unread":false,"threadStatus":"$status","canDelete":$mine,"snoozedUntil":${if (snoozed) "\"${Clock.System.now() + 1.days}\"" else null},"updatedAt":"${Clock.System.now() - 6.minutes}"}"""
    }

    private fun nameOf(bot: String) = server.bots[bot]?.name.orEmpty()
}

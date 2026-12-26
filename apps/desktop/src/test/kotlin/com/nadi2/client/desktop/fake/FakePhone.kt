package com.nadi2.client.desktop.fake

import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.phone.DeviceCalendar
import com.nadi2.client.data.phone.WorkCards
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The server's side of an iPhone's own places: the live card of the bots at work, and what bots ask of Calendar and Reminders. */
class FakePhone {
    /** What each bot of the list does and says instead of its own, by id: its status and its line. Bots not in it are left out; null changes nothing. */
    @Volatile
    var bots: Map<String, Pair<String, String>>? = null

    /** What the app told the server: the path and the body. */
    val told = CopyOnWriteArrayList<Pair<String, String>>()

    private val asked = ConcurrentLinkedQueue<JsonObject>()
    private val count = AtomicInteger()

    /** The bots as the approved pictures show them. */
    fun asPictured() {
        bots = mapOf(
            FakeBots.NADI to ("waiting_input" to "May I send the invoice?"),
            FakeBots.TRAVEL to ("running" to "Comparing three hotels"),
            FakeBots.WRITER to ("unread" to "Your thank you note is ready"),
            FakeBots.RESEARCHER to ("idle" to "Three good sources on sleep"),
        )
    }

    /** Has the bot of the open chat ask one thing of the phone: about the first calendar it named after `calendars`, or else about a made-up one. */
    fun ask(what: String) {
        val named = told.lastOrNull { "\"calendars\":[{" in it.second }?.let { (_, body) ->
            Json.parseToJsonElement(body).jsonObject.getValue("response").jsonObject.getValue("data").jsonObject.getValue("calendars").jsonArray.map { it.jsonObject }
        }.orEmpty().firstOrNull { it["writable"]?.jsonPrimitive?.booleanOrNull != false }
        val calendar = """"calendar":{"source":"device","accountId":${named?.get("accountId") ?: "\"icloud\""},"calendarId":${named?.get("calendarId") ?: "\"work\""}}"""
        val list = """"list":{"accountId":"icloud","listId":"home"}"""
        val (action, input) = when (what) {
            "calendars" -> "list_calendars" to """{"source":"device"}"""
            "events" -> "list_calendar_events" to """{$calendar,"window":${window(LocalDate(2026, 12, 1), LocalDate(2027, 1, 1))}}"""
            "day" -> "list_calendar_events" to """{$calendar,"window":${window(LocalDate(2026, 12, 29), LocalDate(2026, 12, 30))}}"""
            "lists" -> "list_reminders" to "{}"
            "reminders" -> "list_reminders" to "{$list}"
            "reminder" -> "create_reminder" to """{$list,"title":"Buy candles","due":{"at":"2026-12-28T01:00:00Z","timeZone":"Asia/Kuala_Lumpur"}}"""
            else -> "create_calendar_event" to
                """{$calendar,"event":{"title":"Tasting at the jetty","location":"George Town","timing":{"allDay":false,"start":"2026-12-29T11:30:00Z","end":"2026-12-29T13:00:00Z","timeZone":"Asia/Kuala_Lumpur"}}}"""
        }
        asked.clear() // Only the newest question of a scene is worth showing.
        asked += Json.parseToJsonElement("""{"id":"q${count.incrementAndGet()}","runId":"r","threadId":"t","remainingMs":80000,"operation":{"action":"$action","input":$input}}""").jsonObject
    }

    /** From the midnight [first] starts at to the one [end] starts at, where this computer is. */
    private fun window(first: LocalDate, end: LocalDate) = TimeZone.currentSystemDefault().let { """{"from":"${first.atStartOfDayIn(it)}","to":"${end.atStartOfDayIn(it)}"}""" }

    fun answer(path: String, body: String): String? = when (path) {
        ServerRoute.FOLLOW_WORK.path -> """{"following":true}""".also { told += path to body }
        ServerRoute.START_WORK_CARDS.path, WorkCards.STOP_STARTS -> """{"ok":true}""".also { told += path to body }
        ServerRoute.DEVICE_REQUESTS.path -> JsonArray(asked.toList()).toString()
        DeviceCalendar.CLAIM -> {
            val id = Json.parseToJsonElement(body).jsonObject["id"]
            asked.firstOrNull { it["id"] == id }?.also { asked.remove(it) }?.toString() ?: "null"
        }
        DeviceCalendar.RESULT -> """{"accepted":true}""".also { told += path to body }
        else -> null
    }

    /** `GET /spaces` with [bots] as they are said to be. */
    fun dressed(spaces: String): String {
        val shown = bots ?: return spaces
        fun dress(bot: JsonObject): JsonObject? {
            val (status, line) = shown[bot["id"]?.jsonPrimitive?.contentOrNull] ?: return null
            return JsonObject(bot + mapOf("status" to JsonPrimitive(if (status == "unread") "idle" else status), "unread" to JsonPrimitive(status == "unread"), "pinned" to JsonPrimitive(false), "sectionId" to JsonPrimitive(null as String?), "preview" to JsonPrimitive(line)))
        }
        fun space(space: JsonObject) = JsonObject(space + mapOf("bots" to JsonArray(space["bots"]?.jsonArray.orEmpty().mapNotNull { dress(it.jsonObject) }), "groups" to JsonArray(emptyList())))
        val all = Json.parseToJsonElement(spaces).jsonObject
        return JsonObject(all.mapValues { (name, value) -> if (name == "spaces") JsonArray(value.jsonArray.map<JsonElement, JsonElement> { space(it.jsonObject) }) else if (name == "current" && value is JsonObject) space(value) else value }).toString()
    }
}

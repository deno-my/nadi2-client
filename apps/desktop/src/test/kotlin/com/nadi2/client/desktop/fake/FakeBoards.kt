package com.nadi2.client.desktop.fake

import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The boards of a small shop in January 2027. It keeps what the app changes, and is as strict as
 * the real server about what it takes. Every name is made up.
 */
class FakeBoards(private val malay: Boolean = false, empty: Boolean = false, /** As a server from before boards. */ private val missing: Boolean = false) {
    /** Takes no change to an item, as when the connection drops. */
    @Volatile
    var refusesItems = false

    /** Each board as the server gives it, the last changed first. */
    private val boards = ArrayList<JsonObject>()
    private val items = ConcurrentHashMap<String, List<JsonObject>>()
    private val pins = ArrayList<String>()
    private var made = 0

    private fun say(en: String, ms: String) = if (malay) ms else en

    init {
        if (!empty) seed()
    }

    private fun choices(vararg all: Pair<String, Pair<String, String?>>) = all.joinToString(",", "[", "]") { (id, look) -> """{"id":"$id","label":"${look.first}"${look.second?.let { ""","color":"$it"""" }.orEmpty()}}""" }

    private fun field(id: String, name: String, type: String, more: String = "") = """{"id":"$id","name":"$name","type":"$type"$more}"""

    private fun board(id: String, name: String, icon: String, vararg fields: String) {
        boards += Json.parseToJsonElement(
            """{"id":"$id","spaceId":"home","name":"$name","icon":"$icon","iconColor":null,"createdByBotId":"${FakeBots.NADI}","createdByUserId":null,"memberUserId":null,"kind":null,"fields":[${fields.joinToString(",")}],"views":[],
            "archivedAt":null,"createdAt":"2027-01-02T02:00:00.000Z","updatedAt":"2027-01-12T02:00:00.000Z"}""",
        ).jsonObject
        items[id] = emptyList()
    }

    private fun item(board: String, bot: String?, vararg values: Pair<String, Any?>) {
        val written = JsonObject(values.filter { it.second != null }.associate { (key, value) -> key to if (value is Number) JsonPrimitive(value) else if (value is Boolean) JsonPrimitive(value) else JsonPrimitive("$value") })
        items[board] = items.getValue(board) + record("$board-${items.getValue(board).size + 1}", board, written, bot)
    }

    private fun record(id: String, board: String, values: JsonObject, bot: String?) = Json.parseToJsonElement(
        """{"id":"$id","collectionId":"$board","spaceId":"home","values":$values,"startsAt":null,"endsAt":null,"allDay":true,"keys":[],"createdByBotId":${bot?.let { "\"$it\"" }},"createdByUserId":${if (bot == null) "\"me\"" else "null"},
        "archivedAt":null,"createdAt":"2027-01-08T03:00:00.000Z","updatedAt":"2027-01-12T02:00:00.000Z"}""",
    ).jsonObject

    private fun seed() {
        val name = ""","primary":true,"required":true"""
        board(
            "customers", say("Customers", "Pelanggan"), "users", field("customer", say("Name", "Nama"), "text", name),
            field("status", "Status", "select", ""","options":${choices("lead" to (say("Lead", "Bakal") to "blue"), "talking" to (say("Talking", "Berbincang") to "orange"), "won" to (say("Won", "Berjaya") to "green"), "lost" to (say("Lost", "Gagal") to "gray"))}"""),
            field("phone", say("Phone", "Telefon"), "phone"), field("email", say("Email", "E-mel"), "email"), field("website", say("Website", "Laman web"), "url"),
            field("next", say("Next follow-up", "Susulan seterusnya"), "date"), field("value", say("Value (RM)", "Nilai (RM)"), "number"), field("notes", say("Notes", "Nota"), "text"),
        )
        fun customer(who: String, phone: String, status: String, next: String?, value: Int, bot: String? = null, vararg more: Pair<String, Any?>) =
            item("customers", bot, "customer" to who, "phone" to phone, "status" to status, "next" to next, "value" to value, *more)
        customer("Farid Hamzah", "012-000 0102", "lead", "2027-01-15", 1200, FakeBots.NADI)
        customer("Kavitha Nair", "012-000 0104", "lead", "2027-01-13", 2400)
        customer("Hafiz Osman", "012-000 0105", "lead", "2027-01-18", 900, FakeBots.WRITER)
        customer(
            "Aina Rashid", "012-000 0101", "talking", "2027-01-12", 4800, FakeBots.NADI, "email" to "aina@example.com", "website" to "example.com",
            "notes" to say("Wants 200 gift boxes before the school holidays. Prefers a call after 3 pm.", "Mahu 200 kotak hadiah sebelum cuti sekolah. Lebih suka dihubungi selepas 3 petang."),
        )
        customer("Siti Zulaikha", "012-000 0106", "talking", "2027-01-11", 3500)
        customer("Tan Mei Ling", "012-000 0103", "won", "2027-01-28", 6500)
        customer("Jason Lim", "012-000 0107", "won", "2027-02-02", 8200, FakeBots.NADI)
        customer("Priya Raj", "012-000 0108", "lost", null, 1500)

        board(
            "tasks", say("Tasks", "Tugas"), "list-checks", field("task", say("Task", "Tugas"), "text", name),
            field("status", "Status", "select", ""","options":${choices("to_do" to (say("To do", "Belum buat") to "gray"), "doing" to (say("Doing", "Sedang buat") to "blue"), "done" to (say("Done", "Selesai") to "green"))}"""),
            field("due", say("Due date", "Tarikh akhir"), "date"), field("customer", say("Customer", "Pelanggan"), "relation", ""","targetCollectionId":"customers""""),
        )
        fun task(what: String, status: String, due: String?, bot: String? = null) = item("tasks", bot, "task" to what, "status" to status, "due" to due)
        task(say("Send new quote to Aina", "Hantar sebut harga kepada Aina"), "doing", "2027-01-12", FakeBots.NADI)
        task(say("Post new promo", "Siarkan promosi baharu"), "doing", "2027-01-14", FakeBots.WRITER)
        task(say("Call box supplier", "Hubungi pembekal kotak"), "to_do", "2027-01-14")
        task(say("Order name cards", "Tempah kad nama"), "to_do", "2027-01-14")
        task(say("Renew shop licence", "Perbaharui lesen kedai"), "to_do", "2027-01-20", FakeBots.NADI)
        task(say("Book van for delivery", "Tempah van penghantaran"), "to_do", "2027-01-22")
        task(say("Count stock for the new year", "Kira stok tahun baharu"), "to_do", "2027-01-26")
        task(say("Plan Ramadan opening hours", "Rancang waktu buka Ramadan"), "to_do", null)
        task(say("File December receipts", "Failkan resit Disember"), "done", "2027-01-06", FakeBots.NADI)
        task(say("Pay electricity bill", "Bayar bil elektrik"), "done", "2027-01-08")

        board("content", say("Content plan", "Pelan kandungan"), "megaphone", field("title", say("Title", "Tajuk"), "text", name), field("status", "Status", "select", ""","options":${choices("idea" to ("Idea" to "gray"), "published" to (say("Published", "Diterbitkan") to "green"))}"""))
        for (n in 1..12) item("content", null, "title" to "${say("Post", "Siaran")} $n", "status" to "idea")

        board(
            "expenses", say("Expenses", "Perbelanjaan"), "receipt", field("expense", say("Expense", "Perbelanjaan"), "text", name),
            field("category", say("Category", "Kategori"), "select", ""","options":${choices(*listOf("Travel", "Supplies", "Meals", "Software", "Shop", "Delivery").map { it.lowercase() to (it to null) }.toTypedArray())}"""),
            field("amount", say("Amount (RM)", "Jumlah (RM)"), "number"), field("date", say("Date", "Tarikh"), "date"), field("by", say("Paid by", "Dibayar oleh"), "text"), field("receipt", say("Receipt", "Resit"), "boolean"),
        )
        fun expense(what: String, category: String, amount: String, date: String, by: String, receipt: Boolean, bot: String? = null) =
            item("expenses", bot, "expense" to what, "category" to category, "amount" to amount.toBigDecimal(), "date" to date, "by" to by, "receipt" to receipt)
        expense("Parking at the market", "travel", "12.00", "2027-01-12", "Daniel", false)
        expense("Printer ink", "supplies", "135.00", "2027-01-11", "Farah", true, FakeBots.NADI)
        expense("Petrol", "travel", "90.00", "2027-01-09", "Daniel", true)
        expense("Packing boxes", "supplies", "210.00", "2027-01-08", "Farah", true)
        expense("Lunch with supplier", "meals", "84.20", "2027-01-07", "Aina", false)
        expense("Web address renewal", "software", "65.00", "2027-01-06", "Farah", true, FakeBots.NADI)
        expense("Shop lights", "shop", "126.50", "2027-01-05", "Daniel", true)
        expense("Courier to Penang", "delivery", "48.00", "2027-01-04", "Farah", true, FakeBots.WRITER)

        board("suppliers", say("Suppliers", "Pembekal"), "truck", field("name", say("Name", "Nama"), "text", name), field("phone", say("Phone", "Telefon"), "phone"))
        for (n in listOf("Kotak Jaya", "Kertas Utama", "Ink House", "Van Express", "Print Corner")) item("suppliers", null, "name" to n)
        pins += listOf("customers", "tasks")
    }

    /** The posts a shop plans with its bots, on the first of January 2027, and its other boards. */
    fun withPosts() = apply {
        val name = ""","primary":true,"required":true"""
        val channels = listOf("Instagram", "LinkedIn", "YouTube", "X", "TikTok")
        board(
            "posts", say("Nadi Bot posts", "Siaran Nadi Bot"), "megaphone", field("title", say("Title", "Tajuk"), "text", name),
            field("status", "Status", "select", ""","options":${choices("idea" to ("Idea" to "gray"), "draft" to (say("Draft", "Draf") to "blue"), "scheduled" to (say("Scheduled", "Dijadualkan") to "orange"), "posted" to (say("Posted", "Disiarkan") to "green"))}"""),
            field("channel", say("Channel", "Saluran"), "select", ""","options":${choices(*channels.map { it.lowercase() to (it to if (it == "TikTok") "blue" else null) }.toTypedArray())}"""),
            field("date", say("Post date", "Tarikh siaran"), "date"), field("video", "Video", "url"), field("caption", say("Caption", "Kapsyen"), "text"), field("notes", say("Notes", "Nota"), "text"),
        )
        fun post(status: String, en: String, ms: String, channel: String, date: String? = null, bot: String? = null, vararg more: Pair<String, Any?>) =
            item("posts", bot, "title" to say(en, ms), "status" to status, "channel" to channel.lowercase(), "date" to date, *more)
        val social = FakeBots.TRAVEL
        val writer = FakeBots.WRITER
        post("idea", "Five things a bot does before breakfast", "Lima perkara bot buat sebelum sarapan", "Instagram", bot = social)
        post("idea", "How we name our bots", "Cara kami menamakan bot", "LinkedIn")
        post("idea", "Boards in 30 seconds", "Papan dalam 30 saat", "YouTube", bot = social)
        post("idea", "A day without meetings", "Sehari tanpa mesyuarat", "LinkedIn")
        post("idea", "Meet the bot that plans dinner", "Kenali bot yang merancang makan malam", "Instagram", bot = writer)
        post("idea", "Before and after: one messy inbox", "Sebelum dan selepas: peti masuk bersepah", "X")
        post("idea", "Questions from our first users", "Soalan pengguna pertama kami", "TikTok")
        post("idea", "What our bots got wrong in 2026", "Kesilapan bot kami pada 2026", "LinkedIn", bot = social)
        post(
            "draft", "Launch day clip", "Klip hari pelancaran", "TikTok", bot = social, more = arrayOf(
                "video" to "example.com/clips/launch-day",
                "caption" to say("It is here. Your bots can now keep a board with you, card by card. Watch one plan a whole week of posts while you finish your coffee.", "Sudah tiba. Bot anda kini boleh mengurus papan bersama anda, kad demi kad."),
                "notes" to say("Cut to 24 seconds. Keep the first three seconds without words.", "Potong kepada 24 saat. Tiga saat pertama tanpa perkataan."),
            ),
        )
        post("draft", "New year, cleaner inbox", "Tahun baharu, peti masuk kemas", "Instagram", "2027-01-06", writer)
        post("draft", "Three prompts for a better Monday", "Tiga arahan untuk Isnin yang lebih baik", "X", "2027-01-11", social)
        post("draft", "How a bot gets its face", "Bagaimana bot mendapat wajahnya", "Instagram", "2027-01-12")
        post("draft", "From voice note to task list", "Daripada nota suara kepada senarai tugas", "TikTok", "2027-01-13", social)
        post("draft", "Why small teams like boards", "Mengapa pasukan kecil suka papan", "LinkedIn", "2027-01-14")
        post("draft", "Tip: pin the chats you use most", "Petua: sematkan chat yang kerap digunakan", "X", "2027-01-15", writer)
        post("scheduled", "Meet the office cat", "Kenali kucing pejabat", "Instagram", "2027-01-04", social)
        post("scheduled", "Tip: send a voice note instead", "Petua: hantar nota suara", "X", "2027-01-05", social)
        post("scheduled", "Customer question of the week", "Soalan pelanggan minggu ini", "LinkedIn", "2027-01-07")
        post("scheduled", "Weekend reading list", "Senarai bacaan hujung minggu", "LinkedIn", "2027-01-09", writer)
        post("posted", "Happy new year from all of us", "Selamat tahun baharu daripada kami", "Instagram", "2027-01-01", social)
        post("posted", "Our year in ten pictures", "Tahun kami dalam sepuluh gambar", "Instagram", "2026-12-31", social)
        post("posted", "Thank you, 2026", "Terima kasih, 2026", "LinkedIn", "2026-12-30")
        post("posted", "How to share a page", "Cara berkongsi halaman", "X", "2026-12-29", writer)
        post("posted", "Holiday hours", "Waktu cuti", "Instagram", "2026-12-24")
        post("posted", "Three boards we use daily", "Tiga papan yang kami guna setiap hari", "LinkedIn", "2026-12-22", social)
        post("posted", "A tour of the new chat list", "Lawatan senarai chat baharu", "YouTube", "2026-12-21")
        post("posted", "Ask a bot to read it aloud", "Minta bot membacanya", "TikTok", "2026-12-18")
        post("posted", "Meet the team", "Kenali pasukan kami", "Instagram", "2026-12-16")
        post("posted", "Hello, world", "Helo, dunia", "X", "2026-12-15")
        for ((id, called, icon, count) in listOf(
            listOf("todo", say("Tasks", "Tugas"), "list-checks", "10"), listOf("testings", say("Testings", "Ujian"), "", "15"), listOf("costs", say("Expenses", "Perbelanjaan"), "receipt", "8"),
            listOf("trip", say("Trip to Penang", "Ke Pulau Pinang"), "calendar", "6"), listOf("sellers", say("Suppliers", "Pembekal"), "truck", "5"), listOf("reading", say("Reading list", "Senarai bacaan"), "", "12"),
        )) {
            board(id, called, icon, field("name", say("Name", "Nama"), "text", name))
            for (n in 1..count.toInt()) item(id, null, "name" to if (n > 1) "$called $n" else if (id == "todo") say("Approve the launch clip", "Luluskan klip pelancaran") else say("Play the clip on an old phone", "Mainkan klip pada telefon lama"))
        }
        pins += listOf("posts", "todo")
    }

    /** As when a bot changes an item, at [at]. */
    @Synchronized
    fun changeByBot(board: String, item: String, at: String, vararg values: Pair<String, String>) {
        val before = items.getValue(board).first { it.id == item }
        val after = JsonObject(before + mapOf("values" to JsonObject(before.getValue("values").jsonObject + values.associate { it.first to JsonPrimitive(it.second) }), "updatedAt" to JsonPrimitive(at)))
        items[board] = listOf(after) + (items.getValue(board) - before)
    }

    /** A board made with "Blank board", under the icon's name the app stores for it. */
    fun withBlankBoard() = apply { board("ideas", "Shop ideas", "square-kanban", field("title", "Name", "text", ""","primary":true,"required":true"""), field("notes", "Notes", "text")) }

    /** As when a bot adds a column while the person has them open. */
    fun changeColumnsElsewhere(id: String) = replace(id) { board -> JsonObject(board + ("fields" to JsonArray(board.getValue("fields").jsonArray + Json.parseToJsonElement(field("birthday", "Birthday", "date"))))) }

    private fun replace(id: String, change: (JsonObject) -> JsonObject) {
        val at = boards.indexOfFirst { it.id == id }
        boards[at] = change(boards[at])
    }

    private val JsonObject.id: String get() = getValue("id").jsonPrimitive.content

    private fun JsonObject.counted(): JsonObject = JsonObject(this + ("recordCount" to JsonPrimitive(items[id].orEmpty().size)))

    private val broken = 503 to """{"code":"UNAVAILABLE","status":503,"message":"The server is busy."}"""
    private val gone = 404 to """{"code":"NOT_FOUND","status":404,"message":"Not found"}"""

    private fun bad(why: String) = 400 to """{"code":"BAD_REQUEST","status":400,"message":"$why"}"""

    /** The status and JSON answer below `/api/app/`, or null for a path that is not one of these. */
    @Synchronized
    fun answer(path: String, query: (String) -> String?, post: Boolean, body: String): Pair<Int, String>? {
        val parts = path.split('/')
        if (parts[0] == "sidebar-pins" && (post || query("includeCollections") == "true")) return if (missing) null else pins(parts, post, body)
        if (parts[0] != "collections") return null
        if (missing) return gone
        val sent = if (post && body.startsWith("{")) Json.parseToJsonElement(body).jsonObject else JsonObject(emptyMap())
        if (parts.size == 1) {
            if (!post) return 200 to JsonArray(boards.map { it.counted() }).toString()
            made++
            board("made-$made", sent.getValue("name").jsonPrimitive.content, sent["icon"]?.jsonPrimitive?.contentOrNull ?: "", *sent.getValue("fields").jsonArray.map { "$it" }.toTypedArray())
            return 200 to boards.last().toString()
        }
        val id = parts[1]
        val board = boards.firstOrNull { it.id == id } ?: return gone
        return when (parts.drop(2).filterIndexed { at, _ -> at != 1 }.joinToString("/")) {
            "" -> {
                if (post) replace(id) { JsonObject(it + sent.filterKeys { key -> key in setOf("name", "fields", "icon") }) }
                200 to boards.first { it.id == id }.toString()
            }
            "archive" -> {
                boards.removeAll { it.id == id }
                pins -= id
                200 to board.toString()
            }
            "records" -> if (post) save(id, sent) else 200 to JsonArray(items.getValue(id)).toString()
            "records/archive" -> {
                val item = items.getValue(id).firstOrNull { it.id == parts[3] } ?: return gone
                items[id] = items.getValue(id) - item
                200 to item.toString()
            }
            "records/relations" -> 200 to links(id, parts[3])
            else -> null
        }
    }

    private fun save(board: String, sent: JsonObject): Pair<Int, String> {
        if (refusesItems) return broken
        val values = sent["values"] as? JsonObject ?: return bad("values is required")
        val itemId = sent["recordId"]?.jsonPrimitive?.contentOrNull
        val before = itemId?.let { id -> items.getValue(board).firstOrNull { it.id == id } ?: return gone } ?: record("new-item-${++made}", board, JsonObject(emptyMap()), null)
        val changed = JsonObject((before.getValue("values").jsonObject + values).filterValues { it != JsonNull })
        val saved = JsonObject(before + mapOf<String, JsonElement>("values" to changed) + sent.filterKeys { it in setOf("startsAt", "endsAt", "allDay") })
        items[board] = listOf(saved) + items.getValue(board).filterNot { it.id == saved.id }
        return 200 to saved.toString()
    }

    /** Aina is what two of the tasks are about. */
    private fun links(board: String, item: String): String {
        val aina = items["customers"].orEmpty().firstOrNull { "Aina Rashid" in "$it" }?.id
        val tasks = items["tasks"].orEmpty().filter { it.id in setOf("tasks-1", "tasks-3") }
        fun link(direction: String, of: JsonObject, on: String, title: String) =
            """{"fieldId":"customer","direction":"$direction","recordId":"${of.id}","collectionId":"$on","collectionName":"${boards.first { it.id == on }.getValue("name").jsonPrimitive.content}","title":"$title"}"""
        return when {
            item == LAUNCH_CLIP -> listOf("todo", "testings").joinToString(",", "[", "]") { id -> items.getValue(id).first().let { link("outgoing", it, id, it.getValue("values").jsonObject.getValue("name").jsonPrimitive.content) } }
            board == "customers" && item == aina -> tasks.joinToString(",", "[", "]") { link("incoming", it, "tasks", it.getValue("values").jsonObject.getValue("task").jsonPrimitive.content) }
            board == "tasks" && tasks.any { it.id == item } && aina != null -> "[${link("outgoing", items.getValue("customers").first { it.id == aina }, "customers", "Aina Rashid")}]"
            else -> "[]"
        }
    }

    private fun pins(parts: List<String>, post: Boolean, body: String): Pair<Int, String> {
        if (!post) return 200 to pins.mapIndexed { at, id -> pin(at, id) }.joinToString(",", "[", "]")
        val sent = Json.parseToJsonElement(body).jsonObject
        if (sent.keys != setOf("collectionId")) return bad("Name one page or list")
        val id = sent.getValue("collectionId").jsonPrimitive.content
        pins -= id
        if (parts.size > 1) return 200 to """{"ok":true}"""
        pins += id
        return 200 to pin(pins.size - 1, id)
    }

    private fun pin(at: Int, id: String): String {
        val board = boards.first { it.id == id }
        return """{"id":"pin-$id","pageId":null,"collectionId":"$id","position":$at,"createdAt":"2027-01-03T02:00:00.000Z","page":null,"collection":{"id":"$id","name":${board["name"]},"icon":${board["icon"]},"iconColor":null,"kind":null}}"""
    }

    companion object {
        /** The item of [withPosts] that a bot moves. */
        const val LAUNCH_CLIP = "posts-9"
    }
}

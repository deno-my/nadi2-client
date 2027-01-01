package com.nadi2.client.desktop.fake

import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * What an open page asks for: who can open it, comments on it, a new version the bot drafted, a
 * routine its button runs, its live values, and the pages others shared. Every name is made up.
 */
class FakePages {
    /** Who can open every page here: private, people or link. */
    @Volatile
    var visibility = "private"

    /** In Malay, where a person or a bot wrote the words. */
    @Volatile
    var malay = false

    /** Comments of others on the page. */
    @Volatile
    var commented = false

    /** Whether the page has headings, which are what a comment can be about. */
    @Volatile
    var headings = true

    /** Hears what an open page had the app ask for, and what was sent. */
    @Volatile
    var onAsked: (path: String, body: String) -> Unit = { _, _ -> }

    /** The list of pages does not come. */
    @Volatile
    var slow = false

    /** The list of pages is refused. */
    @Volatile
    var fails = false

    /** The pages kept over the chats, by their ids. They are first in the list of pages too. */
    @Volatile
    var pinned: List<String> = emptyList()

    private class Listed(val id: String, val en: String, val ms: String, val icon: String, val color: String, val minutes: Long, val botId: String? = null, val groupId: String? = null)

    private fun inSpace(space: String?): List<Listed> = when (space) {
        null, "personal" -> listOf(
            Listed("page-weekend", "Penang weekend", "Penang weekend", "sun", "orange", 5, groupId = FakeNadi2Server.TRIP),
            Listed("page-meals", "Weekly meals", "Menu mingguan", "calendar", "green", 26 * 60, groupId = "Family"),
            Listed("page-budget", "House budget", "Bajet rumah", "coins", "teal", 2 * 60, FakeBots.NADI),
            Listed("page-hotels", "Hotel shortlist", "Senarai pendek hotel", "list-checks", "indigo", 27 * 60, groupId = FakeNadi2Server.TRIP),
            Listed("page-packing", "Packing list", "Senarai barang", "luggage", "blue", 28 * 60, FakeBots.TRAVEL),
            Listed("page-sleep", "Sleep and light", "Tidur dan cahaya", "moon", "purple", 3 * 24 * 60, FakeBots.RESEARCHER),
            Listed("page-langkawi", "Langkawi ideas", "Idea Langkawi", "sparkles", "pink", 3 * 24 * 60 + 90, FakeBots.TRAVEL),
            Listed("page-ipoh", "Ipoh by train", "Ke Ipoh dengan kereta api", "train-front", "gray", 4 * 24 * 60, FakeBots.TRAVEL),
            Listed("page-january", "January calendar", "Kalendar Januari", "calendar", "yellow", 8 * 24 * 60, FakeBots.NADI),
            Listed("page-flights", "Flight prices", "Harga penerbangan", "chart-column", "red", 10 * 24 * 60, FakeBots.TRAVEL),
        )
        "work" -> listOf(
            Listed("page-suppliers", "Supplier prices", "Harga pembekal", "truck", "gray", 50, "work-bot-0"),
            Listed("page-hiring", "Hiring plan", "Pelan pengambilan", "users", "indigo", 25 * 60, "work-bot-2"),
        )
        else -> emptyList()
    }

    /** The pages of [space] with [query] in their title: the pinned ones, then the newest. */
    fun list(space: String?, query: String?): String = inSpace(space).filter { say(it.en, it.ms).contains(query.orEmpty(), ignoreCase = true) }
        .sortedWith(compareBy({ pinned.indexOf(it.id).let { at -> if (at < 0) Int.MAX_VALUE else at } }, { it.minutes }))
        .joinToString(",", """{"items":[""", """],"nextCursor":null}""") {
            """{"id":"${it.id}","title":${JsonPrimitive(say(it.en, it.ms))},"botId":${it.botId?.let(::JsonPrimitive)},"groupId":${it.groupId?.let(::JsonPrimitive)},"visibility":"private","spaceWide":false,
                "currentVersion":3,"pinned":${it.id in pinned},"chatPinned":false,"icon":"${it.icon}","iconColor":"${it.color}","createdAt":"${ago(it.minutes + 60)}","updatedAt":"${ago(it.minutes)}"}"""
        }

    private fun pins() = inSpace(null).filter { it.id in pinned }.sortedBy { pinned.indexOf(it.id) }.joinToString(",", "[", "]") {
        """{"id":"pin-${it.id}","pageId":"${it.id}","page":{"id":"${it.id}","title":${JsonPrimitive(say(it.en, it.ms))}}}"""
    }

    private val people = linkedMapOf<String, Pair<String, String?>>()

    fun reset() {
        visibility = "private"
        malay = false
        commented = false
        headings = true
        people.clear()
        pinned = emptyList()
        slow = false
        fails = false
    }

    /** Shares the page with two people. */
    fun shareWithTwo() {
        visibility = "people"
        people["g1"] = "farid@example.com" to "Farid Hassan"
        people["g2"] = "mei@example.com" to "Mei Ling"
    }

    private fun say(en: String, ms: String) = if (malay) ms else en

    private fun ago(minutes: Long) = Instant.now().minusSeconds(minutes * 60).toString()

    /** The JSON answer below `/api/app/`, or null for a path that is not one of these. */
    fun answer(path: String, post: Boolean, body: String): String? {
        fun sent(name: String) = Json.parseToJsonElement(body).jsonObject[name]?.jsonPrimitive?.content.orEmpty()
        val parts = path.split('/')
        if (post) onAsked(path, body)
        return when {
            path == "sidebar-pins" -> {
                if (post) pinned = pinned - sent("pageId") + sent("pageId")
                pins()
            }
            path == "sidebar-pins/remove" -> """{"ok":true}""".also { pinned = pinned - sent("pageId") }
            path == "page-reviews" -> shared()
            path == "thread/reply-page" -> """{"pageId":"page-reply"}"""
            parts[0] == "page-reviews" -> when (parts.getOrNull(2)) {
                null -> """{${page(parts[1])},"owner":false,"canRequestRevision":false}"""
                "grants" -> when {
                    !post -> people.entries.joinToString(",", "[", "]") { (id, person) -> grant(id, person) }
                    parts.size > 3 -> """{"ok":true}""".also { people.remove(sent("grantId")) }
                    else -> "g${people.size + 1}".let { id ->
                        people[id] = sent("email") to null
                        grant(id, people.getValue(id))
                    }
                }
                "comments" -> if (post) """{"ok":true}""" else comments(parts[1])
                "drafts" -> if (post) """{"version":4}""" else """{"html":${JsonPrimitive(document().replace("5:30 PM", "4:45 PM"))}}"""
                else -> """{"ok":true}"""
            }
            parts[0] != "pages" || parts.size == 1 -> null
            parts.size == 2 -> """{${page(parts[1])},"botId":"${FakeBots.TRAVEL}","groupId":null,"visibility":"$visibility","abilities":["ask"],"canRequestRevision":true,"openComments":${if (commented) 2 else 0}}"""
            parts[2] == "visibility" -> {
                if (post) {
                    visibility = sent("visibility")
                    if (visibility != "people") people.clear()
                }
                """{"visibility":"$visibility","shareUrl":${if (visibility == "private") "null" else "\"https://example.com/p/penang-weekend\""},"owner":{"name":"Aina Rahman","email":"aina@example.com"}}"""
            }
            path.endsWith("routine-action") -> """{"name":"${say("Morning weather check", "Semakan cuaca pagi")}","revision":"1"}"""
            path.endsWith("routine-action/run") -> """{"runId":"run-1"}"""
            path.endsWith("/source") -> """{"value":{"now":"31°","later":"${say("rain after 4 PM", "hujan selepas 4 PTG")}"},"asOf":"${Instant.now()}"}"""
            else -> null
        }
    }

    private fun grant(id: String, person: Pair<String, String?>) = """{"id":"$id","email":"${person.first}","name":${person.second?.let { "\"$it\"" }}}"""

    private fun page(id: String): String {
        val title = when (id) {
            "page-kitchen" -> say("Kitchen plan and costs", "Pelan dan kos dapur")
            "page-week" -> say("Weekly plan", "Rancangan mingguan")
            else -> "Penang weekend"
        }
        val whole = if (id == "page-kitchen") kitchen() else document()
        val document = JsonPrimitive(if (headings) whole else whole.replace(Regex("<(/?)h[12]>"), "<$1p>"))
        return """"id":"$id","title":"$title","updatedAt":"${ago(19)}","html":$document,"document":$document,"version":3,"currentVersion":3,"readerState":{"tickets":true}"""
    }

    private fun comments(pageId: String): String {
        fun one(id: String, author: String, mine: Boolean, minutes: Long, passage: String, words: String, revision: String = "null") =
            """{"id":"$id","version":3,"section":"${say("Saturday", "Sabtu")}","sectionOccurrence":0,"body":${JsonPrimitive("\u201C$passage\u201D\n\n$words")},"author":"$author","mine":$mine,"createdAt":"${ago(minutes)}","resolvedAt":null,"revision":$revision}"""
        if (pageId == "page-kitchen") return """{"items":[${one("k1", "Mei Ling", false, 50, say("Light grey stone, 3 metres", "Batu kelabu muda, 3 meter"), say("Is it easy to clean?", "Mudahkah dibersihkan?"))}],"nextCursor":null}"""
        if (!commented) return """{"items":[],"nextCursor":null}"""
        return """{"items":[${one("c1", "Farid Hassan", false, 10, say("Lunch at the hawker centre", "Makan tengah hari di pusat penjaja"), say("It is closed on Saturdays. Maybe the one on Kimberley Street?", "Tutup pada hari Sabtu. Mungkin yang di Kimberley Street?"))},
            ${one("c2", "Mei Ling", false, 26 * 60, say("Sunset at the jetty", "Matahari terbenam di jeti"), say("Can we be there by 5? I want photos.", "Boleh kita sampai sebelum pukul 5? Saya mahu ambil gambar."), """{"id":"d1","status":"ready","resultVersion":null}""")}],"nextCursor":null}"""
    }

    private fun shared(): String {
        val rows = listOf(
            listOf("page-kitchen", say("Kitchen plan and costs", "Pelan dan kos dapur"), "Farid Hassan", "35", "1"),
            listOf("page-raya", say("Raya open house", "Rumah terbuka Raya"), "Mei Ling", "1500", "0"),
            listOf("page-club", say("Book club reading list", "Senarai bacaan kelab buku"), "Daniel Tan", "6000", "1"),
        )
        return rows.joinToString(",", """{"items":[""", """],"nextCursor":null}""") { (id, title, owner, minutes, comments) ->
            """{"id":"$id","title":"$title","owner":"$owner","updatedAt":"${ago(minutes.toLong())}","comments":$comments}"""
        }
    }

    /** The weekend's page with a live value, ticks and buttons, which only ask the app. */
    fun document(): String {
        val html = FakePages::class.java.getResource("/penang-weekend.html")!!.readText()
        val words = if (!malay) html else MALAY.entries.fold(html) { text, (en, ms) -> text.replace(en, ms) }
        val tools = """<style>.todo label{display:flex;gap:8px;padding:6px 0}.todo button{margin:12px 8px 0 0;padding:7px 14px;border:0;border-radius:8px;background:#1E2023;color:#fff;font:inherit;font-weight:500}.todo button+button{background:#EDEDF0;color:#1E2023}</style>
<section class="todo" id="todo"><h2>${say("Before you go", "Sebelum bertolak")}</h2>
<label><input type="checkbox" checked>${say("Buy the ferry tickets", "Beli tiket feri")}</label><label><input type="checkbox">${say("Book the Sunday lunch", "Tempah makan tengah hari Ahad")}</label>
<button id="run">${say("Check the weather now", "Semak cuaca sekarang")}</button><button id="reply">${say("Move it a week", "Tunda seminggu")}</button></section>
<script>
const send = (m) => parent.postMessage(m, "*");
addEventListener("message", (e) => { if (e.source === parent && e.data?.type === "nadi2-page:source" && e.data.ok) document.querySelector(".tiles div").lastChild.data = e.data.value.now + ", " + e.data.value.later; if (e.source === parent && e.data?.type === "nadi2-page:source") send({ type: "nadi2-page:state", values: { weather: e.data.ok } }); });
send({ type: "nadi2-page:source-fetch", id: "weather" });
document.querySelectorAll("input").forEach((box, n) => box.onchange = () => send({ type: "nadi2-page:state", values: { ["item" + n]: box.checked } }));
run.onclick = () => send({ type: "nadi2-page:run-routine", id: "routine-weather" });
reply.onclick = () => send({ type: "nadi2-page:reply", text: reply.textContent });
</script></main>"""
        return "<!DOCTYPE html><html><head>" + words.substringAfter("<html lang=\"en\">").replace("</main>", tools)
    }

    private fun kitchen(): String {
        val rows = listOf(
            Triple(say("Cabinets", "Kabinet"), say("Oak doors, white frame", "Pintu oak, rangka putih"), "RM 9,800"), Triple(say("Worktop", "Permukaan"), say("Light grey stone, 3 metres", "Batu kelabu muda, 3 meter"), "RM 4,200"),
            Triple(say("Sink and tap", "Singki dan paip"), say("Single bowl, brushed steel", "Satu mangkuk, keluli"), "RM 1,150"), Triple(say("Tiles", "Jubin"), say("White, 10 by 20 cm", "Putih, 10 kali 20 cm"), "RM 1,400"),
        ).joinToString("") { (what, choice, cost) -> "<tr><td>$what<td>$choice<td style=\"text-align:right\">$cost" }
        return "<!DOCTYPE html><html><head>" + document().substringAfter("<html><head>").substringBefore("<main>") + "<main><h1>${say("Kitchen plan and costs", "Pelan dan kos dapur")}</h1><p class=\"sub\">" +
            "${say("Work starts on 5 January and takes about three weeks", "Kerja bermula pada 5 Januari, kira-kira tiga minggu")}</p><h2>${say("What we chose", "Pilihan kami")}</h2><table>$rows</table></main></html>"
    }

    private companion object {
        val MALAY = linkedMapOf(
            "Two days in George Town, 19 and 20 December" to "Dua hari di George Town, 19 dan 20 Disember", ">Weather<" to ">Cuaca<", "31°, rain after 4 PM" to "31°, hujan petang", ">Staying in<" to ">Menginap di<",
            ">Budget for two<" to ">Bajet berdua<", "Saturday" to "Sabtu", "Sunday" to "Ahad", "Ferry to the island" to "Feri ke pulau", "Walk along Armenian Street" to "Berjalan di Armenian Street",
            "Lunch at the hawker centre" to "Makan tengah hari di pusat penjaja", "Sunset at the jetty" to "Matahari terbenam di jeti", "Bus to Batu Ferringhi" to "Bas ke Batu Ferringhi",
            "Swim and a slow lunch" to "Berenang dan makan tengah hari", "Back to George Town for the bags" to "Kembali ke George Town untuk beg", "Flight home" to "Penerbangan pulang",
            "If it rains, swap the beach for the museum on Farquhar Street." to "Jika hujan, tukar pantai dengan muzium di Farquhar Street.", "Ferry times" to "Waktu feri", " AM<" to " PG<", " PM<" to " PTG<",
        )
    }
}

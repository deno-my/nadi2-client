package com.nadi2.client.desktop.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList

/** Made-up items of a vault, below `/vault`. Every value in it is invented. */
class FakeVault {
    val items = CopyOnWriteArrayList(ITEMS)

    /** The person has said who they are. */
    @Volatile
    var known = true

    fun reset() {
        known = true
        items.clear()
        items.addAll(ITEMS)
    }

    /** The status and the answer. */
    fun answer(path: String, post: Boolean, body: String): Pair<Int, String> {
        val name = path.substringBefore('/')
        return when {
            path.isEmpty() && !post -> 200 to items.joinToString(",", "[", "]")
            path.isEmpty() -> {
                val sent = Json.parseToJsonElement(body).jsonObject
                val destination = sent.getValue("destination").jsonObject
                val old = destination["name"]?.jsonPrimitive?.content
                val saved = JsonObject(
                    mapOf("name" to JsonPrimitive(old ?: "new-item"), "origin" to destination.getValue("origin"), "auth" to destination.getValue("auth"), "note" to JsonPrimitive("")) +
                        mapOf("title" to (sent["title"] ?: JsonPrimitive("New item")), "policy" to (sent["policy"] ?: JsonPrimitive("allow")), "allBots" to JsonPrimitive(true)),
                ).toString()
                items.removeIf { it.startsWith("""{"name":"$old"""") }
                items += saved
                200 to saved
            }
            path == "import" -> 200 to """{"added":2,"skipped":{},"notSaved":[]}"""
            path.endsWith("/reveal") -> if (!known) 403 to """{"code":"IDENTITY_CONFIRMATION_REQUIRED","status":403,"message":"Confirm it's you"}""" else 200 to (SECRETS[name] ?: """{"value":"made-up-value-for-a-picture"}""")
            path.endsWith("/remove") -> {
                items.removeIf { it.startsWith("""{"name":"$name"""") }
                200 to """{"ok":true}"""
            }
            path.endsWith("/activity") -> 200 to if (name == "bakery-orders") USES else "[]"
            else -> 404 to ""
        }
    }

    companion object {
        private fun item(name: String, title: String, origin: String, auth: String, preview: String, more: String = """"policy":"allow","allBots":true,"botIds":[]""", note: String = "") =
            """{"name":"$name","title":"$title","origin":"$origin","auth":$auth,"preview":$preview,"note":"$note",$more,"alsoOn":[],"createdAt":"2026-11-20T08:00:00Z","updatedAt":"2026-11-20T08:00:00Z"}"""

        private val ITEMS = listOf(
            item("bakery-orders", "Flour & Co", "https://orders.flourandco.example", """{"type":"login"}""", """{"username":"aina@bakery.example","otp":true}""", """"policy":"ask","allBots":false,"botIds":["${FakeBots.WRITER}"]""", "For the weekly flour order"),
            item("parcel-post", "parcelpost.example", "https://parcelpost.example", """{"type":"login"}""", """{"username":"aina"}"""),
            item("shop-card", "Visa \u00b7\u00b7 4242", "", """{"type":"card"}""", """{"card":{"brand":"Visa","last4":"4242","expMonth":8,"expYear":2028,"name":"Aina Rahman","billing":"shop-contact"}}""", note = "Supplies only"),
            item("shop-contact", "Bakery", "", """{"type":"contact"}""", """{"contact":{"name":"Aina Rahman","line1":"12 Jalan Contoh","city":"George Town","region":"Penang","postalCode":"10000","country":"Malaysia","phone":"+60 4 000 0000","email":"aina@bakery.example"}}"""),
            item("maps-key", "Maps", "https://api.maps.example", """{"type":"bearer"}""", "{}"),
            item("deploy-token", "Deploy token", "", """{"type":"command"}""", "{}", """"policy":"off","allBots":true,"botIds":[]"""),
        )

        private val SECRETS = mapOf(
            "bakery-orders" to """{"fields":[{"label":"Username","value":"aina@bakery.example","hidden":false},{"label":"Password","value":"made-up-for-a-picture","hidden":true}],"otp":"MADE UPKE YFOR PICT"}""",
            "shop-card" to """{"card":{"number":"4242424242424242","expMonth":8,"expYear":2028,"cvc":"123","name":"Aina Rahman","billing":"shop-contact"}}""",
        )

        private const val USES = """[{"at":"2026-12-10T01:20:00Z","botName":"Writer","site":"https://orders.flourandco.example","chat":{"title":"Weekly order"}},{"at":"2026-12-03T01:20:00Z","botName":"Writer","site":"https://orders.flourandco.example","chat":null}]"""

        val BOTS = """[{"id":"${FakeBots.WRITER}","name":"Writer","color":"#4F7CAC","spaceId":"personal","spaceName":"Personal","archived":false},{"id":"${FakeBots.TRAVEL}","name":"Travel planner","color":"#6B8E5A","spaceId":"personal","spaceName":"Personal","archived":false}]"""

        const val ADDRESSES = """{"domain":"bots.example","addresses":[{"botId":"b1","botName":"Writer","address":"writer@bots.example"}]}"""

        const val EXPORT = "name,url,username,password\nMail,https://mail.example,aina,made-up-1\nBank,https://bank.example,aina,made-up-2\nMail again,https://mail.example,aina,made-up-3\nParcel,https://parcelpost.example,aina,made-up-4\nRouter,http://192.168.1.1,admin,made-up-5\nForum,https://forum.example,aina,\n"
    }
}

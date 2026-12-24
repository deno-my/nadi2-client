package com.nadi2.client.desktop.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList

/** Made-up approval rules, what they approved and a spending limit, below `/approvals`. */
class FakeApprovals {
    @Volatile
    var mode = "auto"

    @Volatile
    var limit: String? = """{"amount":20000,"currency":"usd","period":"month"}"""

    val rules = CopyOnWriteArrayList(RULES)

    fun reset() {
        mode = "auto"
        rules.clear()
        rules.addAll(RULES)
    }

    fun answer(path: String, post: Boolean, body: String): String? {
        val sent = if (post && body.isNotBlank()) Json.parseToJsonElement(body).jsonObject else null
        return when {
            path == "mode" -> {
                sent?.get("mode")?.let { mode = it.jsonPrimitive.content }
                """{"mode":"$mode","checkerAvailable":true}"""
            }
            path == "rules/preview" -> reading(sent!!.getValue("sentence").jsonPrimitive.content)
            path == "rules" && post -> {
                val sentence = sent!!.getValue("sentence").jsonPrimitive.content
                rules.add(0, rule("rule-${rules.size + 10}", sentence, "always_allow"))
                """{"id":"rule-new"}"""
            }
            path == "rules" -> """{"target":{"scope":"account","spaceId":null},"mode":"$mode","rules":${rules.joinToString(",", "[", "]")}}"""
            path.endsWith("/remove") -> {
                val id = path.split('/')[1]
                rules.removeIf { it.contains("\"id\":\"$id\"") }
                """{"ok":true}"""
            }
            path.startsWith("rules/") -> """{"ok":true}"""
            path == "uses" -> USES
            path == "spending-limit" -> {
                sent?.get("limit")?.let { limit = it.toString().takeIf { text -> text != "null" } }
                """{"limit":$limit,"spent":6240,"shown":true}"""
            }
            path == "payments" -> PAYMENTS
            else -> null
        }
    }

    private fun reading(sentence: String) = if ("everything" in sentence) """{"checked":true,"interpretation":"Allow any action.","effect":"always_allow","tooBroad":true,"alwaysAsks":[]}"""
    else """{"checked":true,"interpretation":"Allow git pull when it runs in ~/codes/app.","effect":"always_allow","tooBroad":false,"alwaysAsks":[]}"""

    private companion object {
        fun rule(id: String, sentence: String, effect: String, more: String = "", modes: String = """"auto"""", kind: String = "sentence") =
            """{"id":"$id","kind":"$kind","sentence":${JsonPrimitive(sentence)},"interpretation":"","effect":"$effect","broad":false,"exact":null,"spaceId":null,"createdAt":"2026-11-28T09:00:00Z","useCount":0,"appliesIn":[$modes]$more}"""

        val RULES = listOf(
            rule("rule-1", "Always allow git pull in ~/codes/bakery-site", "always_allow", ""","deviceId":"d1","deviceName":"Aina's MacBook","lastUsedAt":"2026-12-10T07:12:00Z","useCount":14"""),
            rule("rule-2", "Always ask before deleting files", "require_approval"),
            rule("rule-3", "Never send email outside bakery.example", "deny", ""","lastUsedAt":"2026-12-02T10:00:00Z","useCount":1"""),
            rule("rule-4", "Block posting to #announcements", "deny", ""","botName":"Writer"""", """"never","ask","auto"""", "exact"),
        )

        fun use(id: String, summary: String, rule: String, at: String, more: String = "") =
            """{"id":"$id","ruleId":"rule-1","ruleSentence":${JsonPrimitive(rule)},"toolName":"bash","summary":${JsonPrimitive(summary)},"decision":"allow","deviceId":"d1","createdAt":"$at"$more}"""

        const val CHAIN = ""","chainId":"c1","chainSummary":"git pull && npm run build""""

        val USES = """{"uses":[${
            listOf(
                use("u4", "npm run build", "Always allow npm run build in ~/codes/bakery-site", "2026-12-10T07:12:01Z", CHAIN),
                use("u3", "git pull", "Always allow git pull in ~/codes/bakery-site", "2026-12-10T07:12:00Z", CHAIN),
                use("u2", "git pull", "Always allow git pull in ~/codes/bakery-site", "2026-12-09T15:40:00Z"),
                use("u1", "ls ~/codes", "Always allow ls", "2026-12-09T09:05:00Z").replace("\"ruleId\":\"rule-1\"", "\"ruleId\":null"),
            ).joinToString(",")
        }],"nextCursor":"more"}"""

        const val PAYMENTS = """[{"id":"p1","site":"flourandco.example","amount":4840,"currency":"usd","botName":"Writer","createdAt":"2026-12-08T04:00:00Z"},{"id":"p2","site":"parcelpost.example","amount":1400,"currency":"usd","botName":"Travel planner","createdAt":"2026-12-03T04:00:00Z"}]"""
    }
}

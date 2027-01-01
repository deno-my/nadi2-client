package com.nadi2.client.desktop.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Managing the made-up spaces, as the routes under `/spaces/{spaceId}` and `/space-items` do. */
class FakeSpaces(private val server: FakeNadi2Server) {
    /** The answer for [path] below `/api/app`, or null for one that is not about managing spaces. */
    fun answer(path: String, post: Boolean, body: String): String? {
        if (path == "space-settings") {
            if (post) ownVault = Json.parseToJsonElement(body).jsonObject.getValue("enabled").jsonPrimitive.boolean
            return if (ownVault) """["credentials"]""" else "[]"
        }
        if (path == "space-items/set") return Json.parseToJsonElement(body).jsonObject.let { """{"allSpaces":${it["allSpaces"]},"spaceIds":${it["spaceIds"]}}""" }
        if (path == "space-items") return if (post) OK else ITEMS
        if (path == "space-invites/preview" && "old" in body) return null
        if (path == "space-invites/preview") return """{"spaceId":"shop","spaceName":"Weekend market","inviterName":"Mei Tan","alreadyMember":false}"""
        if (path == "space-invites/accept") return """{"spaceId":"work"}"""
        if (!path.startsWith("spaces/")) return null
        val id = path.split('/')[1]
        return when (path.removePrefix("spaces/$id")) {
            "" -> {
                val name = Json.parseToJsonElement(body).jsonObject.getValue("name").jsonPrimitive.content
                server.spaces = server.spaces.map { if (it.id == id) it.copy(name = name) else it }
                """{"id":"$id","name":"$name"}"""
            }
            "/remove" -> {
                server.spaces = server.spaces.filter { it.id != id }
                """{"ok":true,"activeSpaceId":"personal"}"""
            }
            "/members" -> if (post) OK.also { added = true } else members()
            "/invites" -> """{"url":"https://nadi.bot/invite/q7Yw2dLk","expiresAt":"2030-01-01T00:00:00.000Z","emailed":${"email" in body}}""".also { open++ }
            "/invites/cancel" -> OK.also { open = 0 }
            else -> null
        }
    }

    /** Whether the open space has a vault of its own, and what it and the space's memory provider hold. */
    var ownVault = false
    val vault = FakeVault().apply { items.removeAll { "login" !in it } }
    val memory = FakeMemory()

    private var added = false
    private var open = 1

    private fun members(): String {
        val hakim = """{"userId":"u3","name":"Hakim Osman","email":"hakim@example.com","role":"member"}"""
        return """{"spaceName":"Work","canManage":true,"openInvites":$open,"organizationName":"Aina's bakery","takesSpaceInvites":true,
            "members":[{"userId":"u1","name":"Aina Rahman","email":"aina@example.com","role":"owner"},${if (added) "$hakim," else ""}
                {"userId":"u2","name":"Mei Tan","email":"mei@example.org","role":"member","guest":true}],"addable":[${if (added) "" else hakim}]}"""
    }

    private companion object {
        const val OK = """{"ok":true}"""

        const val ITEMS = """[{"kind":"skill","id":"k1","name":"House style","availability":{"allSpaces":true,"spaceIds":[]}},
            {"kind":"skill","id":"k2","name":"Weekly report","availability":{"allSpaces":false,"spaceIds":["personal"]}},
            {"kind":"install","id":"p1","name":"Bakery stock","availability":{"allSpaces":true,"spaceIds":[]}},
            {"kind":"mcpServer","id":"m1","name":"Order book","availability":{"allSpaces":false,"spaceIds":["personal"]}}]"""
    }
}

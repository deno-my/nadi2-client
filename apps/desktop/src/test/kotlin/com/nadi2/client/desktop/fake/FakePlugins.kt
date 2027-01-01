package com.nadi2.client.desktop.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The plugins of a person in several Spaces, for the pictures of the Added tab: apps, skills and MCP
 * servers, and the Spaces each one works in, which can be changed. All of it is made up.
 */
class FakePlugins {
    @Volatile
    var shown = false

    /** Nothing was added yet. */
    @Volatile
    var empty = false

    private class Plugin(val kind: String, val id: String, val name: String, val app: String? = null, var spaces: List<String>? = null, val bots: List<String>? = null, val more: String = "")

    private var plugins = emptyList<Plugin>()

    fun reset() {
        shown = false
        empty = false
        plugins = listOf(
            Plugin(SERVER, "m1", "Linear", "linear", more = ""","toolCount":21"""),
            Plugin(SERVER, "m2", "Notion", "notion", more = ""","status":"needs_sign_in""""),
            Plugin(SERVER, "m3", "GitHub", "github", listOf("personal")),
            Plugin(SERVER, "m4", "Price list", null, listOf("work", "school"), listOf("work-bot-0", "work-bot-2")),
            Plugin("skill", "k1", "quote-writer", spaces = listOf("work"), bots = listOf("work-bot-1")),
            Plugin("skill", "k2", "weekly-report"),
            Plugin("skill", "k3", "recipe-box", spaces = listOf("personal")),
        )
    }

    init {
        reset()
    }

    /** The status and the answer below `/api/app` in [space], or null for a path that is not about plugins. */
    fun answer(path: String, post: Boolean, body: String, space: String): Pair<Int, String>? = if (!shown) null else when {
        path == "apps/catalog" -> 200 to CATALOG
        path == "apps/accounts" -> 200 to """{"accounts":[${accounts(space).joinToString(",")}],"redirectUri":"https://nadi.example/cb"}"""
        path == "skills/library" -> 200 to """{"skills":[${here(space).filter { it.kind != SERVER }.joinToString(",") { skill(it, space) }}],"ready":[],"taught":[]}"""
        path.startsWith("skills/") && path.endsWith("/document") -> 200 to """{"content":"","body":"## Steps\n\n1. Read the request.\n2. Write the quote."}"""
        path == "space-items/set" -> 200 to place(body)
        path == "space-items" && post -> 200 to choose(body)
        path == "space-items" -> 200 to (if (empty) emptyList() else plugins).joinToString(",", "[", "]") { """{"kind":"${it.kind}","id":"${it.id}","name":"${it.name}","availability":${availability(it)}}""" }
        else -> null
    }

    private fun availability(plugin: Plugin) = """{"allSpaces":${plugin.spaces == null},"spaceIds":[${(plugin.spaces ?: listOf("personal")).joinToString(",") { "\"$it\"" }}]}"""

    private fun here(space: String) = if (empty) emptyList() else plugins.filter { it.spaces == null || space in it.spaces!! }

    private fun place(body: String): String {
        val sent = Json.parseToJsonElement(body).jsonObject
        val plugin = plugins.first { it.id == sent.getValue("id").jsonPrimitive.content }
        plugin.spaces = if (sent.getValue("allSpaces").jsonPrimitive.boolean) null else sent.getValue("spaceIds").jsonArray.map { it.jsonPrimitive.content }
        return availability(plugin)
    }

    private fun choose(body: String): String {
        val sent = Json.parseToJsonElement(body).jsonObject
        val space = sent.getValue("spaceId").jsonPrimitive.content
        val ids = sent.getValue("items").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        plugins.filter { it.id in ids && it.spaces != null && space !in it.spaces!! }.forEach { it.spaces = it.spaces!! + space }
        return """{"ok":true}"""
    }

    /** An account, or a bot's choice of one, belongs to the Space it was made in. */
    private fun accounts(space: String): List<String> {
        if (empty) return emptyList()
        val own = here(space).filter { it.kind == SERVER }.map { account(it.id, it.app, it.name, it.bots?.takeIf { space == "work" }, ""","canManage":true${it.more}""") }
        val outlook = account("c1", "outlook", "aina@example.com", null, ""","kind":"microsoft","canManage":false""")
        if (space != "work") return own + outlook
        return own + outlook + account("c2", "microsoft-teams", "aina@example.com", null, ""","kind":"microsoft","canManage":false""") +
            account("o1", null, "Company wiki", null, ""","organization":true,"canManage":false""")
    }

    private fun account(id: String, app: String?, name: String, bots: List<String>?, more: String) =
        """{"id":"$id","appId":${app?.let { "\"$it\"" }},"name":"$name","allBots":${bots == null},"botIds":[${bots.orEmpty().joinToString(",") { "\"$it\"" }}]$more}"""

    private fun skill(plugin: Plugin, space: String): String {
        val bots = if (space == "work") plugin.bots ?: List(WORK_BOTS.size) { "work-bot-$it" } else FakeBots.run { listOf(NADI, WRITER, TRAVEL, RESEARCHER) }
        return """{"id":"${plugin.id}","name":"${plugin.name}","description":"Writes it the way the shop does.","kind":"yours","editable":true,"removable":true,"botIds":[${bots.joinToString(",") { "\"$it\"" }}]}"""
    }

    companion object {
        private const val SERVER = "mcpServer"

        /** The bots of Work. */
        val WORK_BOTS = listOf("Nadi", "Proposal writer", "Price keeper", "Reception")

        /** Personal, Work and School, with the bots the pictures name. */
        fun spaces(work: String = "Work") = listOf(FakeSpace("personal", "Personal"), FakeSpace("work", work, unread = 4, bots = WORK_BOTS), FakeSpace("school", "School"))

        private fun app(id: String, name: String, line: String, about: String, abilities: List<String>, connect: String = "sign_in") =
            """{"id":"$id","name":"$name","category":"work","line":"$line","about":"$about","abilities":[${abilities.joinToString(",") { "\"$it\"" }}],"keywords":[],"connect":"$connect"}"""

        private val CATALOG = """{"categories":[{"id":"work","name":"Productivity"}],"apps":[""" + listOf(
            app(
                "linear", "Linear", "Issues, projects and cycles", "Linear is where your team plans and tracks work. Bots can find, file and update issues and follow projects and cycles.",
                listOf("Find issues and projects", "File and update issues", "Follow cycles"),
            ),
            app("notion", "Notion", "Docs, wikis and databases", "Notion is where your team writes.", listOf("Read pages", "Write pages")),
            app("github", "GitHub", "Code and pull requests", "GitHub is where your team keeps code.", listOf("Read code", "Open pull requests")),
            app("outlook", "Outlook", "Email and calendar", "Outlook is your email.", listOf("Read email", "Draft email"), "microsoft"),
            app("microsoft-teams", "Microsoft Teams", "Chats and meetings", "Teams is where your team talks.", listOf("Read chats"), "microsoft"),
        ).joinToString(",") + "]}"
    }
}

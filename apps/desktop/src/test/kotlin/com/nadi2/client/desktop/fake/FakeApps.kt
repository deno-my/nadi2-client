package com.nadi2.client.desktop.fake

/**
 * App Connect of the pictures: apps that need more than a sign-in, custom servers and skills. The
 * plain answers of [FakeNadi2Server] stay for every other screen, until [shown] is on. Every name,
 * address and skill of a person in it is made up.
 */
class FakeApps {
    /** App Connect is the screen, not a part of a chat. */
    @Volatile
    var shown = false

    fun reset() {
        shown = false
    }

    /** The status and the answer below `/api/app`, or null for a path that is not App Connect's. */
    fun answer(path: String, post: Boolean): Pair<Int, String>? = if (!shown) null else when {
        path == "apps/catalog" -> 200 to CATALOG
        path == "apps/accounts" -> 200 to """{"accounts":[$ACCOUNTS],"redirectUri":"$REDIRECT"}"""
        path == "apps/servers/test" -> 200 to """{"status":"ok","tools":["search_pages","read_page","create_page","list_spaces","comment"]}"""
        path == "apps/servers/wiki" && !post -> 200 to WIKI
        path.endsWith("/client") && !post -> 200 to """{"providerName":"Figma","createUrl":"https://www.figma.com/developers/apps","secretRequired":true,"redirectUri":"$REDIRECT","clientId":null}"""
        else -> null
    }

    companion object {
        private const val REDIRECT = "https://nadi.example/api/mcp/oauth/callback"

        private fun app(id: String, name: String, category: String, line: String, connect: String = "sign_in", more: String = "") =
            """{"id":"$id","name":"$name","category":"$category","line":"$line","about":"$name is where your team works.","abilities":["Read what is in $name","Make changes you ask for"],"keywords":[],"connect":"$connect"$more}"""

        private val CATALOG = """{"categories":[{"id":"work","name":"Productivity"},{"id":"code","name":"Engineering"},{"id":"design","name":"Design"}],"apps":[""" + listOf(
            app("notion", "Notion", "work", "Docs, wikis and databases"),
            app("linear", "Linear", "work", "Issues, projects and cycles"),
            app("outlook", "Outlook", "work", "Email and calendar", "microsoft"),
            app(
                "t3-code", "T3 Code", "code", "Coding agents on your own computer", "web",
                ""","setup":{"kind":"address","signIn":true,"takesKey":false,"placeholder":"https://your-computer.example.ts.net/mcp","steps":["Open T3 Code on your computer.","Turn on remote access in its settings.","Copy the MCP URL it shows."]},"notes":["Your computer must be on for bots to use it."]""",
            ),
            app(
                "cursor-cloud", "Cursor", "code", "Agents that work on your repositories", "web",
                ""","keyHelpUrl":"https://cursor.com/dashboard","keyPlaceholder":"crsr_\u2026","setup":{"kind":"cloud_agent"}""",
            ),
            app("figma", "Figma", "design", "Design files and comments"),
            app("canva", "Canva", "design", "Designs, presentations and brand kits", more = ""","skills":["canva-design","canva-brand-kit"]"""),
        ).joinToString(",") + "]}"

        private fun account(id: String, app: String?, name: String, more: String) =
            """{"id":"$id","appId":${app?.let { "\"$it\"" }},"name":"$name","allBots":true,"canManage":true,$more}"""

        private val ACCOUNTS = listOf(
            account("a1", "notion", "Work", """"kind":"sign_in","status":"connected","toolCount":14"""),
            account("a2", "figma", "Studio", """"kind":"sign_in","status":"needs_client""""),
            account("wiki", null, "Company wiki", """"kind":"key","status":"connected","toolCount":5,"editable":true,"description":"Company wiki and specs""""),
        ).joinToString(",")

        private const val WIKI = """{"id":"wiki","name":"Company wiki","transport":"streamable_http","endpoint":"https://wiki.example.com/mcp","addressFrom":null,"headerKeys":["Authorization"],"hasSecret":true,"verbatimResults":false,"client":{"secretRequired":false,"redirectUri":"$REDIRECT","clientId":null},"revision":3}"""
    }
}

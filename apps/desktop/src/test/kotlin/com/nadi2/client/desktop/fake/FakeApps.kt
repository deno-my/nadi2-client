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
        path == "skills/library" -> 200 to LIBRARY
        path == "skills/import/preview" -> 200 to FOUND
        path.startsWith("skills/") && path.endsWith("/document") -> 200 to DOCUMENT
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

        private const val WIKI = """{"id":"wiki","name":"Company wiki","transport":"streamable_http","endpoint":"https://wiki.example.com/mcp","addressFrom":null,"headerKeys":["X-Team"],"hasSecret":true,"verbatimResults":false,"client":{"secretRequired":false,"redirectUri":"$REDIRECT","clientId":null},"revision":3}"""

        private val EVERY_BOT = FakeBots.run { listOf(NADI, WRITER, TRAVEL) }.joinToString(",") { "\"$it\"" }

        private val LIBRARY = """{"skills":[
            {"id":"s1","name":"weekly-report","description":"Writes the Friday summary from this week's chats.","kind":"yours","editable":true,"removable":true,"botIds":["${FakeBots.WRITER}"]},
            {"id":"s2","name":"supplier-prices","description":"Compares this week's supplier prices.","kind":"imported","removable":true,"removesAlso":["supplier-orders"],"source":{"label":"github.com/example/bakery-skills","url":"https://github.com/example/bakery-skills"},"botIds":[$EVERY_BOT]},
            {"id":"s3","name":"pdf","description":"Reads, fills in and creates PDF files.","kind":"curated","mark":"PDF","category":"Documents","line":"Read, fill in and create PDF files","removable":true,"source":{"label":"github.com/example/pdf","url":"https://github.com/example/pdf"},"botIds":[$EVERY_BOT]}],
            "ready":[
            {"name":"pdf","mark":"PDF","category":"Documents","line":"Read, fill in and create PDF files","source":{"label":"github.com/example/pdf","url":"https://github.com/example/pdf"},"skillId":"s3"},
            {"name":"spreadsheets","mark":"XL","category":"Documents","line":"Build and check spreadsheets","source":null,"skillId":null},
            {"name":"slides","mark":"SL","category":"Documents","line":"Make presentations","source":null,"skillId":null},
            {"name":"web-design","mark":"WD","category":"Design","line":"Design pages that look considered","source":null,"skillId":null}],
            "taught":[{"id":"t1","name":"Post the morning menu","botId":"${FakeBots.WRITER}","botName":"Writer"}],"canShare":true}"""

        private const val DOCUMENT = """{"content":"---\nname: weekly-report\ndescription: Writes the Friday summary from this week's chats.\n---\n\n## Steps\n\n1. Read this week's chats.\n2. Group what was decided by project.\n3. Keep it under one page.","body":"## Steps\n\n1. Read this week's chats.\n2. Group what was decided by project.\n3. Keep it under one page."}"""

        private const val FOUND = """{"name":"bakery-skills","description":"Skills for a small bakery","source":"https://github.com/example/bakery-skills@1a2b3c","digest":"d1","link":{"label":"github.com/example/bakery-skills","url":"https://github.com/example/bakery-skills"},"skills":[{"name":"supplier-prices","description":"Compares this week's supplier prices.","files":3},{"name":"supplier-orders","description":"Drafts the weekly order.","files":1}],"notAdded":["2 hooks"],"added":false}"""
    }
}

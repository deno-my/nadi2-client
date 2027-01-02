package com.nadi2.client.desktop.fake

/**
 * An organization with its people, models, logins and storage, a space several people share, and who
 * can use a bot. The plain answers of [FakeNadi2Server] stay until [shown] is on. Everything in it
 * is made up. A change is taken and not kept, but for those a picture needs.
 */
class FakeOrganization {
    @Volatile
    var shown = false

    /** `owner`, `admin` or `member`, as the organization has the person who looks. */
    @Volatile
    var role = "owner"

    /** What the space they share is called, in place of Work. */
    @Volatile
    var space = "Shop"

    /** The person's first space is the shared one instead, with the usual bots in it. */
    @Volatile
    var firstIsShared = false

    /** The bot is kept to a few people. */
    @Volatile
    var selected = false

    /** Why the bot cannot be kept to a few. */
    @Volatile
    var cannotRestrict: String? = null

    @Volatile
    var limitedTools = true

    /** The plan decides about extra members: `pro`, `starter`, or `apple` or `google` for one that a store bills; null on a server without them. */
    @Volatile
    var plan: String? = null

    fun reset() {
        shown = false
        plan = null
        role = "owner"
        space = "Shop"
        firstIsShared = false
        selected = false
        cannotRestrict = null
        limitedTools = true
    }

    /** The list of spaces with the shared one called [space]. */
    fun spaces(list: String): String = if (!shown) list else list.replace(if (firstIsShared) """"name":"Personal"""" else """"name":"Work"""", """"name":"$space"""")
        .let { if (role == "owner") it else it.replace(""""canRename":true,"canDelete":true""", """"canRename":false,"canDelete":false""") }

    /** The JSON answer below `/api/app/`, or null for a path that is not one of these. [accepting] is how many more the members' cost is asked for. */
    fun answer(path: String, post: Boolean, accepting: Int? = null): String? {
        if (!shown) return null
        val bot = path.substringAfter("bots/", "")
        return when {
            path == "organizations" -> """{"activeOrganizationId":"o1","canCreateOrganization":true,"organizations":[{"id":"o1","name":"Kopi Utara","defaultSpaceId":"personal","spaceIds":["personal","work"],"canManage":${role == "owner"},"role":"$role","memberCount":4}]}"""
            path == "organizations/o1/members" -> people(accepting ?: 1)
            path == "organizations/o1/models" -> MODELS
            path == "organizations/o1/vault" -> VAULT
            path == "organizations/o1/apps" -> APPS
            path.startsWith("organizations/o1/") -> OK
            path == "storage-usage" -> STORAGE
            path == "spaces/work/members" -> spaceMembers()
            path == "space-policy" -> policy()
            path == "space-settings" -> if (post) OK else """["models","voice"]"""
            path == "computer-size" -> """{"savedSize":"large","size":"large","available":["standard","large","xlarge"],"canManage":true}"""
            bot.endsWith("/access") -> access(bot.substringBefore('/'))
            else -> null
        }
    }

    private fun usage(calls: Int, tokens: Long, used: Double, budget: Int?) =
        """"monthlyUsage":{"editable":true,"calls":$calls,"tokens":$tokens,"missingTokens":0,"measuredUsd":${used - 1.1},"estimatedUsd":1.1,"unpriced":3,"settledUsd":$used,"reservedUsd":0,"budgetCents":$budget}"""

    private fun people(accepting: Int): String {
        val blocked = plan != null && plan != "pro"
        fun cost(kind: String) = if (plan != null && role == "owner") ""","costKind":"$kind"""" else ""
        val manages = role != "member"
        fun person(id: String, name: String, email: String, more: String, seen: String) = """{"userId":"$id","name":"$name","email":"$email",$more${if (manages) ",$seen" else ""}${cost(if (id == "u1") "included" else if (id == "u4") "free" else "paid")}}"""
        val roles = """"manageable":true,"roleChangeable":${role == "owner"}"""
        val all = listOfNotNull(
            person("u1", "Aina Rahman", "aina@kopiutara.example", """"role":"owner"""", usage(2210, 9_800_000, 18.2, null)),
            person("u2", "Daniel Tan", "daniel@kopiutara.example", """"role":"admin"""", "$roles,${usage(1284, 6_200_000, 12.4, 3000)}").takeUnless { blocked },
            person("u3", "Mei Lin Wong", "meilin@kopiutara.example", """"role":"member"""", "$roles,${usage(1730, 7_100_000, 17.1, 2000)}").takeUnless { blocked },
            person("u4", "Siti Hajar", "siti@studiohajar.example", """"role":"member","guest":true""", """"manageable":true,${usage(61, 240_000, 0.6, 500)}""").takeIf { manages },
        )
        val invited = if (manages && !blocked) """{"id":"i1","email":"jo@kopiutara.example","url":"https://nadi.bot/join/made-up","expiresAt":"2030-01-05T00:00:00.000Z"${cost("after_joining")}}""" else ""
        return """{"members":[${all.joinToString(",")}],"invitations":[$invited],"canManage":$manages,"allowedDomains":["kopiutara.example"]${extraMembers(accepting, manages && !blocked)}}"""
    }

    private fun extraMembers(accepting: Int, manages: Boolean): String {
        val plan = plan ?: return ""
        val store = mapOf("apple" to "app_store", "google" to "google_play")[plan]
        val reason = if (role == "member") "not_owner" else if (store != null) "store_billed" else if (plan == "starter") "plan_required" else null
        val billing = if (manages && role == "owner") """{"count":2,"priceCents":500,"currency":"usd","monthlyTotalCents":1000,"ifAccepted":{"invitations":$accepting,"count":${2 + accepting},"monthlyTotalCents":${(2 + accepting) * 500}}}""" else "null"
        return ""","extraMembers":{"enabled":true,"canManage":$manages,"blockedReason":${reason?.let { "\"$it\"" }},"store":${store?.let { "\"$it\"" }},"planName":"${if (plan == "starter") "Starter" else "Pro"}","billing":$billing}"""
    }

    private fun spaceMembers(): String {
        val owner = role == "owner"
        return """{"spaceName":"$space","canManage":$owner,"openInvites":0,"organizationName":"Kopi Utara","takesSpaceInvites":true${if (owner) ",\"enrollOrganizationMembers\":false" else ""},"addable":[],
            "members":[{"userId":"u1","name":"Aina Rahman","email":"aina@kopiutara.example","role":"owner"},{"userId":"u2","name":"Daniel Tan","email":"daniel@kopiutara.example","role":"member"},
                {"userId":"u4","name":"Siti Hajar","email":"siti@studiohajar.example","role":"member","guest":true}]}"""
    }

    private fun policy(): String {
        val tools = listOf("app:gmail" to "Gmail", "app:notion" to "Notion", "app:slack" to "Slack", "mcp:m1" to "Order book", "capability:c1" to "Bakery stock", "capability:c2" to "Shift planner")
        val on = tools.map { it.first } - setOf("app:slack", "mcp:m1", "capability:c2")
        return """{"model":{"provider":"anthropic","modelId":"claude-sonnet-5-5"},"membersCreateBots":false,"allowedTools":${if (limitedTools) on.joinToString("\",\"", "[\"", "\"]") else "null"},"canEdit":${role == "owner"},
            "tools":[${tools.joinToString(",") { (key, name) -> """{"key":"$key","kind":"${key.substringBefore(':')}","name":"$name"}""" }}]}"""
    }

    private fun access(bot: String): String {
        val some = """{"userId":"u2","name":"Daniel Tan","role":"editor"},{"userId":"u4","name":"Siti Hajar","role":"user"}"""
        return """{"botId":"$bot","access":"${if (selected) "selected" else "space"}","spaceRole":"user","members":[${if (selected) some else ""}],"owners":[{"userId":"u1","name":"Aina Rahman","role":"owner"}],
            "spaceMembers":[{"userId":"u1","name":"Aina Rahman"},{"userId":"u2","name":"Daniel Tan"},{"userId":"u3","name":"Mei Lin Wong"},{"userId":"u4","name":"Siti Hajar"}],
            "canRestrictReason":${cannotRestrict?.let { "\"$it\"" }},"updatedAt":"t1"}"""
    }

    private companion object {
        const val OK = """{"ok":true}"""

        const val MODELS = """{"canManage":true,"connections":[{"id":"c1","provider":"anthropic","modelId":"claude-sonnet-5-5","label":"Kopi Utara Claude"},{"id":"c2","provider":"openai-compatible","modelId":"llama-4","label":"Office server"}]}"""

        val VAULT = """{"signInAvailable":true,
            "agents":[{"id":"${FakeBots.NADI}","name":"Nadi","spaceName":"Shop"},{"id":"${FakeBots.WRITER}","name":"Writer","spaceName":"Shop"},{"id":"${FakeBots.RESEARCHER}","name":"Researcher","spaceName":"Shop"},{"id":"${FakeBots.TRAVEL}","name":"Travel planner","spaceName":"Shop"}],
            "logins":[{"id":"l1","origin":"https://shop.kopiutara.example","name":"Kopi Utara shop","botIds":["${FakeBots.NADI}","${FakeBots.WRITER}"],"hasSession":true},
                {"id":"l2","origin":"https://orders.beans.example","name":"Bean supplier","botIds":["${FakeBots.RESEARCHER}"],"hasSession":true},
                {"id":"l3","origin":"https://photos.example","name":"Shop photos","botIds":["${FakeBots.NADI}","${FakeBots.WRITER}","${FakeBots.RESEARCHER}","${FakeBots.TRAVEL}"],"hasSession":false}]}"""

        const val APPS = """[{"kind":"app","name":"Google Workspace","connectedMembers":3},{"kind":"app","name":"Notion","connectedMembers":2},{"kind":"mcp","name":null,"connectedMembers":1,"shared":true}]"""

        private const val MB = 1_048_576L

        private fun kept(bot: String?, name: String, files: Long, kind: String, computer: Long?) =
            """{"bot":${bot?.let { """{"id":"$it","name":"$name"}""" }},"owner":"${if (bot != null) "bot" else name}","space":{"id":"personal","name":"Shop"},"fileBytes":${files * MB},"computer":{"kind":"$kind","bytes":${computer?.let { it * MB }}},"totalBytes":${(files + (computer ?: 0)) * MB}}"""

        val STORAGE = """{"files":{"bytes":${13_926L * MB},"count":1284},"computers":{"bytes":${22_733L * MB},"count":2},
            "bots":[${
            listOf(
                kept(FakeBots.TRAVEL, "Travel planner", 3_174, "own", 4_301), kept(FakeBots.RESEARCHER, "Researcher", 5_939, "shared", null), kept(null, "people", 2_458, "none", null),
                kept(FakeBots.WRITER, "Writer", 1_638, "shared", null), kept(FakeBots.NADI, "Nadi", 420, "none", null), kept(null, "deleted-bots", 297, "none", null),
            ).joinToString(",")
        }],
            "computerList":[{"id":"c1","scope":"team","botName":null,"personName":null,"spaceName":"Shop","bytes":${18_432L * MB},"savedAt":"2026-12-10T07:55:00.000Z"},{"id":"c2","scope":"dedicated","botName":"Travel planner","personName":null,"spaceName":"Shop","bytes":${4_301L * MB},"savedAt":"2026-12-09T09:00:00.000Z"}],
            "largestFiles":[{"id":"f1","kind":"artifact","name":"penang-drone.mp4","botName":"Travel planner","spaceName":"Shop","bytes":${1_946L * MB}},{"id":"f2","kind":"artifact","name":"sleep-study-2026.zip","botName":"Researcher","spaceName":"Shop","bytes":${1_229L * MB}},
                {"id":"f3","kind":"artifact","name":"shop-photos.zip","botName":null,"spaceName":"Shop","bytes":${880L * MB}},{"id":"f4","kind":"artifact","name":null,"botName":null,"spaceName":"Shop","bytes":${240L * MB}}]}"""
    }
}

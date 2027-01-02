package com.nadi2.client.data.links

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Sha256
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.decodeURLQueryComponent

/** A place in the app that a link can open and that needs nothing more to be named. */
enum class AppPlace {
    HOME, SEARCH, NEW_BOT, BOT_TEMPLATES, ARCHIVED_BOTS, ARTIFACTS, PAGES, SHARED_PAGES, APPS, USAGE,
    SETTINGS, GENERAL, LANGUAGE, ACCOUNT, MODELS, APPROVALS, VAULT, SPACES, MEMORY, VOICE, BILLING, ACTIVITY_LOG,
}

/**
 * A `nadi2://` link from outside the app: a web page, a mail, another app. Anyone can write one, so
 * it only ever opens a screen. Nothing it says is sent, joined, connected, changed or removed, and
 * it never says which server or account the app uses. Every id in it is checked for its form here,
 * and looked up among the person's own things before it is used.
 */
sealed interface AppLink {
    data class Chat(val botId: String, val spaceId: String? = null, val messageId: String? = null) : AppLink

    data class Group(val groupId: String, val spaceId: String? = null, val messageId: String? = null) : AppLink

    /** A saved page, beside the chat of [botId] when that is known. [pageServer] is the mark of the only server it is meant for, if it has one. */
    data class Page(val pageId: String, val botId: String? = null, val pageServer: String? = null) : AppLink {
        /** Whether the page is one of [server], the root the app talks to. */
        fun isOf(server: String): Boolean = pageServer == null || pageServer == serverMark(server) ||
            // A link copied before the server had the address it has now.
            serverMark(server) == serverMark(Nadi2Config.DEFAULT_BASE_URL) && Nadi2Config.FORMER_BASE_URLS.any { pageServer == serverMark(it) }
    }

    data class BotProfile(val botId: String) : AppLink

    /** A bot's routines, with [routineId] open. */
    data class Routines(val botId: String, val routineId: String? = null) : AppLink

    data class BotArtifacts(val botId: String) : AppLink

    data class Place(val place: AppPlace) : AppLink

    companion object {
        /** The scheme of the released apps, which the app before this one has too. */
        const val SCHEME = "nadi2"

        /** The scheme of test builds, so one beside the released app never takes its links. */
        const val TEST_SCHEME = "nadi2dev"

        /**
         * Reads [raw], or null for a link that opens nothing here: one that is not well formed, one
         * for signing in or joining, and one a browser sign-in returns on.
         */
        fun of(raw: String): AppLink? {
            if (raw.length > MAX_LINK || raw.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
            val address = ADDRESS.matchEntire(raw) ?: return null
            val path = address.groupValues[1].trim('/').split('/')
            val query = query(address.groupValues[2])
            fun id(name: String) = query[name]?.takeIf(ID::matches)
            val message = id("messageId") ?: id("threadId")
            return when (path.first().lowercase()) {
                // A Mac's link: nadi2://app/<bot>, with ?page= for one of the bot's pages.
                "app" -> {
                    val bot = path.getOrNull(1)?.takeIf { path.size == 2 && ID.matches(it) && it.lowercase() !in RESERVED } ?: return null
                    if (PAGE_SERVER in query && "page" !in query) return null
                    if ("page" in query) id("page")?.let { Page(it, bot, query[PAGE_SERVER]) } else Chat(bot)
                }
                else -> if (path.size > 1) null else when (val screen = path.first().lowercase()) {
                    // A phone's links. A thread names its bot and a group thread its group; what else is given is left alone.
                    "thread" -> id("botId")?.let { Chat(it, id("spaceId"), message) }
                    "group-thread" -> id("groupId")?.let { Group(it, id("spaceId"), message) }
                    "page" -> id("pageId")?.let { Page(it) }
                    "bot-profile" -> id("botId")?.let(::BotProfile)
                    "routines" -> id("botId")?.let { Routines(it) }
                    "routine" -> id("botId")?.let { bot -> Routines(bot, id("routineId")) }
                    "artifacts", "pages" -> if ("botId" in query) id("botId")?.let(::BotArtifacts) else Place(if (screen == "pages") AppPlace.PAGES else AppPlace.ARTIFACTS)
                    else -> PLACES[screen]?.let(::Place)
                }
            }
        }

        /** The last value given for each name, trimmed; empty ones are as good as absent. */
        private fun query(raw: String): Map<String, String> = raw.split('&').filter { '=' in it }.mapNotNull { pair ->
            val value = decoded(pair.substringAfter('='))?.trim().orEmpty()
            decoded(pair.substringBefore('='))?.takeIf { value.isNotEmpty() }?.let { it to value }
        }.toMap()

        private fun decoded(part: String): String? = runCatching { part.decodeURLQueryComponent(plusIsSpace = true) }.getOrNull()

        /** How the Mac app before this one marks a server in its links. */
        private fun serverMark(server: String): String? = runCatching {
            val url = Url(server)
            val port = if (url.port == url.protocol.defaultPort) "" else ":${url.port}"
            check(url.protocol == URLProtocol.HTTP || url.protocol == URLProtocol.HTTPS)
            val origin = "${url.protocol.name}://${url.host.lowercase()}$port"
            "persist:nadi2-" + Sha256.digest(origin.encodeToByteArray()).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }.take(24)
        }.getOrNull()

        private const val MAX_LINK = 2_000
        private const val PAGE_SERVER = "rkPageServer"
        private val ADDRESS = Regex("""(?:$SCHEME|$TEST_SCHEME)://([^?#]*)(?:\?([^#]*))?(?:#.*)?""", RegexOption.IGNORE_CASE)
        private val ID = Regex("""[A-Za-z0-9_-]{1,200}""")

        /** Names after nadi2://app/ that are places of the web app, not bots. */
        private val RESERVED = setOf("artifacts", "board", "g", "x")

        private val PLACES: Map<String, AppPlace> = mapOf(
            "" to AppPlace.HOME, "index" to AppPlace.HOME,
            "search" to AppPlace.SEARCH,
            "new-bot" to AppPlace.NEW_BOT,
            "bot-templates" to AppPlace.BOT_TEMPLATES, "bot-template" to AppPlace.BOT_TEMPLATES,
            "archived-bots" to AppPlace.ARCHIVED_BOTS,
            "shared-pages" to AppPlace.SHARED_PAGES,
            "connect" to AppPlace.APPS, "integrations" to AppPlace.APPS, "managed-apps" to AppPlace.APPS, "messaging" to AppPlace.APPS, "mcp-server" to AppPlace.APPS,
            "skills" to AppPlace.APPS, "skill" to AppPlace.APPS, "plugin" to AppPlace.APPS,
            "usage" to AppPlace.USAGE, "credit-usage" to AppPlace.USAGE,
            "general" to AppPlace.GENERAL,
            "language" to AppPlace.LANGUAGE,
            "account" to AppPlace.ACCOUNT, "profile" to AppPlace.ACCOUNT, "change-password" to AppPlace.ACCOUNT,
            "models" to AppPlace.MODELS, "model-settings" to AppPlace.MODELS, "model-connection" to AppPlace.MODELS, "model-picker" to AppPlace.MODELS,
            "approvals" to AppPlace.APPROVALS, "approval-rule-add" to AppPlace.APPROVALS, "approval-uses" to AppPlace.APPROVALS,
            "vault" to AppPlace.VAULT,
            "spaces" to AppPlace.SPACES, "space" to AppPlace.SPACES, "organization" to AppPlace.SPACES,
            "memory" to AppPlace.MEMORY, "memory-note" to AppPlace.MEMORY,
            "voice" to AppPlace.VOICE,
            "billing" to AppPlace.BILLING, "wallet" to AppPlace.BILLING, "spending-limit" to AppPlace.BILLING,
            "activity-log" to AppPlace.ACTIVITY_LOG,
        )
    }
}

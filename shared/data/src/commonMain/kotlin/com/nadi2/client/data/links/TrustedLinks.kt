package com.nadi2.client.data.links

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.ServerRoute
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** The site a link belongs to, and whether its links open without asking. */
@Serializable
data class LinkSite(val site: String? = null, val trusted: Boolean = false)

/** The sites the person lets links open to without a question. They are kept in the account. */
class TrustedLinks(private val transport: AppApiTransport, private val routes: Set<ServerRoute>) {
    private var sites: Set<String> = emptySet()

    suspend fun load() {
        transport.get("/trusted-sites", emptyList(), ListSerializer(String.serializer())).getOrNull()?.let { sites = it.toSet() }
    }

    /**
     * Whether [link] opens without asking. A host under a trusted site is asked about on the server,
     * as only it knows where a site ends: `alice.github.io` and `bob.github.io` are two. Without an
     * answer it is not trusted.
     */
    suspend fun trusts(link: WebLink): Boolean {
        val host = link.hostName
        if (sites.none { host == it || host.endsWith(".$it") }) return false
        return if (ServerRoute.LINK_SITE in routes) siteOf(link)?.trusted == true else host in sites
    }

    /** The site "Always open" would trust for [link]; null when the server cannot say. */
    suspend fun siteOf(link: WebLink): LinkSite? {
        if (ServerRoute.LINK_SITE !in routes) return null
        // Only the host decides, so the rest of the address is not sent.
        return withTimeoutOrNull(ANSWER_WAIT) { transport.get("/trusted-sites/site", listOf("url" to "https://${link.host}/"), LinkSite.serializer()).getOrNull() }
    }

    /** Opens links to [link]'s site without asking from now on. One that is not saved is asked about again. */
    suspend fun trust(link: WebLink) {
        val saved = transport.send("POST", "/trusted-sites", emptyList(), LinkUrl("https://${link.host}/"), LinkUrl.serializer(), LinkSite.serializer())
        if (saved is Nadi2Result.Success) saved.value.site?.let { sites = sites + it }
    }

    @Serializable
    private class LinkUrl(val url: String)

    private companion object {
        val ANSWER_WAIT = 3.seconds
    }
}

/** The chat switches of the account that are newer than the app's description of `/me`. */
class NewerChatSwitches(private val transport: AppApiTransport) {
    /** Null is what the server does not keep, or could not be read. */
    data class Read(val openLinks: Boolean? = null, val shortReplies: Boolean? = null)

    suspend fun read(): Read {
        val chat = transport.get("/me", emptyList(), JsonObject.serializer()).getOrNull()?.get("chatPreferences") as? JsonObject ?: return Read()
        fun switch(key: String) = (chat[key] as? JsonPrimitive)?.booleanOrNull
        return Read(switch(OPEN_LINKS), switch(SHORT_REPLIES))
    }

    /** Whether links in chats open without a question. Answers whether the account took it. */
    suspend fun saveOpenLinks(on: Boolean): Boolean = save(OPEN_LINKS, on)

    /** Whether bots made from now on answer in short messages. */
    suspend fun saveShortReplies(on: Boolean): Boolean = save(SHORT_REPLIES, on)

    private suspend fun save(key: String, on: Boolean): Boolean {
        val body = JsonObject(mapOf("chatPreferences" to JsonObject(mapOf(key to JsonPrimitive(on)))))
        return transport.send("POST", "/me/preferences", emptyList(), body, JsonObject.serializer(), JsonObject.serializer()) is Nadi2Result.Success
    }

    private companion object {
        const val OPEN_LINKS = "openLinksWithoutPrompt"
        const val SHORT_REPLIES = "shortReplies"
    }
}

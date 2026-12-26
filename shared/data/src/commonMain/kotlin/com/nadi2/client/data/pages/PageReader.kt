package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Who can open a page besides its owner. */
@Serializable
enum class PageVisibility {
    @SerialName("private")
    PRIVATE,

    @SerialName("people")
    PEOPLE,

    @SerialName("link")
    LINK,
}

/**
 * A page a bot saved, as the app shows it. [html] is the page drawn whole: one document that needs
 * nothing else from the server, as the app has no session to give a web view.
 */
@Serializable
data class SavedPage(
    val id: String,
    val title: String,
    val html: String,
    val updatedAt: String? = null,
    /**
     * The page alone, for the app to put in its own frame and answer. Null on a server that gives
     * only [html], where the page shows and asks nothing.
     */
    val document: String? = null,
    /** The version shown. */
    val version: Int? = null,
    val currentVersion: Int? = null,
    /** Its bot can draft a new version. */
    val canRequestRevision: Boolean = false,
    /** The chat it was made in. A page made from a reply has none. */
    val botId: String? = null,
    val groupId: String? = null,
    val visibility: PageVisibility? = null,
    /** What this version may ask for, such as [ASK]. */
    val abilities: List<String> = emptyList(),
    /** What the page kept for this reader. Null for a page that keeps nothing. */
    val readerState: JsonObject? = null,
    /** False for a page someone else shared. */
    val owner: Boolean = true,
    /** How many comments wait, for the bar. */
    val openComments: Int? = null,
) {
    /** Its buttons may run routines of its bot: only the owner sees a private page of a bot's own chat. */
    val offersRoutines: Boolean get() = botId != null && groupId == null && visibility == PageVisibility.PRIVATE && version != null

    /** Null on a server without versions, where nothing can be commented on. */
    val standing: ReviewStanding? get() = version?.let { ReviewStanding(owner, it, currentVersion ?: it, canRequestRevision) }

    companion object {
        const val ASK = "ask"
    }
}

/** Reads one of the person's own pages (`GET /pages/{pageId}`), with the page's own words in [language]. */
suspend fun readPage(transport: AppApiTransport, pageId: String, language: String? = null): Nadi2Result<SavedPage> =
    transport.get("/pages/$pageId", listOf("lang" to language), SavedPage.serializer())

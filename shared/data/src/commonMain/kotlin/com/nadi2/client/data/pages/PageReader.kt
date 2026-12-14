package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.Serializable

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
)

/** Reads a saved page (`GET /pages/{pageId}`). */
suspend fun readPage(transport: AppApiTransport, pageId: String): Nadi2Result<SavedPage> =
    transport.get("/pages/$pageId", emptyList(), SavedPage.serializer())

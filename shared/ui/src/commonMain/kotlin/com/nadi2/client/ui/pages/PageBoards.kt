package com.nadi2.client.ui.pages

import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageMessage
import com.nadi2.client.data.pages.PageRecords
import com.nadi2.client.data.pages.PagesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject

/**
 * The boards of the page [pageId] while it shows, which is as long as [scope]. A change is finished
 * in [changes] also when the page closes. Without that they are only read, once.
 */
internal fun PagesApi.boardsOf(pageId: String, scope: CoroutineScope, changes: CoroutineScope?, say: (JsonObject) -> Unit) = PageRecords(
    scope,
    read = { source, cursor -> records(pageId, source, cursor) },
    change = if (changes == null) null else { source, change -> changeRecord(pageId, source, change) },
    follow = if (changes == null) null else { -> recordTicks(pageId) },
    changes = changes ?: scope,
    say = say,
)

/** A document that is answered about its boards and nothing else: a bot's draft, or a page whose picture is taken for a chat. */
class PageBoards internal constructor(api: PagesApi, pageId: String, scope: CoroutineScope, changes: CoroutineScope?) {
    internal val bridge: PageBridge = PageBridge.open(::gone, ::heard)
    internal val records: PageRecords = api.boardsOf(pageId, scope, changes, bridge::say)

    private fun gone() = records.stop()

    private fun heard(heard: HeardFromPage) {
        (heard.message as? PageMessage.Records)?.let { records.asked(it, heard.allowed) }
    }

    internal fun document(document: String, touch: Boolean = false): String? = bridge.wrap(document, PageOffers(records = true, touch = touch))
}

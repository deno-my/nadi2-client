package com.nadi2.client.ui.pages

import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageMessageReader
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The one way between a shown page and the app. [PageWeb] carries what is said and decides
 * nothing. Main thread only.
 */
class PageBridge internal constructor(private val shell: PageShell, private val pass: String, private val onHeard: (HeardFromPage) -> Unit) : WebTalk {
    private var shown: Showing? = null
    private var passages: List<String> = emptyList()
    private var wantsSections = false

    /** One web view with the page's document in it. What it says after another took its place is dropped. */
    inner class Showing internal constructor(internal val say: (PageSaying) -> Unit) : WebTalk.Showing {
        // The document counts the person's taps from the start.
        private val reader = PageMessageReader(pass)

        override fun hear(raw: String) {
            if (shown === this) reader.read(raw)?.let(onHeard)
        }

        /** The document is there, and knows nothing yet of what was marked in it. */
        override fun loaded() {
            if (shown !== this) return
            if (passages.isNotEmpty()) mark(passages)
            if (wantsSections) askSections()
        }

        override fun gone() {
            if (shown === this) shown = null
        }
    }

    /** A web view shows the document of [wrap], and [say] reaches it. */
    override fun showing(say: (PageSaying) -> Unit): Showing = Showing(say).also { shown = it }

    internal fun wrap(document: String, offers: PageOffers): String? = shell.wrap(document, offers)

    internal fun say(message: JsonObject) {
        shown?.say?.invoke(PageSaying(message, pass))
    }

    /** Has the page name its headings, which come back as a message. Another document asked for later is asked too. */
    internal fun askSections() {
        wantsSections = true
        say(shell.forGuard("sections"))
    }

    /** Marks [passages] where the page has them. */
    internal fun mark(passages: List<String>) {
        this.passages = passages
        say(shell.forGuard("marks", mapOf("passages" to JsonArray(passages.map(::JsonPrimitive)))))
    }

    companion object {
        internal fun open(onHeard: (HeardFromPage) -> Unit): PageBridge {
            val pass = WebTalk.secret()
            return PageBridge(PageShell(pass, WebTalk.secret()), pass, onHeard)
        }
    }
}

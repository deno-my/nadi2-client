package com.nadi2.client.ui.pages

import com.nadi2.client.core.secureRandomBytes
import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageMessageReader
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Something the app says to a shown page. */
class PageSaying internal constructor(message: JsonObject, pass: String) {
    /** Says it when run in the app's own frame around the page. */
    val script: String = "window.nadi2Say&&nadi2Say($message)"

    /** The same as a message to that frame, for a view that runs no scripts for the app. */
    val envelope: String = JsonObject(mapOf("pass" to JsonPrimitive(pass), "say" to message)).toString()
}

/**
 * The one way between a shown page and the app. [PageWeb] carries what is said and decides
 * nothing. Main thread only.
 */
class PageBridge internal constructor(private val shell: PageShell, private val pass: String, private val onHeard: (HeardFromPage) -> Unit) {
    private var shown: Showing? = null
    private var passages: List<String> = emptyList()
    private var wantsSections = false

    /** One web view with the page's document in it. What it says after another took its place is dropped. */
    inner class Showing internal constructor(internal val say: (PageSaying) -> Unit) {
        // The document counts the person's taps from the start.
        private val reader = PageMessageReader(pass)

        fun hear(raw: String) {
            if (shown === this) reader.read(raw)?.let(onHeard)
        }

        /** The document is there, and knows nothing yet of what was marked in it. */
        fun loaded() {
            if (shown !== this) return
            if (passages.isNotEmpty()) mark(passages)
            if (wantsSections) askSections()
        }

        fun gone() {
            if (shown === this) shown = null
        }
    }

    /** A web view shows the document of [wrap], and [say] reaches it. */
    fun showing(say: (PageSaying) -> Unit): Showing = Showing(say).also { shown = it }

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
        /** What the page's web view calls the app's end. */
        internal const val NAME = "nadi2Page"

        internal fun open(onHeard: (HeardFromPage) -> Unit): PageBridge {
            val pass = random()
            return PageBridge(PageShell(pass, random()), pass, onHeard)
        }

        private fun random(): String = secureRandomBytes(24).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
}

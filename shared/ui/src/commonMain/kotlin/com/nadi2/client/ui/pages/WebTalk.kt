package com.nadi2.client.ui.pages

import com.nadi2.client.core.secureRandomBytes
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Something the app says to a document it shows. */
class PageSaying internal constructor(message: JsonObject, pass: String) {
    /** Says it when run in the app's own frame around the document. */
    val script: String = "window.nadi2Say&&nadi2Say($message)"

    /** The same as a message to that frame, for a view that runs no scripts for the app. */
    val envelope: String = JsonObject(mapOf("pass" to JsonPrimitive(pass), "say" to message)).toString()
}

/** What a document shown by [PageWeb] and the app say to each other. The view carries it and decides nothing. Main thread only. */
interface WebTalk {
    /** A web view shows the document, and [say] reaches it. */
    fun showing(say: (PageSaying) -> Unit): Showing

    /** One web view with the document in it. */
    interface Showing {
        fun hear(raw: String)

        /** The document is there. */
        fun loaded()

        /** What ran the document has ended, and it is there no more. */
        fun ended() = Unit

        /** The view goes. What the app says to the document right now can still reach it. */
        fun gone()
    }

    companion object {
        /** What a document's web view calls the app's end. */
        internal const val NAME = "nadi2Page"

        /** A word that a document inside the app's own frame cannot guess. */
        internal fun secret(): String = secureRandomBytes(24).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
}

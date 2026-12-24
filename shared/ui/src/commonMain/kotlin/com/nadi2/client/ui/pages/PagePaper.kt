package com.nadi2.client.ui.pages

/** Puts the page a web view shows on paper, as it looks there. Call it on the main thread. */
interface PagePaper {
    /** Whether [pdf] works here. Elsewhere the system's print screen can save one. */
    val makesPdf: Boolean

    /** The page as a PDF document, in sheets of paper; null when it could not be made. */
    suspend fun pdf(): ByteArray?

    /** Opens the system's print screen for the page, which it calls [name]. */
    fun print(name: String)
}

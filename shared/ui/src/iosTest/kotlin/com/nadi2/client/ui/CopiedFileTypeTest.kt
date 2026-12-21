package com.nadi2.client.ui

import com.nadi2.client.ui.attach.CopiedType
import com.nadi2.client.ui.attach.copiedFileType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What Paste attaches, by the types apps put on the clipboard. The test runner has no type database, so they are spelled out. */
class CopiedFileTypeTest {
    private val png = CopiedType("public.png")
    private val pdf = CopiedType("com.adobe.pdf")
    private val text = CopiedType("public.plain-text", words = true)
    private val html = CopiedType("public.html", words = true)
    private val url = CopiedType("public.url", link = true)
    private val fileUrl = CopiedType("public.file-url", link = true, fileLink = true)

    @Test
    fun picturesAndFilesAttach() {
        assertEquals("public.png", copiedFileType(listOf(png), null))
        assertEquals("public.png", copiedFileType(listOf(url, png), null))
        assertEquals("com.adobe.pdf", copiedFileType(listOf(pdf), "Plan"))
        assertEquals("public.plain-text", copiedFileType(listOf(text), "notes"))
        assertEquals("public.plain-text", copiedFileType(listOf(text, fileUrl, url), null))
    }

    @Test
    fun wordsAndLinksPasteAsText() {
        assertNull(copiedFileType(listOf(text), null))
        assertNull(copiedFileType(listOf(text, png), null))
        assertNull(copiedFileType(listOf(png, html), null))
        assertNull(copiedFileType(listOf(url), null))
        assertNull(copiedFileType(listOf(CopiedType("public.folder", data = false)), "Photos"))
        assertNull(copiedFileType(emptyList(), null))
    }
}

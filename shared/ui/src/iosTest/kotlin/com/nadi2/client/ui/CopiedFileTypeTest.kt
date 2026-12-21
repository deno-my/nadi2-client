package com.nadi2.client.ui

import com.nadi2.client.ui.attach.copiedFileType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What Paste attaches, by the types apps put on the clipboard. */
class CopiedFileTypeTest {
    @Test
    fun picturesAndFilesAttach() {
        assertEquals("public.png", copiedFileType(listOf("public.png"), null))
        assertEquals("public.jpeg", copiedFileType(listOf("public.url", "public.jpeg"), null))
        assertEquals("com.adobe.pdf", copiedFileType(listOf("com.adobe.pdf"), "Plan"))
        assertEquals("public.plain-text", copiedFileType(listOf("public.plain-text"), "notes"))
        assertEquals("public.plain-text", copiedFileType(listOf("public.plain-text", "public.file-url", "public.url"), null))
    }

    @Test
    fun wordsAndLinksPasteAsText() {
        assertNull(copiedFileType(listOf("public.utf8-plain-text"), null))
        assertNull(copiedFileType(listOf("public.rtf", "public.utf8-plain-text", "public.png"), null))
        assertNull(copiedFileType(listOf("public.png", "public.html"), null))
        assertNull(copiedFileType(listOf("public.url"), null))
        assertNull(copiedFileType(emptyList(), null))
    }
}

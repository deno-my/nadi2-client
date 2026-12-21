@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui

import com.nadi2.client.ui.attach.CopiedType
import com.nadi2.client.ui.attach.copiedFileName
import com.nadi2.client.ui.attach.copiedFileType
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What Paste attaches, by the types apps put on the clipboard. The test runner has no type database, so they are spelled out. */
class CopiedFileTypeTest {
    private val png = CopiedType("public.png", picture = true)
    private val heic = CopiedType("public.heic", picture = true)
    private val mov = CopiedType("com.apple.quicktime-movie", media = true)
    private val mp4 = CopiedType("public.mpeg-4", media = true)
    private val zip = CopiedType("public.zip-archive")
    private val pdf = CopiedType("com.adobe.pdf")
    private val text = CopiedType("public.plain-text", words = true)
    private val html = CopiedType("public.html", words = true, html = true)
    private val url = CopiedType("public.url", link = true)
    private val fileUrl = CopiedType("public.file-url", link = true, fileLink = true)

    @Test
    fun picturesAttach() {
        assertEquals("public.png", copiedFileType(listOf(png), null))
        assertEquals("public.heic", copiedFileType(listOf(heic), "IMG_0001"))
        assertEquals("public.png", copiedFileType(listOf(url, png), null))
        // As a browser copies one from a page.
        assertEquals("public.png", copiedFileType(listOf(html, png), null))
        // A Live Photo leads with a type that is no file, then its picture and its video.
        assertEquals("public.heic", copiedFileType(listOf(CopiedType("com.apple.live-photo", data = false), heic, mov), "IMG_0002"))
    }

    @Test
    fun videosAttach() {
        assertEquals("com.apple.quicktime-movie", copiedFileType(listOf(mov), null))
        assertEquals("public.mpeg-4", copiedFileType(listOf(mp4, fileUrl, url), "Jetty walk"))
        assertEquals("public.mpeg-4", copiedFileType(listOf(text, mp4), null))
    }

    @Test
    fun otherFilesAttach() {
        assertEquals("public.zip-archive", copiedFileType(listOf(zip, fileUrl), null))
        assertEquals("com.adobe.pdf", copiedFileType(listOf(pdf), "Plan"))
        assertEquals("public.plain-text", copiedFileType(listOf(text), "notes"))
        assertEquals("public.plain-text", copiedFileType(listOf(text, fileUrl, url), null))
    }

    @Test
    fun wordsAndLinksPasteAsText() {
        assertNull(copiedFileType(listOf(text), null))
        assertNull(copiedFileType(listOf(text, png), null))
        assertNull(copiedFileType(listOf(png, html, text), null))
        assertNull(copiedFileType(listOf(html), null))
        assertNull(copiedFileType(listOf(url), null))
        assertNull(copiedFileType(listOf(CopiedType("public.folder", data = false)), "Photos"))
        assertNull(copiedFileType(emptyList(), null))
    }

    @Test
    fun aCopiedFileKeepsItsNameHoweverItsAddressComes() {
        val address = "file:///private/tmp/Jetty%20walk.mp4"
        assertEquals("Jetty walk.mp4", copiedFileName(address.encodeToByteArray().toNSData()), "as it is")
        assertEquals("notes.txt", copiedFileName("file:///tmp/notes.txt".encodeToByteArray().toNSData()), "with nothing escaped")
        // A list of the address, an empty text and an empty dictionary, as iOS writes it.
        val list = "YnBsaXN0MDCjAQIDXxAkZmlsZTovLy9wcml2YXRlL3RtcC9KZXR0eSUyMHdhbGsubXA0UNAIDDM0AAAAAAAAAQEAAAAAAAAABAAAAAAAAAAAAAAAAAAAADU="
        assertEquals("Jetty walk.mp4", copiedFileName(Base64.decode(list).toNSData()), "in a list")
        assertNull(copiedFileName("https://example.test/a.mp4".encodeToByteArray().toNSData()))
    }

    @OptIn(BetaInteropApi::class)
    private fun ByteArray.toNSData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }
}

package com.nadi2.client.ui.files

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The systems' viewers and players tell a file by its name's ending. */
class FileNamesTest {
    private val generic = "application/octet-stream"
    private val pdf = "%PDF-1.7\n1 0 obj".encodeToByteArray()
    private fun ftyp(brand: String) = byteArrayOf(0, 0, 0, 0x20) + "ftyp$brand".encodeToByteArray() + ByteArray(4)

    @Test
    fun aFileKeepsTheEndingItHas() {
        assertEquals("Jetty walk.mp4", openFileName("Jetty walk.mp4", "video/mp4"))
        assertEquals("IMG_0042.MOV", openFileName("IMG_0042.MOV", "video/mp4"))
        assertEquals("plan.pdf", openFileName("plan.pdf", generic, pdf))
        assertEquals("main.py", openFileName("main.py", "text/plain"))
        assertEquals("notes.pages", openFileName("notes.pages", generic, ByteArray(16)))
    }

    @Test
    fun aFileWithoutOneGetsTheEndingOfItsType() {
        assertEquals("Jetty walk.mp4", openFileName("Jetty walk", "video/mp4"))
        assertEquals("Jetty walk v1.2.mov", openFileName("Jetty walk v1.2", "video/quicktime"))
        assertEquals("clip.webm", openFileName("clip", "video/webm; codecs=vp9"))
        assertEquals("video.mp4", openFileName("", "video/mp4", fallback = "video"))
        assertEquals("b.mp4", openFileName("a/b", "video/unknown"))
        assertEquals("Ferry tickets v1.2.pdf", openFileName("Ferry tickets v1.2", "application/pdf"))
        assertEquals("README.txt", openFileName("README", "text/plain"))
    }

    @Test
    fun theBytesTellWhenNeitherNameNorTypeDoes() {
        assertTrue(needsBytesToName("Ferry tickets", generic))
        assertFalse(needsBytesToName("Ferry tickets", "application/pdf"))
        assertFalse(needsBytesToName("plan.pdf", generic))
        assertEquals("Ferry tickets.pdf", openFileName("Ferry tickets", generic, pdf))
        assertEquals("Jetty walk.mp4", openFileName("Jetty walk", generic, ftyp("isom")))
        assertEquals("Jetty walk.mov", openFileName("Jetty walk", generic, ftyp("qt  ")))
        assertEquals("data", openFileName("data", generic, ByteArray(3)))
        assertNull(typeOfBytes(ByteArray(0)))
    }

    @Test
    fun aVideoIsToldByItsTypeOrElseItsName() {
        assertTrue(isVideoFile("clip", "video/quicktime"))
        assertTrue(isVideoFile("clip.MOV", generic))
        assertFalse(isVideoFile("clip", generic))
        assertFalse(isVideoFile("notes.ts", "text/plain"))
    }

    @Test
    fun aLongNameKeepsItsEndingAndFitsTheDisk() {
        assertEquals("a".repeat(116) + ".pdf", safeFileName("a".repeat(300) + ".pdf"))
        for (letter in listOf("海", "🚢")) {
            val name = safeFileName(letter.repeat(150) + ".pdf")
            assertTrue(name.endsWith("$letter.pdf"))
            assertTrue(name.encodeToByteArray().size <= 255)
            assertFalse('\uFFFD' in name.encodeToByteArray().decodeToString())
        }
    }

    @Test
    fun aTablesNameSaysWhatPartsItsCellsAndItsTypeWhereTheNameDoesNot() {
        assertEquals(false, tableTabs("sales.CSV", "text/plain"))
        assertEquals(true, tableTabs("sales.tsv", "text/csv"))
        assertEquals(false, tableTabs("sales", "text/csv; charset=utf-8"))
        assertEquals(true, tableTabs("sales", "text/tab-separated-values"))
        assertNull(tableTabs("sales.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        assertEquals("sales.tsv", openFileName("sales", "text/tab-separated-values", null))
    }
}

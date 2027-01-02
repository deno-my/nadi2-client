package com.nadi2.client.data.artifacts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileWordsTest {
    private fun words(text: String) = assertNotNull(FileWords.read(text.encodeToByteArray()))

    @Test
    fun aSmallFileShowsWhole() {
        val read = words("\uFEFF# Plan\r\nFerry at 08:00 \u2615")
        assertEquals("# Plan\nFerry at 08:00 \u2615", read.shown)
        assertEquals("# Plan\r\nFerry at 08:00 \u2615", read.whole, "what is copied is the file's own")
        assertFalse(read.cut)
    }

    @Test
    fun anEmptyFileIsText() {
        val read = words("")
        assertEquals("", read.shown)
        assertFalse(read.cut)
    }

    @Test
    fun aLongFileShowsItsStartAndIsCopiedWhole() {
        val text = "a".repeat(FileWords.MAX_CHARS + 1)
        val read = words(text)
        assertEquals(FileWords.MAX_CHARS, read.shown.length)
        assertEquals(text, read.whole)
        assertTrue(read.cut)
        assertFalse(words("a".repeat(FileWords.MAX_CHARS)).cut)
    }

    @Test
    fun manyShortLinesAreCutToo() {
        val read = words("x\n".repeat(FileWords.MAX_LINES + 100))
        assertEquals(FileWords.MAX_LINES, read.shown.lines().size)
        assertTrue(read.cut)
    }

    @Test
    fun theCutNeverHalvesACharacter() {
        val read = words("a".repeat(FileWords.MAX_CHARS - 1) + "\uD83D\uDE00" + "b")
        assertEquals("a".repeat(FileWords.MAX_CHARS - 1), read.shown)
    }

    @Test
    fun aFileOverTheLimitIsNotOfferedWhole() {
        val read = assertNotNull(FileWords.read(ByteArray(FileWords.READ_BYTES) { 'a'.code.toByte() }))
        assertEquals(FileWords.MAX_CHARS, read.shown.length)
        assertNull(read.whole)
        assertTrue(read.cut)
    }

    @Test
    fun strayBytesShowAsReplacementsAndOtherEncodingsAreNoText() {
        assertEquals("caf\uFFFD", FileWords.read("caf".encodeToByteArray() + 0xE9.toByte())?.shown)
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 'h'.code.toByte(), 0, 'i'.code.toByte(), 0)
        assertNull(FileWords.read(utf16))
        assertNull(FileWords.read(byteArrayOf(0x50, 0x4B, 3, 4, 0, 0)))
    }
}

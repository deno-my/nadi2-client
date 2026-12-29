@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.ui.files

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.writeToFile

class NamedCopyIosTest {
    private val folder = NSTemporaryDirectory().trimEnd('/') + "/" + NSUUID().UUIDString

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val jpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

    private fun file(name: String, bytes: ByteArray = byteArrayOf(1, 2, 3)): String {
        NSFileManager.defaultManager.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }.writeToFile("$folder/$name", atomically = true)
        return "$folder/$name"
    }

    @AfterTest
    fun clean() {
        NSFileManager.defaultManager.removeItemAtPath(folder, null)
    }

    /** A copy of a meeting's sound would stay when the recording is deleted. */
    @Test
    fun aFileThatHasItsNameIsHandedOnAsItIs() {
        val path = file("Meeting.m4a")
        assertEquals(path, namedCopy(path, "Meeting.m4a")?.path)
    }

    @Test
    fun aFileNamedByItsIdIsCopied() {
        val path = file(NSUUID().UUIDString)
        val copy = namedCopy(path, "plan.pdf")?.path
        assertNotEquals(path, copy)
        assertEquals("plan.pdf", copy?.substringAfterLast('/'))
    }

    /** Photos refuses a picture whose name has no ending it knows. */
    @Test
    fun aPictureWithoutAnEndingGetsItsOwn() {
        for ((bytes, ending) in listOf(png to "png", jpg to "jpg")) {
            val path = file(NSUUID().UUIDString, bytes)
            assertEquals("Harbour.$ending", pictureName(path, "Harbour"))
            assertEquals("Harbour v1.2.$ending", pictureName(path, "Harbour v1.2"))
            assertEquals("picture.$ending", pictureName(path, ""))
        }
    }

    @Test
    fun aPictureWithAKnownEndingKeepsItsName() {
        val pngPath = file(NSUUID().UUIDString, png)
        val jpgPath = file(NSUUID().UUIDString, jpg)
        for (name in listOf("Harbour.png", "IMG.PNG", "Harbour v1.2.png")) assertEquals(name, pictureName(pngPath, name))
        for (name in listOf("Harbour.jpg", "IMG.JPG", "Harbour.jpeg")) assertEquals(name, pictureName(jpgPath, name))
    }

    @Test
    fun aFileThatIsNoPictureKeepsItsName() {
        val text = file(NSUUID().UUIDString, "Harbour".encodeToByteArray())
        for (name in listOf("notes", "notes.txt", "main.py", "log.jsonl")) assertEquals(name, pictureName(text, name))
        assertEquals("notes", pictureName(file(NSUUID().UUIDString, "%PDF-1.7".encodeToByteArray()), "notes"))
        assertEquals("notes", pictureName("$folder/missing", "notes"))
        // The first bytes alone take an AVIF picture for a video.
        assertEquals("Harbour.avif", pictureName(file(NSUUID().UUIDString, "0000ftypavif0000".encodeToByteArray()), "Harbour.avif"))
    }
}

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

    private fun file(name: String): String {
        NSFileManager.defaultManager.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        byteArrayOf(1, 2, 3).usePinned { NSData.create(bytes = it.addressOf(0), length = 3u) }.writeToFile("$folder/$name", atomically = true)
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
}

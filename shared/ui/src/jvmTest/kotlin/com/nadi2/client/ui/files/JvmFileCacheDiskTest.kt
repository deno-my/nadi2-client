package com.nadi2.client.ui.files

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JvmFileCacheDiskTest {
    private val folder: File = Files.createTempDirectory("nadi2-files-test").toFile()

    @Test
    fun aDownloadLandsWholeUnderItsIdAndAFailedOneLeavesNothing() = runTest {
        val disk = JvmFileCacheDisk(folder)
        var fail = true
        val cache = ChatFileCache(disk, { _, _, onChunk ->
            onChunk(byteArrayOf(1, 2, 3), 3)
            if (fail) Nadi2Result.Failure(com.nadi2.client.core.Nadi2Error.Network("offline")) else Nadi2Result.Success(null)
        })

        assertIs<Nadi2Result.Failure>(cache.file("art_1", ChatTarget(botId = "b1")))
        assertEquals(emptyList(), folder.list()!!.toList(), "no piece is left behind")

        fail = false
        val path = assertIs<Nadi2Result.Success<String>>(cache.file("art_1", ChatTarget(botId = "b1"))).value
        assertEquals(File(folder, "art_1").path, path)
        assertContentEquals(byteArrayOf(1, 2, 3), disk.read(path))
        // Only files in the store are read.
        assertNull(disk.read(File(folder.parentFile, "elsewhere").path))
    }

    @Test
    fun trimKeepsTheMostRecentAndClearEmptiesTheFolder() {
        val disk = JvmFileCacheDisk(folder)
        for ((i, id) in listOf("old", "mid", "new").withIndex()) {
            val w = disk.begin(id)
            w.write(ByteArray(100), 100)
            w.commit()
            File(folder, id).setLastModified(1_000_000L + i * 10_000)
        }
        disk.trim(250)
        assertNull(disk.find("old"))
        assertTrue(disk.find("new") != null && disk.find("mid") != null)

        disk.clear()
        assertEquals(emptyList(), folder.list()!!.toList())
    }

    @Test
    fun piecesFromAnEarlierRunAreRemoved() {
        File(folder, "art_9-123.part").writeBytes(byteArrayOf(1))
        JvmFileCacheDisk(folder)
        assertEquals(emptyList(), folder.list()!!.toList())
    }
}

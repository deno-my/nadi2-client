package com.nadi2.client.data.thread

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.artifacts.ArtifactsApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class ChatFileCacheTest {
    private val bot = ChatTarget(botId = "b1")
    private val space = SpaceFiles(ArtifactsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" })))

    @Test
    fun aFileIsReadOnceThenServedFromDisk() = runTest {
        var fetches = 0
        val seen = mutableListOf<Pair<String, FileSource?>>()
        val cache = ChatFileCache(MemoryFileCacheDisk(), { id, target, onChunk ->
            fetches++
            seen += id to target
            onChunk(byteArrayOf(1, 2, 3, 9), 3)
            onChunk(byteArrayOf(4, 5), 2)
            Nadi2Result.Success("image/png")
        })

        val first = assertIs<Nadi2Result.Success<String>>(cache.file("art_1", bot)).value
        val second = assertIs<Nadi2Result.Success<String>>(cache.file("art_1", bot)).value

        assertEquals(first, second)
        assertEquals(1, fetches)
        assertEquals(listOf<Pair<String, FileSource?>>("art_1" to bot), seen)
        assertContentEquals(byteArrayOf(1, 2, 3, 4, 5), cache.read(first))
        assertEquals(first, cache.stored("art_1"))
    }

    @Test
    fun aFileOfTheSpaceIsReadFromThere() = runTest {
        val seen = mutableListOf<FileSource?>()
        val cache = ChatFileCache(MemoryFileCacheDisk(), { _, target, onChunk ->
            seen += target
            onChunk(byteArrayOf(1), 1)
            Nadi2Result.Success(null)
        })

        assertIs<Nadi2Result.Success<String>>(cache.file("art_2", space))
        assertEquals(listOf<FileSource?>(space), seen)
    }

    @Test
    fun twoReadersShareOneDownload() = runTest {
        var fetches = 0
        val gate = CompletableDeferred<Unit>()
        val cache = ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
            fetches++
            gate.await()
            onChunk(byteArrayOf(7), 1)
            Nadi2Result.Success(null)
        })
        val a = async { cache.file("art_1", bot) }
        val b = async { cache.file("art_1", bot) }
        gate.complete(Unit)

        assertEquals(a.await(), b.await())
        assertEquals(1, fetches)
    }

    @Test
    fun aFailedReadStoresNothingAndIsTriedAgain() = runTest {
        var fetches = 0
        val cache = ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
            fetches++
            onChunk(byteArrayOf(1), 1)
            if (fetches == 1) Nadi2Result.Failure(Nadi2Error.Network("offline")) else Nadi2Result.Success(null)
        })

        assertIs<Nadi2Result.Failure>(cache.file("art_1", bot))
        assertNull(cache.stored("art_1"))
        assertIs<Nadi2Result.Success<String>>(cache.file("art_1", bot))
        assertEquals(2, fetches)
    }

    @Test
    fun oddIdsAreRefusedAndClearForgetsEverything() = runTest {
        var fetches = 0
        val cache = ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
            fetches++
            onChunk(byteArrayOf(1), 1)
            Nadi2Result.Success(null)
        })

        assertIs<Nadi2Result.Failure>(cache.file("../../etc/passwd", bot))
        assertIs<Nadi2Result.Failure>(cache.file("", bot))
        assertEquals(0, fetches)

        cache.file("art_1", bot)
        cache.clear()
        assertNull(cache.stored("art_1"))
    }

    @Test
    fun theStoreKeepsTheNewestFilesWithinItsLimit() = runTest {
        val cache = ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
            onChunk(ByteArray(40), 40)
            Nadi2Result.Success(null)
        }, maxBytes = 100)

        for (id in listOf("a", "b", "c")) cache.file(id, bot)

        assertNull(cache.stored("a"))
        assertEquals("mem:b", cache.stored("b"))
        assertEquals("mem:c", cache.stored("c"))
    }
}

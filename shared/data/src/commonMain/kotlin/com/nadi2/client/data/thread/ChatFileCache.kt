package com.nadi2.client.data.thread

import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Where the app keeps its copies of chat files, one per file id. The server sends files with
 * `no-store`, so this store is the app's own: in the app's cache folder, emptied on sign-out.
 */
interface FileCacheDisk {
    /** Where the whole file for [key] is, or null when it is not stored. */
    fun find(key: String): String?

    /** Starts writing [key]; nothing shows under [find] until [CacheWrite.commit]. */
    fun begin(key: String): CacheWrite

    /** The same for a file made here to be handed on, such as an exported chat, which is no file of the chats. */
    fun beginPassing(key: String): CacheWrite = begin(key)

    /** The bytes of a stored file, or null when it cannot be read. */
    fun read(path: String): ByteArray?

    /** The first [count] bytes of a stored file, or fewer when it is shorter. */
    fun read(path: String, count: Int): ByteArray? = read(path)?.let { it.copyOf(minOf(count, it.size)) }

    /** Removes the oldest files until the store holds at most [maxBytes]. */
    fun trim(maxBytes: Long)

    /** Removes every stored file. */
    fun clear()
}

/** One file being written into a [FileCacheDisk]. */
interface CacheWrite {
    fun write(bytes: ByteArray, count: Int)

    /** Puts the file in place and answers where it is. */
    fun commit(): String

    /** Drops what was written. */
    fun abort()
}

/**
 * The files of the chats, read once from the server and kept on disk by id. Two readers of the
 * same file share one download. [fetch] reads a file's bytes from its chat or its Space into the
 * write it gets.
 */
class ChatFileCache(
    private val disk: FileCacheDisk,
    private val fetch: suspend (artifactId: String, source: FileSource?, onChunk: suspend (ByteArray, Int) -> Unit) -> Nadi2Result<*>,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    private val locks = HashMap<String, Mutex>()
    private val locksLock = Mutex()

    /** Where the file is on this device, reading it first when it is not stored yet. */
    suspend fun file(artifactId: String, source: FileSource?): Nadi2Result<String> {
        if (!isCacheKey(artifactId)) return Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.FILE_CANNOT_OPEN))
        disk.find(artifactId)?.let { return Nadi2Result.Success(it) }
        val lock = locksLock.withLock { locks.getOrPut(artifactId) { Mutex() } }
        return lock.withLock {
            disk.find(artifactId)?.let { return@withLock Nadi2Result.Success(it) }
            val write = try {
                disk.begin(artifactId)
            } catch (e: Exception) {
                return@withLock Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.FILE_NOT_SAVED))
            }
            val result = try {
                fetch(artifactId, source) { bytes, count -> write.write(bytes, count) }
            } catch (e: Throwable) {
                write.abort()
                if (e is CancellationException) throw e
                return@withLock Nadi2Result.Failure(Nadi2Error.Unexpected(e.message ?: AppMessages.FILE_NOT_SAVED))
            }
            when (result) {
                is Nadi2Result.Success -> try {
                    val path = write.commit()
                    disk.trim(maxBytes)
                    Nadi2Result.Success(path)
                } catch (e: Exception) {
                    write.abort()
                    Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.FILE_NOT_SAVED))
                }
                is Nadi2Result.Failure -> {
                    write.abort()
                    result
                }
            }
        }
    }

    /** The stored file's path if it is already here, without reading anything. */
    fun stored(artifactId: String): String? = if (isCacheKey(artifactId)) disk.find(artifactId) else null

    /** Stores a file made in the app, such as an exported chat, and answers where it is. */
    fun store(key: String, bytes: ByteArray): String {
        require(isCacheKey(key))
        return disk.beginPassing(key).run {
            write(bytes, bytes.size)
            commit()
        }
    }

    /** The bytes of a stored file. */
    fun read(path: String): ByteArray? = disk.read(path)

    /** The first [count] bytes of a stored file. */
    fun read(path: String, count: Int): ByteArray? = disk.read(path, count)

    /** Forgets every file, as signing out does. */
    fun clear() = disk.clear()

    companion object {
        /** How much the store keeps before the oldest files go. */
        const val DEFAULT_MAX_BYTES: Long = 300L * 1024 * 1024

        /** File ids are letters, digits, `-` and `_`: safe as file names. */
        fun isCacheKey(key: String): Boolean =
            key.isNotEmpty() && key.length <= 128 && key.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
    }
}

/** A [FileCacheDisk] in memory: for tests, and for platforms without a cache folder. Paths are `mem:<key>`. */
class MemoryFileCacheDisk : FileCacheDisk {
    private val files = LinkedHashMap<String, ByteArray>()

    override fun find(key: String): String? = if (key in files) "mem:$key" else null

    override fun begin(key: String): CacheWrite = object : CacheWrite {
        private val parts = ArrayList<ByteArray>()

        override fun write(bytes: ByteArray, count: Int) {
            parts += bytes.copyOf(count)
        }

        override fun commit(): String {
            val out = ByteArray(parts.sumOf { it.size })
            var at = 0
            for (p in parts) {
                p.copyInto(out, at)
                at += p.size
            }
            files.remove(key)
            files[key] = out
            return "mem:$key"
        }

        override fun abort() = parts.clear()
    }

    override fun read(path: String): ByteArray? = files[path.removePrefix("mem:")]

    override fun trim(maxBytes: Long) {
        while (files.values.sumOf { it.size.toLong() } > maxBytes && files.isNotEmpty()) files.remove(files.keys.first())
    }

    override fun clear() = files.clear()
}

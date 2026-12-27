package com.nadi2.client.data.offline

/** One name in a folder of an [OfflineDisk]. */
class OfflineEntry(val name: String, val folder: Boolean, val size: Long = 0, /** When it was last written or used, in milliseconds since 1970. */ val usedAt: Long = 0)

/**
 * The app's own folder for what it keeps to read without a connection. Paths are relative to it,
 * with `/` between names. The platform keeps it out of backups and protects it as it can.
 */
interface OfflineDisk {
    /** What is directly in [folder]; empty when there is no such folder. */
    fun list(folder: String): List<OfflineEntry>

    fun has(path: String): Boolean

    /** The bytes of a file, or null when there is none or it cannot be read now, as on a locked phone. */
    fun read(path: String): ByteArray?

    /** The first [count] bytes of a file, or fewer when it is shorter. */
    fun readHead(path: String, count: Int): ByteArray?

    /** Puts [bytes] in the place of the file at [path], whole or not at all. False when the device did not take them, as when it is full. */
    fun write(path: String, bytes: ByteArray): Boolean

    /** Adds [bytes] at the end of the file at [path]. False when the device did not take them all. */
    fun append(path: String, bytes: ByteArray): Boolean

    /** Puts a copy of the file at [from], a whole path outside this folder, at [path], whole or not at all. */
    fun copyIn(from: String, path: String): Boolean

    /** Removes a file, or a folder with everything in it. */
    fun delete(path: String)

    /** Notes that the file was used now. */
    fun touch(path: String)

    /** The whole path of [path], for what plays or opens a file by its path. */
    fun locate(path: String): String
}

/** An [OfflineDisk] in memory, for tests. */
class MemoryOfflineDisk(private val now: () -> Long = { 0 }) : OfflineDisk {
    private class Stored(val bytes: ByteArray, val at: Long)

    private val files = LinkedHashMap<String, Stored>()

    /** How many bytes fit. */
    var capacity: Long = Long.MAX_VALUE

    /** The device is locked: nothing is read or written. */
    var locked: Boolean = false

    /** The files outside, for [copyIn]. */
    var outside: (String) -> ByteArray? = { null }

    val paths: List<String> get() = files.keys.toList()
    val size: Long get() = files.values.sumOf { it.bytes.size.toLong() }

    /** Everything kept, as text. */
    fun text(): String = files.values.joinToString("\n") { it.bytes.decodeToString() }

    override fun list(folder: String): List<OfflineEntry> {
        val head = if (folder.isEmpty()) "" else "$folder/"
        return files.filterKeys { it.startsWith(head) }.entries.groupBy { it.key.removePrefix(head).substringBefore('/') }.map { (name, inside) ->
            val file = files["$head$name"]
            OfflineEntry(name, folder = file == null, size = file?.bytes?.size?.toLong() ?: inside.sumOf { it.value.bytes.size.toLong() }, usedAt = file?.at ?: 0)
        }
    }

    override fun has(path: String): Boolean = path in files

    override fun read(path: String): ByteArray? = if (locked) null else files[path]?.bytes

    override fun readHead(path: String, count: Int): ByteArray? = read(path)?.let { it.copyOf(minOf(count, it.size)) }

    override fun write(path: String, bytes: ByteArray): Boolean {
        if (locked || size - (files[path]?.bytes?.size ?: 0) + bytes.size > capacity) return false
        files[path] = Stored(bytes, now())
        return true
    }

    override fun append(path: String, bytes: ByteArray): Boolean = write(path, (read(path) ?: return false) + bytes)

    override fun copyIn(from: String, path: String): Boolean = outside(from)?.let { write(path, it) } == true

    override fun delete(path: String) {
        files.keys.removeAll { it == path || it.startsWith("$path/") }
    }

    override fun touch(path: String) {
        files[path]?.let { files[path] = Stored(it.bytes, now()) }
    }

    override fun locate(path: String): String = "offline:$path"
}

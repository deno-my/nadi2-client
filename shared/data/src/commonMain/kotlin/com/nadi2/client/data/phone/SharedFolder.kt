package com.nadi2.client.data.phone

/**
 * The folder an iPhone app shares with its extensions. Paths are relative, with `/` between folders.
 * Without the folder, as in a build that is not signed for it, nothing is there and nothing is kept.
 */
interface SharedFolder {
    /** The files right inside [path]; empty when there is no such folder. */
    fun names(path: String): List<String>

    fun read(path: String): ByteArray?

    /** Writes the whole file at once, with the folders it is in. */
    fun write(path: String, bytes: ByteArray): Boolean

    /** Deletes a file, or a folder with all that is in it. */
    fun delete(path: String)
}

/** A [SharedFolder] in memory, for tests and pictures. */
class InMemorySharedFolder : SharedFolder {
    val files: MutableMap<String, ByteArray> = mutableMapOf()

    override fun names(path: String): List<String> = files.keys.filter { it.startsWith("$path/") }.map { it.removePrefix("$path/").substringBefore('/') }.distinct()

    override fun read(path: String): ByteArray? = files[path]

    override fun write(path: String, bytes: ByteArray): Boolean {
        files[path] = bytes
        return true
    }

    override fun delete(path: String) {
        files.keys.removeAll { it == path || it.startsWith("$path/") }
    }
}

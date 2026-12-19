package com.nadi2.client.data.apps

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.FileCacheDisk

/**
 * The catalog's logos, read once and kept on disk. A logo's path carries its version
 * (`/apps/logos/notion?v=3f2a…`), so a changed logo is a new file and an old one is never shown.
 */
class AppLogos(private val api: AppsApi, private val disk: FileCacheDisk) {
    private val paths = HashMap<String, String>()
    private val cache = ChatFileCache(disk, fetch = { key, _, onChunk -> fetch(key, onChunk) }, maxBytes = MAX_BYTES)

    private suspend fun fetch(key: String, onChunk: suspend (ByteArray, Int) -> Unit): Nadi2Result<Unit> {
        val path = paths[key] ?: return Nadi2Result.Success(Unit)
        return when (val read = api.logo(path)) {
            is Nadi2Result.Success -> {
                onChunk(read.value, read.value.size)
                Nadi2Result.Success(Unit)
            }
            is Nadi2Result.Failure -> Nadi2Result.Failure(read.error)
        }
    }

    /** The logo's bytes (PNG or SVG), or null when it cannot be read. */
    suspend fun bytes(path: String): ByteArray? {
        val key = logoKey(path)
        paths[key] = path
        val file = (cache.file(key, null) as? Nadi2Result.Success)?.value ?: return null
        return disk.read(file)?.takeIf { it.isNotEmpty() }
    }

    companion object {
        private const val MAX_BYTES = 8L * 1024 * 1024

        /** The file name of a logo path: `applogo-notion-3f2a…`, in the characters a cache key allows. */
        fun logoKey(path: String): String {
            val id = path.substringAfterLast('/').substringBefore('?')
            val version = path.substringAfter("v=", "").substringBefore('&')
            return "applogo-$id-$version".map { if (it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_') it else '_' }
                .joinToString("").take(128)
        }
    }
}

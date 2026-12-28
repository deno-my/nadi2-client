package com.nadi2.client.data.offline

import com.nadi2.client.data.thread.CacheWrite
import com.nadi2.client.data.thread.ChatFileCache.Companion.isCacheKey
import com.nadi2.client.data.thread.FileCacheDisk

/**
 * The files the person opened. Each is read into [session], which lasts as long as the app runs,
 * and a copy is kept in [store] for reading without a connection, unless it holds a secret or is
 * text too long to look through for one.
 */
class KeptFiles(private val session: FileCacheDisk, private val store: OfflineStore?) : FileCacheDisk {
    override fun find(key: String): String? = session.find(key) ?: store?.file(key)?.also { it.touch() }?.at

    override fun begin(key: String): CacheWrite {
        val write = session.begin(key)
        return object : CacheWrite by write {
            override fun commit(): String = write.commit().also { keep(key, it) }
        }
    }

    override fun beginPassing(key: String): CacheWrite = session.begin(key)

    private fun keep(key: String, path: String) {
        store?.write { if (!holdsSecret(path)) copyFile(key, path) }
    }

    private fun holdsSecret(path: String): Boolean {
        val head = session.read(path, HEAD) ?: return true
        if (isKeyStore(head)) return true
        if (!isText(head)) return false
        val whole = session.read(path, MAX_TEXT + 1) ?: return true
        return whole.size > MAX_TEXT || SecretMask().finds(whole.decodeToString())
    }

    override fun read(path: String): ByteArray? = session.read(path) ?: kept(path)?.read()

    override fun read(path: String, count: Int): ByteArray? = session.read(path, count) ?: kept(path)?.readHead(count)

    /** The kept file at the whole path [path], and no other file of the device. */
    private fun kept(path: String): OpenedFile? =
        path.substringAfterLast('/').takeIf(::isCacheKey)?.let { store?.file(it) }?.takeIf { it.at == path }

    override fun trim(maxBytes: Long) = session.trim(maxBytes)

    /** Empties what lasts as long as the app runs. What is kept goes with [OfflineStore.forget]. */
    override fun clear() = session.clear()

    private companion object {
        const val HEAD = 4_096

        /** The longest text that is looked through for secrets. */
        const val MAX_TEXT = 1_024 * 1_024

        /** Text of one byte a character, and any other kind of it, which has a mark at its start. */
        fun isText(head: ByteArray): Boolean = head.none { it == 0.toByte() } || head.starts(0xFF, 0xFE) || head.starts(0xFE, 0xFF)

        /** A password manager's file, a certificate with its key, or a Java key store. */
        fun isKeyStore(head: ByteArray): Boolean =
            head.starts(0x03, 0xD9, 0xA2, 0x9A) || head.starts(0xFE, 0xED, 0xFE, 0xED) || head.starts(0x30, 0x82) && head.size > 7 && head.copyOfRange(4, 7).starts(0x02, 0x01, 0x03) ||
                head.starts(0x30, 0x82) && head.size > 7 && head.copyOfRange(4, 7).starts(0x02, 0x01, 0x00)

        fun ByteArray.starts(vararg with: Int): Boolean = size >= with.size && with.indices.all { this[it] == with[it].toByte() }
    }
}

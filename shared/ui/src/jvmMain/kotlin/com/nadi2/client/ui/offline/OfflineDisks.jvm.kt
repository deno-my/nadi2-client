package com.nadi2.client.ui.offline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.offline.OfflineEntry
import com.nadi2.client.ui.files.CACHE_DIR_PROPERTY
import com.nadi2.client.ui.files.cacheFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/**
 * On a computer, `offline` beside the folder of the chat files in the person's own cache folder,
 * which backups leave out, or the folder the system property [OFFLINE_DIR_PROPERTY] names. A run
 * with a cache folder of its own, as the tests have, keeps nothing unless it names this one too.
 */
@Composable
internal actual fun rememberOfflineDisk(): OfflineDisk? = remember { offlineFolder(System::getProperty)?.let(::FolderOfflineDisk) }

internal fun offlineFolder(property: (String) -> String?): File? {
    property(OFFLINE_DIR_PROPERTY)?.takeIf { it.isNotBlank() }?.let { return File(it) }
    if (!property(CACHE_DIR_PROPERTY).isNullOrBlank()) return null
    return File(cacheFolder(property("os.name").orEmpty(), File(property("user.home") ?: return null), System::getenv).parentFile, "offline")
}

/** Names the folder for what is read without a connection. */
internal const val OFFLINE_DIR_PROPERTY = "nadi2.offlineDir"

/** An [OfflineDisk] in [root]. Files are written beside their place and moved in when whole. */
internal class FolderOfflineDisk(private val root: File, private val onMade: () -> Unit = {}) : OfflineDisk {
    private fun at(path: String) = if (path.isEmpty()) root else File(root, path)

    override fun list(folder: String): List<OfflineEntry> =
        at(folder).listFiles().orEmpty().filter { !it.name.endsWith(PART) }.map { OfflineEntry(it.name, it.isDirectory, if (it.isDirectory) 0 else it.length(), it.lastModified()) }

    override fun has(path: String): Boolean = at(path).isFile

    override fun read(path: String): ByteArray? = attempt { at(path).takeIf { it.isFile }?.readBytes() }

    override fun readHead(path: String, count: Int): ByteArray? = attempt {
        at(path).takeIf { it.isFile }?.inputStream()?.use { input ->
            val out = ByteArray(count)
            var n = 0
            while (n < count) n += input.read(out, n, count - n).also { if (it < 0) return@use out.copyOf(n) }
            out
        }
    }

    override fun write(path: String, bytes: ByteArray): Boolean = put(path) { part -> part.writeBytes(bytes) }

    override fun append(path: String, bytes: ByteArray): Boolean = attempt { at(path).takeIf { it.isFile }?.appendBytes(bytes) } != null

    override fun copyIn(from: String, path: String): Boolean = put(path) { part -> Files.copy(File(from).toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING) }

    private fun put(path: String, fill: (File) -> Unit): Boolean {
        val target = at(path)
        val part = File(target.parentFile, target.name + PART)
        val done = attempt {
            if (!root.isDirectory) makeRoot()
            target.parentFile.mkdirs()
            fill(part)
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } != null
        if (!done) part.delete()
        return done
    }

    /** Only the person may look into the folder, where the system knows such a thing. On Windows the folder of the person's app data is theirs already. */
    private fun makeRoot() {
        root.parentFile?.mkdirs()
        try {
            Files.createDirectory(root.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        } catch (e: UnsupportedOperationException) {
            root.mkdirs()
        }
        onMade()
    }

    override fun delete(path: String) {
        at(path).deleteRecursively()
    }

    override fun touch(path: String) {
        at(path).setLastModified(System.currentTimeMillis())
    }

    override fun locate(path: String): String = at(path).path

    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: IOException) {
        null
    } catch (e: SecurityException) {
        null
    }

    private companion object {
        const val PART = ".part"
    }
}

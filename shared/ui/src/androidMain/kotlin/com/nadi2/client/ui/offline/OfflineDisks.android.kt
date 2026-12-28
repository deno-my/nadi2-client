package com.nadi2.client.ui.offline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.offline.OfflineEntry
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The app's private storage, in the part that never goes into a backup. */
@Composable
internal actual fun rememberOfflineDisk(): OfflineDisk? {
    val context = LocalContext.current.applicationContext
    return remember(context) { FolderOfflineDisk(File(context.noBackupFilesDir, "offline")) }
}

/** An [OfflineDisk] in [root]. Files are written beside their place and moved in when whole. */
internal class FolderOfflineDisk(private val root: File) : OfflineDisk {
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
            target.parentFile?.mkdirs()
            fill(part)
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } != null
        if (!done) part.delete()
        return done
    }

    private fun makeRoot() {
        root.mkdirs()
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

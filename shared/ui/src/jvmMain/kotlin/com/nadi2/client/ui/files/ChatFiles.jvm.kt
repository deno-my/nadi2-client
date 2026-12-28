package com.nadi2.client.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Rect
import com.nadi2.client.data.thread.CacheWrite
import com.nadi2.client.data.thread.FileCacheDisk
import com.nadi2.client.ui.LocalWindowZoom
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.files_save_title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Chat files on a computer, in the person's own cache folder ([cacheFolder]), or in the folder the
 * system property [CACHE_DIR_PROPERTY] names, as the tests do. Each file is named by its id.
 */
actual fun platformFileCacheDisk(): FileCacheDisk? = runCatching {
    val folder = System.getProperty(CACHE_DIR_PROPERTY)?.takeIf { it.isNotBlank() }?.let(::File)
        ?: cacheFolder(System.getProperty("os.name").orEmpty(), File(System.getProperty("user.home")), System::getenv)
    JvmFileCacheDisk(folder)
}.getOrNull()

/** Names the folder for chat files instead of the person's cache folder. */
internal const val CACHE_DIR_PROPERTY = "nadi2.cacheDir"

/**
 * Where a person's chat files are kept on the computer [os] names: on a Mac in
 * `~/Library/Caches/Nadi2/files`, on Windows in the local app data, elsewhere in the XDG cache
 * folder, `~/.cache` when none is set. Never in the system's temporary folder: on Linux that is
 * one for all people of the computer, who could read each other's files and not write their own.
 */
internal fun cacheFolder(os: String, home: File, env: (String) -> String?): File {
    val name = os.lowercase()
    val base = when {
        name.startsWith("mac") -> File(home, "Library/Caches/Nadi2")
        name.startsWith("windows") -> File(env("LOCALAPPDATA")?.takeIf { File(it).isAbsolute }?.let(::File) ?: File(home, "AppData/Local"), "Nadi Bot/Cache")
        else -> File(env("XDG_CACHE_HOME")?.takeIf { File(it).isAbsolute }?.let(::File) ?: File(home, ".cache"), "nadi-bot")
    }
    return File(base, "files")
}

/** A [FileCacheDisk] in a folder: files are written beside their place and moved in when whole. */
class JvmFileCacheDisk(private val folder: File) : FileCacheDisk {
    init {
        folder.mkdirs()
        // Pieces left by a download that never finished.
        folder.listFiles { f -> f.name.endsWith(PART) }?.forEach { it.delete() }
    }

    override fun find(key: String): String? = File(folder, key).takeIf { it.isFile }?.also { it.setLastModified(System.currentTimeMillis()) }?.path

    override fun begin(key: String): CacheWrite {
        folder.mkdirs()
        val part = File.createTempFile("$key-", PART, folder)
        val out = FileOutputStream(part)
        return object : CacheWrite {
            override fun write(bytes: ByteArray, count: Int) = out.write(bytes, 0, count)

            override fun commit(): String {
                out.close()
                val target = File(folder, key)
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                return target.path
            }

            override fun abort() {
                runCatching { out.close() }
                part.delete()
            }
        }
    }

    override fun read(path: String): ByteArray? = File(path).takeIf { it.isFile && it.parentFile == folder }?.let { runCatching { it.readBytes() }.getOrNull() }

    override fun trim(maxBytes: Long) {
        val files = folder.listFiles { f -> f.isFile && !f.name.endsWith(PART) }?.sortedByDescending { it.lastModified() } ?: return
        var kept = 0L
        for (f in files) {
            kept += f.length()
            if (kept > maxBytes) f.delete()
        }
    }

    override fun clear() {
        folder.listFiles()?.forEach { it.delete() }
        openFolder.deleteRecursively()
    }

    private companion object {
        const val PART = ".part"
    }
}

/** Where a file is copied under its own name to be opened by another app. */
private val openFolder: File get() = File(System.getProperty("java.io.tmpdir"), "nadi2-open")

/** A copy of [path] named [name], in a folder of its own, for another app to open. */
internal fun namedCopy(path: String, name: String): File {
    val source = File(path)
    val folder = File(openFolder, source.name).apply { mkdirs() }
    val copy = File(folder, name)
    if (!copy.isFile || copy.length() != source.length()) Files.copy(source.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING)
    return copy
}

@Composable
actual fun rememberFileActions(): FileActions {
    val scope = rememberCoroutineScope()
    val title = stringResource(Res.string.files_save_title)
    val zoom = LocalWindowZoom.current
    return remember(title, zoom) {
        object : FileActions {
            override val canShare: Boolean = MacSharePicker.available

            override fun open(path: String, name: String, onFailed: () -> Unit) {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            val copy = namedCopy(path, name)
                            Desktop.getDesktop().open(copy)
                        }.isSuccess
                    }
                    if (!ok) onFailed()
                }
            }

            /** The save dialog is modal with its own event loop, so it opens from a plain AWT event. */
            override fun save(path: String, name: String, picture: Boolean, done: (SaveResult) -> Unit) {
                EventQueue.invokeLater {
                    val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE).apply {
                        // Start in Downloads; left alone the dialog opens in the app's cache folder.
                        File(System.getProperty("user.home"), "Downloads").takeIf { it.isDirectory }?.let { directory = it.path }
                        file = name
                        isVisible = true
                    }
                    val folder = dialog.directory
                    val chosen = dialog.file
                    if (folder == null || chosen == null) {
                        done(SaveResult(SaveOutcome.CANCELLED))
                        return@invokeLater
                    }
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { Files.copy(File(path).toPath(), File(folder, chosen).toPath(), StandardCopyOption.REPLACE_EXISTING) }.isSuccess
                        }
                        // The name typed in the dialog, which may not be the one offered.
                        done(SaveResult(if (ok) SaveOutcome.SAVED else SaveOutcome.FAILED, chosen))
                    }
                }
            }

            /** The Mac's share menu, for a copy under the file's own name, below the Share button. */
            override fun share(path: String, name: String, anchor: Rect?) {
                scope.launch {
                    val copy = withContext(Dispatchers.IO) { runCatching { namedCopy(path, name) }.getOrNull() } ?: return@launch
                    MacSharePicker.show(copy, anchor?.let { Rect(it.left * zoom, it.top * zoom, it.right * zoom, it.bottom * zoom) })
                }
            }
        }
    }
}

internal actual fun whiteSystemBars(on: Boolean) = Unit

internal actual fun deviceInDarkMode(): Boolean? = null

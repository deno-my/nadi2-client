package com.nadi2.client.computer.host

import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

internal class FolderEntry(val path: String, val directory: Boolean, val size: Long, val executable: Boolean)

/**
 * A bot's own folder on this computer. The server names files in it by their path from [home], and none of
 * them can lead out of it, by `..` or by a link.
 */
internal class BotFolder(val home: Path) {
    /** Beside the folder, so that no list or copy of it has this in it. */
    private val stopped: Path = home.resolveSibling("${home.fileName}.stopped")

    val running: Boolean get() = Files.isDirectory(home) && !Files.exists(stopped, NOFOLLOW_LINKS)

    /** Makes the folder ready, and answers whether it is new. */
    fun open(): Boolean {
        Files.deleteIfExists(stopped)
        if (Files.isDirectory(home)) return false
        Files.createDirectories(home, PosixFilePermissions.asFileAttribute(OWNER_FOLDER))
        return true
    }

    /** Remembers that the bot's computer was stopped. The files stay. */
    fun markStopped() {
        if (Files.isDirectory(home.parent) && !Files.exists(stopped, NOFOLLOW_LINKS)) Files.createFile(stopped)
    }

    fun list(path: String): List<FolderEntry> {
        val relative = normal(path)
        return Files.newDirectoryStream(existing(relative)).use { it.toList() }.mapNotNull { child ->
            val name = join(relative, child.fileName.toString())
            // A link that leads nowhere, or out of the folder, is not listed.
            val real = existingOrNull(name) ?: return@mapNotNull null
            val directory = Files.isDirectory(real)
            FolderEntry(name, directory, Files.size(real), !directory && Files.isExecutable(real))
        }
    }

    fun read(path: String, maxBytes: Int): ByteArray {
        val real = existing(normal(path))
        if (Files.isDirectory(real)) throw HostRefusal("That path is a folder, not a file.")
        // A pipe would be waited on for ever.
        if (!Files.isRegularFile(real)) throw HostRefusal("That path is not a regular file.")
        if (Files.size(real) > maxBytes) throw FileTooLarge(maxBytes.toLong())
        val bytes = Files.newInputStream(real).use { it.readNBytes(maxBytes + 1) }
        if (bytes.size > maxBytes) throw FileTooLarge(maxBytes.toLong())
        return bytes
    }

    fun write(path: String, content: ByteArray, executable: Boolean) {
        val relative = normal(path)
        if (relative.isEmpty()) throw outsideWorkspace()
        val names = relative.split('/')
        val target = folderFor(names.dropLast(1)).resolve(names.last())
        val permissions = if (executable) OWNER_FOLDER else OWNER_FILE
        val channel = try {
            Files.newByteChannel(target, setOf(WRITE, CREATE_NEW, NOFOLLOW_LINKS), PosixFilePermissions.asFileAttribute(permissions))
        } catch (_: FileAlreadyExistsException) {
            if (Files.isDirectory(target, NOFOLLOW_LINKS)) throw HostRefusal("That path is a folder, not a file.")
            // A file with a second name is also a file somewhere else.
            if (!Files.isRegularFile(target, NOFOLLOW_LINKS) || links(target) != 1) throw outsideWorkspace()
            Files.newByteChannel(target, setOf(WRITE, NOFOLLOW_LINKS))
        }
        channel.use {
            // Before anything is written: the folder may have been changed for a link while it was opened.
            if (!target.parent.toRealPath().startsWith(home.toRealPath()) || links(target) != 1) throw outsideWorkspace()
            it.truncate(0)
            it.writeAll(ByteBuffer.wrap(content))
        }
        if (executable) Files.setPosixFilePermissions(target, OWNER_FOLDER)
    }

    fun makeFolders(paths: List<String>) = paths.forEach { path -> folderFor(normal(path).split('/').filter { it.isNotEmpty() }) }

    /** The folders the workspace keeps for bots and for browsers. */
    fun listFolders(): List<String> = BOT_FOLDER_PARENTS.flatMap { parent ->
        if (!Files.isDirectory(home.resolve(parent), NOFOLLOW_LINKS)) emptyList()
        else Files.newDirectoryStream(home.resolve(parent)).use { all -> all.map { "$parent/${it.fileName}" } }
    }

    fun removeFolders(parent: String, names: List<String>) {
        val pattern = checkNotNull(FOLDER_NAMES[parent])
        val folder = home.resolve(parent)
        if (Files.exists(folder, NOFOLLOW_LINKS)) {
            if (!Files.isDirectory(folder, NOFOLLOW_LINKS)) throw outsideWorkspace()
            names.filter(pattern::matches).forEach { remove(folder.resolve(it)) }
        }
        if (names.any { !pattern.matches(it) }) throw outsideWorkspace()
    }

    /** Links are removed and never followed. */
    private fun remove(path: Path) {
        if (!Files.exists(path, NOFOLLOW_LINKS)) return
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attributes: BasicFileAttributes) = FileVisitResult.CONTINUE.also { Files.delete(file) }

            override fun postVisitDirectory(folder: Path, error: java.io.IOException?): FileVisitResult {
                if (error != null) throw error
                Files.delete(folder)
                return FileVisitResult.CONTINUE
            }
        })
    }

    /** Every file worth keeping, one at a time. Caches and what tools download again are left out. */
    suspend fun export(relative: String = "", take: suspend (path: String, content: ByteArray, executable: Boolean) -> Unit) {
        for (child in Files.newDirectoryStream(existing(relative)).use { it.toList() }) {
            val name = join(relative, child.fileName.toString())
            val real = existingOrNull(name) ?: continue
            val directory = Files.isDirectory(real)
            if (WorkspaceSave.leavesOut(name, directory)) continue
            when {
                // A linked folder is in the export where it really is.
                directory -> if (!Files.isSymbolicLink(child) && !WorkspaceSave.isTaggedCache(real)) export(name, take)
                Files.isRegularFile(real) -> take(name, read(name, MAX_FILE_BYTES), Files.isExecutable(real))
            }
        }
    }

    /** The real place of what is there now, inside the folder. */
    private fun existing(relative: String): Path = home.resolve(relative).toRealPath().also { if (!it.startsWith(home.toRealPath())) throw outsideWorkspace() }

    private fun existingOrNull(relative: String): Path? = try {
        existing(relative)
    } catch (_: NoSuchFileException) {
        null
    } catch (_: HostRefusal) {
        null
    }

    /** Makes the folders that are missing, one by one, each inside the one before. */
    private fun folderFor(names: List<String>): Path {
        val root = home.toRealPath()
        return names.fold(root) { at, name ->
            val next = at.resolve(name)
            try {
                Files.createDirectory(next, PosixFilePermissions.asFileAttribute(OWNER_FOLDER))
            } catch (_: FileAlreadyExistsException) {
                // Looked at below.
            }
            next.toRealPath().also { if (!it.startsWith(root) || !Files.isDirectory(it)) throw outsideWorkspace() }
        }
    }

    private companion object {
        val OWNER_FILE: Set<PosixFilePermission> = PosixFilePermissions.fromString("rw-------")
        val OWNER_FOLDER: Set<PosixFilePermission> = PosixFilePermissions.fromString("rwx------")
        val FOLDER_NAMES = mapOf("bots" to Regex("[A-Za-z0-9_-]+"), ".browser-profiles" to Regex("chromium-bot-[0-9a-f]{32}"))

        fun normal(path: String): String {
            val names = path.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
            if (".." in names || '\u0000' in path) throw outsideWorkspace()
            return names.joinToString("/")
        }

        fun join(folder: String, name: String) = if (folder.isEmpty()) name else "$folder/$name"

        fun links(path: Path): Int = Files.getAttribute(path, "unix:nlink", NOFOLLOW_LINKS) as Int
    }
}

internal fun SeekableByteChannel.writeAll(bytes: ByteBuffer) {
    while (bytes.hasRemaining()) write(bytes)
}

/** What a saved copy of a bot's folder leaves out. The server has the same rules for its own computers. */
internal object WorkspaceSave {
    private const val TAG = "Signature: 8a477f597d28d172789f06886806bc55"

    private val browserFolders = listOf(
        "Cache", "Code Cache", "CacheStorage", "GPUCache", "GrShaderCache", "ShaderCache", "DawnGraphiteCache", "DawnWebGPUCache", "GraphiteDawnCache",
        "Crashpad", "startup_cache", "cache2", "ActorSafetyLists", "CertificateRevocation", "component_crx_cache", "Crowd Deny", "DeferredBrowserMetrics",
        "Dictionaries", "extensions_crx_cache", "hyphen-data", "OnDeviceHeadSuggestModel", "optimization_guide_model_store", "OptimizationHints",
        "PKIMetadata", "Safe Browsing", "SafetyTips", "screen_ai", "Subresource Filter", "WasmTtsEngine", "WidevineCdm", "ZxcvbnData",
    )
    private val browserFiles = listOf("BrowserMetrics", "BrowserMetrics-spare.pma", "DevToolsActivePort", "SingletonCookie", "SingletonLock", "SingletonSocket", ".parentlock", "lock")

    private enum class Kind { FOLDER, FILE, ENTRY, ANY }

    private val rules = listOf(
        Regex("(.*/)?(\\.cache|\\.npm|\\.pnpm-store|\\.local/share/pnpm/store|node_modules|\\.venv|__pycache__|\\.next|\\.turbo|\\.yarn/cache)") to Kind.FOLDER,
        Regex("(\\.rustup|\\.cargo/registry|\\.cargo/git|go/pkg/mod|\\.gradle/caches|\\.bun/install/cache)") to Kind.FOLDER,
        Regex("(.*/)?([^/]*\\.log|core|core\\.[0-9]+)") to Kind.FILE,
        Regex("(\\.local/bin|\\.cargo/bin)/zenith") to Kind.FILE,
        Regex("\\.browser-profiles/(.*/)?(${browserFolders.joinToString("|", transform = Regex::escape)})") to Kind.ANY,
        Regex("\\.browser-profiles/(.*/)?(${browserFiles.joinToString("|", transform = Regex::escape)})") to Kind.ENTRY,
    )

    /** Asked for each folder on the way down as well, so only the last name of [path] matters. */
    fun leavesOut(path: String, directory: Boolean): Boolean = rules.any { (pattern, kind) ->
        when (kind) {
            Kind.FOLDER -> directory
            Kind.FILE -> !directory
            Kind.ENTRY, Kind.ANY -> true
        } && pattern.matches(path)
    }

    /** Build tools mark a folder they can make again with a file of this name. */
    fun isTaggedCache(folder: Path): Boolean {
        val tag = folder.resolve("CACHEDIR.TAG")
        if (!Files.isRegularFile(tag, NOFOLLOW_LINKS) || Files.size(tag) >= 1024) return false
        return Files.newByteChannel(tag, setOf(READ, NOFOLLOW_LINKS)).use { channel ->
            val start = ByteBuffer.allocate(TAG.length)
            while (start.hasRemaining()) if (channel.read(start) < 0) break
            String(start.array(), 0, start.position(), Charsets.UTF_8) == TAG
        }
    }
}

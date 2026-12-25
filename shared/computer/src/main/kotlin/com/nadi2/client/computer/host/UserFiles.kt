package com.nadi2.client.computer.host

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** A file as it is now. [version] is another one as soon as the file changes. */
internal class UserFile(val path: String, val size: Long, val version: String, val sha256: String? = null)

/** Where a copy onto this computer goes, as the approval card shows it. */
internal class UserFileTarget(val path: Path, val exists: Boolean, val missingFolders: Boolean)

/**
 * Copies one of the person's own files, to a bot or from one. The person approved a real path on the
 * server's card, and nothing but that path is read or written: it is looked up again before each piece.
 */
internal class UserFiles(private val home: Path) {
    /** The hidden files of copies that are not complete. */
    private val parts = ConcurrentHashMap<Path, Unit>()

    /** Counts [abortAll], so that a piece written meanwhile is not left behind. */
    @Volatile
    private var given = 0

    fun stat(asked: String, hashMaxBytes: Long?, approved: String?): UserFile = opened(asked, approved) { file, real, size, version ->
        if (hashMaxBytes == null) return UserFile(real.toString(), size, version)
        if (size > hashMaxBytes) throw FileTooLarge(hashMaxBytes)
        val hash = MessageDigest.getInstance("SHA-256")
        if (file.copyTo(size) { hash.update(it) } != size || versionOf(real) != version) throw HostRefusal(CHANGED)
        UserFile(real.toString(), size, version, hash.digest().hex())
    }

    fun read(request: HostRequest.ReadUserFile): ByteArray = opened(request.path, request.realPath) { file, real, size, version ->
        if (version != request.version) throw HostRefusal(CHANGED)
        if (size > request.maxBytes) throw FileTooLarge(request.maxBytes)
        if (request.offset > size) throw HostRefusal(CHANGED)
        val piece = ByteBuffer.allocate(minOf(request.length.toLong(), size - request.offset).toInt())
        file.position(request.offset)
        while (piece.hasRemaining()) if (file.read(piece) < 0) break
        if (piece.hasRemaining() || versionOf(real) != version) throw HostRefusal(CHANGED)
        piece.array()
    }

    /** Where [asked] would be written. Nothing is changed. */
    fun target(asked: String, createParents: Boolean): UserFileTarget {
        val full = full(asked)
        val name = full.fileName ?: throw HostRefusal(FOLDER)
        val missing = ArrayDeque<Path>()
        var folder = full.parent
        var found: Path? = null
        while (found == null) {
            try {
                found = folder.toRealPath()
            } catch (e: NoSuchFileException) {
                missing.addFirst(folder.fileName ?: throw e)
                folder = folder.parent ?: throw e
            }
        }
        val real: Path = found
        if (!Files.isDirectory(real)) throw HostRefusal("Part of that path is a file, not a folder.")
        if (missing.isNotEmpty()) {
            if (!createParents) throw HostRefusal("That folder does not exist on this computer. Pass createParents: true to create it.")
            return UserFileTarget(missing.fold(real, Path::resolve).resolve(name), exists = false, missingFolders = true)
        }
        val target = real.resolve(name)
        if (!Files.exists(target, NOFOLLOW_LINKS)) return UserFileTarget(target, exists = false, missingFolders = false)
        val file = try {
            target.toRealPath()
        } catch (_: IOException) {
            throw HostRefusal("That path is a link to nothing. Pick another destination.")
        }
        if (Files.isDirectory(file)) throw HostRefusal(FOLDER)
        if (!Files.isRegularFile(file)) throw HostRefusal(NOT_A_FILE)
        return UserFileTarget(file, exists = true, missingFolders = false)
    }

    /** Adds one piece to the hidden file of a copy. Any failure removes that file. */
    fun write(request: HostRequest.WriteUserFile, data: ByteArray) {
        val target = approved(request.path, request.createParents)
        val part = part(target.path, request.transferId)
        val before = given
        try {
            if (request.offset + data.size > request.maxBytes) throw FileTooLarge(request.maxBytes)
            val first = request.offset == 0L
            if (first && target.missingFolders) Files.createDirectories(target.path.parent)
            val file = if (first) {
                Files.newByteChannel(part, setOf(WRITE, CREATE_NEW, NOFOLLOW_LINKS), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
            } else {
                Files.newByteChannel(part, setOf(WRITE, NOFOLLOW_LINKS))
            }
            parts[part] = Unit
            file.use {
                if (it.size() != request.offset) throw HostRefusal("The copy arrived out of order. Try again.")
                it.position(request.offset)
                it.writeAll(ByteBuffer.wrap(data))
            }
            if (given != before) throw HostRefusal(STOPPED)
        } catch (e: Throwable) {
            drop(part)
            throw e
        }
    }

    /** Puts a complete copy in its place, once it is what was sent and the place is still the approved one. */
    fun commit(request: HostRequest.CommitUserFile): Path {
        val part = part(full(request.path), request.transferId)
        try {
            if (request.size > request.maxBytes) throw FileTooLarge(request.maxBytes)
            val target = approved(request.path, request.createParents)
            if (target.exists && !request.overwrite) throw HostRefusal(EXISTS)
            val hash = MessageDigest.getInstance("SHA-256")
            val size = Files.newByteChannel(part, setOf(READ, NOFOLLOW_LINKS)).use { file ->
                if (file.size() > request.maxBytes) throw FileTooLarge(request.maxBytes)
                file.copyTo(request.maxBytes) { hash.update(it) }
            }
            if (size != request.size || hash.digest().hex() != request.sha256) throw HostRefusal("The copied file did not match the original. Nothing was saved; try again.")
            if (request.overwrite) Files.move(part, target.path, ATOMIC_MOVE, REPLACE_EXISTING) else placeWithoutReplacing(part, target.path)
            return target.path
        } finally {
            drop(part)
        }
    }

    /** Removes what there is of a copy that was given up. */
    fun abort(asked: String, transferId: String) {
        val target = try {
            approved(asked, createParents = true)
        } catch (_: Exception) {
            // The path leads elsewhere now, and what is there is not ours to remove.
            return
        }
        drop(part(target.path, transferId))
    }

    /** Removes what there is of every copy that is not complete. */
    fun abortAll() {
        synchronized(parts) { given++ }
        parts.keys.toList().forEach(::drop)
    }

    private fun drop(part: Path) {
        Files.deleteIfExists(part)
        parts.remove(part)
    }

    /** Fails when something is there, also when it only just appeared. */
    internal fun placeWithoutReplacing(part: Path, target: Path, link: (Path, Path) -> Unit = { new, old -> Files.createLink(new, old) }) {
        try {
            return link(target, part)
        } catch (_: FileAlreadyExistsException) {
            throw HostRefusal(EXISTS)
        } catch (_: UnsupportedOperationException) {
            // Copied below.
        } catch (_: FileSystemException) {
            // A USB stick, for one, has no second names for a file.
        }
        val file = try {
            Files.newByteChannel(target, setOf(WRITE, CREATE_NEW, NOFOLLOW_LINKS))
        } catch (_: FileAlreadyExistsException) {
            throw HostRefusal(EXISTS)
        }
        try {
            file.use { to -> Files.newByteChannel(part, setOf(READ, NOFOLLOW_LINKS)).use { from -> from.copyTo(Long.MAX_VALUE) { to.writeAll(it) } } }
        } catch (e: IOException) {
            Files.deleteIfExists(target)
            throw e
        }
    }

    private fun full(asked: String): Path {
        val path = asked.trim()
        if ('\u0000' in path) throw HostRefusal(NOT_A_FILE)
        return when {
            path == "~" -> home
            path.startsWith("~/") -> home.resolve(path.drop(2).trimStart('/'))
            else -> home.resolve(path)
        }.normalize()
    }

    private inline fun <T> opened(asked: String, approved: String?, use: (file: SeekableByteChannel, real: Path, size: Long, version: String) -> T): T {
        val real = full(asked).toRealPath()
        if (approved != null && real.toString() != approved) throw HostRefusal("The file changed after you approved it. Nothing was copied.")
        if (Files.isDirectory(real, NOFOLLOW_LINKS)) throw HostRefusal(FOLDER)
        // Asked before it is opened, as opening a pipe waits for whoever writes to it.
        if (!Files.isRegularFile(real, NOFOLLOW_LINKS)) throw HostRefusal(NOT_A_FILE)
        val version = versionOf(real)
        return Files.newByteChannel(real, setOf(READ, NOFOLLOW_LINKS)).use { file ->
            // The same file before and after it was opened, so it is the one that is open.
            if (versionOf(real) != version) throw HostRefusal(CHANGED)
            use(file, real, file.size(), version)
        }
    }

    private fun approved(asked: String, createParents: Boolean): UserFileTarget {
        val changed = "The destination changed after you approved it. Nothing was written."
        val target = try {
            target(asked, createParents)
        } catch (_: HostRefusal) {
            throw HostRefusal(changed)
        }
        if (target.path != full(asked)) throw HostRefusal(changed)
        return target
    }

    private fun part(target: Path, transferId: String): Path = target.resolveSibling(".${target.fileName}.nadi2-$transferId.part")

    private companion object {
        const val CHANGED = "The file changed while it was being copied. Try again once it is saved."
        const val FOLDER = "That path is a folder, not a file."
        const val NOT_A_FILE = "That path is not a regular file."
        const val EXISTS = "A file already exists there. Pass overwrite: true to replace it, or pick another destination."

        fun versionOf(path: Path): String {
            val now = Files.readAttributes(path, "unix:dev,ino,size,lastModifiedTime", NOFOLLOW_LINKS)
            return "${now["dev"]}:${now["ino"]}:${now["size"]}:${(now["lastModifiedTime"] as FileTime).to(TimeUnit.NANOSECONDS)}"
        }

        /** Hands on at most [most] bytes, and answers how many there were. */
        inline fun SeekableByteChannel.copyTo(most: Long, take: (ByteBuffer) -> Unit): Long {
            val buffer = ByteBuffer.allocate(1024 * 1024)
            var total = 0L
            while (total < most) {
                buffer.clear().limit(minOf(buffer.capacity().toLong(), most - total).toInt())
                if (read(buffer) < 0) break
                total += buffer.position()
                take(buffer.flip())
            }
            return total
        }
    }
}

internal fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

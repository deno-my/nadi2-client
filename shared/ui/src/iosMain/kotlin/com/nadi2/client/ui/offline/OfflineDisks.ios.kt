@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.ui.offline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.offline.OfflineEntry
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionComplete
import platform.Foundation.NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileProtectionComplete
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeDirectory
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fwrite
import platform.posix.memcpy

/**
 * The phone's folder for this in Application Support, which iOS does not empty by itself. It is
 * left out of iCloud and computer backups, and its files cannot be read while the phone is locked.
 */
@Composable
internal actual fun rememberOfflineDisk(): OfflineDisk? = remember { supportFolder("nadi2-offline")?.let(::IosOfflineDisk) }

/** The app's own folder [name], which iOS does not empty by itself. */
internal fun supportFolder(name: String): String? = (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).firstOrNull() as? String)?.let { it.trimEnd('/') + "/" + name }

private val files: NSFileManager get() = NSFileManager.defaultManager

/** With [whenLocked] its files can be written and read while the phone is locked, once it was unlocked after it started. */
internal class IosOfflineDisk(private val root: String, private val whenLocked: Boolean = false) : OfflineDisk {
    private val protection = if (whenLocked) NSFileProtectionCompleteUntilFirstUserAuthentication else NSFileProtectionComplete

    private fun at(path: String) = if (path.isEmpty()) root else "$root/$path"

    override fun list(folder: String): List<OfflineEntry> = files.contentsOfDirectoryAtPath(at(folder), null).orEmpty().map { it as String }.filter { !it.endsWith(PART) }.mapNotNull { name ->
        val attributes = files.attributesOfItemAtPath("${at(folder)}/$name", null) ?: return@mapNotNull null
        OfflineEntry(
            name,
            folder = attributes[NSFileType] == NSFileTypeDirectory,
            size = (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: 0,
            usedAt = (((attributes[NSFileModificationDate] as? NSDate)?.timeIntervalSince1970 ?: 0.0) * 1_000).toLong(),
        )
    }

    override fun has(path: String): Boolean = files.attributesOfItemAtPath(at(path), null)?.let { it[NSFileType] != NSFileTypeDirectory } == true

    override fun read(path: String): ByteArray? {
        val data = NSData.dataWithContentsOfFile(at(path)) ?: return null
        val out = ByteArray(data.length.toInt())
        if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return out
    }

    override fun readHead(path: String, count: Int): ByteArray? {
        val handle = fopen(at(path), "rb") ?: return null
        val out = ByteArray(count)
        val n = out.usePinned { fread(it.addressOf(0), 1.convert(), count.convert(), handle) }.toInt()
        fclose(handle)
        return out.copyOf(n)
    }

    override fun write(path: String, bytes: ByteArray): Boolean {
        makeFolder(path)
        val data = if (bytes.isEmpty()) NSData() else bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.convert()) }
        return data.writeToFile(at(path), options = NSDataWritingAtomic or if (whenLocked) NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication else NSDataWritingFileProtectionComplete, error = null)
    }

    override fun append(path: String, bytes: ByteArray): Boolean {
        if (!has(path)) return false
        if (bytes.isEmpty()) return true
        val handle = fopen(at(path), "ab") ?: return false
        val written = bytes.usePinned { fwrite(it.addressOf(0), 1.convert(), bytes.size.convert(), handle) }.toInt()
        return (fclose(handle) == 0) && written == bytes.size
    }

    override fun copyIn(from: String, path: String): Boolean {
        makeFolder(path)
        val part = at(path) + PART
        files.removeItemAtPath(part, null)
        // The copy brings the original's protection with it.
        val copied = files.copyItemAtPath(from, toPath = part, error = null) && files.setAttributes(mapOf(NSFileProtectionKey to protection, NSFileModificationDate to NSDate()), ofItemAtPath = part, error = null)
        if (copied) files.removeItemAtPath(at(path), null)
        val placed = copied && files.moveItemAtPath(part, toPath = at(path), error = null)
        if (!placed) files.removeItemAtPath(part, null)
        return placed
    }

    /** A folder made here protects what is made in it. The one at the top keeps everything out of backups. */
    private fun makeFolder(path: String) {
        val attributes = mapOf<Any?, Any?>(NSFileProtectionKey to protection)
        if (!files.fileExistsAtPath(root)) {
            files.createDirectoryAtPath(root, withIntermediateDirectories = true, attributes = attributes, error = null)
            NSURL.fileURLWithPath(root, isDirectory = true).setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
        }
        if ('/' in path) files.createDirectoryAtPath(at(path.substringBeforeLast('/')), withIntermediateDirectories = true, attributes = attributes, error = null)
    }

    override fun delete(path: String) {
        files.removeItemAtPath(at(path), null)
    }

    override fun touch(path: String) {
        files.setAttributes(mapOf(NSFileModificationDate to NSDate()), ofItemAtPath = at(path), error = null)
    }

    override fun locate(path: String): String = at(path)

    private companion object {
        const val PART = ".part"
    }
}

package com.nadi2.client.ui.phone

import com.nadi2.client.data.phone.SharedFolder
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.posix.memcpy

/** The App Group's folder, which `AppGroup.swift` reads in the extensions. An unsigned build has none. */
@OptIn(ExperimentalForeignApi::class)
internal object AppGroupFolder : SharedFolder {
    private val files get() = NSFileManager.defaultManager
    private val group = NSBundle.mainBundle.objectForInfoDictionaryKey("NadiAppGroup") as? String
    val root: String? = group?.let { files.containerURLForSecurityApplicationGroupIdentifier(it)?.path }

    override fun names(path: String): List<String> = root?.let { files.contentsOfDirectoryAtPath("$it/$path", error = null) }.orEmpty().filterIsInstance<String>()

    override fun read(path: String): ByteArray? = root?.let { files.contentsAtPath("$it/$path") }?.toByteArray()

    override fun write(path: String, bytes: ByteArray): Boolean {
        val to = "${root ?: return false}/$path"
        files.createDirectoryAtPath(to.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        return writeOutOfBackups(bytes, to)
    }

    override fun delete(path: String) {
        root?.let { files.removeItemAtPath("$it/$path", error = null) }
    }

    /** The bots the app before this one kept for the same widget. */
    fun forgetOldBots() {
        if (root != null && group != null) NSUserDefaults(suiteName = group).removeObjectForKey("homeBots")
    }
}

/** Writes the whole file at once. It has words of the chats in it, and is made again by the app, so no backup takes it. True when it is written. */
@OptIn(ExperimentalForeignApi::class)
internal fun writeOutOfBackups(bytes: ByteArray, to: String): Boolean =
    bytes.toNSData().writeToFile(to, atomically = true).also { if (it) NSURL.fileURLWithPath(to).setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null) }

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { bytes ->
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun ByteArray.toNSData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.files

import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nadi2.client.core.AppMessages
import com.nadi2.client.data.thread.CacheWrite
import com.nadi2.client.data.thread.FileCacheDisk
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewItemProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIScreen
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.popoverPresentationController
import platform.darwin.NSInteger
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fwrite
import platform.posix.memcpy

/** Chat files on the phone, in the app's Caches folder, which iOS may empty when space runs low. */
actual fun platformFileCacheDisk(): FileCacheDisk? {
    val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String ?: return null
    return IosFileCacheDisk(caches.trimEnd('/') + "/nadi2-files")
}

private val files: NSFileManager get() = NSFileManager.defaultManager

/** At most [count] bytes from the start of the file at [path]; null when it cannot be read. */
private fun firstBytes(path: String, count: Int): ByteArray? {
    val handle = fopen(path, "rb") ?: return null
    val out = ByteArray(count)
    val n = out.usePinned { fread(it.addressOf(0), 1.convert(), count.convert(), handle) }.toInt()
    fclose(handle)
    return out.copyOf(n)
}

/** A [FileCacheDisk] in a folder: written with `fwrite` a chunk at a time, moved into place when whole. */
private class IosFileCacheDisk(private val folder: String) : FileCacheDisk {
    init {
        files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        files.contentsOfDirectoryAtPath(folder, null)?.forEach { name ->
            if ((name as String).endsWith(PART)) files.removeItemAtPath("$folder/$name", null)
        }
    }

    override fun find(key: String): String? {
        val path = "$folder/$key"
        if (!files.fileExistsAtPath(path)) return null
        files.setAttributes(mapOf(NSFileModificationDate to NSDate()), ofItemAtPath = path, error = null)
        return path
    }

    override fun begin(key: String): CacheWrite {
        files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        val part = "$folder/$key-${NSUUID().UUIDString}$PART"
        val handle = fopen(part, "wb") ?: error(AppMessages.FILE_NOT_SAVED)
        var open = true
        fun close() {
            if (open) fclose(handle)
            open = false
        }
        return object : CacheWrite {
            override fun write(bytes: ByteArray, count: Int) {
                if (count <= 0) return
                val n = bytes.usePinned { fwrite(it.addressOf(0), 1.convert(), count.convert(), handle) }.toInt()
                if (n != count) error(AppMessages.FILE_NOT_SAVED)
            }

            override fun commit(): String {
                close()
                val target = "$folder/$key"
                files.removeItemAtPath(target, null)
                if (!files.moveItemAtPath(part, toPath = target, error = null)) error(AppMessages.FILE_NOT_SAVED)
                return target
            }

            override fun abort() {
                close()
                files.removeItemAtPath(part, null)
            }
        }
    }

    override fun read(path: String): ByteArray? {
        if (!path.startsWith("$folder/")) return null
        val data = NSData.dataWithContentsOfFile(path) ?: return null
        val size = data.length.toInt()
        val out = ByteArray(size)
        if (size > 0) out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return out
    }

    override fun read(path: String, count: Int): ByteArray? {
        if (!path.startsWith("$folder/")) return null
        return firstBytes(path, count)
    }

    override fun trim(maxBytes: Long) {
        val entries = files.contentsOfDirectoryAtPath(folder, null).orEmpty().map { it as String }.filter { !it.endsWith(PART) }.mapNotNull { name ->
            val path = "$folder/$name"
            val attributes = files.attributesOfItemAtPath(path, null) ?: return@mapNotNull null
            val size = (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
            val time = (attributes[NSFileModificationDate] as? NSDate)?.timeIntervalSince1970 ?: 0.0
            Triple(path, size, time)
        }.sortedByDescending { it.third }
        var kept = 0L
        for ((path, size, _) in entries) {
            kept += size
            if (kept > maxBytes) files.removeItemAtPath(path, null)
        }
    }

    override fun clear() {
        files.removeItemAtPath(folder, null)
        files.removeItemAtPath(openFolder, null)
        files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
    }

    companion object {
        const val PART = ".part"
    }
}

/** Where a file is copied under its own name for QuickLook, Photos, Files or the share sheet. */
private val openFolder: String get() = NSTemporaryDirectory().trimEnd('/') + "/nadi2-open"

/**
 * A copy of [path] named [name], in a folder of its own; the original's name is only its id. One that
 * is called [name] already, as an exported meeting is, needs no copy, which would outlive it.
 */
internal fun namedCopy(path: String, name: String): NSURL? {
    val id = path.substringAfterLast('/')
    if (id == name) return NSURL.fileURLWithPath(path)
    val folder = "$openFolder/$id"
    files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
    val copy = "$folder/$name"
    if (!files.fileExistsAtPath(copy) && !files.copyItemAtPath(path, toPath = copy, error = null)) return null
    return NSURL.fileURLWithPath(copy)
}

/**
 * [name] with the ending of the picture at [path] when it has none the app knows: Photos refuses a
 * picture without one. The name of any other file stays as it is.
 */
internal fun pictureName(path: String, name: String): String {
    val type = firstBytes(path, FILE_HEAD_BYTES)?.let(::typeOfBytes)?.takeIf { it.startsWith("image/") } ?: return name
    return openFileName(name, type, fallback = "picture")
}

/** The controller on top, which can present another. */
private fun topController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    while (true) top = top.presentedViewController ?: return top
}

/** One file for QuickLook, under its own title. */
private class PreviewItem(private val url: NSURL, private val title: String) : NSObject(), QLPreviewItemProtocol {
    override fun previewItemURL(): NSURL = url
    override fun previewItemTitle(): String = title
}

/** QuickLook's source of the one file it shows. QuickLook holds it weakly, so the app keeps it. */
private class PreviewSource(private val item: PreviewItem) : NSObject(), QLPreviewControllerDataSourceProtocol {
    override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): NSInteger = 1

    override fun previewController(controller: QLPreviewController, previewItemAtIndex: NSInteger): QLPreviewItemProtocol = item
}

/** Hears how the Files app's save sheet ended. The picker holds it weakly, so the app keeps it. */
private class ExportDelegate(private val done: (SaveResult) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        kept = null
        // Where the copy went: its name, if the person changed it in the sheet.
        val savedAs = (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.lastPathComponent
        done(SaveResult(SaveOutcome.SAVED, savedAs))
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        kept = null
        done(SaveResult(SaveOutcome.CANCELLED))
    }
}

/** The QuickLook source or Files delegate showing now. */
private var kept: NSObject? = null

private object IosFileActions : FileActions {
    override val canShare: Boolean = true

    override fun open(path: String, name: String, onFailed: () -> Unit) {
        val url = namedCopy(path, pictureName(path, name)) ?: return onFailed()
        val top = topController() ?: return onFailed()
        val source = PreviewSource(PreviewItem(url, name))
        kept = source
        val preview = QLPreviewController()
        preview.dataSource = source
        top.presentViewController(preview, animated = true, completion = null)
    }

    override fun save(path: String, name: String, picture: Boolean, done: (SaveResult) -> Unit) {
        val url = namedCopy(path, pictureName(path, name)) ?: return done(SaveResult(SaveOutcome.FAILED))
        if (picture) savePicture(url, done) else exportToFiles(url, done)
    }

    override fun share(path: String, name: String, anchor: Rect?) {
        shareItem(namedCopy(path, pictureName(path, name)) ?: return)
    }

    override fun shareLink(url: String) {
        shareItem(NSURL.URLWithString(url) ?: return)
    }

    private fun shareItem(url: NSURL) {
        val top = topController() ?: return
        val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
        sheet.popoverPresentationController?.sourceView = top.view
        top.presentViewController(sheet, animated = true, completion = null)
    }

    /** Adds the picture to Photos, asking first for leave to add (never to read) photos. */
    private fun savePicture(url: NSURL, done: (SaveResult) -> Unit) {
        fun onMain(outcome: SaveOutcome) = dispatch_async(dispatch_get_main_queue()) { done(SaveResult(outcome)) }
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
            if (status != PHAuthorizationStatusAuthorized && status != PHAuthorizationStatusLimited) {
                onMain(SaveOutcome.PHOTOS_DENIED)
                return@requestAuthorizationForAccessLevel
            }
            PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                { PHAssetChangeRequest.creationRequestForAssetFromImageAtFileURL(url) },
                completionHandler = { ok, _ -> onMain(if (ok) SaveOutcome.SAVED_TO_PHOTOS else SaveOutcome.FAILED) },
            )
        }
    }

    /** Opens the Files app's save sheet for a copy of the file. */
    private fun exportToFiles(url: NSURL, done: (SaveResult) -> Unit) {
        val top = topController() ?: return done(SaveResult(SaveOutcome.FAILED))
        val delegate = ExportDelegate(done)
        kept = delegate
        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)
        picker.delegate = delegate
        top.presentViewController(picker, animated = true, completion = null)
    }
}

@Composable
internal actual fun rememberPlatformFileActions(): FileActions = remember { IosFileActions }

/** The window that draws dark for a black screen, and how it drew before. */
private var darkWindow: Pair<UIWindow, UIUserInterfaceStyle>? = null

/** The window draws dark, so the status bar's text is white over the black, and the keyboard is dark too. */
internal actual fun whiteSystemBars(on: Boolean) {
    darkWindow?.let { (window, before) -> window.overrideUserInterfaceStyle = before }
    darkWindow = null
    if (!on) return
    val window = UIApplication.sharedApplication.keyWindow ?: return
    darkWindow = window to window.overrideUserInterfaceStyle
    window.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark
}

/** The screen's own mode, which a dark window does not change. */
internal actual fun deviceInDarkMode(): Boolean? = UIScreen.mainScreen.traitCollection.userInterfaceStyle == UIUserInterfaceStyle.UIUserInterfaceStyleDark

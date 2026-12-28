@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.attach

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import com.nadi2.client.api.UploadBody
import com.nadi2.client.api.UploadReader
import com.nadi2.client.data.thread.ATTACHMENT_IMAGE_MAX_EDGE
import com.nadi2.client.data.thread.ATTACHMENT_IMAGE_QUALITY
import com.nadi2.client.data.thread.ATTACHMENT_IMAGE_RECOMPRESS_BYTES
import com.nadi2.client.data.thread.ATTACHMENT_IMAGE_TYPES
import com.nadi2.client.data.thread.ATTACHMENT_THUMBNAIL_EDGE
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.attachmentMimeType
import com.nadi2.client.data.thread.shrinksBeforeSending
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSItemProvider
import platform.Foundation.NSNumber
import platform.Foundation.NSPropertyListSerialization
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.writeToFile
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeAudiovisualContent
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypeFileURL
import platform.UniformTypeIdentifiers.UTTypeHTML
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.UniformTypeIdentifiers.UTTypeText
import platform.UniformTypeIdentifiers.UTTypeURL
import platform.UniformTypeIdentifiers.conformsToType
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.posix.QOS_CLASS_USER_INITIATED
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

@Composable
actual fun rememberAttachmentPicker(onPicked: (List<AttachmentFile>) -> Unit): AttachmentPicker {
    val picked by rememberUpdatedState(onPicked)
    return remember { IosAttachmentPicker(deliver = { picked(it) }) }
}

/** Files and pictures dragged onto the chat from another app, on an iPad or within one app on an iPhone. */
@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.attachmentDropTarget(onHover: (Boolean) -> Unit, onDrop: (List<AttachmentFile>) -> Unit): Modifier = composed {
    val hover by rememberUpdatedState(onHover)
    val drop by rememberUpdatedState(onDrop)
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = hover(true)

            override fun onExited(event: DragAndDropEvent) = hover(false)

            override fun onEnded(event: DragAndDropEvent) = hover(false)

            override fun onDrop(event: DragAndDropEvent): Boolean {
                hover(false)
                return readFiles(filesOf(event.items.map { it.itemProvider })) { if (it.isNotEmpty()) drop(it) }
            }
        }
    }
    // Dragged text and links are left to the message box.
    dragAndDropTarget({ event -> filesOf(event.items.map { it.itemProvider }).isNotEmpty() }, target)
}

/** For the Paste key of a keyboard connected to the iPhone or iPad. */
actual suspend fun clipboardAttachments(): List<AttachmentFile>? = suspendCancellableCoroutine { waiting ->
    if (!readClipboard { waiting.resume(it) }) waiting.resume(null)
}

actual fun clipboardHoldsAttachments(): Boolean = copiedFiles().isNotEmpty()

/**
 * The field's menu offers Paste for text alone. This stands in for it while a file or a picture is
 * copied, under the same key, so the menu shows the system's own Paste.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun PasteMenuAttaches(onFiles: (List<AttachmentFile>) -> Unit, content: @Composable () -> Unit) {
    val attach by rememberUpdatedState(onFiles)
    val paste = Modifier.appendTextContextMenuComponents {
        if (copiedFiles().isEmpty()) return@appendTextContextMenuComponents
        item(TextContextMenuKeys.PasteKey, label = "") {
            readClipboard { if (it.isNotEmpty()) attach(it) }
            close()
        }
    }
    Box(paste) { content() }
}

/** One of the types an app put on the clipboard for the thing copied, and what iOS says it is. */
internal data class CopiedType(
    val id: String,
    val data: Boolean = true,
    val words: Boolean = false,
    /** Words as a web page writes them, which a text field cannot paste. */
    val html: Boolean = false,
    val picture: Boolean = false,
    val media: Boolean = false,
    val link: Boolean = false,
    val fileLink: Boolean = false,
)

private fun copiedType(id: String): CopiedType? = UTType.typeWithIdentifier(id)?.let { type ->
    val fileLink = type.conformsToType(UTTypeFileURL)
    CopiedType(
        id,
        data = type.conformsToType(UTTypeData),
        words = type.conformsToType(UTTypeText),
        html = type.conformsToType(UTTypeHTML),
        picture = type.conformsToType(UTTypeImage),
        media = type.conformsToType(UTTypeAudiovisualContent),
        link = fileLink || type.conformsToType(UTTypeURL),
        fileLink = fileLink,
    )
}

/** The type to attach one copied thing as, or null when it is text or a link. */
internal fun copiedFileType(types: List<CopiedType>, name: String?): String? {
    // Some things lead with a type that is no file, as a Live Photo does before its picture.
    val contents = types.filter { it.data && !it.link }
    // Copied words may come with a drawing of them, and are words still. A copied text file has its name, or its address.
    val file = !name.isNullOrBlank() || types.any { it.fileLink } || types.none { it.words }
    if (file) return contents.firstOrNull()?.id
    // A video or a sound is never a drawing of words. A picture that comes with HTML alone was copied from a web page.
    val fromPage = types.none { it.words && !it.html }
    return contents.firstOrNull { it.media || (it.picture && fromPage) }?.id
}

/** The clipboard's files and pictures, each with the type to read it as. Only the types are looked at, which asks nobody. */
private fun copiedFiles(): List<Pair<NSItemProvider, String>> = filesOf(UIPasteboard.generalPasteboard.itemProviders.filterIsInstance<NSItemProvider>())

private fun filesOf(providers: List<NSItemProvider>): List<Pair<NSItemProvider, String>> = providers
    .mapNotNull { provider -> copiedFileType(provider.registeredTypeIdentifiers.filterIsInstance<String>().mapNotNull(::copiedType), provider.suggestedName)?.let { provider to it } }

/** Reads the clipboard's files and pictures, as [readFiles] does. */
private fun readClipboard(receive: (List<AttachmentFile>) -> Unit): Boolean = readFiles(copiedFiles(), receive)

/**
 * Reads files and pictures that were copied or dropped, and hands them to [receive] on the main
 * thread. False, with nothing read, when there are none, as with only text or links.
 */
private fun readFiles(copied: List<Pair<NSItemProvider, String>>, receive: (List<AttachmentFile>) -> Unit): Boolean {
    if (copied.isEmpty()) return false
    val files = arrayOfNulls<AttachmentFile>(copied.size)
    var left = copied.size
    copied.forEachIndexed { index, (provider, type) ->
        // iOS lets the app read what was copied only as Paste is pressed, so the name and the file are asked for together.
        var name = provider.suggestedName?.takeIf { it.isNotBlank() }
        var copy: String? = null
        var ending: String? = null
        var waiting = 1
        fun done() {
            if (--waiting > 0) return
            // A large picture takes a moment to make smaller, so not on the main thread.
            dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED.convert(), 0u)) {
                val file = copy?.let { pastedFile(it, name, ending, type) }
                dispatch_async(dispatch_get_main_queue()) {
                    files[index] = file
                    if (--left == 0) receive(files.filterNotNull())
                }
            }
        }
        if (name == null && provider.hasItemConformingToTypeIdentifier(UTTypeFileURL.identifier)) {
            waiting++
            provider.loadDataRepresentationForTypeIdentifier(UTTypeFileURL.identifier) { data, _ ->
                val named = data?.let(::copiedFileName)
                dispatch_async(dispatch_get_main_queue()) {
                    name = named
                    done()
                }
            }
        }
        provider.loadFileRepresentationForTypeIdentifier(type) { url, _ ->
            // The file is only there until this block returns, so it is copied now.
            val kept = url?.path?.let { copyToFolder(it, "pasted") }
            val extension = url?.pathExtension
            dispatch_async(dispatch_get_main_queue()) {
                copy = kept
                ending = extension
                done()
            }
        }
    }
    return true
}

/** The file's name in the address copied with it, which comes as it is or as a property list that starts with it. */
internal fun copiedFileName(address: NSData): String? {
    val list = NSPropertyListSerialization.propertyListWithData(address, options = 0u, format = null, error = null) as? List<*>
    val url = (list?.firstOrNull() as? String)?.let { NSURL.URLWithString(it) } ?: NSURL(dataRepresentation = address, relativeToURL = null)
    return url.takeIf { it.isFileURL() }?.lastPathComponent
}

/** The app's copy of a copied file under its own name, or of a copied picture that has none as "Pasted image". */
private fun pastedFile(path: String, suggested: String?, extension: String?, type: String): AttachmentFile? {
    val ending = extension?.takeIf { it.isNotBlank() } ?: UTType.typeWithIdentifier(type)?.preferredFilenameExtension
    val picture = UTType.typeWithIdentifier(type)?.conformsToType(UTTypeImage) == true
    val base = suggested?.takeIf { it.isNotBlank() } ?: if (picture) "Pasted image" else "File"
    // A name that already ends as a file of a known kind stays: "beach.jpg" of the type whose usual ending is "jpeg".
    val name = if (attachmentMimeType(base) != null) base else nameWithExtension(base, ending?.lowercase())
    // A picture of a kind the chat does not show as one, such as HEIC or TIFF, goes as a JPEG.
    if (picture && attachmentMimeType(name) !in ATTACHMENT_IMAGE_TYPES) {
        UIImage.imageWithContentsOfFile(path)?.let { image -> photoFile(image, nameWithExtension(name.substringBeforeLast('.'), "jpg")) }?.let {
            removeFile(path)
            return it
        }
    }
    return pickedFile(path, name)
}

/** The app's copy of a file the share sheet left at [path], or null when it cannot be read. Not for the main thread: a large picture is made smaller. */
internal fun sharedAttachment(path: String, name: String): AttachmentFile? {
    val ending = name.substringAfterLast('.', "").takeIf { it.isNotBlank() }
    val type = ending?.let { UTType.typeWithFilenameExtension(it) } ?: UTTypeData
    return copyToFolder(path, name)?.let { pastedFile(it, name, ending, type.identifier) }
}

/**
 * The photo library (PHPicker, which needs no permission), the camera when the device has one,
 * and Files. Photos are sent as JPEG at most 1600 on the longest
 * edge; videos and files are copied to the app's own folder and read from disk as they upload.
 */
private class IosAttachmentPicker(private val deliver: (List<AttachmentFile>) -> Unit) : AttachmentPicker {
    override val sources: List<AttachSource> = buildList {
        add(AttachSource.PHOTOS)
        if (UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)) add(AttachSource.CAMERA)
        add(AttachSource.FILES)
    }

    /** UIKit holds delegates weakly, so the open picker's delegate is kept here. */
    private var delegate: NSObject? = null

    override fun pick(source: AttachSource, room: Int) {
        when (source) {
            AttachSource.PHOTOS -> library(room.coerceAtLeast(1))
            AttachSource.CAMERA -> camera()
            AttachSource.FILES -> files()
        }
    }

    private fun library(room: Int) {
        val configuration = PHPickerConfiguration().apply {
            setFilter(PHPickerFilter.anyFilterMatchingSubfilters(listOf(PHPickerFilter.imagesFilter, PHPickerFilter.videosFilter)))
            setSelectionLimit(room.toLong())
        }
        val picker = PHPickerViewController(configuration)
        val listener = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, null)
                val results = didFinishPicking.filterIsInstance<PHPickerResult>()
                done()
                if (results.isEmpty()) return
                val files = arrayOfNulls<AttachmentFile>(results.size)
                var left = results.size
                results.forEachIndexed { index, result ->
                    libraryItem(result) { file ->
                        dispatch_async(dispatch_get_main_queue()) {
                            files[index] = file
                            left--
                            if (left == 0) files.filterNotNull().takeIf { it.isNotEmpty() }?.let(deliver)
                        }
                    }
                }
            }
        }
        picker.delegate = listener
        show(picker, listener)
    }

    /** One picked photo or video, on a background queue: a photo as a JPEG copy, a GIF or a video copied as it is. */
    private fun libraryItem(result: PHPickerResult, receive: (AttachmentFile?) -> Unit) {
        val provider = result.itemProvider
        val base = provider.suggestedName?.takeIf { it.isNotBlank() } ?: "Photo"
        val (typeId, still) = when {
            provider.hasItemConformingToTypeIdentifier("com.compuserve.gif") -> "com.compuserve.gif" to false
            provider.hasItemConformingToTypeIdentifier("public.image") -> "public.image" to true
            provider.hasItemConformingToTypeIdentifier("public.movie") -> "public.movie" to false
            else -> return receive(null)
        }
        provider.loadFileRepresentationForTypeIdentifier(typeId) { url, _ ->
            // The file is only there until this block returns, so it is read or copied now.
            val path = url?.path
            val file = when {
                path == null -> null
                still -> UIImage.imageWithContentsOfFile(path)?.let { photoFile(it, base.substringBeforeLast('.') + ".jpg") }
                else -> copyToFolder(path, nameWithExtension(base, url.pathExtension))?.let { copy -> diskFile(copy, nameWithExtension(base, url.pathExtension), owned = true) }
            }
            receive(file)
        }
    }

    private fun camera() {
        val picker = UIImagePickerController().apply {
            sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        }
        val listener = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
                picker.dismissViewControllerAnimated(true, null)
                done()
                image?.let { photoFile(it, "Photo.jpg") }?.let { deliver(listOf(it)) }
            }

            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                picker.dismissViewControllerAnimated(true, null)
                done()
            }
        }
        picker.delegate = listener
        show(picker, listener)
    }

    private fun files() {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true).apply {
            allowsMultipleSelection = true
        }
        val listener = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                done()
                // The picker made copies for the app; they are ours to read and delete.
                val files = didPickDocumentsAtURLs.filterIsInstance<NSURL>().mapNotNull { url ->
                    val path = url.path ?: return@mapNotNull null
                    val name = url.lastPathComponent ?: "File"
                    pickedFile(path, name)
                }
                if (files.isNotEmpty()) deliver(files)
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done()
        }
        picker.delegate = listener
        show(picker, listener)
    }

    private fun show(controller: UIViewController, listener: NSObject) {
        val top = topController() ?: return
        delegate = listener
        top.presentViewController(controller, animated = true, completion = null)
    }

    private fun done() {
        delegate = null
    }
}

/** A file picked in Files: a large JPEG or PNG is made smaller into a copy; anything else is sent from the picker's copy. */
private fun pickedFile(path: String, name: String): AttachmentFile? {
    val type = attachmentMimeType(name)
    if (shrinksBeforeSending(type)) {
        val image = UIImage.imageWithContentsOfFile(path)
        if (image != null) {
            val size = fileSize(path)
            val needsResize = image.size.useContents { max(width, height) } > ATTACHMENT_IMAGE_MAX_EDGE
            if (needsResize || size >= ATTACHMENT_IMAGE_RECOMPRESS_BYTES) {
                val small = shrunk(image, ATTACHMENT_IMAGE_MAX_EDGE.toDouble())
                val data = small?.let { if (type == "image/png") UIImagePNGRepresentation(it) else UIImageJPEGRepresentation(it, ATTACHMENT_IMAGE_QUALITY.toDouble()) }
                if (data != null && (needsResize || data.length.toLong() < size)) {
                    removeFile(path)
                    return writeToFolder(data, name)?.let { diskFile(it, name, owned = true, thumbnail = thumbnail(image)) }
                }
            }
            return diskFile(path, name, owned = true, thumbnail = thumbnail(image))
        }
    }
    val thumbnail = if (type?.startsWith("image/") == true) UIImage.imageWithContentsOfFile(path)?.let(::thumbnail) else null
    return diskFile(path, name, owned = true, thumbnail = thumbnail)
}

/** A photo as a JPEG at the send size and quality, saved to the app's folder. */
private fun photoFile(image: UIImage, name: String): AttachmentFile? {
    val small = shrunk(image, ATTACHMENT_IMAGE_MAX_EDGE.toDouble()) ?: return null
    val data = UIImageJPEGRepresentation(small, ATTACHMENT_IMAGE_QUALITY.toDouble()) ?: return null
    val path = writeToFolder(data, name) ?: return null
    return diskFile(path, name, owned = true, thumbnail = thumbnail(small))
}

/** A file on disk, read as it uploads. With [owned], the file is deleted once sent or removed. */
private fun diskFile(path: String, name: String, owned: Boolean, thumbnail: ByteArray? = null): AttachmentFile =
    AttachmentFile(name, attachmentMimeType(name), PosixFileBody(path), thumbnail, discard = { if (owned) removeFile(path) })

/** Reads a file in chunks with `fread`, so even a 10 MB video never sits in memory whole. */
private class PosixFileBody(private val path: String) : UploadBody {
    override val length: Long = fileSize(path)

    override fun open(): UploadReader {
        val handle = fopen(path, "rb") ?: error("The file could not be opened.")
        return object : UploadReader {
            override fun read(buffer: ByteArray): Int {
                val n = buffer.usePinned { fread(it.addressOf(0), 1.convert(), buffer.size.convert(), handle) }.toInt()
                return if (n <= 0) -1 else n
            }

            override fun close() {
                fclose(handle)
            }
        }
    }
}

/** [image] redrawn upright (camera photos carry a rotation) and no larger than [edge] on its longest side. */
private fun shrunk(image: UIImage, edge: Double): UIImage? {
    val (width, height) = image.size.useContents { width to height }
    if (width <= 0.0 || height <= 0.0) return null
    val scale = min(1.0, edge / max(width, height))
    val format = UIGraphicsImageRendererFormat.defaultFormat().apply { setScale(1.0) }
    val renderer = UIGraphicsImageRenderer(size = CGSizeMake(width * scale, height * scale), format = format)
    return renderer.imageWithActions { image.drawInRect(CGRectMake(0.0, 0.0, width * scale, height * scale)) }
}

private fun thumbnail(image: UIImage): ByteArray? =
    shrunk(image, ATTACHMENT_THUMBNAIL_EDGE.toDouble())?.let { UIImageJPEGRepresentation(it, 0.8) }?.toByteArray()

/** The app's folder for files waiting to be sent, in its temporary folder. */
private val folder: String by lazy {
    val path = NSTemporaryDirectory().trimEnd('/') + "/nadi2-attachments"
    NSFileManager.defaultManager.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
    path
}

/** A fresh path in the app's folder that keeps [name] at its end. */
private fun freshPath(name: String): String = "$folder/${NSUUID().UUIDString}-${name.replace('/', '_').takeLast(80)}"

private fun writeToFolder(data: NSData, name: String): String? = freshPath(name).takeIf { data.writeToFile(it, atomically = true) }

private fun copyToFolder(path: String, name: String): String? {
    val to = freshPath(name)
    return to.takeIf { NSFileManager.defaultManager.copyItemAtPath(path, toPath = it, error = null) }
}

private fun removeFile(path: String) {
    NSFileManager.defaultManager.removeItemAtPath(path, error = null)
}

private fun fileSize(path: String): Long =
    (NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L

private fun nameWithExtension(base: String, extension: String?): String =
    if (extension.isNullOrBlank() || base.endsWith(".$extension", ignoreCase = true)) base else "$base.${extension.lowercase()}"

/** The controller on top, which can present another. */
private fun topController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    while (true) top = top.presentedViewController ?: return top
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

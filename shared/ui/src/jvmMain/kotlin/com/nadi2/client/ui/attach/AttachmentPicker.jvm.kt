package com.nadi2.client.ui.attach

import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.text.LocalTextContextMenu
import androidx.compose.foundation.text.TextContextMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.UploadBody
import com.nadi2.client.api.UploadReader
import com.nadi2.client.data.thread.ATTACHMENT_IMAGE_MAX_EDGE
import com.nadi2.client.data.thread.ATTACHMENT_IMAGE_QUALITY
import com.nadi2.client.data.thread.ATTACHMENT_IMAGE_RECOMPRESS_BYTES
import com.nadi2.client.data.thread.ATTACHMENT_THUMBNAIL_EDGE
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.attachmentMimeType
import com.nadi2.client.data.thread.isAnimatedPng
import com.nadi2.client.data.thread.shrinksBeforeSending
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.attach_files_title
import com.nadi2.client.ui.resources.attach_photos_title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Image
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max
import kotlin.math.roundToInt

/** The picture and video files the Photos chooser shows. */
private val PHOTO_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "heic", "heif", "mov", "mp4")

/** Pictures the server does not take that can be read here and sent as another kind. */
private val CONVERTED_EXTENSIONS = setOf("tif", "tiff", "bmp")

/** Pictures larger than this are sent as they are, never opened to be made smaller. */
private const val MAX_DECODE_BYTES = 64L * 1024 * 1024

@Composable
actual fun rememberAttachmentPicker(onPicked: (List<AttachmentFile>) -> Unit): AttachmentPicker {
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val filesTitle by rememberUpdatedState(stringResource(Res.string.attach_files_title))
    val photosTitle by rememberUpdatedState(stringResource(Res.string.attach_photos_title))
    return remember {
        object : AttachmentPicker {
            override val sources = listOf(AttachSource.FILES, AttachSource.PHOTOS)

            /** True while a chooser is open, so a second ⌘O or menu click does not open another. */
            private var choosing = false

            /**
             * The chooser is modal and runs its own event loop on the AWT thread. Opening it from inside a
             * Compose coroutine or key handler lets that loop re-enter Compose, so it is opened from a plain
             * AWT event instead, and the files are prepared off the UI thread afterwards.
             */
            private fun choose(title: String, directory: File?, extensions: Set<String>?) {
                if (choosing) return
                choosing = true
                EventQueue.invokeLater {
                    val files = try {
                        chooseFiles(title, directory, extensions)
                    } finally {
                        choosing = false
                    }
                    if (files.isNotEmpty()) {
                        scope.launch { picked(withContext(Dispatchers.IO) { Transfer.Files(files).attachments() }) }
                    }
                }
            }

            override fun pick(source: AttachSource, room: Int) {
                when (source) {
                    AttachSource.FILES -> choose(filesTitle, null, null)
                    AttachSource.PHOTOS -> choose(photosTitle, picturesFolder(), PHOTO_EXTENSIONS)
                    AttachSource.CAMERA -> Unit
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.attachmentDropTarget(onHover: (Boolean) -> Unit, onDrop: (List<AttachmentFile>) -> Unit): Modifier = composed {
    val hover by rememberUpdatedState(onHover)
    val drop by rememberUpdatedState(onDrop)
    val scope = rememberCoroutineScope()
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = hover(true)

            override fun onExited(event: DragAndDropEvent) = hover(false)

            override fun onEnded(event: DragAndDropEvent) = hover(false)

            override fun onDrop(event: DragAndDropEvent): Boolean {
                hover(false)
                // AWT lets the dropped data be read only while the drop is being handled, so read it now
                // and leave the slow part (shrinking pictures, thumbnails) to a background thread.
                val transfer = readTransfer(event.awtTransferable, preferText = false) ?: return false
                scope.launch {
                    withContext(Dispatchers.IO) { transfer.attachments() }.takeIf { it.isNotEmpty() }?.let(drop)
                }
                return true
            }
        }
    }
    dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            val flavors = event.awtTransferable.transferDataFlavors
            flavors.any { it == DataFlavor.javaFileListFlavor || it == DataFlavor.imageFlavor }
        },
        target = target,
    )
}

actual suspend fun clipboardAttachments(): List<AttachmentFile>? = withContext(Dispatchers.IO) {
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull()
        ?.let(::pastedAttachments)
}

actual fun clipboardHoldsAttachments(): Boolean = runCatching {
    pasteAttaches(Toolkit.getDefaultToolkit().systemClipboard.availableDataFlavors.asList())
}.getOrDefault(false)

/** Whether a copy of these kinds attaches: files do, and a picture that did not come with words. */
internal fun pasteAttaches(flavors: List<DataFlavor>): Boolean =
    DataFlavor.javaFileListFlavor in flavors || (DataFlavor.imageFlavor in flavors && DataFlavor.stringFlavor !in flavors)

/** The files or the picture of a copy, or null when it is words. */
internal fun pastedAttachments(copied: Transferable): List<AttachmentFile>? = readTransfer(copied, preferText = true)?.attachments()

/** The field's own menu pastes text alone; here its Paste attaches when files or a picture are copied. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun PasteMenuAttaches(onFiles: (List<AttachmentFile>) -> Unit, content: @Composable () -> Unit) {
    val attach by rememberUpdatedState(onFiles)
    val scope = rememberCoroutineScope()
    val usual = LocalTextContextMenu.current
    val menu = remember(usual) {
        object : TextContextMenu {
            @Composable
            override fun Area(textManager: TextContextMenu.TextManager, state: ContextMenuState, content: @Composable () -> Unit) {
                val manager = remember(textManager) {
                    object : TextContextMenu.TextManager by textManager {
                        override val paste: TextContextMenu.Action?
                            get() = if (clipboardHoldsAttachments()) {
                                TextContextMenu.Action(enabled = true) { scope.launch { clipboardAttachments()?.takeIf { it.isNotEmpty() }?.let { attach(it) } } }
                            } else {
                                textManager.paste
                            }
                    }
                }
                usual.Area(manager, state, content)
            }
        }
    }
    CompositionLocalProvider(LocalTextContextMenu provides menu, content = content)
}

/**
 * The files of a drop or the clipboard, or a copied picture. With [preferText], a copy that also
 * holds text (as rich text from a page or a document does) counts as text, not a picture.
 */
private sealed interface Transfer {
    fun attachments(): List<AttachmentFile>

    class Files(private val files: List<File>) : Transfer {
        override fun attachments() = files.mapNotNull { runCatching { attachmentFromFile(it) }.getOrNull() }
    }

    class Picture(private val image: Image) : Transfer {
        override fun attachments() = listOfNotNull(runCatching { attachmentFromImage(image) }.getOrNull())
    }
}

private fun readTransfer(transferable: Transferable, preferText: Boolean): Transfer? = runCatching {
    if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
        @Suppress("UNCHECKED_CAST")
        val files = (transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>).filter { it.isFile }
        if (files.isNotEmpty()) return@runCatching Transfer.Files(files)
    }
    if (preferText && transferable.isDataFlavorSupported(DataFlavor.stringFlavor)) return@runCatching null
    if (transferable.isDataFlavorSupported(DataFlavor.imageFlavor)) {
        return@runCatching Transfer.Picture(transferable.getTransferData(DataFlavor.imageFlavor) as Image)
    }
    null
}.getOrNull()

private fun chooseFiles(title: String, directory: File?, extensions: Set<String>?): List<File> {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
        isMultipleMode = true
        directory?.let { setDirectory(it.path) }
        if (extensions != null) setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in extensions }
        isVisible = true
    }
    return dialog.files.orEmpty().filter { it.isFile }
}

private fun picturesFolder(): File? = File(System.getProperty("user.home"), "Pictures").takeIf { it.isDirectory }

/** A file read from disk as it uploads. */
private class FileBody(private val file: File) : UploadBody {
    override val length: Long = file.length()

    override fun open(): UploadReader {
        val stream = FileInputStream(file)
        return object : UploadReader {
            override fun read(buffer: ByteArray): Int = stream.read(buffer)

            override fun close() = stream.close()
        }
    }
}

/** Where pictures made smaller wait until they are sent. */
private val attachmentFolder: File by lazy {
    File(System.getProperty("java.io.tmpdir"), "nadi2-attachments").apply { mkdirs() }
}

/**
 * [file] ready to send: a large JPEG or still PNG is made smaller first (1600 on the longest edge,
 * 0.7 quality) into a copy that is deleted once it is sent. A TIFF or BMP, which the server does
 * not take, goes as a PNG or JPEG. Anything else is read as it is.
 */
internal fun attachmentFromFile(file: File): AttachmentFile {
    val type = attachmentMimeType(file.name)
    if (type == null && file.extension.lowercase() in CONVERTED_EXTENSIONS && file.length() in 1..MAX_DECODE_BYTES) {
        runCatching { ImageIO.read(file) }.getOrNull()?.let { attachmentFromImage(it, file.nameWithoutExtension) }?.let { return it }
    }
    val image = if (file.length() in 1..MAX_DECODE_BYTES && type?.startsWith("image/") == true) runCatching { ImageIO.read(file) }.getOrNull() else null
    val thumbnail = image?.let(::thumbnailBytes)
    if (image != null && shrinksBeforeSending(type) && !(type == "image/png" && pngIsAnimated(file))) {
        val needsResize = max(image.width, image.height) > ATTACHMENT_IMAGE_MAX_EDGE
        if (needsResize || file.length() >= ATTACHMENT_IMAGE_RECOMPRESS_BYTES) {
            val smaller = encode(scaled(image, ATTACHMENT_IMAGE_MAX_EDGE), type!!)
            if (smaller != null && (needsResize || smaller.size < file.length())) {
                val copy = File.createTempFile("send-", "-" + file.name.takeLast(80), attachmentFolder)
                copy.writeBytes(smaller)
                copy.deleteOnExit()
                return AttachmentFile(file.name, type, FileBody(copy), thumbnail, discard = { copy.delete() })
            }
        }
    }
    return AttachmentFile(file.name, type, FileBody(file), thumbnail)
}

/** A copied picture as a PNG (or a JPEG when the PNG would be large), at most 1600 on its longest edge. */
private fun attachmentFromImage(image: Image, name: String = "Pasted image"): AttachmentFile? {
    val buffered = toBuffered(image) ?: return null
    val small = scaled(buffered, ATTACHMENT_IMAGE_MAX_EDGE)
    val png = encode(small, "image/png") ?: return null
    val (bytes, type, extension) = if (png.size >= ATTACHMENT_IMAGE_RECOMPRESS_BYTES) {
        encode(small, "image/jpeg")?.let { Triple(it, "image/jpeg", "jpg") } ?: Triple(png, "image/png", "png")
    } else {
        Triple(png, "image/png", "png")
    }
    return AttachmentFile("$name.$extension", type, BytesUploadBody(bytes), thumbnailBytes(small))
}

private fun pngIsAnimated(file: File): Boolean = runCatching {
    FileInputStream(file).use { isAnimatedPng(it.readNBytes(64 * 1024)) }
}.getOrDefault(false)

private fun toBuffered(image: Image): BufferedImage? {
    if (image is BufferedImage) return image
    val width = image.getWidth(null)
    val height = image.getHeight(null)
    if (width <= 0 || height <= 0) return null
    return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { copy ->
        copy.createGraphics().apply {
            drawImage(image, 0, 0, null)
            dispose()
        }
    }
}

/** [image] no larger than [edge] on its longest side. */
private fun scaled(image: BufferedImage, edge: Int): BufferedImage {
    val longest = max(image.width, image.height)
    if (longest <= edge) return image
    val scale = edge.toDouble() / longest
    val width = (image.width * scale).roundToInt().coerceAtLeast(1)
    val height = (image.height * scale).roundToInt().coerceAtLeast(1)
    val out = BufferedImage(width, height, if (image.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
    out.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        drawImage(image, 0, 0, width, height, null)
        dispose()
    }
    return out
}

/** [image] as a JPEG at the send quality, or a PNG. Null when it cannot be written. */
private fun encode(image: BufferedImage, type: String): ByteArray? = runCatching {
    val out = ByteArrayOutputStream()
    if (type == "image/jpeg") {
        // JPEG has no transparency: draw onto white first.
        val rgb = if (image.type == BufferedImage.TYPE_INT_RGB) image else BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB).also { copy ->
            copy.createGraphics().apply {
                color = java.awt.Color.WHITE
                fillRect(0, 0, image.width, image.height)
                drawImage(image, 0, 0, null)
                dispose()
            }
        }
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val params = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = ATTACHMENT_IMAGE_QUALITY
            }
            writer.write(null, IIOImage(rgb, null, null), params)
            writer.dispose()
        }
    } else if (!ImageIO.write(image, "png", out)) {
        return null
    }
    out.toByteArray()
}.getOrNull()

/** A small PNG of [image] for the composer chip. */
private fun thumbnailBytes(image: BufferedImage): ByteArray? = encode(scaled(image, ATTACHMENT_THUMBNAIL_EDGE), "image/png")

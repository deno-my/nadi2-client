package com.nadi2.client.ui.photo

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/** The picture files the chooser shows and a drop accepts. */
private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

/** The largest file read as a picture; bigger ones are not photos anyone means to use as an avatar. */
private const val MAX_FILE_BYTES = 40L * 1024 * 1024

@Composable
actual fun rememberPhotoPicker(title: String, onPicked: (ByteArray) -> Unit, onNothing: () -> Unit): PhotoPicker {
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val nothing by rememberUpdatedState(onNothing)
    val dialogTitle by rememberUpdatedState(title)
    return remember {
        object : PhotoPicker {
            override val sources = listOf(PhotoSource.FILE, PhotoSource.PASTE)

            override fun pick(source: PhotoSource) {
                scope.launch {
                    when (source) {
                        // The chooser is modal and runs on the UI thread, as AWT requires.
                        PhotoSource.FILE -> chooseImageFile(dialogTitle)?.let { file ->
                            withContext(Dispatchers.IO) { readImageFile(file) }?.let(picked)
                        }
                        PhotoSource.PASTE -> {
                            val bytes = withContext(Dispatchers.IO) {
                                runCatching { Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull()?.let(::imageBytes)
                            }
                            if (bytes != null) picked(bytes) else nothing()
                        }
                        PhotoSource.LIBRARY, PhotoSource.CAMERA -> Unit
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.photoDropTarget(onDrop: (ByteArray) -> Unit): Modifier = composed {
    val drop by rememberUpdatedState(onDrop)
    val scope = rememberCoroutineScope()
    val target = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val transferable = event.awtTransferable
                scope.launch {
                    withContext(Dispatchers.IO) { imageBytes(transferable) }?.let(drop)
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

private fun chooseImageFile(title: String): File? {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
        setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS }
        isMultipleMode = false
        isVisible = true
    }
    val name = dialog.file ?: return null
    return File(dialog.directory, name)
}

private fun readImageFile(file: File): ByteArray? =
    file.takeIf { it.isFile && it.length() in 1..MAX_FILE_BYTES }?.let { runCatching { it.readBytes() }.getOrNull() }

/** A picture from a clipboard or a drop: the first picture file, or a copied image as PNG. */
private fun imageBytes(transferable: Transferable): ByteArray? = runCatching {
    if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
        @Suppress("UNCHECKED_CAST")
        val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
        files.firstOrNull { it.extension.lowercase() in IMAGE_EXTENSIONS }?.let(::readImageFile)?.let { return@runCatching it }
    }
    if (transferable.isDataFlavorSupported(DataFlavor.imageFlavor)) {
        val image = transferable.getTransferData(DataFlavor.imageFlavor) as Image
        return@runCatching pngBytes(image)
    }
    null
}.getOrNull()

private fun pngBytes(image: Image): ByteArray? {
    val width = image.getWidth(null)
    val height = image.getHeight(null)
    if (width <= 0 || height <= 0) return null
    val buffered = image as? BufferedImage ?: BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { copy ->
        copy.createGraphics().apply {
            drawImage(image, 0, 0, null)
            dispose()
        }
    }
    val out = ByteArrayOutputStream()
    return if (ImageIO.write(buffered, "png", out)) out.toByteArray() else null
}

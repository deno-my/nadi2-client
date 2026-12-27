package com.nadi2.client.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage

@Composable
internal actual fun rememberPlatformPictureClipboard(): PictureClipboard? {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        object : PictureClipboard {
            override fun copy(read: suspend () -> CopiedPicture?, done: (Boolean) -> Unit) {
                scope.launch {
                    done(
                        withContext(Dispatchers.IO) {
                            attempt {
                                val picture = read()
                                if (picture == null) false
                                else if (MacPasteboard.available) MacPasteboard.copy(picture)
                                else copyWithAwt(picture, Toolkit.getDefaultToolkit().systemClipboard)
                            } ?: false
                        },
                    )
                }
            }
        }
    }
}

/** What [block] answers, or null when it cannot, such as for a picture too large for the memory. */
private inline fun <T> attempt(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
} catch (e: OutOfMemoryError) {
    null
}

/** [bytes] as PNG, which keeps what is see-through; the same bytes when they are one. Null when they are no picture Skia reads. */
internal fun pngOf(bytes: ByteArray): ByteArray? =
    if (typeOfBytes(bytes) == "image/png") bytes else attempt { SkiaImage.makeFromEncoded(bytes).use { image -> image.encodeToData(EncodedImageFormat.PNG)?.use { it.bytes } } }

/** Copies through Java, which on Windows and Linux offers other apps PNG and the system's own kinds. An animation is copied as its first picture. */
internal suspend fun copyWithAwt(picture: CopiedPicture, clipboard: Clipboard): Boolean {
    val image = pngOf(picture.bytes)?.let { ImageIO.read(ByteArrayInputStream(it)) } ?: return false
    repeat(COPY_TRIES) { again ->
        if (again > 0) delay(COPY_AGAIN_MS)
        try {
            clipboard.setContents(PictureTransfer(image), null)
            return true
        } catch (e: IllegalStateException) {
            // Another app on Windows has the clipboard open just now.
        }
    }
    return false
}

private const val COPY_TRIES = 5
private const val COPY_AGAIN_MS = 80L

private class PictureTransfer(private val image: BufferedImage) : Transferable {
    override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)

    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.imageFlavor

    override fun getTransferData(flavor: DataFlavor): Image = if (isDataFlavorSupported(flavor)) image else throw UnsupportedFlavorException(flavor)
}

package com.nadi2.client.ui.attach

import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.isAnimatedPng
import java.awt.Color
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AttachmentFilesJvmTest {
    private val folder = Files.createTempDirectory("attach-test").toFile()

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun picture(width: Int, height: Int, format: String, name: String): File {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            // Noise, so the file is not trivially small.
            val random = java.util.Random(1)
            for (y in 0 until height step 8) for (x in 0 until width step 8) {
                color = Color(random.nextInt(0xffffff))
                fillRect(x, y, 8, 8)
            }
            dispose()
        }
        return File(folder, name).also { ImageIO.write(image, format, it) }
    }

    private fun AttachmentFile.bytes(): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        body.open().use { reader ->
            while (true) {
                val n = reader.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
        }
        return out.toByteArray()
    }

    @Test
    fun aLargePhotoIsSentAt1600OnItsLongestEdge() {
        val original = picture(3200, 2000, "jpg", "beach.jpg")
        val file = attachmentFromFile(original)

        assertEquals("beach.jpg", file.name)
        assertEquals("image/jpeg", file.mimeType)
        val sent = ImageIO.read(ByteArrayInputStream(file.bytes()))
        assertEquals(1600, sent.width)
        assertEquals(1000, sent.height)
        assertTrue(file.size < original.length())
        assertNotNull(file.thumbnail)
        // The smaller copy is the app's own and goes once it is no longer needed; the original stays.
        file.discard()
        assertTrue(original.exists())
    }

    @Test
    fun aSmallPictureAndOtherFilesAreSentAsTheyAre() {
        val small = picture(400, 300, "png", "chart.png")
        val pdf = File(folder, "itinerary.pdf").apply { writeBytes("%PDF-1.4 test".toByteArray()) }

        val picture = attachmentFromFile(small)
        assertEquals("image/png", picture.mimeType)
        assertContentEquals(small.readBytes(), picture.bytes())
        assertNotNull(picture.thumbnail)

        val document = attachmentFromFile(pdf)
        assertEquals("application/pdf", document.mimeType)
        assertEquals(pdf.length(), document.size)
        assertContentEquals(pdf.readBytes(), document.bytes())
        assertEquals(null, document.thumbnail)
    }

    /** A copy as the clipboard holds one: what each of its kinds gives. */
    private fun copy(vararg kinds: Pair<DataFlavor, Any>) = object : Transferable {
        override fun getTransferDataFlavors() = kinds.map { it.first }.toTypedArray()
        override fun isDataFlavorSupported(flavor: DataFlavor) = kinds.any { it.first == flavor }
        override fun getTransferData(flavor: DataFlavor) = kinds.first { it.first == flavor }.second
    }

    private fun attached(copied: Transferable): List<Pair<String, String?>>? {
        val files = pastedAttachments(copied)
        assertEquals(files != null, pasteAttaches(copied.transferDataFlavors.asList()), "the key and the read agree")
        return files?.map { it.name to it.mimeType }
    }

    @Test
    fun pasteAttachesEveryCopiedFile() {
        val files = listOf(picture(40, 30, "png", "chart.png")) +
            listOf("Jetty walk.mov", "clip.mp4", "plan.pdf", "photos.zip", "notes.txt").map { File(folder, it).apply { writeText("test") } }
        val expected = listOf(
            "chart.png" to "image/png", "Jetty walk.mov" to "video/quicktime", "clip.mp4" to "video/mp4",
            "plan.pdf" to "application/pdf", "photos.zip" to "application/zip", "notes.txt" to "text/plain",
        )
        assertEquals(expected, attached(copy(DataFlavor.javaFileListFlavor to files)))
        // Finder also gives the names as text and the icon as a picture.
        val icon = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        assertEquals(
            expected.take(1),
            attached(copy(DataFlavor.stringFlavor to "chart.png", DataFlavor.imageFlavor to icon, DataFlavor.javaFileListFlavor to files.take(1))),
        )
    }

    @Test
    fun pasteAttachesACopiedPictureButNotWords() {
        val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        assertEquals(listOf("Pasted image.png" to "image/png"), attached(copy(DataFlavor.imageFlavor to image)))
        assertNull(attached(copy(DataFlavor.stringFlavor to "Book the ferry")))
        // Words copied from a document come with a drawing of them.
        assertNull(attached(copy(DataFlavor.stringFlavor to "Book the ferry", DataFlavor.imageFlavor to image)))
    }

    @Test
    fun aTiffOrBmpGoesAsAPng() {
        for (format in listOf("tiff", "bmp")) {
            val file = attachmentFromFile(picture(40, 30, format, "scan.$format"))
            assertEquals("scan.png" to "image/png", file.name to file.mimeType)
            assertEquals(40, ImageIO.read(ByteArrayInputStream(file.bytes())).width)
        }
    }

    @Test
    fun animatedPngsAreToldApart() {
        val still = picture(20, 20, "png", "still.png").readBytes()
        assertFalse(isAnimatedPng(still))
        // A minimal header: the PNG signature, then an acTL chunk before any image data.
        val signature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
        val acTL = byteArrayOf(0, 0, 0, 8) + "acTL".toByteArray() + ByteArray(8) + ByteArray(4)
        assertTrue(isAnimatedPng(signature + acTL))
    }
}

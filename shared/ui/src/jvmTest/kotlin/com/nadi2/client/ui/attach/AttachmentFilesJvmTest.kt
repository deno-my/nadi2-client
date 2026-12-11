package com.nadi2.client.ui.attach

import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.isAnimatedPng
import java.awt.Color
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

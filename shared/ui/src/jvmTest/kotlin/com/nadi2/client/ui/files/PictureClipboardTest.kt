package com.nadi2.client.ui.files

import java.awt.Image
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.ClipboardOwner
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeTrue

/** Copying a picture to clipboards of the tests' own, never the computer's. */
class PictureClipboardTest {
    private fun picture(format: String, type: Int = BufferedImage.TYPE_INT_RGB) = CopiedPicture(
        "map.$format",
        ByteArrayOutputStream().also { ImageIO.write(BufferedImage(30, 20, type).apply { setRGB(3, 4, 0xFF00FF00.toInt()) }, format, it) }.toByteArray(),
    )

    private val words = CopiedPicture("map.png", "no picture".encodeToByteArray())

    @Test
    fun aMacGetsTheFileItselfAndAPng() {
        assumeTrue(MacPasteboard.available)
        for ((format, type) in listOf("gif" to "com.compuserve.gif", "jpg" to "public.jpeg", "png" to "public.png")) {
            val board = "nadi2-test-${UUID.randomUUID()}"
            val picture = picture(format)
            assertTrue(MacPasteboard.write(MacPasteboard.kindsOf(picture), board), format)
            assertContentEquals(picture.bytes, MacPasteboard.read(type, board), format)
            val png = ImageIO.read(MacPasteboard.read(MacPasteboard.PNG, board)!!.inputStream())
            assertEquals(30 to 20, png.width to png.height)
        }
    }

    @Test
    fun aCopyTakesThePlaceOfTheOneBefore() {
        assumeTrue(MacPasteboard.available)
        val board = "nadi2-test-${UUID.randomUUID()}"
        MacPasteboard.write(MacPasteboard.kindsOf(picture("gif")), board)
        MacPasteboard.write(MacPasteboard.kindsOf(picture("png")), board)
        assertEquals(null, MacPasteboard.read("com.compuserve.gif", board))
    }

    @Test
    fun whatIsNoPictureIsNotCopied() = runTest {
        assertTrue(MacPasteboard.kindsOf(words).isEmpty())
        val clipboard = Clipboard("test")
        assertFalse(copyWithAwt(words, clipboard))
        assertEquals(null, clipboard.getContents(null))
    }

    @Test
    fun windowsAndLinuxGetAPictureThatKeepsWhatIsSeeThrough() = runTest {
        val clipboard = Clipboard("test")
        assertTrue(copyWithAwt(picture("png", BufferedImage.TYPE_INT_ARGB), clipboard))
        val copied = clipboard.getData(DataFlavor.imageFlavor) as Image
        copied as BufferedImage
        assertEquals(30 to 20, copied.width to copied.height)
        assertEquals(0, copied.getRGB(0, 0) ushr 24)
        assertEquals(0xFF00FF00.toInt(), copied.getRGB(3, 4))
    }

    /** Another app on Windows can have it open for a moment. */
    private class BusyClipboard(private var refusals: Int) : Clipboard("busy") {
        override fun setContents(contents: Transferable?, owner: ClipboardOwner?) {
            if (refusals-- > 0) throw IllegalStateException("cannot open system clipboard")
            super.setContents(contents, owner)
        }
    }

    @Test
    fun aBusyClipboardIsTriedAgainAndThenGivenUp() = runTest {
        assertTrue(copyWithAwt(picture("png"), BusyClipboard(2)))
        assertFalse(copyWithAwt(picture("png"), BusyClipboard(100)))
    }

    @Test
    fun theBytesSayWhatKindOfPictureItIs() {
        assertEquals("image/gif", picture("gif").type)
        assertEquals("image/webp", CopiedPicture("x", "RIFF0000WEBPVP8 ".encodeToByteArray()).type)
        assertEquals(null, words.type)
    }
}

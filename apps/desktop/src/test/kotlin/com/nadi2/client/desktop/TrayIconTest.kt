package com.nadi2.client.desktop

import androidx.compose.ui.graphics.Color
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.contrastRatio
import java.awt.image.BufferedImage
import java.awt.image.MultiResolutionImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The icon in the menu bar or the tray: the logo's line in a hairline square, on nothing. */
class TrayIconTest {
    private fun BufferedImage.alpha(x: Int, y: Int) = getRGB(x, y) ushr 24

    /** The pixels that are not clear, as x to y. */
    private fun BufferedImage.drawn() = (0 until height).flatMap { y -> (0 until width).filter { alpha(it, y) > 0 }.map { it to y } }

    @Test
    fun theLineStandsClearOfAWholeOutline() {
        // Half a point: one pixel on a Retina screen, and one at half strength on another.
        for ((size, strength) in listOf(18 to 128, 36 to 255)) {
            val icon = drawIcon(size)
            val middle = size / 2
            // The square is one pixel wide and as strong on every side, so none of it is cut off.
            for ((x, y) in listOf(middle to 0, middle to size - 1, 0 to middle, size - 1 to middle)) assertEquals(strength, icon.alpha(x, y), "$size: the outline at $x, $y")
            for ((x, y) in listOf(middle to 1, middle to size - 2, 1 to size * 7 / 18, size - 2 to size * 7 / 18)) assertEquals(0, icon.alpha(x, y), "$size: inside the outline at $x, $y")
            // Clear outside the corners.
            for ((x, y) in listOf(0 to 0, size - 1 to 0, 0 to size - 1, size - 1 to size - 1)) assertEquals(0, icon.alpha(x, y), "$size: the corner $x, $y")
            assertTrue(icon.drawn().all { (x, y) -> icon.getRGB(x, y) and 0xFFFFFF == 0 }, "$size: a template is black")
        }
        // On a Retina screen a whole pixel at least is clear between the outline and the line.
        val icon = drawIcon(36)
        for (y in 12..24) for (x in listOf(1, 34)) assertEquals(0, icon.alpha(x, y), "$x, $y")
    }

    @Test
    fun withoutTheOutlineTheLineIsWholeAndLarger() {
        for (size in listOf(18, 36)) {
            val drawn = drawIcon(size, outline = false).drawn()
            val wide = drawn.maxOf { it.first } - drawn.minOf { it.first } + 1
            val high = drawn.maxOf { it.second } - drawn.minOf { it.second } + 1
            assertTrue(wide >= size - 1, "$size: $wide wide")
            // As the logo's own, 160 by 86: neither squashed nor stretched, give or take a pixel's edge.
            assertEquals(wide * 86 / 160.0, high.toDouble(), 2.0, "$size: $wide by $high")
            assertTrue(drawn.minOf { it.second } > 0 && drawn.maxOf { it.second } < size - 1)
        }
    }

    @Test
    fun aMacHasOneForEachScaleOfScreen() {
        assertEquals(listOf(18, 36), menuBarIcon().map { ImageIO.read(it.inputStream()).width })
        assertEquals(listOf(18, 36), (trayImage(mac = true) as MultiResolutionImage).resolutionVariants.map { it.getWidth(null) })
    }

    @Test
    fun theTrayIconShowsOnALightAndADarkTaskbar() {
        for (taskbar in listOf(0xFFF3F3F3, 0xFF202020)) assertTrue(contrastRatio(Nadi2Brand.accent, Color(taskbar)) >= 3, "on $taskbar")
        for (icon in (trayImage(mac = false) as MultiResolutionImage).resolutionVariants) {
            icon as BufferedImage
            assertTrue(icon.drawn().any { (x, y) -> icon.getRGB(x, y) == 0xFF6366F1.toInt() }, "${icon.width}")
            assertTrue(icon.alpha(icon.width / 2, 0) > 100, "${icon.width}: the outline")
        }
    }

    /** Set `NADI2_ICON_OUT` to a folder to look at the icons. */
    @Test
    fun writesTheIconsWhenAsked() {
        val out = System.getenv("NADI2_ICON_OUT")?.let(::File) ?: return
        for (size in listOf(18, 36, 360)) for (outline in listOf(true, false)) ImageIO.write(drawIcon(size, outline = outline), "png", File(out, "${if (outline) "a" else "b"}$size.png"))
        for (size in listOf(16, 24, 32)) for (outline in listOf(true, false)) ImageIO.write(drawIcon(size, TRAY_COLOR, outline), "png", File(out, "tray-${if (outline) "a" else "b"}$size.png"))
    }
}

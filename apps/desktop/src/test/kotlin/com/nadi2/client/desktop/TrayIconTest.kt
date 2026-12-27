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

/** The icon in the menu bar or the tray: the logo's line, on nothing. */
class TrayIconTest {
    private fun BufferedImage.alpha(x: Int, y: Int) = getRGB(x, y) ushr 24

    /** The pixels that are not clear, as x to y. */
    private fun BufferedImage.drawn() = (0 until height).flatMap { y -> (0 until width).filter { alpha(it, y) > 0 }.map { it to y } }

    @Test
    fun theLineIsWholeAndAsWideAsTheIcon() {
        for (size in listOf(18, 36)) {
            val icon = drawIcon(size)
            val drawn = icon.drawn()
            val wide = drawn.maxOf { it.first } - drawn.minOf { it.first } + 1
            val high = drawn.maxOf { it.second } - drawn.minOf { it.second } + 1
            assertTrue(wide >= size - 1, "$size: $wide wide")
            // As the logo's own, 160 by 86: neither squashed nor stretched, give or take a pixel's edge.
            assertEquals(wide * 86 / 160.0, high.toDouble(), 2.0, "$size: $wide by $high")
            assertTrue(drawn.minOf { it.second } > 0 && drawn.maxOf { it.second } < size - 1, "$size: cut off")
            assertTrue(drawn.all { (x, y) -> icon.getRGB(x, y) and 0xFFFFFF == 0 }, "$size: a template is black")
            // The foot of the line is solid, and what is over and under the line is clear.
            assertEquals(255, icon.alpha(size * 2 / 18, size * 23 / 36), "$size: the line")
            for (y in listOf(size / 9, size * 8 / 9)) assertEquals(0, icon.alpha(size / 2, y), "$size: the background at $y")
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
        }
    }

    /** Set `NADI2_ICON_OUT` to a folder to look at the icons. */
    @Test
    fun writesTheIconsWhenAsked() {
        val out = System.getenv("NADI2_ICON_OUT")?.let(::File) ?: return
        for (size in listOf(18, 36, 360)) ImageIO.write(drawIcon(size), "png", File(out, "$size.png"))
        for (size in listOf(16, 24, 32)) ImageIO.write(drawIcon(size, TRAY_COLOR), "png", File(out, "tray-$size.png"))
    }
}

package com.nadi2.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.nadi2.client.ui.bots.BotColor
import com.nadi2.client.ui.bots.BotDrawing
import com.nadi2.client.ui.bots.BotFrame
import com.nadi2.client.ui.bots.BotPainter
import com.nadi2.client.ui.bots.BotPuppet
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.bots.drawStillBot
import com.nadi2.client.ui.bots.moldOf
import com.nadi2.client.ui.bots.tonesOf
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.tokenColor
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/** The palest and the darkest bot keep an edge that can be seen, on every page the app puts them on, still and moving. */
@OptIn(ExperimentalTestApi::class)
class BotOnPageTest {
    private val light = listOf(LightColors, DesktopLightColors)
    private val lightPages = light.flatMap { listOf(it.background, it.sidebar) }.toSet()
    private val lightSelected = light.map { it.sidebarAccent.compositeOver(it.sidebar) }.toSet()
    private val darkPages = DarkColors.run { setOf(rail, background, sidebar, card) }
    private val darkSelected = DarkColors.run { setOf(sidebarAccent.compositeOver(sidebar)) }

    /** With no limit to how pale its lit edge gets, the palest tenth is under 6.1. */
    @Test
    fun milkStandsOutOnALightPage() {
        standsOut(BotColor.MILK, lightPages, onDark = false, nearest = 6.5f, middle = 8f)
        standsOut(BotColor.MILK, lightSelected, onDark = false, nearest = 4.5f, middle = 6f)
    }

    @Test
    fun milkStandsOutOnADarkPage() = standsOut(BotColor.MILK, darkPages + darkSelected, onDark = true, nearest = 50f, middle = 60f)

    @Test
    fun inkStandsOutOnALightPage() = standsOut(BotColor.INK, lightPages + lightSelected, onDark = false, nearest = 35f, middle = 60f)

    /** With the shade it has on a light page, the middle is under 10.6 on a card and 8.5 on a selected row. */
    @Test
    fun inkStandsOutOnADarkPage() {
        standsOut(BotColor.INK, darkPages, onDark = true, nearest = 9f, middle = 16f)
        standsOut(BotColor.INK, darkSelected, onDark = true, nearest = 6.5f, middle = 13f)
    }

    /** [nearest] is for the tenth of the edge that is most like the page, and [middle] for half of it. */
    private fun standsOut(color: BotColor, pages: Set<Color>, onDark: Boolean, nearest: Float, middle: Float) = runComposeUiTest {
        for (shape in listOf(BotShape.CAT, BotShape.CLOUD, BotShape.CIRCLE)) {
            val drawing = BotDrawing(botTraits("bot-1"), shape, tokenColor(color.hex), onDark)
            for (moving in listOf(false, true)) {
                val edge = edgeOf(if (moving) moving(drawing) else drawStillBot(drawing, BotState.REST, SIDE, small = true).image)
                for (page in pages) {
                    val apart = edge.map { difference(it, page) }.sorted()
                    val what = "$color $shape, ${if (moving) "moving" else "still"}, on $page"
                    assertTrue(apart[apart.size / 10] >= nearest, "$what: a tenth of its edge is within ${apart[apart.size / 10]}")
                    assertTrue(apart[apart.size / 2] >= middle, "$what: half of its edge is within ${apart[apart.size / 2]}")
                }
            }
        }
    }

    private fun moving(drawing: BotDrawing): ImageBitmap {
        val picture = ImageBitmap(SIDE.toInt(), SIDE.toInt())
        val frame = BotFrame()
        BotPuppet.drawStill(frame, drawing.traits, moldOf(drawing.shape), BotState.REST, small = true)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), Size(SIDE, SIDE)) {
            with(BotPainter(tonesOf(drawing.color, drawing.onDark), small = true)) { paint(frame, SIDE) }
        }
        return picture
    }

    /** The colours just inside the outline of a bot with nothing around it. */
    private fun edgeOf(picture: ImageBitmap): List<Color> {
        val pixels = picture.toPixelMap()
        fun PixelMap.clear(x: Int, y: Int) = x !in 0 until width || y !in 0 until height || this[x, y].alpha < 0.05f
        return buildList {
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) if (pixels[x, y].alpha > 0.99f) {
                val nearEdge = (1..EDGE).any { away -> pixels.clear(x + away, y) || pixels.clear(x - away, y) || pixels.clear(x, y + away) || pixels.clear(x, y - away) }
                if (nearEdge) add(pixels[x, y])
            }
        }
    }

    /** How different two colours look: 1 is the least that a trained eye sees when they touch. */
    private fun difference(one: Color, other: Color): Float {
        val a = one.convert(ColorSpaces.CieLab)
        val b = other.convert(ColorSpaces.CieLab)
        return sqrt((a.red - b.red).pow(2) + (a.green - b.green).pow(2) + (a.blue - b.blue).pow(2))
    }

    private companion object {
        /** A bot of the chat list on a screen of two pixels a point. */
        const val SIDE = 88f

        /** How many pixels from the page still count as the edge. */
        const val EDGE = 3
    }
}

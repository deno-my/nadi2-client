package com.nadi2.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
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
import com.nadi2.client.ui.theme.tokenColor
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/**
 * The drawn bots beside what upstream's own code makes of them, which a browser drew from its SVG (`resources/bots`).
 * That code was given this app's finish first: upstream's matte without the light along the edge, with the glint in the
 * eyes, the same soft light on a small bot, and the palest and darkest edge of `BotTones`. So they show the
 * finish, and none of them was drawn by the code they are held against. Each test writes both and what differs to `build/bots`, upstream's on the left.
 */
@OptIn(ExperimentalTestApi::class)
class BotPicturesTest {
    private class Bot(val shape: BotShape, val color: BotColor, val state: BotState = BotState.REST)

    private val shapes = BotShape.entries.map { Bot(it, BotColor.TEAL) }
    private val colors = BotColor.entries.map { Bot(BotShape.CAT, it) }
    private val states = BotState.entries.sortedBy { ORDER.indexOf(it) }.mapIndexed { i, state -> Bot(BotShape.entries[i * 5 % 18], BotColor.entries[i], state) }

    @Test
    fun everyShapeIsAsUpstreamDrawsIt() = compare("shapes-large", shapes, columns = 6, size = 100, density = 1)

    @Test
    fun everyStateIsAsUpstreamDrawsIt() = compare("states-large", states, columns = 5, size = 100, density = 1)

    @Test
    fun everyColourIsAsUpstreamDrawsIt() = compare("colors-large", colors, columns = 4, size = 100, density = 1)

    @Test
    fun everyColourIsAsUpstreamDrawsItOnADarkPage() = compare("colors-dark", colors, columns = 4, size = 100, density = 1, page = DarkColors.background)

    @Test
    fun aSmallBotIsAsUpstreamDrawsIt() = assertNone(
        faultsOf("shapes-small", shapes, columns = 6, size = 44, density = 2) +
            faultsOf("states-small", states, columns = 5, size = 44, density = 2),
    )

    private fun compare(name: String, bots: List<Bot>, columns: Int, size: Int, density: Int, page: Color = Color.White) =
        assertNone(faultsOf(name, bots, columns, size, density, page))

    /** Fails once with everything that is off, so that one run on another machine shows it all. */
    private fun assertNone(faults: List<String>) = assertTrue(faults.isEmpty(), "${faults.size} off:\n${faults.joinToString("\n")}")

    /** What is wrong with each of the [bots]. It looks at all of them, also after one that is off. */
    private fun faultsOf(name: String, bots: List<Bot>, columns: Int, size: Int, density: Int, page: Color = Color.White): List<String> {
        val faults = mutableListOf<String>()
        runComposeUiTest {
            val theirs = Image.makeFromEncoded(javaClass.getResourceAsStream("/bots/$name.png")!!.readBytes()).toComposeImageBitmap()
            val pitch = (size * 1.4f).roundToInt() * density.toFloat()
            val ours = draw(bots, theirs, columns, size * density, pitch, small = size < 48, page)
            write(name, theirs, ours)
            val moving = draw(bots, theirs, columns, size * density, pitch, small = size < 48, page, moving = true)
            write("$name-moving", ours, moving)
            // The same bots as if none did anything, which a picture of another state must be further from.
            val resting = draw(bots.map { Bot(it.shape, it.color) }, theirs, columns, size * density, pitch, small = size < 48, page)
            bots.forEachIndexed { index, bot ->
                val cell = IntOffset((index % columns * pitch).toInt(), (index / columns * pitch).toInt())
                val off = distance(theirs, ours, cell, pitch.toInt(), page)
                val label = "$name ${bot.shape} ${bot.color} ${bot.state}"
                val offMoving = distance(ours, moving, cell, pitch.toInt(), page)
                println("$label: $off, moving $offMoving")
                if (off >= withinUpstream) faults += "$label is $off off, the most is $withinUpstream"
                // It must not change its looks as it begins to move.
                if (offMoving >= WITHIN) faults += "$label moving is $offMoving off, the most is $WITHIN"
                if (bot.state != BotState.REST) {
                    val offResting = distance(theirs, resting, cell, pitch.toInt(), page)
                    if (offResting <= off * 2.5) faults += "$label is not told from a bot at rest: that is $offResting off, it is $off off"
                }
            }
        }
        return faults
    }

    private fun draw(bots: List<Bot>, like: ImageBitmap, columns: Int, side: Int, pitch: Float, small: Boolean, page: Color, moving: Boolean = false): ImageBitmap {
        val picture = ImageBitmap(like.width, like.height)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), Size(like.width.toFloat(), like.height.toFloat())) {
            drawRect(page)
            bots.forEachIndexed { index, bot ->
                val at = (pitch - side) / 2
                val drawing = BotDrawing(botTraits("bot-1"), bot.shape, tokenColor(bot.color.hex), onDark = page != Color.White)
                translate(index % columns * pitch + at, index / columns * pitch + at) {
                    if (moving) {
                        val frame = BotFrame()
                        BotPuppet.drawStill(frame, drawing.traits, moldOf(bot.shape), bot.state, small)
                        with(BotPainter(tonesOf(drawing.color, drawing.onDark), small)) { paint(frame, side.toFloat()) }
                    } else {
                        val still = drawStillBot(drawing, bot.state, side.toFloat(), small)
                        drawImage(still.image, Offset(-still.margin.toFloat(), -still.margin.toFloat()))
                    }
                }
            }
        }
        return picture
    }

    /** How far two pictures are apart over the pixels either has drawn on, on average: 0 is the same, 1 is black for white. */
    private fun distance(first: ImageBitmap, second: ImageBitmap, cell: IntOffset, side: Int, page: Color): Double {
        val a = first.toPixelMap(cell.x, cell.y, side, side)
        val b = second.toPixelMap(cell.x, cell.y, side, side)
        var off = 0.0
        var inked = 0
        for (y in 0 until side) for (x in 0 until side) {
            val p = a[x, y]
            val q = b[x, y]
            if (p == page && q == page) continue
            off += (abs(p.red - q.red) + abs(p.green - q.green) + abs(p.blue - q.blue)) / 3.0
            inked++
        }
        assertTrue(inked > 500, "something was drawn")
        return off / inked
    }

    private fun write(name: String, theirs: ImageBitmap, ours: ImageBitmap) {
        val both = ImageBitmap(theirs.width * 2, theirs.height)
        Canvas(both).run {
            val paint = androidx.compose.ui.graphics.Paint()
            drawImage(theirs, Offset.Zero, paint)
            drawImage(ours, Offset(theirs.width.toFloat(), 0f), paint)
        }
        val file = File("build/bots/$name.png").apply { parentFile.mkdirs() }
        file.writeBytes(Image.makeFromBitmap(both.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    @Test
    fun theStatesAreAllThere() = assertEquals(BotState.entries.toSet(), ORDER.toSet())

    private companion object {
        /** The two draw the same shapes with other edges: one browser, one Skia. That much is all that may differ. */
        const val WITHIN = 0.02

        /**
         * GitHub's Linux machine has an x64 processor, on which Skia rounds less exactly as it blends. The matte shade is 14 thin
         * layers, so that adds up to a few steps of 255. Ink gets lighter by it in every channel: it is 0.0218 off there, 0.0120 on ARM.
         */
        const val WITHIN_ON_LINUX_X64 = 0.024

        /** How far a bot may be from upstream's picture on this machine. */
        val withinUpstream =
            if (System.getProperty("os.name") == "Linux" && System.getProperty("os.arch") == "amd64") WITHIN_ON_LINUX_X64 else WITHIN

        /** The order of the states in the pictures. */
        val ORDER = listOf(
            BotState.REST, BotState.THINKING, BotState.SEARCHING, BotState.READING, BotState.WORKING, BotState.WRITING, BotState.WAITING,
            BotState.SUCCESS, BotState.ERROR, BotState.CONFUSED, BotState.SLEEPING, BotState.LISTENING, BotState.SPEAKING,
        )
    }
}

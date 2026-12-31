package com.nadi2.client.ui.bots

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil

/** Everything about how a bot looks but what it is doing. One [onDark] is on a dark page, which [BotFigure] sees to. */
@Immutable
internal data class BotDrawing(val traits: BotTraits, val shape: BotShape, val color: Color, val onDark: Boolean = false)

/** How far a still bot may go past its canvas on each side, in its own units. */
internal const val STILL_MARGIN = 12f

/** Bots drawn smaller than this, in dp, have simpler light: what is left out could not be seen. */
internal const val SMALL_BOT = 60f

/** A picture of a bot that holds still, with [margin] pixels around its canvas. */
internal class StillBot(val image: ImageBitmap, val margin: Int)

/** Draws [drawing] in [state] into a picture of its own, for a canvas of [side] pixels. */
internal fun drawStillBot(drawing: BotDrawing, state: BotState, side: Float, small: Boolean): StillBot {
    val margin = ceil(side * STILL_MARGIN / BOT_CANVAS).toInt()
    val whole = ceil(side).toInt() + margin * 2
    val image = ImageBitmap(whole, whole)
    val frame = BotFrame()
    BotPuppet.drawStill(frame, drawing.traits, moldOf(drawing.shape), state, small)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(whole.toFloat(), whole.toFloat())) {
        translate(margin.toFloat(), margin.toFloat()) {
            with(BotPainter(tonesOf(drawing.color, drawing.onDark), small)) { paint(frame, side = side, clean = true) }
        }
    }
    return StillBot(image, margin)
}

/**
 * The pictures of bots that hold still, so that a list of them costs no more to scroll than one of
 * photos. The ones used longest ago make room for new ones. Used while drawing on screen only.
 */
internal object StillBots {
    private data class Key(val drawing: BotDrawing, val state: BotState, val side: Float, val small: Boolean)

    private const val MOST_PIXELS = 4_000_000
    private val kept = LinkedHashMap<Key, StillBot>()
    private var pixels = 0

    fun of(drawing: BotDrawing, state: BotState, side: Float, small: Boolean): StillBot {
        val key = Key(drawing, state, side, small)
        val still = kept.remove(key) ?: drawStillBot(drawing, state, side, small).also { pixels += it.area }
        kept[key] = still
        while (pixels > MOST_PIXELS && kept.size > 1) {
            val oldest = kept.keys.first()
            kept.remove(oldest)?.let { pixels -= it.area }
        }
        return still
    }

    private val StillBot.area get() = image.width * image.height
}

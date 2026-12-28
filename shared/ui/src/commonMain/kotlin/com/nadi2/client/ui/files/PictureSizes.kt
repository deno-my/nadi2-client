package com.nadi2.client.ui.files

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/** The least a picture's tile is on a side: enough to tap, and for the message's buttons beside it. */
internal val SMALLEST_TILE: Dp = 48.dp

/** The flattest and the tallest a large picture's tile gets, as its width over its height. */
private const val TALLEST = 0.6f
private const val WIDEST = 1.8f

/** Before the picture's own size is known. */
private const val UNKNOWN_SHAPE = 4f / 3f

/** The room of a message's only picture: its [tile], and the picture in the middle of it, which fills it when [picture] is null. */
@Immutable
internal data class SinglePlace(val tile: DpSize, val picture: DpSize? = null)

/**
 * How a message's only picture of [own] pixels shows in a chat with room for [room] across. One
 * large enough to fill its tile does, cropped to a shape between tall and wide limits. A smaller one
 * is never enlarged: it is as many points as it has pixels, or less where that does not fit, and its
 * tile is no smaller than [SMALLEST_TILE].
 */
internal fun singlePlace(own: IntSize?, room: Dp): SinglePlace {
    if (own == null || own.width <= 0 || own.height <= 0) return SinglePlace(DpSize(room, room / UNKNOWN_SHAPE))
    val width = own.width.toFloat()
    val height = own.height.toFloat()
    val full = DpSize(room, room / (width / height).coerceIn(TALLEST, WIDEST))
    if (max(full.width.value / width, full.height.value / height) <= 1f) return SinglePlace(full)
    val tallest = room / TALLEST
    val whole = min(1f, min(room.value / width, tallest.value / height))
    // A long strip is cropped before it gets too thin to see.
    val scale = max(whole, min(1f, SMALLEST_TILE.value / min(width, height)))
    val picture = DpSize(min(width * scale, room.value).dp, min(height * scale, tallest.value).dp)
    return SinglePlace(DpSize(max(picture.width.value, SMALLEST_TILE.value).dp, max(picture.height.value, SMALLEST_TILE.value).dp), picture)
}

package com.nadi2.client.ui.bots

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Ported to Kotlin and changed from Botijo 0.2.0, which is under the MIT License.
 * Copyright (c) 2026 Sergio Zamarro. The full licence text is in NOTICE.
 */

/**
 * The body of a drawn bot, in the order the picker shows them. [code] is the number saved in
 * `#RRGGBB::shape_N`. Eight of them are the shapes every Nadi2 app has had, 0 to 7. The others are
 * 800 and more, so that a number a bot picked for itself does not turn into one of them, and each is
 * a multiple of eight above the old shape nearest to it, which is what the other apps draw.
 */
enum class BotShape(val code: Int) {
    CIRCLE(5),
    SQUIRCLE(2),
    PEBBLE(4),
    PILL(3),
    EGG(813),
    DROP(6),
    TRIANGLE(1),
    DIAMOND(808),
    HEXAGON(0),
    STAR(816),
    FLOWER(815),
    CLOVER(823),
    HEART(814),
    CLOUD(7),
    GHOST(811),
    CAT(810),
    BEAR(821),
    BUNNY(819),
    ;

    companion object {
        /** How many shapes the other Nadi2 apps have. They draw a higher number as what is left after dividing by this. */
        const val OLD_COUNT = 8

        private val byCode = entries.associateBy { it.code.toLong() }

        /** The shape saved as [number]: one of the exact codes above, or for any other number the old shape the other apps draw. */
        fun of(number: Long): BotShape = byCode[number] ?: byCode.getValue(number.mod(OLD_COUNT).toLong())
    }
}

internal const val TAU: Double = PI * 2

/** The edge of a body is measured in this many directions from its middle, every five degrees. */
internal const val RAYS = 72

internal fun lerp(from: Double, to: Double, amount: Double): Double = from + (to - from) * amount

/** How far a point is from an edge, below zero inside it. */
private fun interface Field {
    fun at(x: Double, y: Double): Double
}

/** A ball, or a neck between two balls. */
private class Part(val x: Double, val y: Double, val radius: Double, val endX: Double = x, val endY: Double = y, val endRadius: Double = radius)

private fun ball(x: Number, y: Number, radius: Number) = Part(x.toDouble(), y.toDouble(), radius.toDouble())

private fun neck(x: Number, y: Number, radius: Number, endX: Number, endY: Number, endRadius: Number) =
    Part(x.toDouble(), y.toDouble(), radius.toDouble(), endX.toDouble(), endY.toDouble(), endRadius.toDouble())

private fun fieldOf(part: Part): Field {
    val length = hypot(part.endX - part.x, part.endY - part.y)
    if (length <= abs(part.radius - part.endRadius)) {
        val first = part.radius > part.endRadius
        val centerX = if (first) part.x else part.endX
        val centerY = if (first) part.y else part.endY
        val radius = max(part.radius, part.endRadius)
        return Field { x, y -> hypot(x - centerX, y - centerY) - radius }
    }
    val axisX = (part.endX - part.x) / length
    val axisY = (part.endY - part.y) / length
    val taper = (part.endRadius - part.radius) / length
    val slant = taper / sqrt(1 - taper * taper)
    return Field { x, y ->
        val along = (x - part.x) * axisX + (y - part.y) * axisY
        val across = abs((x - part.x) * axisY - (y - part.y) * axisX)
        val step = ((along + across * slant) / length).coerceIn(0.0, 1.0)
        hypot(along - step * length, across) - lerp(part.radius, part.endRadius, step)
    }
}

/** The nearest field, or the farthest one when the softness is negative, with soft corners between them. */
private fun melt(fields: List<Field>, softness: Double) = Field { x, y -> -softness * ln(fields.sumOf { exp(-it.at(x, y) / softness) }) }

private fun blend(softness: Double, parts: List<Part>): Field = melt(parts.map(::fieldOf), softness)

private fun blend(softness: Double, vararg parts: Part): Field = blend(softness, parts.toList())

private fun facets(sides: Int, size: Double, softness: Double, turn: Double = 0.0): Field = melt(
    List(sides) { side ->
        val angle = (side + turn) / sides * TAU
        val normalX = sin(angle)
        val normalY = -cos(angle)
        Field { x, y -> x * normalX + y * normalY - size }
    },
    -softness,
)

private fun ring(count: Int, distance: Double, radius: Double): List<Part> = List(count) { index ->
    val angle = index.toDouble() / count * TAU
    Part(sin(angle) * distance, -cos(angle) * distance, radius)
}

private const val REACH = 200.0
private const val STRIDES = 60
private const val CLOSE = 0.004

/** Measures a body from its middle. Each ray walks in from afar, as long a stride as the field allows, up to the first edge it meets. */
private fun cast(field: Field): DoubleArray = DoubleArray(RAYS) { ray ->
    val angle = ray.toDouble() / RAYS * TAU
    val cos = cos(angle)
    val sin = sin(angle)
    var reach = REACH
    for (stride in 0 until STRIDES) {
        val gap = field.at(cos * reach, sin * reach)
        if (gap < CLOSE) break
        reach -= gap
    }
    reach
}

/** A body, measured and fitted to the 100 by 100 canvas. */
internal class Mold(
    /** From the middle to the edge, one for each ray. */
    val radii: DoubleArray,
    /** Radius of the circle that covers the same area. */
    val size: Double,
    /** From the middle of the canvas to the middle of the body. */
    val shiftX: Double,
    val shiftY: Double,
    /** Lowest point of the body. */
    val floor: Double,
    /** Middle of the roomiest spot in the body, where the face goes. */
    val faceX: Double,
    val faceY: Double,
    /** Radius of that spot. */
    val room: Double,
    /** How many times it looks the same in one full roll. */
    val sides: Int,
)

private const val SIZE = 40.0
private const val LIMIT = 46.0
private const val ASIDE_COST = 0.3

/** How much room there is around a point, up to the edge of the body. */
private fun roomIn(radii: DoubleArray): Field {
    val sides = List(RAYS) { ray ->
        val next = (ray + 1) % RAYS
        val angle = ray.toDouble() / RAYS * TAU
        val nextAngle = next.toDouble() / RAYS * TAU
        fieldOf(Part(cos(angle) * radii[ray], sin(angle) * radii[ray], 0.0, cos(nextAngle) * radii[next], sin(nextAngle) * radii[next], 0.0))
    }
    return Field { x, y -> sides.minOf { it.at(x, y) } }
}

private fun roomiest(radii: DoubleArray, room: Field): Pair<Double, Double> {
    fun worth(x: Double, y: Double) = room.at(x, y) - abs(x) * ASIDE_COST
    fun holds(x: Double, y: Double): Boolean {
        val ray = floor(atan2(y, x) / TAU * RAYS + RAYS + 0.5).toInt() % RAYS
        return hypot(x, y) < radii[ray]
    }
    var x = 0.0
    var y = 0.0
    var step = 8.0
    while (step > 0.2) {
        val enough = worth(x, y) + 0.05
        val better = COMPASS.firstOrNull { (aside, down) -> holds(x + aside * step, y + down * step) && worth(x + aside * step, y + down * step) > enough }
        if (better == null) step /= 2 else {
            x += better.first * step
            y += better.second * step
        }
    }
    return x to y
}

private val COMPASS = listOf(1 to 0, 0 to 1, -1 to 0, 0 to -1)

private fun pour(field: Field, sides: Int): Mold {
    val rough = cast(field)
    val xs = DoubleArray(RAYS) { cos(it.toDouble() / RAYS * TAU) * rough[it] }
    val ys = DoubleArray(RAYS) { sin(it.toDouble() / RAYS * TAU) * rough[it] }
    val x = (xs.min() + xs.max()) / 2
    val y = (ys.min() + ys.max()) / 2
    val halfWidth = (xs.max() - xs.min()) / 2
    val halfHeight = (ys.max() - ys.min()) / 2
    val area = sqrt(rough.sumOf { it * it }) / sqrt(RAYS.toDouble())
    val scale = min(SIZE / area, LIMIT / max(halfWidth, halfHeight))
    val radii = DoubleArray(RAYS) { rough[it] * scale }
    val room = roomIn(radii)
    val (faceX, faceY) = roomiest(radii, room)
    return Mold(radii, area * scale, -x * scale, -y * scale, (y + halfHeight) * scale, faceX, faceY, room.at(faceX, faceY), sides)
}

private fun sculpt(shape: BotShape): Mold = when (shape) {
    BotShape.CIRCLE -> pour(blend(1.0, ball(0, 0, 40)), 1)
    BotShape.SQUIRCLE -> pour(facets(4, 36.0, 7.0), 4)
    BotShape.PEBBLE -> pour(blend(9.0, ball(-14, 8, 30), ball(12, 6, 33), ball(6, -10, 27)), 1)
    BotShape.PILL -> pour(blend(1.0, neck(-17, 0, 30, 17, 0, 30)), 2)
    BotShape.EGG -> pour(blend(1.0, neck(0, 6, 36, 0, -15, 27)), 1)
    BotShape.DROP -> pour(blend(7.0, ball(0, 12, 32), neck(0, 4, 24, 0, -36, 4)), 1)
    BotShape.TRIANGLE -> pour(facets(3, 23.0, 6.5, 0.5), 3)
    BotShape.DIAMOND -> pour(facets(4, 34.0, 5.0, 0.5), 4)
    BotShape.HEXAGON -> pour(facets(6, 37.0, 3.6, 0.5), 6)
    BotShape.STAR -> pour(blend(5.0, ring(5, 39.0, 8.5).map { Part(0.0, 0.0, 20.0, it.x, it.y, it.radius) }), 5)
    BotShape.FLOWER -> pour(blend(3.0, listOf(ball(0, 0, 28)) + ring(8, 30.0, 11.0)), 8)
    BotShape.CLOVER -> pour(blend(3.4, ball(-17.7, -17.7, 20), ball(17.7, -17.7, 20), ball(-17.7, 17.7, 20), ball(17.7, 17.7, 20)), 4)
    BotShape.HEART -> pour(blend(3.0, neck(-17, -12, 23, -1, 27, 7), neck(17, -12, 23, 1, 27, 7)), 1)
    BotShape.CLOUD -> pour(blend(2.2, ball(-28, 12, 16), ball(29, 13, 15), ball(-11, -10, 23), ball(17, -3, 19), neck(-18, 14, 14, 18, 14, 14)), 1)
    BotShape.GHOST -> pour(blend(2.0, neck(0, -8, 32, 0, 8, 32), ball(-21, 30, 11), ball(0, 31, 11), ball(21, 30, 11)), 1)
    BotShape.CAT -> pour(blend(4.0, ball(0, 5, 35), neck(-20, -10, 16, -27, -34, 3.6), neck(20, -10, 16, 27, -34, 3.6)), 1)
    BotShape.BEAR -> pour(blend(3.0, ball(0, 5, 35), ball(-25, -24, 12.5), ball(25, -24, 12.5)), 1)
    BotShape.BUNNY -> pour(blend(3.4, ball(0, 12, 31), neck(-13, -12, 10, -16, -34, 9), neck(13, -12, 10, 16, -34, 9)), 1)
}

private val molds = arrayOfNulls<Mold>(BotShape.entries.size)

/** Casting a shape takes a moment, so it is done once, when a bot first needs it. */
internal fun moldOf(shape: BotShape): Mold = molds[shape.ordinal] ?: sculpt(shape).also { molds[shape.ordinal] = it }

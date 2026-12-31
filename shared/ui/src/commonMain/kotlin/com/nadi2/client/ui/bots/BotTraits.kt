package com.nadi2.client.ui.bots

import kotlin.math.pow

/*
 * Ported to Kotlin and changed from Botijo 0.2.0, which is under the MIT License.
 * Copyright (c) 2026 Sergio Zamarro. The full licence text is in NOTICE.
 */

/** The eyes a bot can have. There is no choice of them: its id picks one. */
internal enum class BotEyes(val width: Double, val height: Double, val corner: Double, val weight: Double) {
    PILL(7.4, 13.2, 9.0, 5.0),
    OVAL(9.8, 13.4, 9.0, 3.0),
    DOT(8.0, 8.0, 9.0, 2.0),
    TALL(5.4, 16.0, 9.0, 2.0),
    BLOCK(8.6, 10.8, 2.6, 2.0),
    BIG(13.4, 16.4, 9.0, 1.5),
}

/** What a bot's id decides about how it looks and moves, the same on every device. */
internal data class BotTraits(
    /** The body of a bot nobody has picked a shape for. */
    val shape: BotShape,
    val eyes: BotEyes,
    /** Gap between the eyes. 1 is the average bot. */
    val gap: Double,
    /** Side it likes to look at, from -1 to 1. */
    val side: Double,
    /** From 0 to 1. Keeps bots from moving in step. */
    val phase: Double,
)

/** How often each shape comes out of an id. Changing a number here changes bots people already have. */
private val SHAPE_WEIGHTS: Map<BotShape, Double> = BotShape.entries.associateWith {
    when (it) {
        BotShape.CIRCLE, BotShape.SQUIRCLE, BotShape.PEBBLE -> 3.0
        BotShape.HEART -> 1.0
        BotShape.CAT, BotShape.BEAR, BotShape.BUNNY -> 1.5
        else -> 2.0
    }
}

internal fun botTraits(id: String): BotTraits = BotTraits(
    shape = pick(id, "shape", BotShape.entries, { it.name.lowercase() }, { SHAPE_WEIGHTS.getValue(it) }),
    eyes = pick(id, "eyes", BotEyes.entries, { it.name.lowercase() }, { it.weight }),
    gap = lerp(0.88, 1.16, unit(id, "gap")),
    side = lerp(-1.0, 1.0, unit(id, "side")),
    phase = unit(id, "phase"),
)

/** FNV-1a over code points, stirred once more at the end. */
private fun hash(text: String): UInt {
    var value = 2166136261u.toInt()
    var index = 0
    while (index < text.length) {
        val unit = text[index++]
        val low = text.getOrNull(index)
        val point = if (unit.isHighSurrogate() && low != null && low.isLowSurrogate()) {
            index++
            0x10000 + ((unit.code - 0xD800) shl 10) + (low.code - 0xDC00)
        } else {
            unit.code
        }
        value = (value xor point) * 16777619
    }
    value = (value xor (value ushr 16)) * 0x85ebca6bu.toInt()
    value = (value xor (value ushr 13)) * 0xc2b2ae35u.toInt()
    return (value xor (value ushr 16)).toUInt()
}

private fun unit(seed: String, key: String): Double = hash("$key\u0000$seed").toDouble() / 4294967296.0

private fun <T> pick(seed: String, key: String, options: List<T>, name: (T) -> String, weight: (T) -> Double): T =
    options.maxBy { unit(seed, "$key:${name(it)}").pow(1 / weight(it)) }

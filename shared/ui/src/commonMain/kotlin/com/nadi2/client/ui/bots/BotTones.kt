package com.nadi2.client.ui.bots

import androidx.compose.ui.graphics.Color
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * Ported to Kotlin and changed from Botijo 0.2.0, which is under the MIT License.
 * Copyright (c) 2026 Sergio Zamarro. The full licence text is in NOTICE.
 */

/** The colours the picker offers, in its order. The server saves the [hex]. */
enum class BotColor(val hex: String) {
    TANGERINE("#FF7F32"),
    HONEY("#FFC02E"),
    LIME("#A5DC3A"),
    LEAF("#3ECB6B"),
    MINT("#6FE3BD"),
    TEAL("#14B8B0"),
    SKY("#45B6FF"),
    COBALT("#3B6CFF"),
    GRAPE("#8457FF"),
    LILAC("#B9A2FF"),
    BUBBLEGUM("#FF7CC0"),
    ROSE("#FF5C86"),
    CHERRY("#F43F4B"),
    PEACH("#FFA78C"),
    MILK("#F4EEE4"),
    INK("#2B2E3A"),
}

/**
 * How pale the lit edge of a body gets, and how dark its shaded one, in lightness from 0 to 1. The finish is matte
 * and has no line of light along the edge, so this is what keeps a pale body off a light page and a dark one off a dark page.
 */
private const val PALEST = 0.88
private const val DARKEST = 0.33

/** How dark the shaded edge of the darkest bodies gets on a dark page. */
private const val DARKEST_ON_DARK = 0.5

/** The colours one colour turns into under the light. */
internal data class BotTones(
    /** Where the light falls. */
    val lit: Color,
    /** Most of the surface. */
    val base: Color,
    /** The side that turns away from the light. */
    val deep: Color,
    /** The edge that faces the light. */
    val rim: Color,
    /** The darkest part of the shadow. */
    val dark: Color,
    val ink: Color,
)

private class Oklch(val lightness: Double, val chroma: Double, val hue: Double)

private const val SUN = 1.745
private const val NIGHT = 4.974
private const val DARK_BODY = 0.52

/** The tones of a body in [color], which is opaque, on a page that is dark if [onDark]. Only a dark body looks different there. */
internal fun tonesOf(color: Color, onDark: Boolean = false): BotTones {
    val own = toOklch(color)
    val headroom = 1.2 - own.lightness
    // The darker a body is, the more it needs it. It fades out toward the lighter ones, so two like colours never look far apart.
    val lost = if (onDark) ((DARK_BODY - own.lightness) / (DARK_BODY - DARKEST)).coerceIn(0.0, 1.0) else 0.0
    fun shaded(amount: Double, least: Double) = toColor(max(least, own.lightness - 0.11 * amount), own.chroma * (1 + 0.08 * amount), toward(own.hue, NIGHT, 0.2 * amount))
    return BotTones(
        lit = toColor(min(0.985, own.lightness + headroom * 0.2).coerceAtMost(max(own.lightness, PALEST + 0.03)), own.chroma * 0.9, toward(own.hue, SUN, 0.16)),
        base = toColor(own.lightness, own.chroma, own.hue),
        deep = shaded(1.0, min(own.lightness, DARKEST)),
        rim = toColor((own.lightness + headroom * 0.38).coerceIn(0.4, max(own.lightness, 0.955)).coerceAtMost(PALEST), own.chroma * 0.72, toward(own.hue, SUN, 0.2)),
        dark = shaded(1.8, lerp(DARKEST, DARKEST_ON_DARK, lost)),
        ink = if (own.lightness < DARK_BODY) Color.White else toColor(0.2, 0.045, toward(own.hue, NIGHT, 0.5)),
    )
}

/** The shortest way from one angle to another. */
private fun turnBetween(from: Double, to: Double): Double = (to - from + TAU / 2).mod(TAU) - TAU / 2

private fun toward(hue: Double, goal: Double, most: Double): Double = hue + turnBetween(hue, goal).coerceIn(-most, most)

private fun toLinear(value: Double): Double = if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)

private fun toGamma(value: Double): Double = if (value <= 0.0031308) value * 12.92 else 1.055 * value.pow(1 / 2.4) - 0.055

private fun byteOf(value: Double): Int = floor(value * 255 + 0.5).toInt()

private fun toOklch(color: Color): Oklch {
    val r = toLinear(byteOf(color.red.toDouble()) / 255.0)
    val g = toLinear(byteOf(color.green.toDouble()) / 255.0)
    val b = toLinear(byteOf(color.blue.toDouble()) / 255.0)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    val a = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s
    val bb = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s
    return Oklch(0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s, hypot(a, bb), atan2(bb, a))
}

private fun linearRgb(lightness: Double, chroma: Double, hue: Double): DoubleArray {
    val a = chroma * cos(hue)
    val b = chroma * sin(hue)
    val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val s = (lightness - 0.0894841775 * a - 1.291485548 * b).pow(3)
    return doubleArrayOf(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
    )
}

/** The nearest colour a screen has, with less and less strength until it fits. */
private fun toColor(lightness: Double, chroma: Double, hue: Double): Color {
    val l = lightness.coerceIn(0.0, 1.0)
    var c = max(0.0, chroma)
    var rgb = linearRgb(l, c, hue)
    while (c > 0.002 && rgb.any { it <= -0.0005 || it >= 1.0005 }) {
        c *= 0.94
        rgb = linearRgb(l, c, hue)
    }
    val (red, green, blue) = rgb.map { byteOf(toGamma(it).coerceIn(0.0, 1.0)) }
    return Color(red, green, blue)
}

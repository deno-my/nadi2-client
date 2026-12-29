package com.nadi2.client.ui.theme

import androidx.compose.ui.graphics.Color
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.ui.components.botLook
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** A bubble's fill and the colour of the text on it. */
data class BubbleColors(
    val background: Color,
    val foreground: Color,
    /** Behind selected words and the words Find found. It moves [background] away from [foreground], so they stay readable; null keeps the theme's. */
    val highlight: Color? = null,
)

/** The contrast of white text on a bot-coloured bubble. */
const val BUBBLE_TEXT_CONTRAST: Double = 4.5

/** A bot colour on which white has less contrast than this keeps its shade and takes [DarkInk]; deepening it for white would leave the avatar's colour. */
private const val WHITE_TEXT_FROM = 3.5

/** Near-black words on a bright fill, the same in both themes. */
val DarkInk: Color = Nadi2Brand.nameInk

/**
 * Your own bubble. In a bot's chat it wears that bot's colour, as its avatar does. A bright colour
 * stays as it is under near-black text. Any other has white text, and is deepened (in OKLCH, so it
 * keeps its hue) only as far as 4.5:1 contrast. In a group chat, or for a bot with no usable colour, it is the neutral [Nadi2Colors.chatUser].
 */
fun userBubbleColors(colors: Nadi2Colors, botColor: String?, group: Boolean): BubbleColors {
    val neutral = BubbleColors(colors.chatUser, colors.chatUserForeground)
    if (group || botColor == null) return neutral
    if (isBotPhoto(botColor)) return neutral
    val body = botLook(botColor, id = "").color
    if (contrastRatio(body, Color.White) < 1.2) return neutral // A white bot keeps the neutral bubble.
    return filledWith(body)
}

/** Text on a bot's colour, as [userBubbleColors] has it. */
fun filledWith(body: Color): BubbleColors {
    if (contrastRatio(body, Color.White) < WHITE_TEXT_FROM) return BubbleColors(body, DarkInk, Color.White.copy(alpha = 0.4f))
    return BubbleColors(deepenForWhiteText(body), Color.White, Color.Black.copy(alpha = 0.3f))
}

/** Words on [fill], a colour that is the same in both themes: white where it reads (4.5:1), or else whichever of white and [DarkInk] reads better. */
fun inkOn(fill: Color): Color {
    val white = contrastRatio(fill, Color.White)
    return if (white >= SMALL_TEXT_CONTRAST || white >= contrastRatio(fill, DarkInk)) Color.White else DarkInk
}

/**
 * How a bot's stored [color] is drawn, in its avatar and your bubbles: a calmer shade of the same
 * hue. Violet `#A97EFE` becomes `#8F6FD6`, and every other colour gives up the same share of its
 * strength and the same lightness. White stays white, and a colour already dark gets no darker.
 */
fun softBotColor(color: Color): Color {
    val opaque = color.opaqueRgb()
    if (contrastRatio(opaque, Color.White) < 1.2) return opaque
    val (lightness, chroma, hue) = toOklch(opaque)
    val darker = SOFT_DARKER * ((lightness - 0.4) / 0.25).coerceIn(0.0, 1.0)
    return fromOklch(lightness - darker, chroma * SOFT_STRENGTH, hue)
}

private const val SOFT_DARKER = 0.0725
private const val SOFT_STRENGTH = 0.83

/** Darkens [color] in OKLCH, a step of 0.01 lightness at a time, until white text reaches [BUBBLE_TEXT_CONTRAST]. */
fun deepenForWhiteText(color: Color): Color {
    var current = color.opaqueRgb()
    val (lightness, chroma, hue) = toOklch(current)
    var l = lightness
    while (contrastRatio(current, Color.White) < BUBBLE_TEXT_CONTRAST && l > 0) {
        l -= 0.01
        current = fromOklch(l, chroma, hue)
    }
    return current
}

/**
 * [color] as small text on [surface]: itself where it stands out enough (4.5:1), or a step of 0.01 in
 * OKLCH lightness at a time darker, or lighter on a dark surface, until it does. [fallback] is the
 * surface's own text colour, for one that never does.
 */
fun readableOn(color: Color, surface: Color, fallback: Color): Color {
    var current = color.opaqueRgb()
    val (lightness, chroma, hue) = toOklch(current)
    val step = if (relativeLuminance(surface) > relativeLuminance(fallback)) -0.01 else 0.01
    var l = lightness
    while (contrastRatio(current, surface) < SMALL_TEXT_CONTRAST) {
        l += step
        if (l <= 0 || l >= 1) return fallback
        current = fromOklch(l, chroma, hue)
    }
    return current
}

private const val SMALL_TEXT_CONTRAST = 4.5

/** WCAG contrast ratio between two opaque colours. */
fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

private fun relativeLuminance(c: Color): Double {
    fun channel(v: Float): Double {
        val s = (v * 255).roundToInt() / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
}

private fun Color.opaqueRgb(): Color =
    Color((red * 255).roundToInt(), (green * 255).roundToInt(), (blue * 255).roundToInt())

private fun toOklch(c: Color): Triple<Double, Double, Double> {
    fun linear(v: Float): Double {
        val s = (v * 255).roundToInt() / 255.0
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    val r = linear(c.red)
    val g = linear(c.green)
    val b = linear(c.blue)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    val lightness = 0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s
    val a = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s
    val bb = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s
    return Triple(lightness, hypot(a, bb), atan2(bb, a))
}

private fun fromOklch(lightness: Double, chroma: Double, hue: Double): Color {
    val a = chroma * cos(hue)
    val b = chroma * sin(hue)
    val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val s = (lightness - 0.0894841775 * a - 1.291485548 * b).pow(3)
    val linear = listOf(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
    )
    val srgb = linear.map { value ->
        val v = value.coerceIn(0.0, 1.0)
        val e = if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055
        (e * 255).roundToInt()
    }
    return Color(srgb[0], srgb[1], srgb[2])
}

package com.nadi2.client.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.softBotColor
import com.nadi2.client.ui.theme.tokenColor

/*
 * How a bot's stored avatar value is read, with the web app's rules (its bot-avatar.tsx and
 * bot-avatar-colors.ts), so a bot has the same body, colour and eyes here and there.
 */

/** What a drawn bot's body is. */
sealed interface BotBody {
    /** The body its id picks (see [avatarFamily]). */
    data object Organic : BotBody

    /** One of [SHIPPED_SHAPES], chosen for the bot. */
    data class Shape(val index: Int) : BotBody

    /** The Nadi2 tile, for a bot in the logo avatar set. */
    data object Logo : BotBody
}

data class BotLook(val color: Color, val body: BotBody)

private const val SHAPE_MARK = "::shape_"

/**
 * Reads a bot's stored avatar [value]: `#RRGGBB`, `#RRGGBB::shape_N`, or a photo, which gives the
 * look shown until the photo loads. [logo] is whether the bot is in the logo avatar set.
 */
fun botLook(value: String?, id: String, logo: Boolean = false): BotLook {
    val stored = value?.takeUnless { it.isBlank() || isBotPhoto(it) }
    val shape = stored?.takeIf { SHAPE_MARK in it }?.split(SHAPE_MARK)?.get(1)?.let { number ->
        val index = if (number.all { it in '0'..'9' }) number.toLongOrNull() ?: 0 else 0
        BotBody.Shape((index % SHIPPED_SHAPES.size).toInt())
    }
    val body = shape ?: if (logo) BotBody.Logo else BotBody.Organic
    val color = stored?.substringBefore(SHAPE_MARK)?.ifEmpty { null }
    // A logo bot with no colour has one picked by its id; any other is violet.
    val fallback = if (body == BotBody.Logo && value.isNullOrBlank()) seededPaletteColor("logo-avatar/color/v1/$id") else DEFAULT_BOT_COLOR
    return BotLook(softBotColor(tokenColor(resolvePaletteColor(id, color ?: fallback))), body)
}

/** [value] in another [color], keeping its shape. */
internal fun lookWithColor(value: String, color: String): String =
    if (SHAPE_MARK in value) color + SHAPE_MARK + value.substringAfter(SHAPE_MARK) else color

/** The colour part of a stored value that is not a photo. */
internal fun lookColor(value: String): String = value.substringBefore(SHAPE_MARK)

private class PaletteColor(val id: String, val name: String, val hex: String, val previousHex: String? = null)

/** The server's bot colours. A bot saved with a colour's earlier value shows the colour of today. */
private val PALETTE = listOf(
    PaletteColor("white", "Staff White", "#FFFFFF"),
    PaletteColor("violet", "Executive Violet", "#A97EFE", "#8B5CF6"),
    PaletteColor("green", "Emerald", "#00C972", "#10B981"),
    PaletteColor("orange", "Forge Orange", "#FF781C", "#F97316"),
    PaletteColor("cyan", "Cyber Cyan", "#1CC3B0", "#06B6D4"),
    PaletteColor("blue", "Cobalt Blue", "#2A92FE", "#3B82F6"),
    PaletteColor("yellow", "Amber Gold", "#FFAF38", "#EAB308"),
    PaletteColor("brown", "Caramel Bronze", "#A27952", "#8D6E63"),
    PaletteColor("red", "Crimson Red", "#FF3E51", "#EF4444"),
    PaletteColor("magenta", "Neon Pink", "#FF5EB1", "#EC4899"),
    PaletteColor("gray", "Slate Silver", "#94A3B8", "#64748B"),
)
private const val DEFAULT_BOT_COLOR = "#A97EFE"
private val HEX_COLOR = Regex("#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6})")

private fun resolvePaletteColor(id: String, color: String): String {
    fun same(other: String?) = color.equals(other, ignoreCase = true)
    return PALETTE.firstOrNull { same(it.id) || same(it.name) || same(it.hex) || same(it.previousHex) }?.hex
        ?: color.takeIf { HEX_COLOR.matches(it) }
        ?: PALETTE[(paletteRandom((paletteHash(id) xor GOLDEN) xor GOLDEN) * PALETTE.size).toInt()].hex
}

private fun seededPaletteColor(key: String): String = PALETTE[(paletteRandom(paletteHash(key)) * PALETTE.size).toInt()].hex

private const val GOLDEN: Int = -1640531527 // 2654435769 as 32 bits

/** FNV-1a over UTF-16 units. */
private fun paletteHash(value: String): Int = value.fold(-2128831035) { hash, ch -> (hash xor ch.code) * 16777619 }

/** The first number, from 0 up to 1, of the web app's seeded generator. */
private fun paletteRandom(seed: Int): Double {
    val value = seed + 1831565813
    var next = (value xor (value ushr 15)) * (1 or value)
    next = (next + (next xor (next ushr 7)) * (61 or next)) xor next
    return (next xor (next ushr 14)).toUInt().toDouble() / 4294967296.0
}

/** What a drawn bot's eyes are coloured with. */
internal enum class EyeInk {
    /** Cut-outs in the page's colour. */
    PAGE,
    DARK,
    LIGHT,
    ;

    fun on(colors: Nadi2Colors): Color = when (this) {
        PAGE -> colors.background
        DARK -> if (colors.isDark) colors.background else colors.foreground
        LIGHT -> if (colors.isDark) colors.foreground else colors.background
    }
}

/** Eyes are cut-outs unless the [body] is so pale or dark that they would fade in one theme. */
internal fun botEyeInk(body: Color): EyeInk = when {
    contrastRatio(body, Color.White) < 1.8 -> EyeInk.DARK
    contrastRatio(body, Color.Black) < 2 -> EyeInk.LIGHT
    else -> EyeInk.PAGE
}

/** The logo avatar's eyes are white, or ink on a pale tile. */
internal fun logoEyeInk(tile: Color): Color = if (contrastRatio(Color.White, tile) < 2.5) Color(0xFF0B0B0F) else Color.White

/** A near-white tile gets a hairline, as it would vanish on a white page. */
internal fun logoNeedsOutline(tile: Color): Boolean = contrastRatio(Color.White, tile) < 1.5

/** The shipped shapes' own box starts at -15 and is 259 wide. */
private const val SHAPE_UNIT = AVATAR_VIEWBOX_SIZE / 259f
private const val SHAPE_MIDDLE = 114.5f

/** Where the shapes' faces sit: a little above the middle. */
internal val SHAPE_FACE = Offset((114.2705f - SHAPE_MIDDLE) * SHAPE_UNIT, (106.2705f - SHAPE_MIDDLE) * SHAPE_UNIT)

/** The middle of the shapes' box as the browser measures it (see [bodyPivot]). */
internal fun shapePivot(family: Int): Offset {
    val middle = (129.5f - SHAPE_MIDDLE) * SHAPE_UNIT
    return Offset(middle, if (family == BELL_FAMILY) (51.8f - SHAPE_MIDDLE) * SHAPE_UNIT else middle)
}

private val shapePaths = arrayOfNulls<Path>(SHIPPED_SHAPES.size)

/** The outline of shape [index] in the avatar's view box. */
internal fun shapePath(index: Int): Path =
    shapePaths[index] ?: parsePath(SHIPPED_SHAPES[index], SHAPE_UNIT, SHAPE_MIDDLE).also { shapePaths[index] = it }

internal val logoTile: Path by lazy { parsePath(LOGO_TILE, AVATAR_VIEWBOX_SIZE / 100, 50f) }
internal val logoEyes: List<Path> by lazy { LOGO_EYES.map { parsePath(it, AVATAR_VIEWBOX_SIZE / 100, 50f) } }

/** [data] scaled by [unit] with its [middle] moved to zero. */
private fun parsePath(data: String, unit: Float, middle: Float): Path = PathParser().parsePathString(data).toPath().apply {
    transform(Matrix().apply {
        scale(unit, unit)
        translate(-middle, -middle)
    })
}

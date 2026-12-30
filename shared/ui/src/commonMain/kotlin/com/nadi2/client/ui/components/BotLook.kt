package com.nadi2.client.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.theme.softBotColor
import com.nadi2.client.ui.theme.tokenColor

/*
 * How a bot's stored avatar value is read. The colour is read with the web app's rules (its
 * bot-avatar.tsx and bot-avatar-colors.ts), so it is the same here and there.
 */

/** How a drawn bot looks: what its stored avatar value says, and what its id picks where that says nothing. */
@Immutable
data class BotLook(
    /** The colour of its body, as it is saved. */
    val body: Color,
    /** Null for the Nadi2 tile, which a bot in the logo avatar set has until it is given a shape. */
    val shape: BotShape?,
) {
    /** The colour of what goes with the bot: your bubbles in its chat, its name, its marks. A calmer shade of its body's. */
    val color: Color = softBotColor(body)
}

private const val SHAPE_MARK = "::shape_"

/**
 * Reads a bot's stored avatar [value]: `#RRGGBB`, `#RRGGBB::shape_N` (see [BotShape.of]), or a photo,
 * which gives the look shown until the photo loads. [logo] is whether the bot is in the logo avatar set.
 */
fun botLook(value: String?, id: String, logo: Boolean = false): BotLook {
    val stored = value?.takeUnless { it.isBlank() || isBotPhoto(it) }
    val shape = stored?.let(::savedShape) ?: if (logo) null else botTraits(id).shape
    val color = stored?.let(::lookColor)?.ifEmpty { null }
    // A logo bot with no colour has one picked by its id; any other is violet.
    val fallback = if (shape == null && value.isNullOrBlank()) seededPaletteColor("logo-avatar/color/v1/$id") else DEFAULT_BOT_COLOR
    return BotLook(tokenColor(resolvePaletteColor(id, color ?: fallback)), shape)
}

/** The shape a stored [value] names, or null if it has none and the bot's id picks one. */
internal fun savedShape(value: String): BotShape? {
    if (SHAPE_MARK !in value) return null
    val number = value.split(SHAPE_MARK)[1]
    return BotShape.of(if (number.all { it in '0'..'9' }) number.toLongOrNull() ?: 0 else 0)
}

/** [value] in another [color]. All else it says stays as it is, to the digit. */
internal fun lookWithColor(value: String, color: String): String = color + value.substring(lookColor(value).length)

/** [value] with [shape], as it is if it has that one. Its colour stays; one saved by name becomes the `#RRGGBB` a shape can be saved with. */
internal fun lookWithShape(value: String, shape: BotShape): String {
    if (savedShape(value) == shape) return value
    val color = lookColor(value)
    return (if (HEX_COLOR.matches(color)) color else resolvePaletteColor("", color.ifEmpty { DEFAULT_BOT_COLOR })) + SHAPE_MARK + shape.code
}

/** The colour part of a stored value that is not a photo. */
internal fun lookColor(value: String): String = value.substringBefore("::")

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

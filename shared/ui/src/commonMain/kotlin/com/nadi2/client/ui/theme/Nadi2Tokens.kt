package com.nadi2.client.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Design values from the Nadi2 design tokens (the `ui-tokens` package the other Nadi2 apps use),
 * copied as values. The native apps follow the mobile palette, which follows the iOS system
 * design. Colours are written exactly as the tokens give them, `#RRGGBB` or `#RRGGBBAA`, and
 * parsed by [tokenColor], so they can be compared with the source line by line.
 */

/** The semantic palette: the same slot means the same thing in both themes. */
data class Nadi2Colors(
    val background: Color,
    /** Modals: a step lighter than the page. */
    val dialog: Color,
    val foreground: Color,
    val card: Color,
    val cardForeground: Color,
    val primary: Color,
    val primaryForeground: Color,
    val secondary: Color,
    val secondaryForeground: Color,
    val muted: Color,
    val mutedForeground: Color,
    /** Tertiary text: placeholders, timestamps. */
    val faintForeground: Color,
    val accent: Color,
    val accentForeground: Color,
    val destructive: Color,
    val destructiveFill: Color,
    val destructiveForeground: Color,
    val border: Color,
    val input: Color,
    val ring: Color,
    val sidebar: Color,
    val sidebarForeground: Color,
    val sidebarBorder: Color,
    val sidebarAccent: Color,
    val sidebarAccentForeground: Color,
    val link: Color,
    val success: Color,
    val warning: Color,
    /** Unread dot: the one blue in the inbox. */
    val unread: Color,
    /** Working dot on a busy bot's avatar: the one green. */
    val workingDot: Color,
    val overlay: Color,
    val isDark: Boolean,
)

val DarkColors = Nadi2Colors(
    background = tokenColor("#141414"),
    dialog = tokenColor("#1E1E1E"),
    foreground = tokenColor("#FFFFFF"),
    card = tokenColor("#202020"),
    cardForeground = tokenColor("#FFFFFF"),
    primary = tokenColor("#FFFFFF"),
    primaryForeground = tokenColor("#000000"),
    secondary = tokenColor("#7676803D"),
    secondaryForeground = tokenColor("#FFFFFF"),
    muted = tokenColor("#202020"),
    mutedForeground = tokenColor("#EBEBF599"),
    faintForeground = tokenColor("#EBEBF573"),
    accent = tokenColor("#78788052"),
    accentForeground = tokenColor("#FFFFFF"),
    destructive = tokenColor("#FF9592"),
    destructiveFill = tokenColor("#E5484D"),
    destructiveForeground = tokenColor("#FFFFFF"),
    border = tokenColor("#FCFCFC14"),
    input = tokenColor("#54545899"),
    ring = tokenColor("#3B82F6"),
    sidebar = tokenColor("#1E1E1E"),
    sidebarForeground = tokenColor("#FFFFFF"),
    sidebarBorder = tokenColor("#FCFCFC14"),
    sidebarAccent = tokenColor("#2B2B2E"),
    sidebarAccentForeground = tokenColor("#FFFFFF"),
    link = tokenColor("#459FFE"),
    success = tokenColor("#3FA266"),
    warning = tokenColor("#DB941E"),
    unread = tokenColor("#006CEB"),
    workingDot = tokenColor("#3FA266"),
    overlay = tokenColor("rgba(0, 0, 0, 0.28)"),
    isDark = true,
)

val LightColors = Nadi2Colors(
    background = tokenColor("#FCFCFC"),
    dialog = tokenColor("#FFFFFF"),
    foreground = tokenColor("#000000"),
    card = tokenColor("#EFEFEF"),
    cardForeground = tokenColor("#000000"),
    primary = tokenColor("#000000"),
    primaryForeground = tokenColor("#FFFFFF"),
    secondary = tokenColor("#7676801F"),
    secondaryForeground = tokenColor("#000000"),
    muted = tokenColor("#F2F2F1"),
    mutedForeground = tokenColor("#3C3C43B3"),
    faintForeground = tokenColor("#3C3C4394"),
    accent = tokenColor("#78788029"),
    accentForeground = tokenColor("#000000"),
    destructive = tokenColor("#CE2C31"),
    destructiveFill = tokenColor("#E5484D"),
    destructiveForeground = tokenColor("#FFFFFF"),
    border = tokenColor("#14141414"),
    input = tokenColor("#3C3C434A"),
    ring = tokenColor("#6C6C70"),
    sidebar = tokenColor("#F7F7F7"),
    sidebarForeground = tokenColor("#000000"),
    sidebarBorder = tokenColor("#14141414"),
    sidebarAccent = tokenColor("#FFFFFF"),
    sidebarAccentForeground = tokenColor("#000000"),
    link = tokenColor("#0C64C1"),
    success = tokenColor("#007041"),
    warning = tokenColor("#885A07"),
    unread = tokenColor("#006CEB"),
    workingDot = tokenColor("#3FA266"),
    overlay = tokenColor("rgba(0, 0, 0, 0.19)"),
    isDark = false,
)

/** Brand colours, the same in both themes. */
object Nadi2Brand {
    /** The one brand accent. */
    val accent: Color = tokenColor("#3DDC97")

    /** Brand ink: text or icons drawn on an [accent] fill. */
    val ink: Color = tokenColor("#0B0B0F")

    /** The ink of a drawn bot's eyes, on every body colour and in both themes. */
    val botEye: Color = tokenColor("#101014")

    /** Bot body colours, for bots that name none. */
    val botColors: List<Color> = listOf("#3EC5A8", "#F5A03C", "#6A6BF5", "#9B5CF6", "#3B82F6", "#F2622A", "#D9508A")
        .map(::tokenColor)
}

/** One text style of the type scale: size and line height in points, and weight. */
data class Nadi2TextStyle(val fontSize: Float, val lineHeight: Float, val fontWeight: Int = 400)

/** The native type scale on the system font, in points. iOS body text is 17/22. */
object Nadi2Type {
    val title = Nadi2TextStyle(22f, 26f, 600)
    val headline = Nadi2TextStyle(19f, 23f, 600)
    val cardTitle = Nadi2TextStyle(17f, 22f, 500)
    val body = Nadi2TextStyle(17f, 22f)
    val secondary = Nadi2TextStyle(15f, 19f)
    val caption = Nadi2TextStyle(14f, 18f)
    val footnote = Nadi2TextStyle(12f, 16f)

    /** Text grows with the system text size until body text reaches 23pt. */
    const val MAX_FONT_SCALE: Float = 23f / 17f
}

/** Sizes in points that every client draws with. */
object Nadi2Layout {
    val controlHeightXs = 24.dp
    val controlHeightSm = 28.dp
    val controlHeight = 32.dp
    val controlHeightLg = 36.dp
    val controlHeightXl = 48.dp

    /** The smallest control a finger can reliably hit. */
    val touchTarget = 44.dp

    val rowHeight = 52.dp
    val rowHeightCompact = 40.dp
}

/** Corner radii by what they round. A pill or circle rounds by half its height instead. */
object Nadi2Radius {
    val mark = 6.dp
    val control = 8.dp
    val inset = 10.dp
    val row = 12.dp
    val card = 14.dp
    val bubble = 18.dp
    val composer = 22.dp
    val sheet = 28.dp
}

/**
 * Spacing steps. The design tokens have no spacing scale yet, so these are a 4-point grid chosen
 * for this client, not values from the tokens.
 */
object Nadi2Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

internal val Nadi2TextStyle.sizeSp get() = fontSize.sp
internal val Nadi2TextStyle.lineHeightSp get() = lineHeight.sp

/**
 * Parses a token colour: `#RGB`, `#RRGGBB`, `#RRGGBBAA` (alpha last, as in CSS) or
 * `rgba(r, g, b, a)`.
 */
fun tokenColor(value: String): Color {
    val v = value.trim()
    if (v.startsWith("rgba(", ignoreCase = true) && v.endsWith(")")) {
        val parts = v.substring(5, v.length - 1).split(',').map { it.trim() }
        require(parts.size == 4) { "bad colour $value" }
        return Color(parts[0].toInt(), parts[1].toInt(), parts[2].toInt(), (parts[3].toFloat() * 255).roundToIntCompat())
    }
    require(v.startsWith('#')) { "bad colour $value" }
    val hex = v.substring(1)
    val full = when (hex.length) {
        3 -> hex.map { "$it$it" }.joinToString("") + "FF"
        6 -> hex + "FF"
        8 -> hex
        else -> throw IllegalArgumentException("bad colour $value")
    }
    val n = full.toLong(16)
    return Color(
        red = ((n shr 24) and 0xFF).toInt(),
        green = ((n shr 16) and 0xFF).toInt(),
        blue = ((n shr 8) and 0xFF).toInt(),
        alpha = (n and 0xFF).toInt(),
    )
}

private fun Float.roundToIntCompat(): Int = kotlin.math.round(this).toInt()

/** A bot's body colour from the colour the server sends, or one of the brand colours by name. */
fun botColor(color: String?, fallbackKey: String): Color =
    color?.let { runCatching { tokenColor(it) }.getOrNull() }
        ?: Nadi2Brand.botColors[(fallbackKey.hashCode() and Int.MAX_VALUE) % Nadi2Brand.botColors.size]

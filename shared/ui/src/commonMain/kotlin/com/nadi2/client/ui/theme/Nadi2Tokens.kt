package com.nadi2.client.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * Design values from the Nadi2 design tokens (the `ui-tokens` package the other Nadi2 apps use),
 * copied as values. The other apps keep two palettes, one for the phone app and one for the web
 * and desktop app. This client draws one merged palette on every platform: for each token it takes
 * whichever of the two values suits both (docs/design-system.md lists the choice and the reason for
 * each). Colours are written exactly as the tokens give them, `#RRGGBB` or `#RRGGBBAA`, and parsed
 * by [tokenColor], so they can be compared with the source line by line.
 */

/** The semantic palette: the same slot means the same thing in both themes. */
data class Nadi2Colors(
    val background: Color,
    /** Modals, sheets and the phone menu: a step lighter than the page in dark mode. */
    val dialog: Color,
    val foreground: Color,
    /** Filled groups (settings lists, banners, error cards). */
    val card: Color,
    val cardForeground: Color,
    /** Menus and popovers. */
    val popover: Color,
    /** The composer's fill and its hairline. */
    val glassFill: Color,
    val glassStroke: Color,
    val primary: Color,
    val primaryForeground: Color,
    /** A pointer over a primary button. */
    val primaryHover: Color,
    /** A primary button that cannot be pressed. */
    val primaryDisabled: Color,
    val secondary: Color,
    val secondaryForeground: Color,
    /** Your own messages in a group chat; in a bot's chat they take the bot's colour. */
    val chatUser: Color,
    val chatUserForeground: Color,
    /** The bot's message bubble, tracks and inset tiles. */
    val muted: Color,
    val mutedForeground: Color,
    /** Tertiary text: placeholders, timestamps. */
    val faintForeground: Color,
    /** Hover, pressed and the highlighted menu item. */
    val accent: Color,
    val accentForeground: Color,
    /** Destructive text. */
    val destructive: Color,
    /** Destructive buttons. */
    val destructiveFill: Color,
    val destructiveForeground: Color,
    val border: Color,
    /** Field outlines, the off track of a switch, the sheet handle. */
    val input: Color,
    val ring: Color,
    val sidebar: Color,
    val sidebarForeground: Color,
    val sidebarBorder: Color,
    /** The selected row of a sidebar or rail. */
    val sidebarAccent: Color,
    /** A pointer over a sidebar row: lighter than the selected row. */
    val sidebarHover: Color,
    val sidebarAccentForeground: Color,
    /** The computer's window behind its panels; the icon bar and the top strip sit straight on it. */
    val rail: Color,
    /** The chosen item of the icon bar. */
    val railAccent: Color,
    /** The line between the two panes of a split panel (the chat list and the chat; the Settings sections and the page). */
    val paneDivider: Color,
    /** The outline of a settings group (or a bot profile group) on a computer, and the lines between its rows. */
    val cardOutline: Color,
    val link: Color,
    /** The fill of the lit menu row on a computer, under white words. */
    val menuHighlight: Color,
    val success: Color,
    val warning: Color,
    /** "Working" in the chat list, a running step, and the "Writing" sparkle. */
    val statusWorking: Color,
    /** Unread dot: the one blue in the inbox. */
    val unread: Color,
    /** Working dot on a busy bot's avatar: the one green. */
    val workingDot: Color,
    /** The scrim behind menus, sheets and dialogs. */
    val overlay: Color,
    /** A saved page's icon tile: fill, edge and the lines drawn on its preview. */
    val pageTile: Color,
    val pageTileEdge: Color,
    val pageTileLine: Color,
    /** The top of the sky behind sign-in; it fades into [background]. */
    val skyTop: Color,
    val isDark: Boolean,
)

val LightColors = Nadi2Colors(
    background = tokenColor("#FFFFFF"),
    dialog = tokenColor("#FFFFFF"),
    foreground = tokenColor("#111214"),
    card = tokenColor("#EFEFEF"),
    cardForeground = tokenColor("#111214"),
    popover = tokenColor("#FFFFFF"),
    glassFill = tokenColor("#FFFFFF"),
    glassStroke = tokenColor("#14141416"),
    primary = tokenColor("#111214"),
    primaryForeground = tokenColor("#FFFFFF"),
    primaryHover = tokenColor("#2A2C32"),
    primaryDisabled = tokenColor("#11121426"),
    secondary = tokenColor("#7676801F"),
    secondaryForeground = tokenColor("#111214"),
    chatUser = tokenColor("#EBEDF1"),
    chatUserForeground = tokenColor("#111214"),
    muted = tokenColor("#F2F2F1"),
    mutedForeground = tokenColor("#5C616A"),
    faintForeground = tokenColor("#7C818A"),
    accent = tokenColor("#78788029"),
    accentForeground = tokenColor("#111214"),
    destructive = tokenColor("#CE2C31"),
    destructiveFill = tokenColor("#E5484D"),
    destructiveForeground = tokenColor("#FFFFFF"),
    border = tokenColor("#14141414"),
    input = tokenColor("#3C3C434A"),
    ring = tokenColor("#6C6C70"),
    sidebar = tokenColor("#F7F7F7"),
    sidebarForeground = tokenColor("#111214"),
    sidebarBorder = tokenColor("#14141414"),
    sidebarAccent = tokenColor("#1112140F"),
    sidebarHover = tokenColor("#78788029"),
    sidebarAccentForeground = tokenColor("#111214"),
    rail = tokenColor("#EDEDED"),
    railAccent = tokenColor("#DCDCDE"),
    paneDivider = tokenColor("#EAEAEC"),
    cardOutline = tokenColor("#14141414"),
    link = tokenColor("#0C64C1"),
    menuHighlight = tokenColor("#0C64C1"),
    success = tokenColor("#007041"),
    warning = tokenColor("#885A07"),
    statusWorking = tokenColor("#0C64C1"),
    unread = tokenColor("#006CEB"),
    workingDot = tokenColor("#3FA266"),
    overlay = tokenColor("rgba(0, 0, 0, 0.19)"),
    pageTile = tokenColor("#ECECEE"),
    pageTileEdge = tokenColor("#DADADD"),
    pageTileLine = tokenColor("#A1A1A6"),
    skyTop = tokenColor("#A9D2F5"),
    isDark = false,
)

val DarkColors = Nadi2Colors(
    background = tokenColor("#141414"),
    dialog = tokenColor("#1E1E1E"),
    foreground = tokenColor("#F2F3F5"),
    card = tokenColor("#202020"),
    cardForeground = tokenColor("#F2F3F5"),
    popover = tokenColor("#202020"),
    glassFill = tokenColor("#2C2C2E"),
    glassStroke = tokenColor("#FCFCFC26"),
    primary = tokenColor("#F2F3F5"),
    primaryForeground = tokenColor("#111214"),
    primaryHover = tokenColor("#D6D8DD"),
    primaryDisabled = tokenColor("#F2F3F521"),
    secondary = tokenColor("#7676803D"),
    secondaryForeground = tokenColor("#F2F3F5"),
    chatUser = tokenColor("#5C5C5C"),
    chatUserForeground = tokenColor("#FFFFFF"),
    muted = tokenColor("#202020"),
    mutedForeground = tokenColor("#A4A8B0"),
    faintForeground = tokenColor("#7C808A"),
    accent = tokenColor("#78788052"),
    accentForeground = tokenColor("#F2F3F5"),
    destructive = tokenColor("#FF9592"),
    destructiveFill = tokenColor("#E5484D"),
    destructiveForeground = tokenColor("#FFFFFF"),
    border = tokenColor("#FCFCFC14"),
    input = tokenColor("#54545899"),
    ring = tokenColor("#3B82F6"),
    sidebar = tokenColor("#1E1E1E"),
    sidebarForeground = tokenColor("#F2F3F5"),
    sidebarBorder = tokenColor("#FCFCFC14"),
    sidebarAccent = tokenColor("#2B2B2E"),
    sidebarHover = tokenColor("#78788052"),
    sidebarAccentForeground = tokenColor("#F2F3F5"),
    rail = tokenColor("#0F0F0F"),
    railAccent = tokenColor("#2B2B2E"),
    paneDivider = tokenColor("#262628"),
    cardOutline = tokenColor("#FCFCFC14"),
    link = tokenColor("#459FFE"),
    menuHighlight = tokenColor("#0C64C1"),
    success = tokenColor("#3FA266"),
    warning = tokenColor("#DB941E"),
    statusWorking = tokenColor("#459FFE"),
    unread = tokenColor("#006CEB"),
    workingDot = tokenColor("#3FA266"),
    overlay = tokenColor("rgba(0, 0, 0, 0.28)"),
    pageTile = tokenColor("#343434"),
    pageTileEdge = tokenColor("#414141"),
    pageTileLine = tokenColor("#626262"),
    skyTop = tokenColor("#0E1233"),
    isDark = true,
)

/**
 * The computer's light palette: [LightColors] with a soft grey page instead of white, measured
 * from a settings screen we like. The window is [Nadi2Colors.rail] `#E8E8EB`, its panels
 * [Nadi2Colors.background] `#F5F5F6`, and the fills that sat on white (the bot's bubble, your
 * bubble in a group, a selected row) are a step darker so they still show on the grey. Dialogs,
 * menus and the composer stay white. The phone keeps [LightColors].
 */
val DesktopLightColors = LightColors.copy(
    background = tokenColor("#F5F5F6"),
    chatUser = tokenColor("#E6E8ED"),
    muted = tokenColor("#EBEBED"),
    sidebarAccent = tokenColor("#EEEEF0"),
    sidebarHover = tokenColor("#F1F1F3"),
    rail = tokenColor("#E8E8EB"),
    paneDivider = tokenColor("#E5E5E6"),
    cardOutline = tokenColor("#E9E9EA"),
    pageTile = tokenColor("#EAEAEC"),
)

/**
 * The computer's dark palette: [DarkColors] with a solid group outline as easy to see on the
 * dark page as `#E9E9EA` is on the light one. The phone keeps [DarkColors].
 */
val DesktopDarkColors = DarkColors.copy(
    sidebarHover = tokenColor("#232325"),
    cardOutline = tokenColor("#2C2C2E"),
)

/** The palette for [dark] or light on [formFactor]: the computer has its own grey page, the phone stays white. */
fun nadi2Colors(dark: Boolean, formFactor: Nadi2FormFactor): Nadi2Colors = when (formFactor) {
    Nadi2FormFactor.DESKTOP -> if (dark) DesktopDarkColors else DesktopLightColors
    else -> if (dark) DarkColors else LightColors
}

/** Brand colours, the same in both themes. */
object Nadi2Brand {
    /** The one brand accent: the ring around the logo tile in dark mode. */
    val accent: Color = tokenColor("#3DDC97")

    /** Brand ink: the logo tile, and text or icons drawn on an [accent] fill. */
    val ink: Color = tokenColor("#0B0B0F")

    /** The ink of a drawn bot's eyes, on every body colour and in both themes. */
    val botEye: Color = tokenColor("#101014")

    /** Bot body colours, for bots that name none. The only hues in the app's chrome. */
    /** The colours the New bot form offers, as the `#RRGGBB` values the server stores. */
    val botColorValues: List<String> = listOf("#3EC5A8", "#F5A03C", "#6A6BF5", "#9B5CF6", "#3B82F6", "#F2622A", "#D9508A")

    val botColors: List<Color> = botColorValues.map(::tokenColor)

    /** The bars on a saved page's preview. */
    val pageIconBars: List<Color> = listOf("#489D61", "#E7712E", "#BC3B3D", "#3E82F3").map(::tokenColor)
}

/** The sky drawn behind sign-in: night in dark mode, day in light mode. */
object Nadi2Sky {
    val star: Color = tokenColor("#E8EEFF")
    val moon: Color = tokenColor("#F6F0D8")
    val sun: Color = tokenColor("#FFC93D")
    val sunGlow: Color = tokenColor("#FFC23D73")
    val cloud: Color = tokenColor("#FFFFFF")

    /** How far down the screen the sky has faded into the page, as a share of the height. */
    const val FADE_END: Float = 0.78f
}

/** Corner radii by what they round. A pill or circle rounds by half its height instead. */
object Nadi2Radius {
    val mark = 6.dp
    val control = 8.dp
    val inset = 10.dp
    val row = 12.dp
    val card = 14.dp

    /** A settings group on a phone, and the large dialogs on a computer. */
    val group = 16.dp
    val bubble = 18.dp
    val dialog = 20.dp
    val composer = 22.dp

    /** A panel of the computer's window: the split panel (a sidebar and its page), a page, the inspector. */
    val panel = 12.dp

    /** A saved page's card. */
    val pageCard = 24.dp
    val sheet = 28.dp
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

    /** The bar at the top of a phone screen or of a panel. */
    val topBarHeight = 52.dp

    /** The strip across the top of the computer's window; on a Mac it takes the title bar's place. */
    val windowStripHeight = 44.dp

    /** The space between the panels of the computer's window, and from them to its edges. */
    val panelGap = 8.dp

    /** Lines between and around surfaces. Separation is surface colour and this hairline, not shadow. */
    val hairline = 1.dp

    /** The desktop Theme row's System, Light and Dark control. */
    val themeControlWidth = 300.dp

    /** The transcript and composer never grow wider than this. */
    val threadMaxWidth = 720.dp
}

/** Spacing steps on the 4-point grid the tokens use. */
object Nadi2Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/** Motion durations in milliseconds; everything eases out. */
object Nadi2Motion {
    const val DIALOG_MS: Int = 100
    const val COLOR_MS: Int = 150
    const val PANEL_MS: Int = 200
}

/**
 * Parses a token colour: `#RGB`, `#RRGGBB`, `#RRGGBBAA` (alpha last, as in CSS) or
 * `rgba(r, g, b, a)`.
 */
fun tokenColor(value: String): Color {
    val v = value.trim()
    if (v.startsWith("rgba(", ignoreCase = true) && v.endsWith(")")) {
        val parts = v.substring(5, v.length - 1).split(',').map { it.trim() }
        require(parts.size == 4) { "bad colour $value" }
        return Color(parts[0].toInt(), parts[1].toInt(), parts[2].toInt(), kotlin.math.round(parts[3].toFloat() * 255).toInt())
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

/** A bot's body colour from the colour the server sends, or one of the brand colours by name. */
fun botColor(color: String?, fallbackKey: String): Color =
    color?.let { runCatching { tokenColor(it) }.getOrNull() }
        ?: Nadi2Brand.botColors[(fallbackKey.hashCode() and Int.MAX_VALUE) % Nadi2Brand.botColors.size]

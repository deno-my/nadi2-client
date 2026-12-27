package com.nadi2.client.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * Design values from the Nadi2 design tokens (the `ui-tokens` package the other Nadi2 apps use),
 * copied as values. The other apps keep two palettes, one for the phone app and one for the web
 * and desktop app. This client starts from one merged palette: for each token it takes whichever of
 * the two values suits both (docs/design-system.md lists the choice and the reason for each). Dark
 * mode is that palette on every platform; in light mode a computer has [DesktopLightColors]. Colours
 * are written exactly as the tokens give them, `#RRGGBB` or `#RRGGBBAA`, and parsed by [tokenColor],
 * so they can be compared with the source line by line.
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
    /** A round button or the search pill floating over the page: its fill and its hairline. The composer takes the same. */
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
    /** Tracks and inset tiles. */
    val muted: Color,
    val mutedForeground: Color,
    /** Tertiary text: placeholders, timestamps. Quieter than [mutedForeground], and still 4.5:1 on the page, a card and a row under the pointer. */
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
    /** What went well, as words and icons, also on a tint of itself. */
    val success: Color,
    /** Behind a white thumb or tick, where [success] is too light in dark mode. */
    val successFill: Color,
    val warning: Color,
    /** "Working…" in the chat list, a running step, and the "Writing" sparkle. */
    val statusWorking: Color,
    /** Unread dot: the one blue in the inbox. */
    val unread: Color,
    /** Working dot on a busy bot's avatar: the one green. */
    val workingDot: Color,
    /** The star of the computer bots use by default: its inside and its outline, the web app's yellows. */
    val defaultStar: Color,
    val defaultStarEdge: Color,
    /** The scrim behind menus, sheets and dialogs. */
    val overlay: Color,
    /** A saved page's icon tile: fill, edge and the lines drawn on its preview. */
    val pageTile: Color,
    val pageTileEdge: Color,
    val pageTileLine: Color,
    /** The top of the sky behind sign-in; it fades into [background]. */
    val skyTop: Color,
    val isDark: Boolean,
    /** The bot's message bubble: [muted] on a phone in light mode, white on a computer there, and darker than [muted] in dark mode. */
    val botBubble: Color = muted,
    /** A bubble in the conversation between two bots, and a file's card on the page: white on a computer in light mode, as [botBubble] is. */
    val peerBubble: Color = muted,
    val fileCard: Color = card,
    /** An item on the Kanban: white in light mode, and in dark mode lighter than its column, [muted]. */
    val boardCard: Color = glassFill,
    /** A column of a computer's Kanban, and the outline of a card at rest. A phone has no columns: its cards are on the page. */
    val boardColumn: Color = muted,
    val boardCardOutline: Color = cardOutline,
    /** The composer's fill and its hairline: the round buttons' in every palette. Solid on every device. */
    val composerFill: Color = glassFill,
    val composerStroke: Color = glassStroke,
    /** A search field on the page: in light mode [secondary] on a phone and white on a computer, in dark mode [accent]. */
    val searchFill: Color = secondary,
    /** [faintForeground] on the selected row, whose fill on a computer in light mode is too dark for it. */
    val sidebarAccentFaint: Color = faintForeground,
)

val LightColors = Nadi2Colors(
    background = tokenColor("#FAFAFB"),
    dialog = tokenColor("#FFFFFF"),
    foreground = tokenColor("#26282C"),
    card = tokenColor("#EFEFEF"),
    cardForeground = tokenColor("#26282C"),
    popover = tokenColor("#FFFFFF"),
    glassFill = tokenColor("#FFFFFF"),
    glassStroke = tokenColor("#14141416"),
    primary = tokenColor("#111214"),
    primaryForeground = tokenColor("#FFFFFF"),
    primaryHover = tokenColor("#2A2C32"),
    primaryDisabled = tokenColor("#11121426"),
    secondary = tokenColor("#7676801F"),
    secondaryForeground = tokenColor("#26282C"),
    chatUser = tokenColor("#EBEDF1"),
    chatUserForeground = tokenColor("#26282C"),
    muted = tokenColor("#F1F1F3"),
    mutedForeground = tokenColor("#555A63"),
    faintForeground = tokenColor("#676C75"),
    accent = tokenColor("#78788029"),
    accentForeground = tokenColor("#26282C"),
    destructive = tokenColor("#B51721"),
    destructiveFill = tokenColor("#D93A40"),
    destructiveForeground = tokenColor("#FFFFFF"),
    border = tokenColor("#14141414"),
    input = tokenColor("#3C3C434A"),
    ring = tokenColor("#6C6C70"),
    sidebar = tokenColor("#F7F7F7"),
    sidebarForeground = tokenColor("#26282C"),
    sidebarBorder = tokenColor("#14141414"),
    sidebarAccent = tokenColor("#26282C0F"),
    sidebarHover = tokenColor("#78788029"),
    sidebarAccentForeground = tokenColor("#26282C"),
    rail = tokenColor("#EDEDED"),
    railAccent = tokenColor("#DCDCDE"),
    paneDivider = tokenColor("#EAEAEC"),
    cardOutline = tokenColor("#14141414"),
    link = tokenColor("#0C64C1"),
    menuHighlight = tokenColor("#0C64C1"),
    success = tokenColor("#006A3C"),
    successFill = tokenColor("#007041"),
    warning = tokenColor("#7F5303"),
    statusWorking = tokenColor("#0C64C1"),
    unread = tokenColor("#006CEB"),
    workingDot = tokenColor("#3FA266"),
    defaultStar = tokenColor("#FDC700"),
    defaultStarEdge = tokenColor("#F0B100"),
    overlay = tokenColor("rgba(0, 0, 0, 0.19)"),
    pageTile = tokenColor("#ECECEE"),
    pageTileEdge = tokenColor("#DADADD"),
    pageTileLine = tokenColor("#A1A1A6"),
    skyTop = tokenColor("#A9D2F5"),
    isDark = false,
)

/**
 * The looks a Kanban can have in dark mode: its cards' fill and outline, and its columns' fill. Not parsed by
 * [tokenColor], as [DarkColors] needs a look while this file's values are still being made.
 */
enum class DarkBoardLook(val card: Color, val cardOutline: Color, val column: Color) {
    /** Cards lighter than their column. */
    LIGHT_CARDS(card = Color(0xFF2C2C2E), cardOutline = Color(0xFF2C2C2E), column = Color(0xFF222326)),

    /** Cards in the bot bubble's shade, on columns darker than the page. */
    DARK_COLUMNS(card = Color(0xFF1D1E21), cardOutline = Color(0xFF2C2C2E), column = Color(0xFF101113)),

    /** The same cards on the usual columns, told apart by a lighter outline. */
    OUTLINED_CARDS(card = Color(0xFF1D1E21), cardOutline = Color(0xFF3A3B40), column = Color(0xFF222326)),
}

/** The look dark mode has. Change it here to switch every device. */
val CurrentDarkBoardLook: DarkBoardLook = DarkBoardLook.LIGHT_CARDS

/** This palette with its Kanban in [look]; a light palette stays as it is. */
fun Nadi2Colors.withBoardLook(look: DarkBoardLook): Nadi2Colors =
    if (isDark) copy(boardCard = look.card, boardCardOutline = look.cardOutline, boardColumn = look.column) else this

/** The dark palette of every device: the phone and the computer look the same in dark mode. */
val DarkColors = Nadi2Colors(
    background = tokenColor("#17181A"),
    dialog = tokenColor("#1E1E1E"),
    foreground = tokenColor("#E3E5E8"),
    card = tokenColor("#222326"),
    cardForeground = tokenColor("#E3E5E8"),
    popover = tokenColor("#222326"),
    glassFill = tokenColor("#202124"),
    glassStroke = tokenColor("#FCFCFC1F"),
    primary = tokenColor("#F2F3F5"),
    primaryForeground = tokenColor("#111214"),
    primaryHover = tokenColor("#D6D8DD"),
    primaryDisabled = tokenColor("#F2F3F521"),
    secondary = tokenColor("#7676803D"),
    secondaryForeground = tokenColor("#E3E5E8"),
    chatUser = tokenColor("#5C5C5C"),
    chatUserForeground = tokenColor("#FFFFFF"),
    muted = tokenColor("#222326"),
    mutedForeground = tokenColor("#A4A8B0"),
    faintForeground = tokenColor("#8E939D"),
    accent = tokenColor("#78788052"),
    accentForeground = tokenColor("#E3E5E8"),
    destructive = tokenColor("#FF9592"),
    destructiveFill = tokenColor("#D93A40"),
    destructiveForeground = tokenColor("#FFFFFF"),
    border = tokenColor("#FCFCFC14"),
    input = tokenColor("#54545899"),
    ring = tokenColor("#3B82F6"),
    sidebar = tokenColor("#1E1E1E"),
    sidebarForeground = tokenColor("#E3E5E8"),
    sidebarBorder = tokenColor("#FCFCFC14"),
    sidebarAccent = tokenColor("#2B2B2E"),
    sidebarHover = tokenColor("#232325"),
    sidebarAccentForeground = tokenColor("#E3E5E8"),
    rail = tokenColor("#0F0F0F"),
    railAccent = tokenColor("#2B2B2E"),
    paneDivider = tokenColor("#262628"),
    // As easy to see on the dark page as #E9E9EA is on a light one.
    cardOutline = tokenColor("#2C2C2E"),
    link = tokenColor("#459FFE"),
    menuHighlight = tokenColor("#0C64C1"),
    success = tokenColor("#4BAD70"),
    successFill = tokenColor("#3FA266"),
    warning = tokenColor("#DB941E"),
    statusWorking = tokenColor("#459FFE"),
    unread = tokenColor("#006CEB"),
    workingDot = tokenColor("#3FA266"),
    defaultStar = tokenColor("#FDC700"),
    defaultStarEdge = tokenColor("#F0B100"),
    overlay = tokenColor("rgba(0, 0, 0, 0.28)"),
    pageTile = tokenColor("#343434"),
    pageTileEdge = tokenColor("#414141"),
    pageTileLine = tokenColor("#626262"),
    skyTop = tokenColor("#0E1233"),
    isDark = true,
    botBubble = tokenColor("#1D1E21"),
    // The same as the accent.
    searchFill = tokenColor("#78788052"),
).withBoardLook(CurrentDarkBoardLook)

/**
 * The computer's light palette: a soft grey page in a grey window, [Nadi2Colors.rail] `#E5E5E8`, with
 * white bubbles, file cards, search and composer on it. The fills, outlines and quieter greys that stand on the
 * page are a step darker than in [LightColors], so they show on it as well as they do on the phone's.
 */
val DesktopLightColors = LightColors.copy(
    background = tokenColor("#F3F3F5"),
    card = tokenColor("#E9E9EC"),
    muted = tokenColor("#E9E9EC"),
    mutedForeground = tokenColor("#52575F"),
    faintForeground = tokenColor("#646972"),
    chatUser = tokenColor("#DFE1E7"),
    sidebarAccent = tokenColor("#DADADB"),
    sidebarAccentFaint = tokenColor("#5B6069"),
    sidebarHover = tokenColor("#E8E8EA"),
    rail = tokenColor("#E5E5E8"),
    railAccent = tokenColor("#D9D9DC"),
    paneDivider = tokenColor("#DEDEE0"),
    cardOutline = tokenColor("#E2E2E4"),
    statusWorking = tokenColor("#0A5AB0"),
    workingDot = tokenColor("#2F8A54"),
    pageTile = tokenColor("#E3E3E6"),
    botBubble = tokenColor("#FFFFFF"),
    peerBubble = tokenColor("#FFFFFF"),
    fileCard = tokenColor("#FFFFFF"),
    // Its own muted and cardOutline: a copy keeps the phone's.
    boardColumn = tokenColor("#E9E9EC"),
    boardCardOutline = tokenColor("#E2E2E4"),
    searchFill = tokenColor("#FFFFFF"),
)

/** The palette for [dark] or light on [formFactor]: dark is one for all, and a computer's light one has a grey page. */
fun nadi2Colors(dark: Boolean, formFactor: Nadi2FormFactor): Nadi2Colors = when {
    dark -> DarkColors
    formFactor == Nadi2FormFactor.DESKTOP -> DesktopLightColors
    else -> LightColors
}

/** Brand colours, the same in both themes. */
object Nadi2Brand {
    /** The one brand accent: the ring around the logo's tile beside the name in dark mode. */
    val accent: Color = tokenColor("#6366F1")

    /** The logo's tile. */
    val tile: Color = tokenColor("#4338CA")

    /** The name beside the logo, in light mode. */
    val nameInk: Color = tokenColor("#0B0B0F")

    /**
     * The colours the New bot form offers: the web app's eleven, in its order, as the `#RRGGBB`
     * values the server stores. They are drawn calmer (see [softBotColor]).
     */
    val botColorValues: List<String> =
        listOf("#FFFFFF", "#A97EFE", "#00C972", "#FF781C", "#1CC3B0", "#2A92FE", "#FFAF38", "#A27952", "#FF3E51", "#FF5EB1", "#94A3B8")

    /** What a new bot starts with: violet, the web app's default. */
    const val DEFAULT_BOT_COLOR: String = "#A97EFE"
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
    val pageCard = 14.dp
    val sheet = 28.dp

    /** The phone's chat screen while it is moved aside for the menu: the corner of an iPhone's display. */
    val screen = 47.dp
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

    /** On a computer the transcript and composer never grow wider than this, as on the web (60rem). [Nadi2Dimens] has it for each form factor. */
    val threadMaxWidth = 960.dp

    /** On a computer no message is wider than this, as on the web (39rem). */
    val bubbleMaxWidth = 624.dp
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

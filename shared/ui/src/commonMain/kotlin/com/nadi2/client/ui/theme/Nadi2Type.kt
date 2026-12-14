package com.nadi2.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.inter_variable
import org.jetbrains.compose.resources.Font

/**
 * How the app is used on this device, which sets the type scale and control sizes. Colours are
 * the same for both.
 */
enum class Nadi2FormFactor {
    /** Phones and tablets: the iOS-sized scale (body 17/22) and 44-point touch targets. */
    TOUCH,

    /** Computers: the web and desktop scale (body 14/20) and 32-point controls. */
    DESKTOP,
}

/** The form factor this platform defaults to: touch on Android and iOS, desktop on the JVM and web. */
expect val platformFormFactor: Nadi2FormFactor

/** One text style of a type scale: size and line height in points, weight, and tracking in em. */
data class Nadi2TextStyle(
    val fontSize: Float,
    val lineHeight: Float,
    val fontWeight: Int = 400,
    val letterSpacingEm: Float = BODY_TRACKING_EM,
) {
    companion object {
        /** Inter is tracked in slightly at every size, as the web app does. */
        const val BODY_TRACKING_EM: Float = -0.011f
    }
}

/** A whole type scale. The roles are the same on every platform; their sizes are not. */
data class Nadi2TypeScale(
    /** Large page titles (Settings) and the brand name on sign-in. */
    val largeTitle: Nadi2TextStyle,
    val title: Nadi2TextStyle,
    val headline: Nadi2TextStyle,
    val cardTitle: Nadi2TextStyle,
    val body: Nadi2TextStyle,
    val secondary: Nadi2TextStyle,
    /** The words in buttons, fields, menus and settings rows; smaller than [body] on a computer. */
    val control: Nadi2TextStyle,
    /** The words in a small button. */
    val controlSmall: Nadi2TextStyle,
    val caption: Nadi2TextStyle,
    val footnote: Nadi2TextStyle,
    /** Code, in the platform's monospace font. */
    val mono: Nadi2TextStyle,
)

/** The type scales from the design tokens, in points. */
object Nadi2Type {
    /** The phone scale (`typeScale` in the tokens): iOS body text is 17/22. */
    val Touch = Nadi2TypeScale(
        largeTitle = Nadi2TextStyle(30f, 36f, 600, -0.02f),
        title = Nadi2TextStyle(22f, 26f, 600),
        headline = Nadi2TextStyle(19f, 23f, 600),
        cardTitle = Nadi2TextStyle(17f, 22f, 500),
        body = Nadi2TextStyle(17f, 22f),
        secondary = Nadi2TextStyle(15f, 19f),
        control = Nadi2TextStyle(17f, 22f),
        controlSmall = Nadi2TextStyle(15f, 19f),
        caption = Nadi2TextStyle(14f, 18f),
        footnote = Nadi2TextStyle(12f, 16f),
        mono = Nadi2TextStyle(14f, 20f, letterSpacingEm = 0f),
    )

    /** The web and desktop scale: body 14/20, heading3 17/24, heading2 22/28. */
    val Desktop = Nadi2TypeScale(
        largeTitle = Nadi2TextStyle(26f, 32f, 600, -0.015f),
        title = Nadi2TextStyle(22f, 28f, 600, -0.012f),
        headline = Nadi2TextStyle(17f, 24f, 600, -0.008f),
        cardTitle = Nadi2TextStyle(15f, 22f, 500),
        body = Nadi2TextStyle(14f, 20f),
        secondary = Nadi2TextStyle(13f, 18f),
        control = Nadi2TextStyle(13f, 18f),
        controlSmall = Nadi2TextStyle(12f, 16f),
        caption = Nadi2TextStyle(12f, 16f),
        footnote = Nadi2TextStyle(11f, 16f),
        mono = Nadi2TextStyle(13f, 18f, letterSpacingEm = 0f),
    )

    fun scale(formFactor: Nadi2FormFactor): Nadi2TypeScale = when (formFactor) {
        Nadi2FormFactor.TOUCH -> Touch
        Nadi2FormFactor.DESKTOP -> Desktop
    }

    /** Text grows with the system text size until body text reaches 23pt. */
    const val MAX_FONT_SCALE: Float = 23f / 17f

    /** Regular text on a computer is drawn a touch heavier (420), as the web app does on macOS. */
    const val DESKTOP_REGULAR_WEIGHT: Int = 420
}

/** The text styles of the current theme, ready for `Text(style = ...)`. */
data class Nadi2TextStyles(
    val largeTitle: TextStyle,
    val title: TextStyle,
    val headline: TextStyle,
    val cardTitle: TextStyle,
    val body: TextStyle,
    val secondary: TextStyle,
    val control: TextStyle,
    val controlSmall: TextStyle,
    val caption: TextStyle,
    val footnote: TextStyle,
    val mono: TextStyle,
)

/** Inter, the one bundled typeface, as a variable font at each weight the scale uses. */
@Composable
fun interFontFamily(formFactor: Nadi2FormFactor): FontFamily {
    val regular = if (formFactor == Nadi2FormFactor.DESKTOP) Nadi2Type.DESKTOP_REGULAR_WEIGHT else 400
    val fonts = listOf(400, 500, 600, 700).map { weight ->
        val drawn = if (weight == 400) regular else weight
        Font(
            Res.font.inter_variable,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(drawn)),
        )
    }
    return remember(fonts) { FontFamily(fonts) }
}

/** The scale as Compose text styles on the given font family. */
fun Nadi2TypeScale.toTextStyles(family: FontFamily): Nadi2TextStyles = Nadi2TextStyles(
    largeTitle = largeTitle.toTextStyle(family),
    title = title.toTextStyle(family),
    headline = headline.toTextStyle(family),
    cardTitle = cardTitle.toTextStyle(family),
    body = body.toTextStyle(family),
    secondary = secondary.toTextStyle(family),
    control = control.toTextStyle(family),
    controlSmall = controlSmall.toTextStyle(family),
    caption = caption.toTextStyle(family),
    footnote = footnote.toTextStyle(family),
    mono = mono.toTextStyle(FontFamily.Monospace),
)

/** A Compose text style from a token style. Line heights sit the text in the middle of the line. */
fun Nadi2TextStyle.toTextStyle(family: FontFamily? = null): TextStyle = TextStyle(
    fontFamily = family,
    fontSize = fontSize.sp,
    lineHeight = lineHeight.sp,
    fontWeight = FontWeight(fontWeight),
    letterSpacing = letterSpacingEm.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

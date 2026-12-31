package com.nadi2.client.ui.drawings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.CodeBlock
import com.nadi2.client.ui.components.LocalOnCopied
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.quotable
import com.nadi2.client.ui.components.rememberQuotable
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.quotes.TextPlace
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_diagram
import com.nadi2.client.ui.resources.chat_diagram_copy
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.ceil
import kotlin.math.floor
import org.jetbrains.compose.resources.stringResource

/** The tag `appendInlineContent` gives its text, which [formulaContent] looks for. */
internal const val INLINE_CONTENT_TAG = "androidx.compose.foundation.text.inlineContent"
private const val INLINE_FORMULA = "formula:"
private const val DISPLAY_FORMULA = "display-formula:"

/** Adds [math], which [source] wrote: its picture where [formulaContent] has one, else [source]. */
internal fun AnnotatedString.Builder.appendFormula(math: MathSpan, source: String) =
    appendInlineContent((if (math.display) DISPLAY_FORMULA else INLINE_FORMULA) + math.tex, source)

/** Halfway between the top and the foot of a line of Inter, over its baseline, in ems: what `TextCenter` lines up with. */
private const val TEXT_CENTRE = 0.364f

/** A formula inside a line gets smaller rather than run out of its bubble. */
private val WIDEST_INLINE_TOUCH = 260.dp
private val WIDEST_INLINE_DESKTOP = 480.dp

/** Black on white turned into [color] on nothing: the darker the picture, the more of [color]. */
private fun inkFilter(color: Color) = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0f, 0f, 0f, 0f, color.red * 255,
            0f, 0f, 0f, 0f, color.green * 255,
            0f, 0f, 0f, 0f, color.blue * 255,
            -0.2126f, -0.7152f, -0.0722f, 0f, 255f,
        ),
    ),
)

@Composable
private fun FormulaImage(drawn: FormulaPicture, color: Color, description: String?, modifier: Modifier) {
    val painter = remember(drawn) {
        val left = floor(drawn.box.x * drawn.scale).toInt()
        val top = floor(drawn.box.y * drawn.scale).toInt()
        BitmapPainter(
            drawn.picture, IntOffset(left, top),
            IntSize(
                ceil(drawn.box.width * drawn.scale).toInt().coerceIn(1, drawn.picture.width - left),
                ceil(drawn.box.height * drawn.scale).toInt().coerceIn(1, drawn.picture.height - top),
            ),
            FilterQuality.Medium,
        )
    }
    Image(painter, description, modifier, colorFilter = remember(color) { inkFilter(color) })
}

/** The pictures of the formulas in [text], for a `Text` in [style] and [color]. Those not drawn yet stay as their source. */
@Composable
internal fun formulaContent(text: AnnotatedString, style: TextStyle, color: Color): Map<String, InlineTextContent> {
    val drawings = LocalMessageDrawings.current ?: return emptyMap()
    val density = LocalDensity.current
    val size = with(density) { style.fontSize.toDp().value }
    val formulas = remember(text, size) {
        text.getStringAnnotations(INLINE_CONTENT_TAG, 0, text.length).map { it.item }.distinct().mapNotNull { id ->
            when {
                id.startsWith(INLINE_FORMULA) -> id to Formula(id.removePrefix(INLINE_FORMULA), display = false, size)
                id.startsWith(DISPLAY_FORMULA) -> id to Formula(id.removePrefix(DISPLAY_FORMULA), display = true, size)
                else -> null
            }
        }
    }
    if (formulas.isEmpty()) return emptyMap()
    LaunchedEffect(drawings, formulas) { drawings.want(formulas.map { it.second }, density.density) }
    val widest = if (Nadi2Theme.isDesktop) WIDEST_INLINE_DESKTOP else WIDEST_INLINE_TOUCH
    return formulas.mapNotNull { (id, formula) ->
        val drawn = drawings.formula(formula) ?: return@mapNotNull null
        val fit = (widest.value / drawn.box.width).coerceAtMost(1f)
        val width = drawn.box.width * fit
        val height = drawn.box.height * fit
        // The line's own centre must fall at the middle of the space, so that the baselines meet.
        val centre = (if (formula.display) height / 2 else drawn.box.baseline * fit) - if (formula.display) 0f else size * TEXT_CENTRE
        val half = maxOf(centre, height - centre)
        id to InlineTextContent(with(density) { Placeholder(width.dp.toSp(), (half * 2).dp.toSp(), PlaceholderVerticalAlign.TextCenter) }) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                FormulaImage(drawn, color, null, Modifier.offset(y = (half - centre).dp).requiredSize(width.dp, height.dp))
            }
        }
    }.toMap()
}

/** A formula on lines of its own: centred, scrolling sideways when it is wider than the message. */
@Composable
internal fun FormulaBlock(tex: String, source: AnnotatedString) {
    val colors = Nadi2Theme.colors
    val style = Nadi2Theme.type.body
    val drawings = LocalMessageDrawings.current
    val density = LocalDensity.current
    val formula = Formula(tex, display = true, with(density) { style.fontSize.toDp().value })
    LaunchedEffect(drawings, formula) { drawings?.want(listOf(formula), density.density) }
    val drawn = drawings?.formula(formula)
    if (drawn == null) {
        val spot = rememberQuotable(source)
        Text(source, Modifier.quotable(spot), color = colors.foreground, style = style, onTextLayout = { spot?.layout = it })
    } else {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                FormulaImage(drawn, colors.foreground, tex, Modifier.size(drawn.box.width.dp, drawn.box.height.dp))
            }
        }
    }
}

/** A diagram gets smaller to fit its bubble down to this; after that it scrolls sideways, so its words can be read. */
private const val SMALLEST_DIAGRAM = 0.8f

/** A Mermaid diagram, or its [source] in a code block while it is drawn and when it cannot be. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
internal fun DiagramBlock(source: String, place: TextPlace? = null) {
    val colors = Nadi2Theme.colors
    val dark = colors.isDark
    val clipboard = LocalClipboardManager.current
    val onCopied = LocalOnCopied.current
    val drawings = LocalMessageDrawings.current
    val density = LocalDensity.current.density
    var drawn by remember(drawings, source, colors) { mutableStateOf(drawings?.diagram(source, colors)) }
    LaunchedEffect(drawings, source, colors) {
        if (drawn == null && source.isNotBlank()) drawn = drawings?.drawDiagram(source, colors, dark, density)
    }
    val picture = drawn
    if (picture == null) {
        CodeBlock(source, "mermaid", onCopy = { clipboard.setText(AnnotatedString(source)) }, place)
        return
    }
    val shape = RoundedCornerShape(Nadi2Radius.inset)
    val name = stringResource(Res.string.chat_diagram)
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.card).hairline(colors.border, shape)) {
        Row(
            Modifier.fillMaxWidth().padding(start = Nadi2Spacing.md, end = Nadi2Spacing.xs, top = Nadi2Spacing.xs, bottom = Nadi2Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DisableSelection { Text(name, Modifier.weight(1f), color = colors.mutedForeground, style = Nadi2Theme.type.footnote) }
            Nadi2IconButton(Nadi2Icons.Copy, stringResource(Res.string.chat_diagram_copy), {
                clipboard.setText(AnnotatedString(source))
                onCopied()
            }, tint = colors.mutedForeground, iconSize = 14.dp, size = Nadi2Layout.controlHeightSm, square = true)
        }
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(Nadi2Spacing.md), contentAlignment = Alignment.Center) {
            val width = minOf(picture.box.width, maxOf(maxWidth.value, picture.box.width * SMALLEST_DIAGRAM))
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                Image(
                    remember(picture) { BitmapPainter(picture.picture, filterQuality = FilterQuality.Medium) },
                    picture.box.title ?: name,
                    Modifier.size(width.dp, (picture.box.height * width / picture.box.width).dp),
                )
            }
        }
    }
}

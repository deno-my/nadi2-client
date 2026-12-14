package com.nadi2.client.ui.pages

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.components.PageCardLabel
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.page_open
import com.nadi2.client.ui.resources.page_preview_failed
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private val CardMaxWidth = 560.dp

/** The preview's height to its width, as in the web app and the mobile app. */
private const val PREVIEW_RATIO = 630f / 1200f
private const val DESKTOP_SCALE = 0.75f
private const val TOUCH_SCALE = 0.6f

/** How far down a computer's card scrolls, in points; a longer page is cut there. */
private const val TALLEST = 1200

/** How long a card keeps a new width before its page is drawn again for it. */
private const val RESIZE_REST_MS = 300L

private sealed interface Shown {
    data object Loading : Shown

    data object Failed : Shown

    data class Ready(val preview: PagePreview) : Shown
}

/**
 * A page the bot saved, with the top of the page as it looks over its title and when it was
 * [updated]. On a computer the wheel scrolls the page in the card. A click anywhere opens it.
 */
@Composable
internal fun PagePreviewCard(page: MessagePart.Page, previews: ChatPagePreviews, updated: String?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.pageCard)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier
            .widthIn(max = CardMaxWidth)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.dialog)
            .hoverable(interaction)
            .clickable(interaction, indication = null, onClickLabel = stringResource(Res.string.page_open, page.title), role = Role.Button, onClick = onOpen)
            // Over the picture, which reaches the card's edges.
            .drawOutline(colors.border, Nadi2Radius.pageCard),
    ) {
        Preview(page, previews, hovered)
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
        Row(
            Modifier
                .fillMaxWidth()
                .height(if (Nadi2Theme.isDesktop) 59.dp else 63.dp)
                .background(if (hovered || focused || pressed) colors.foreground.copy(alpha = 0.045f) else Color.Transparent)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { PageCardLabel(page.title, updated, Modifier.weight(1f)) }
    }
}

@Composable
private fun Preview(page: MessagePart.Page, previews: ChatPagePreviews, hovered: Boolean) {
    val desktop = Nadi2Theme.isDesktop
    val density = LocalDensity.current.density
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth.value.roundToInt()
        val visible = (width * PREVIEW_RATIO).roundToInt()
        val size = PagePreviewSize(width, visible, if (desktop) TALLEST else visible, if (desktop) DESKTOP_SCALE else TOUCH_SCALE, density)
        var shown by remember(page, previews) { mutableStateOf(previews.kept(page, size)?.let(Shown::Ready) ?: Shown.Loading) }
        LaunchedEffect(page, previews, size) {
            val before = shown
            // A picture for another width stays, stretched, until the new one is here.
            if (before is Shown.Ready && previews.kept(page, size) == null) delay(RESIZE_REST_MS)
            shown = previews.preview(page, size)?.let(Shown::Ready) ?: before as? Shown.Ready ?: Shown.Failed
        }
        Box(Modifier.fillMaxWidth().height(visible.dp)) {
            when (val now = shown) {
                Shown.Loading -> Skeleton(desktop)
                Shown.Failed -> Text(
                    stringResource(Res.string.page_preview_failed), Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
                )
                is Shown.Ready -> Picture(now.preview, desktop, hovered)
            }
        }
    }
}

/** The page's picture, on white as the page is drawn, with its end fading out while there is more below. */
@Composable
private fun Picture(preview: PagePreview, desktop: Boolean, hovered: Boolean) {
    val scroll = rememberScrollState()
    val fade = if (desktop) 80.dp else 56.dp
    Box(
        Modifier.fillMaxSize().background(Color.White).drawWithContent {
            drawContent()
            // A pixel or two is what rounding leaves, not more of the page.
            if (preview.cut || scroll.maxValue - scroll.value > 2) {
                val top = size.height - fade.toPx()
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0f), Color.White), top, size.height), Offset(0f, top))
            }
            if (desktop && hovered) drawThumb(scroll, 6.dp.toPx(), 4.dp.toPx())
        },
    ) {
        Image(preview.image, null, Modifier.fillMaxWidth().verticalScroll(scroll, enabled = desktop), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth)
    }
}

/** A thin scrollbar at the right, in the light theme's ink as the page is white. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawThumb(scroll: ScrollState, width: Float, gap: Float) {
    if (scroll.maxValue <= 2) return
    val track = size.height - 2 * gap
    val length = (track * size.height / (size.height + scroll.maxValue)).coerceAtLeast(4 * width)
    val top = gap + (track - length) * scroll.value / scroll.maxValue
    drawRoundRect(LightColors.foreground.copy(alpha = 0.32f), Offset(size.width - gap - width, top), Size(width, length), CornerRadius(width / 2))
}

private fun Modifier.drawOutline(color: Color, radius: Dp): Modifier = drawWithContent {
    drawContent()
    val line = Nadi2Layout.hairline.toPx()
    drawRoundRect(
        color, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(radius.toPx() - line / 2),
        style = androidx.compose.ui.graphics.drawscope.Stroke(line),
    )
}

/** Grey shapes where a page's title, tiles and lines may come. They pulse, except with Reduce Motion on. */
@Composable
private fun Skeleton(desktop: Boolean) {
    val pulse = if (LocalReduceMotion.current) null else rememberInfiniteTransition().animateFloat(1f, 0.5f, infiniteRepeatable(tween(900), RepeatMode.Reverse))
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = pulse?.value ?: 1f }.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Bone(Modifier.fillMaxWidth(0.4f).height(20.dp))
        Bone(Modifier.fillMaxWidth(0.6f).height(12.dp))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { Bone(Modifier.weight(1f).height(if (desktop) 56.dp else 48.dp), 8.dp) }
        }
        if (desktop) {
            Bone(Modifier.padding(top = 8.dp).fillMaxWidth(0.26f).height(14.dp))
            repeat(2) { Bone(Modifier.fillMaxWidth().height(12.dp)) }
        }
    }
}

@Composable
private fun Bone(modifier: Modifier, radius: Dp = 6.dp) {
    Box(modifier.clip(RoundedCornerShape(radius)).background(Nadi2Theme.colors.foreground.copy(alpha = 0.07f)))
}

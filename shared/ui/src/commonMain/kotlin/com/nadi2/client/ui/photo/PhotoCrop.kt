package com.nadi2.client.ui.photo

import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.nadi2.client.ui.theme.Nadi2Layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.files.DarkSystemBars
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_photo
import com.nadi2.client.ui.resources.bot_photo_choose
import com.nadi2.client.ui.resources.bot_photo_choose_another
import com.nadi2.client.ui.resources.bot_photo_crop_title
import com.nadi2.client.ui.resources.bot_photo_hint_drag
import com.nadi2.client.ui.resources.bot_photo_hint_pinch
import com.nadi2.client.ui.resources.bot_photo_move_scale
import com.nadi2.client.ui.resources.bot_photo_use
import com.nadi2.client.ui.resources.bot_photo_zoom
import com.nadi2.client.ui.resources.bot_photo_zoom_in
import com.nadi2.client.ui.resources.bot_photo_zoom_out
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.nadi2DialogProperties
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** The grey behind a photo that does not fill the crop square, as in the mockup. */
private val CropBackdrop = Color(0xFF4B5563)

/**
 * The crop of a picked photo: a dialog with a zoom slider on a computer, and the full-screen
 * "Move and scale" view on a phone, where a pinch zooms. Both drag to move. [onUse] gets the square
 * of the photo, in photo pixels, that shows in the circle; [onChooseAnother] is offered on a computer.
 */
@Composable
fun PhotoCropFlow(image: ImageBitmap, onUse: (Rect) -> Unit, onCancel: () -> Unit, onChooseAnother: (() -> Unit)?) {
    var crop by remember(image) { mutableStateOf(PhotoCrop()) }
    // The circle's width in view pixels, measured by the crop view, so the source square matches what shows.
    var circle by remember { mutableStateOf(1f) }
    val use = { onUse(crop.sourceRect(image.width, image.height, circle)) }
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(onCancel) {
            DialogSurface(width = 420.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.bot_photo_crop_title), Modifier.weight(1f).semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline)
                    CloseButton(onCancel)
                }
                Spacer(Modifier.height(Nadi2Spacing.lg))
                CropView(image, crop, { crop = it }, { circle = it }, Modifier.padding(horizontal = 24.dp).clip(RoundedCornerShape(Nadi2Radius.card)))
                Spacer(Modifier.height(Nadi2Spacing.md))
                ZoomSlider(crop.zoom) { crop = crop.copy(zoom = it).clamped(image.width, image.height, circle) }
                Text(
                    stringResource(Res.string.bot_photo_hint_drag),
                    Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm),
                    color = Nadi2Theme.colors.mutedForeground,
                    style = Nadi2Theme.type.caption,
                    textAlign = TextAlign.Center,
                )
                HorizontalDivider(Modifier.padding(vertical = Nadi2Spacing.lg), color = Nadi2Theme.colors.border)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onChooseAnother != null) Nadi2Button(stringResource(Res.string.bot_photo_choose_another), onChooseAnother, variant = ButtonVariant.GHOST)
                    Spacer(Modifier.weight(1f))
                    Nadi2Button(stringResource(Res.string.common_cancel), onCancel, variant = ButtonVariant.SECONDARY)
                    Spacer(Modifier.size(Nadi2Spacing.sm))
                    Nadi2Button(stringResource(Res.string.bot_photo_use), use)
                }
            }
        }
    } else {
        DarkSystemBars()
        Dialog(onDismissRequest = onCancel, properties = nadi2DialogProperties(dismissOnClickOutside = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Nadi2Spacing.sm)) {
                    CropBarButton(stringResource(Res.string.common_cancel), onCancel, Modifier.align(Alignment.CenterStart))
                    Text(
                        stringResource(Res.string.bot_photo_move_scale),
                        Modifier.align(Alignment.Center).semantics { heading() },
                        color = Color.White,
                        style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold),
                    )
                    CropBarButton(stringResource(Res.string.bot_photo_choose), use, Modifier.align(Alignment.CenterEnd))
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CropView(image, crop, { crop = it }, { circle = it }, Modifier.fillMaxWidth())
                }
                Text(
                    stringResource(Res.string.bot_photo_hint_pinch),
                    Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 28.dp),
                    color = Color(0xFFB0B4BA),
                    style = Nadi2Theme.type.secondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** The phone crop view's top-bar buttons: white text on black. */
@Composable
private fun CropBarButton(text: String, onClick: () -> Unit, modifier: Modifier) {
    Box(modifier) {
        androidx.compose.material3.TextButton(onClick) {
            Text(text, color = Color.White, style = Nadi2Theme.type.body)
        }
    }
}

/**
 * The photo in a square, under a dimmed frame with a clear circle. Dragging moves it and a pinch
 * zooms; it always covers the circle. [onCircle] reports the circle's width in pixels.
 */
@Composable
private fun CropView(image: ImageBitmap, crop: PhotoCrop, onCrop: (PhotoCrop) -> Unit, onCircle: (Float) -> Unit, modifier: Modifier) {
    val description = stringResource(Res.string.bot_photo)
    BoxWithConstraints(modifier.aspectRatio(1f).clipToBounds().background(CropBackdrop).semantics { contentDescription = description }) {
        val view = constraints.maxWidth.toFloat()
        val circle = view * CROP_CIRCLE_FRACTION
        onCircle(circle)
        val current by rememberUpdatedState(crop)
        val change by rememberUpdatedState(onCrop)
        Canvas(
            Modifier.fillMaxSize().pointerInput(image, circle) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val now = current
                    change(PhotoCrop(now.zoom * zoom, now.offset + pan).clamped(image.width, image.height, circle))
                }
            },
        ) {
            val shown = crop.clamped(image.width, image.height, circle)
            val scale = shown.scale(image.width, image.height, circle)
            val width = image.width * scale
            val height = image.height * scale
            drawImage(
                image,
                dstOffset = IntOffset((size.width / 2 + shown.offset.x - width / 2).roundToInt(), (size.height / 2 + shown.offset.y - height / 2).roundToInt()),
                dstSize = IntSize(width.roundToInt(), height.roundToInt()),
                filterQuality = FilterQuality.High,
            )
            val ring = Rect(Offset(size.width / 2, size.height / 2), circle / 2)
            drawPath(
                Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addOval(ring)
                },
                Color.Black.copy(alpha = 0.45f),
            )
            drawCircle(Color.White, radius = circle / 2, center = ring.center, style = Stroke(2.dp.toPx()))
        }
    }
}

/** The computer's zoom: a slider between zoom-out and zoom-in buttons. */
@Composable
private fun ZoomSlider(zoom: Float, onZoom: (Float) -> Unit) {
    val colors = Nadi2Theme.colors
    val label = stringResource(Res.string.bot_photo_zoom)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Nadi2IconButton(Nadi2Icons.ZoomOut, stringResource(Res.string.bot_photo_zoom_out), { onZoom((zoom - 0.5f).coerceAtLeast(1f)) }, tint = colors.mutedForeground, iconSize = 18.dp)
        ZoomTrack(zoom, onZoom, label, Modifier.weight(1f))
        Nadi2IconButton(Nadi2Icons.ZoomIn, stringResource(Res.string.bot_photo_zoom_in), { onZoom((zoom + 0.5f).coerceAtMost(CROP_MAX_ZOOM)) }, tint = colors.mutedForeground, iconSize = 18.dp)
    }
}

/** A thin track with a round white thumb, as in the mockup; a press or drag sets the zoom. */
@Composable
internal fun ZoomTrack(zoom: Float, onZoom: (Float) -> Unit, label: String, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val fraction = ((zoom - 1f) / (CROP_MAX_ZOOM - 1f)).coerceIn(0f, 1f)
    val change by rememberUpdatedState(onZoom)
    BoxWithConstraints(
        modifier
            .height(28.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(zoom, 1f..CROP_MAX_ZOOM)
                setProgress { value ->
                    change(value.coerceIn(1f, CROP_MAX_ZOOM))
                    true
                }
            }
            .pointerInput(Unit) {
                val at = { x: Float -> change(1f + (x / size.width).coerceIn(0f, 1f) * (CROP_MAX_ZOOM - 1f)) }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    at(down.position.x)
                    drag(down.id) {
                        at(it.position.x)
                        it.consume()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val width = maxWidth
        val thumb = 18.dp
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.secondary))
        Box(Modifier.width(width * fraction).height(4.dp).clip(CircleShape).background(colors.foreground))
        Box(
            Modifier
                .offset(x = (width - thumb) * fraction)
                .size(thumb)
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
                .border(Nadi2Layout.hairline, colors.border, CircleShape),
        )
    }
}

package com.nadi2.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.PendingFile
import com.nadi2.client.data.thread.SkipReason
import com.nadi2.client.data.thread.SkippedFile
import com.nadi2.client.data.thread.UploadStatus
import com.nadi2.client.ui.attach.AttachSource
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.photo.decodePhoto
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.attach_camera
import com.nadi2.client.ui.resources.attach_choose_files
import com.nadi2.client.ui.resources.attach_dismiss
import com.nadi2.client.ui.resources.attach_drop_hint
import com.nadi2.client.ui.resources.attach_drop_limits
import com.nadi2.client.ui.resources.attach_drop_title
import com.nadi2.client.ui.resources.attach_failed
import com.nadi2.client.ui.resources.attach_file
import com.nadi2.client.ui.resources.attach_photo_library
import com.nadi2.client.ui.resources.attach_photos
import com.nadi2.client.ui.resources.attach_retry
import com.nadi2.client.ui.resources.attach_skipped_empty
import com.nadi2.client.ui.resources.attach_skipped_too_large
import com.nadi2.client.ui.resources.attach_skipped_too_many
import com.nadi2.client.ui.resources.attach_skipped_type
import com.nadi2.client.ui.resources.attach_uploading_name
import com.nadi2.client.ui.resources.attach_view
import com.nadi2.client.ui.resources.chat_remove_attachment
import com.nadi2.client.ui.resources.chat_uploading
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The height of a file chip: a picture chip is this square. */
private val chipHeight: Dp @Composable get() = if (Nadi2Theme.isDesktop) 42.dp else 52.dp

/**
 * The files waiting in the composer, as chips that wrap: a picture as its thumbnail, any other
 * file as a card with its name, kind and size. A chip uploading shows a progress ring; a failed
 * one is outlined in red with Retry. Each has a remove badge at its corner. A press on a picture
 * goes to [onOpen], also on the small one in a failed chip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposerFileChips(
    files: List<PendingFile>,
    onRemove: (String) -> Unit,
    onRetry: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpen: ((String) -> Unit)? = null,
    thumbnail: @Composable (PendingFile) -> ImageBitmap? = { rememberThumbnail(it) },
) {
    if (files.isEmpty()) return
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
    ) {
        for (file in files) {
            Box(Modifier.padding(top = 7.dp, end = 7.dp)) {
                val picture = if (file.image) thumbnail(file) else null
                val open: (() -> Unit)? = if (onOpen == null || !file.image) null else { { onOpen(file.id) } }
                val failed = file.status is UploadStatus.Failed
                if (picture != null && !failed) PictureChip(file, picture, named = open == null) else FileChip(file, picture, open.takeIf { failed }, onRetry = { onRetry(file.id) })
                // The rest of a failed chip uploads it again.
                if (open != null && !failed) OpenPicture(file, open, Modifier.matchParentSize())
                RemoveBadge(file.name, { onRemove(file.id) }, Modifier.align(Alignment.TopEnd).offset(BADGE_OUT, -BADGE_OUT))
            }
        }
    }
}

/** The badge's size, and how far it stands out of the chip's corner. */
private val BADGE = 20.dp
internal val BADGE_OUT = 7.dp

/**
 * The button over a picture's chip that opens it. It is the part under the remove badge, so that the
 * two never share a place; a press beside the badge opens the picture too.
 */
@Composable
private fun OpenPicture(file: PendingFile, onOpen: () -> Unit, modifier: Modifier) {
    val label = stringResource(Res.string.attach_view, file.name)
    val uploading = if (file.status is UploadStatus.Uploading) stringResource(Res.string.chat_uploading) else null
    val open by rememberUpdatedState(onOpen)
    val under = BADGE - BADGE_OUT
    Column(modifier) {
        Box(Modifier.fillMaxWidth().padding(end = under).height(under).pointerInput(Unit) { detectTapGestures { open() } })
        Box(
            Modifier.fillMaxWidth().weight(1f)
                .clickable(onClickLabel = label, role = Role.Button, onClick = onOpen)
                .semantics {
                    contentDescription = label
                    uploading?.let { stateDescription = it }
                },
        )
    }
}

/** The chip's small picture, decoded once from the bytes the picker made. */
@Composable
fun rememberThumbnail(file: PendingFile): ImageBitmap? {
    val bytes = file.thumbnail ?: return null
    val image = produceState<ImageBitmap?>(null, bytes) {
        value = withContext(Dispatchers.Default) { decodePhoto(bytes) }
    }
    return image.value
}

@Composable
private fun PictureChip(file: PendingFile, picture: ImageBitmap, named: Boolean) {
    val shape = RoundedCornerShape(10.dp)
    val uploading = file.status as? UploadStatus.Uploading
    val label = if (uploading != null) stringResource(Res.string.attach_uploading_name, file.name) else file.name
    Box(
        Modifier.size(chipHeight).clip(shape).hairline(Nadi2Theme.colors.border, shape).then(if (named) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (uploading != null) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
            ProgressRing(uploading, file.size, Color.White, Color.White.copy(alpha = 0.35f), 22.dp)
        }
    }
}

/** A file's card: its [picture], an icon or the progress ring on a tile, which [onOpen] opens, the name, and its kind and size. */
@Composable
private fun FileChip(file: PendingFile, picture: ImageBitmap?, onOpen: (() -> Unit)?, onRetry: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(12.dp)
    val failed = file.status is UploadStatus.Failed
    val uploading = file.status as? UploadStatus.Uploading
    val retryLabel = stringResource(Res.string.attach_retry, file.name)
    Row(
        Modifier
            .height(chipHeight)
            .clip(shape)
            .background(colors.card)
            .border(if (failed) 1.5.dp else 1.dp, if (failed) colors.destructive else colors.border, shape)
            .then(if (failed) Modifier.clickable(onClickLabel = retryLabel, role = Role.Button, onClick = onRetry) else Modifier)
            .padding(start = 6.dp, end = if (failed) 4.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        val tile = chipHeight - 12.dp
        val view = stringResource(Res.string.attach_view, file.name)
        Box(
            Modifier.size(tile).clip(RoundedCornerShape(8.dp)).background(colors.muted)
                .then(if (onOpen != null) Modifier.clickable(onClickLabel = view, role = Role.Button, onClick = onOpen).semantics { contentDescription = view } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            when {
                picture != null -> Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                failed -> Nadi2Icon(Nadi2Icons.CircleAlert, if (desktop) 16.dp else 19.dp, colors.destructive)
                uploading != null -> ProgressRing(uploading, file.size, colors.link, colors.border, if (desktop) 16.dp else 19.dp)
                else -> Nadi2Icon(if (file.image) Nadi2Icons.Image else Nadi2Icons.FileText, if (desktop) 16.dp else 19.dp, colors.mutedForeground)
            }
        }
        Column(Modifier.widthIn(max = if (desktop) 210.dp else 190.dp)) {
            Text(
                file.name,
                color = colors.foreground,
                style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    failed -> stringResource(Res.string.attach_failed)
                    uploading != null -> stringResource(Res.string.chat_uploading)
                    else -> describe(file.mimeType, file.size, file.image, attachmentLabels())
                },
                color = if (failed) colors.destructive else colors.mutedForeground,
                style = Nadi2Theme.type.caption,
                maxLines = 1,
            )
        }
        if (failed) {
            Nadi2IconButton(Nadi2Icons.RotateCcw, retryLabel, onRetry, tint = colors.foreground, iconSize = 16.dp, size = 30.dp)
        }
    }
}

/** How far an upload has come, as a ring; a ring that spins while nothing is sent yet. */
@Composable
private fun ProgressRing(status: UploadStatus.Uploading, size: Long, ink: Color, track: Color, diameter: Dp) {
    val fraction = if (size > 0) (status.sent.toFloat() / size).coerceIn(0f, 1f) else 0f
    if (fraction <= 0f) {
        CircularProgressIndicator(Modifier.size(diameter), color = ink, trackColor = track, strokeWidth = 2.5.dp, strokeCap = StrokeCap.Round)
    } else {
        CircularProgressIndicator(
            progress = { fraction },
            modifier = Modifier.size(diameter),
            color = ink,
            trackColor = track,
            strokeWidth = 2.5.dp,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
        )
    }
}

/** The small dark circle with an X at a chip's corner. */
@Composable
internal fun RemoveBadge(name: String, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val label = stringResource(Res.string.chat_remove_attachment, name)
    Box(
        modifier
            .size(BADGE)
            // Before the circle: a press in the corners around it is for the badge as well, not for what is under it.
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = label, role = Role.Button, onClick = onRemove)
            .semantics { contentDescription = label }
            .clip(CircleShape)
            .background(colors.foreground)
            .border(1.5.dp, colors.background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Nadi2Icon(Nadi2Icons.X, 11.dp, colors.background)
    }
}

/** The note above the composer naming files that were not added: "Skipped beach-video.mov (over 10 MB)". */
@Composable
fun SkippedFilesNote(skipped: List<SkippedFile>, limits: AttachmentLimits, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (skipped.isEmpty()) return
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(10.dp)
    val dismiss = stringResource(Res.string.attach_dismiss)
    val maxSize = formatSize(limits.maxBytes)
    val lines = skipped.map { file ->
        when (file.reason) {
            SkipReason.TOO_LARGE -> stringResource(Res.string.attach_skipped_too_large, file.name, maxSize)
            SkipReason.NOT_SUPPORTED -> stringResource(Res.string.attach_skipped_type, file.name)
            SkipReason.TOO_MANY -> stringResource(Res.string.attach_skipped_too_many, file.name, limits.maxCount)
            SkipReason.EMPTY -> stringResource(Res.string.attach_skipped_empty, file.name)
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.warning.copy(alpha = 0.13f))
            .clickable(onClickLabel = dismiss, role = Role.Button, onClick = onDismiss)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Nadi2Icon(Nadi2Icons.TriangleAlert, 16.dp, colors.warning)
        Text(lines.joinToString("\n"), Modifier.weight(1f), color = colors.warning, style = Nadi2Theme.type.secondary)
    }
}

/** One way to attach, as the menu lists it. */
private class AttachChoice(val source: AttachSource, val label: StringResource, val icon: ImageVector, val shortcut: String? = null)

private fun attachChoice(source: AttachSource, desktop: Boolean): AttachChoice = when (source) {
    AttachSource.FILES -> if (desktop) {
        AttachChoice(source, Res.string.attach_choose_files, Nadi2Icons.Paperclip, "⌘O")
    } else {
        AttachChoice(source, Res.string.attach_file, Nadi2Icons.Folder)
    }
    AttachSource.PHOTOS -> AttachChoice(source, if (desktop) Res.string.attach_photos else Res.string.attach_photo_library, Nadi2Icons.Images)
    AttachSource.CAMERA -> AttachChoice(source, Res.string.attach_camera, Nadi2Icons.Camera)
}

/**
 * The attach menu, hanging from the composer's + button. On a computer: each way with its icon
 * and shortcut, then a line about dropping files. On a phone: each way with its icon at the end.
 */
@Composable
fun AttachMenu(
    expanded: Boolean,
    sources: List<AttachSource>,
    limits: AttachmentLimits,
    onPick: (AttachSource) -> Unit,
    onDismiss: () -> Unit,
    /** What features add under the files. */
    more: List<PlaceAction> = emptyList(),
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    // The Mac menu lists Choose files first; the phone's starts with the photo library.
    val order = if (desktop) listOf(AttachSource.FILES, AttachSource.PHOTOS, AttachSource.CAMERA)
    else listOf(AttachSource.PHOTOS, AttachSource.CAMERA, AttachSource.FILES)
    val choices = order.filter { it in sources }.map { attachChoice(it, desktop) }
    Nadi2Dropdown(expanded, onDismiss, minWidth = if (desktop) 188.dp else 230.dp) {
        choices.forEach { choice ->
            DropdownChoice(stringResource(choice.label), choice.icon, detail = choice.shortcut) {
                onDismiss()
                onPick(choice.source)
            }
        }
        more.forEachIndexed { i, action ->
            DropdownChoice(action.label, action.icon, destructive = action.destructive, startsGroup = i == 0 && choices.isNotEmpty()) {
                onDismiss()
                action.onClick()
            }
        }
        if (desktop && AttachSource.FILES in sources) {
            HorizontalDivider(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), color = colors.border)
            Text(
                stringResource(Res.string.attach_drop_hint, limits.maxCount, formatSize(limits.maxBytes)),
                Modifier.widthIn(max = 200.dp).padding(horizontal = 6.dp, vertical = 2.dp),
                color = colors.mutedForeground,
                style = Nadi2Theme.type.caption,
            )
        }
    }
}

/** What the chat shows while files are dragged over it on a computer: a dashed outline and "Drop to attach". */
@Composable
fun DropTargetOverlay(limits: AttachmentLimits, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Box(
        modifier
            .fillMaxSize()
            .padding(10.dp)
            .drawBehind {
                val stroke = 2.dp.toPx()
                drawRoundRect(
                    color = colors.link,
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Box(Modifier.size(60.dp).clip(CircleShape).background(colors.muted), contentAlignment = Alignment.Center) {
                Nadi2Icon(Nadi2Icons.Paperclip, 28.dp, colors.link)
            }
            Text(
                stringResource(Res.string.attach_drop_title),
                Modifier.padding(top = Nadi2Spacing.xs),
                color = colors.foreground,
                style = Nadi2Theme.type.title.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                stringResource(Res.string.attach_drop_limits, limits.maxCount, formatSize(limits.maxBytes)),
                color = colors.mutedForeground,
                style = Nadi2Theme.type.body,
                textAlign = TextAlign.Center,
            )
        }
    }
}

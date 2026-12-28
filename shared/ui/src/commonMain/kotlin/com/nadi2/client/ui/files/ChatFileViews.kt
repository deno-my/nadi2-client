package com.nadi2.client.ui.files

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.chat.LocalPictureActions
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.opensMenu
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.files_loading
import com.nadi2.client.ui.resources.files_more_pictures
import com.nadi2.client.ui.resources.files_open_failed
import com.nadi2.client.ui.resources.files_open_file
import com.nadi2.client.ui.resources.files_open_picture
import com.nadi2.client.ui.resources.files_picture_failed
import com.nadi2.client.ui.resources.files_photos_denied
import com.nadi2.client.ui.resources.files_save_failed
import com.nadi2.client.ui.resources.files_save_file
import com.nadi2.client.ui.resources.files_saved
import com.nadi2.client.ui.resources.files_saved_photos
import com.nadi2.client.ui.resources.mark_picture_menu
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * What the chat's files need from the open chat: which chat they belong to (the server serves a
 * file for its chat only), how to open the viewer at a picture, and where to say how a save went.
 */
@Immutable
class ChatFileHost(
    val target: ChatTarget,
    val onOpenImage: (artifactId: String) -> Unit,
    val onNotice: (String) -> Unit,
    /** Shows a CSV or TSV file as a table over the chat; null has it open as any other file. */
    val onOpenTable: ((TableFile) -> Unit)? = null,
)

/** The open chat's [ChatFileHost]; null where a message is drawn outside a chat, such as in previews. */
val LocalChatFileHost = staticCompositionLocalOf<ChatFileHost?> { null }

/** The widest a message's pictures grow. */
private val GridMaxWidth = 288.dp

/** The gap between pictures in a grid. */
private val GridGap = 4.dp

/**
 * A message's pictures as one block: one picture at its own shape, two side by side, three as
 * two over one, four or more as a two by two grid whose last tile says how many more there are.
 */
@Composable
fun PictureGrid(
    images: List<MessagePart.Image>,
    target: ChatTarget,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (images.isEmpty()) return
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Column(
        modifier.widthIn(max = GridMaxWidth).fillMaxWidth().clip(shape),
        verticalArrangement = Arrangement.spacedBy(GridGap),
    ) {
        when (images.size) {
            1 -> PictureTile(images[0], target, onOpen, Modifier.fillMaxWidth(), single = true)
            2 -> PictureRow(images, target, onOpen)
            3 -> {
                PictureRow(images.take(2), target, onOpen)
                PictureTile(images[2], target, onOpen, Modifier.fillMaxWidth().aspectRatio(2f))
            }
            else -> {
                PictureRow(images.take(2), target, onOpen)
                PictureRow(images.subList(2, 4), target, onOpen, more = images.size - 4)
            }
        }
    }
}

@Composable
private fun PictureRow(images: List<MessagePart.Image>, target: ChatTarget, onOpen: (String) -> Unit, more: Int = 0) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GridGap)) {
        images.forEachIndexed { i, image ->
            key(image.artifactId.ifEmpty { "$i-${image.name}" }) {
                PictureTile(image, target, onOpen, Modifier.weight(1f).aspectRatio(1f), more = if (i == images.lastIndex) more else 0)
            }
        }
    }
}

/**
 * One picture, cropped to its tile. [single] lets the tile take the picture's own shape (kept
 * between tall and wide limits). A picture still being sent, or one that cannot load, shows a
 * soft tile with an icon; tapping a failed one tries again.
 */
@Composable
private fun PictureTile(
    image: MessagePart.Image,
    target: ChatTarget,
    onOpen: (String) -> Unit,
    modifier: Modifier,
    single: Boolean = false,
    more: Int = 0,
) {
    val colors = Nadi2Theme.colors
    val files = LocalChatFiles.current
    val id = image.artifactId
    var attempt by remember(id) { mutableIntStateOf(0) }
    val picture by produceState<PictureLoad>(
        files?.cachedThumbnail(id)?.let { PictureLoad.Ready(it) } ?: PictureLoad.Loading,
        id,
        attempt,
    ) {
        if (value is PictureLoad.Ready) return@produceState
        if (files == null || id.isEmpty()) return@produceState
        value = PictureLoad.Loading
        value = files.thumbnail(id, target)?.let { PictureLoad.Ready(it) } ?: PictureLoad.Failed
    }
    val ready = picture as? PictureLoad.Ready
    val shape = if (single) Modifier.aspectRatio(ready?.let { (it.image.width.toFloat() / it.image.height).coerceIn(0.6f, 1.8f) } ?: (4f / 3f)) else Modifier
    val openLabel = stringResource(Res.string.files_open_picture, image.name)
    val offered = LocalPictureActions.current(image)
    val menus = LocalMenuHost.current
    val menuLabel = stringResource(Res.string.mark_picture_menu, image.name)
    val menu = if (ready == null || offered.isEmpty()) Modifier else Modifier
        .opensMenu(menuLabel) { anchor, at ->
            menus.open(
                MenuRequest(menuLabel, offered.map { MenuItem(it.label, it.icon, destructive = it.destructive, onClick = it.onClick) }, anchor, at, preview = {
                    Image(ready.image, null, Modifier.fillMaxSize().clip(RoundedCornerShape(Nadi2Radius.card)), contentScale = ContentScale.Crop)
                }),
            )
        }
        .semantics { customActions = offered.map { CustomAccessibilityAction(it.label) { it.onClick(); true } } }
    val failedLabel = stringResource(Res.string.files_picture_failed)
    val moreLabel = if (more > 0) stringResource(Res.string.files_more_pictures, more) else null
    Box(
        modifier
            .then(shape)
            .background(colors.muted)
            .then(menu)
            .then(
                when {
                    ready != null -> Modifier.clickable(onClickLabel = openLabel, role = Role.Button) { onOpen(id) }
                    picture == PictureLoad.Failed -> Modifier.clickable(role = Role.Button) { attempt++ }
                    else -> Modifier
                },
            )
            .semantics {
                contentDescription = listOfNotNull(if (picture == PictureLoad.Failed) failedLabel else image.name, moreLabel).joinToString(", ")
            },
        contentAlignment = Alignment.Center,
    ) {
        when (val p = picture) {
            is PictureLoad.Ready -> Image(p.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            PictureLoad.Failed -> Nadi2Icon(Nadi2Icons.RefreshCw, 20.dp, colors.mutedForeground)
            PictureLoad.Loading -> Nadi2Icon(Nadi2Icons.Image, 22.dp, colors.faintForeground)
        }
        if (more > 0) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)), contentAlignment = Alignment.Center) {
                Text("+$more", color = Color.White, style = Nadi2Theme.type.title.copy(fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

private sealed interface PictureLoad {
    data object Loading : PictureLoad
    data object Failed : PictureLoad
    class Ready(val image: ImageBitmap) : PictureLoad
}

/**
 * A file in a message, as in mockup 07: its icon, name, and kind and size, with a save button.
 * Tapping the card opens the file in the system's app for it, or a CSV or TSV as a table; the button saves a copy (a save
 * dialog on a computer, the Files app on a phone). [actions] is null where files cannot be read,
 * and the card then only names the file.
 */
@Composable
fun FileCard(
    file: MessagePart.File,
    detail: String,
    target: ChatTarget?,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    val files = LocalChatFiles.current
    val host = LocalChatFileHost.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    var busy by remember(file.artifactId) { mutableStateOf(false) }
    val usable = files != null && target != null && file.artifactId.isNotEmpty()
    val shape = RoundedCornerShape(Nadi2Radius.card)

    /** Reads the file to this device (once), then runs [then] with its path and the name to open it under. */
    fun withFile(then: (path: String, name: String) -> Unit) {
        if (!usable || busy) return
        busy = true
        scope.launch {
            val result = files.path(file.artifactId, target)
            val name = (result as? Nadi2Result.Success)?.let { files.openName(it.value, file.name, file.mimeType) }.orEmpty()
            busy = false
            when (result) {
                is Nadi2Result.Success -> then(result.value, name)
                is Nadi2Result.Failure -> host?.onNotice?.invoke(getString(Res.string.files_open_failed, file.name))
            }
        }
    }

    val openLabel = stringResource(Res.string.files_open_file, file.name)
    Row(
        modifier
            .widthIn(min = 220.dp, max = 300.dp)
            .clip(shape)
            .background(colors.fileCard)
            .hairline(colors.border, shape)
            .then(
                if (usable) {
                    Modifier.clickable(onClickLabel = openLabel, role = Role.Button) {
                        withFile { path, name ->
                            val tabs = tableTabs(file.name, file.mimeType)
                            val openTable = host?.onOpenTable
                            if (tabs != null && openTable != null) scope.launch { openTable(TableFile(file.name, name, file.size ?: 0, path, files?.table(path, tabs))) }
                            else actions.open(path, name) { scope.launch { host?.onNotice?.invoke(getString(Res.string.files_open_failed, file.name)) } }
                        }
                    }
                } else {
                    Modifier
                },
            )
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(colors.muted), contentAlignment = Alignment.Center) {
            Nadi2Icon(Nadi2Icons.FileText, 19.dp, colors.mutedForeground)
        }
        Column(Modifier.weight(1f)) {
            Text(file.name, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
        }
        if (usable) {
            if (busy) {
                val loading = stringResource(Res.string.files_loading)
                Box(Modifier.size(36.dp).semantics { contentDescription = loading }, contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = colors.mutedForeground, strokeWidth = 2.dp)
                }
            } else {
                Nadi2IconButton(
                    Nadi2Icons.Download,
                    stringResource(Res.string.files_save_file, file.name),
                    onClick = {
                        withFile { path, name ->
                            actions.save(path, name, picture = false) { result ->
                                scope.launch { saveNotice(result, file.name)?.let { host?.onNotice?.invoke(it) } }
                            }
                        }
                    },
                    tint = colors.mutedForeground,
                )
            }
        }
    }
}

/**
 * The line to show after a save, or null when there is nothing to say (the person cancelled). It
 * names the file as the person saved it, or [name] when the platform does not say.
 */
internal suspend fun saveNotice(result: SaveResult, name: String): String? {
    val shown = result.savedAs?.takeIf { it.isNotBlank() } ?: name
    return when (result.outcome) {
        SaveOutcome.SAVED -> getString(Res.string.files_saved, shown)
        SaveOutcome.SAVED_TO_PHOTOS -> getString(Res.string.files_saved_photos)
        SaveOutcome.PHOTOS_DENIED -> getString(Res.string.files_photos_denied)
        SaveOutcome.FAILED -> getString(Res.string.files_save_failed, shown)
        SaveOutcome.CANCELLED -> null
    }
}

package com.nadi2.client.ui.files

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.artifacts.opensAsWords
import com.nadi2.client.ui.chat.LocalPictureActions
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PictureChoices
import com.nadi2.client.ui.components.PictureMenu
import com.nadi2.client.ui.components.PictureMenuState
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.opensPictureMenu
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
import com.nadi2.client.ui.resources.files_saved_none
import com.nadi2.client.ui.resources.files_saved_photos
import com.nadi2.client.ui.resources.files_saved_pictures
import com.nadi2.client.ui.resources.files_saved_pictures_photos
import com.nadi2.client.ui.resources.files_saved_some
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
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
    /** Shows a Markdown or text file over the chat; null has it open as any other file. */
    val onOpenText: ((MessagePart.File) -> Unit)? = null,
)

/** The open chat's [ChatFileHost]; null where a message is drawn outside a chat, such as in previews. */
val LocalChatFileHost = staticCompositionLocalOf<ChatFileHost?> { null }

/** The widest a message's pictures grow. */
private val GridMaxWidth = 288.dp

/** The gap between pictures in a grid. */
private val GridGap = 4.dp

/**
 * A message's pictures as one block: one picture at its own shape, and a small one at its own size, two side by side, three as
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
    images.singleOrNull()?.let { image ->
        // The size is of the picture as it was sent, and not of the smaller copy the tile draws.
        val own = LocalChatFiles.current?.ownSize(image.artifactId)
        BoxWithConstraints(modifier) {
            val place = singlePlace(own, minOf(maxWidth, GridMaxWidth))
            PictureTile(image, target, onOpen, Modifier.size(place.tile).clip(shape), drawn = place.picture)
        }
        return
    }
    Column(
        modifier.widthIn(max = GridMaxWidth).fillMaxWidth().clip(shape),
        verticalArrangement = Arrangement.spacedBy(GridGap),
    ) {
        when (images.size) {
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
 * One picture, cropped to its tile, or in the middle of it as large as [drawn]. A picture still being sent, or one that cannot load, shows a
 * soft tile with an icon; tapping a failed one tries again.
 */
@Composable
private fun PictureTile(
    image: MessagePart.Image,
    target: ChatTarget,
    onOpen: (String) -> Unit,
    modifier: Modifier,
    drawn: DpSize? = null,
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
    val openLabel = stringResource(Res.string.files_open_picture, image.name)
    val pictureSize = if (drawn == null) Modifier.fillMaxSize() else Modifier.size(drawn)
    var tile by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val actionsOf = LocalPictureActions.current
    val menuState = remember { PictureMenuState() }
    // While it loads or has failed there is nothing to copy, save or mark, and the message can still be answered.
    val offered = if (ready == null) emptyList() else actionsOf?.invoke(image).orEmpty()
    val choices = if (actionsOf == null) null else pictureChoices(listOf(image), offered)
    val menu = if (choices == null) Modifier else Modifier
        .opensPictureMenu(menuState, image.name, choices) {
            Box(Modifier.size(with(density) { tile.toSize().toDpSize() }).background(colors.muted), contentAlignment = Alignment.Center) {
                if (ready == null) Nadi2Icon(Nadi2Icons.Image, 22.dp, colors.faintForeground)
                else Image(ready.image, null, pictureSize, contentScale = ContentScale.Crop)
            }
        }
        .semantics { customActions = offered.map { CustomAccessibilityAction(it.label) { it.onClick(); true } } }
    val failedLabel = stringResource(Res.string.files_picture_failed)
    val moreLabel = if (more > 0) stringResource(Res.string.files_more_pictures, more) else null
    Box(
        modifier
            .onSizeChanged { tile = it }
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
            is PictureLoad.Ready -> Image(p.image, null, pictureSize, contentScale = ContentScale.Crop)
            PictureLoad.Failed -> Nadi2Icon(Nadi2Icons.RefreshCw, 20.dp, colors.mutedForeground)
            PictureLoad.Loading -> Nadi2Icon(Nadi2Icons.Image, 22.dp, colors.faintForeground)
        }
        if (more > 0) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)), contentAlignment = Alignment.Center) {
                Text("+$more", color = Color.White, style = Nadi2Theme.type.title.copy(fontWeight = FontWeight.SemiBold))
            }
        }
        if (choices != null) PictureMenu(menuState, choices)
    }
}

/**
 * What a menu offers for [pictures] of one message, all of them or the one it is of, with what features add as [more].
 * Download is there once a picture has been read, and where the app keeps files. Copy is too, and where the app keeps
 * none (Android and the web) it reads the picture first.
 */
@Composable
internal fun pictureChoices(pictures: List<MessagePart.Image>, more: List<PlaceAction>): PictureChoices {
    val files = LocalChatFiles.current
    val host = LocalChatFileHost.current
    val save = rememberPictureSaver()
    val copy = rememberPictureCopier { host?.onNotice?.invoke(it) }
    val sent = pictures.filter { it.artifactId.isNotEmpty() }
    val there = save != null && sent.any { files?.ownSize(it.artifactId) != null }
    val several = pictures.size > 1
    return remember(sent, there, several, more, save, copy, host) {
        val one = sent.singleOrNull()?.takeIf { !several && host != null && (there || files == null) }
        PictureChoices(
            onCopy = if (one != null && copy != null) ({ copy(one.artifactId, one.name, host?.target) }) else null,
            onDownload = if (there && save != null) ({ save(sent) }) else null,
            all = several,
            more = more,
        )
    }
}

/** Saves a picture as the viewer does, or several with one question and one notice; null where files cannot be read. */
@Composable
private fun rememberPictureSaver(): ((List<MessagePart.Image>) -> Unit)? {
    val files = LocalChatFiles.current
    val host = LocalChatFileHost.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    return remember(files, host, actions, scope) {
        if (files == null || host == null) null else { pictures ->
            scope.launch {
                val read = pictures.mapNotNull { picture ->
                    (files.path(picture.artifactId, host.target) as? Nadi2Result.Success)?.value?.let { NamedFile(it, files.openName(it, picture.name, picture.mimeType)) }
                }
                val one = pictures.singleOrNull()
                when {
                    one != null && read.isEmpty() -> host.onNotice(getString(Res.string.files_open_failed, one.name))
                    one != null -> read.single().let { file ->
                        actions.save(file.path, file.name, picture = true) { result -> scope.launch { saveNotice(result, file.name)?.let(host.onNotice) } }
                    }
                    read.isEmpty() -> host.onNotice(getString(Res.string.files_saved_none))
                    else -> actions.saveAll(read) { result -> scope.launch { saveAllNotice(result, pictures.size)?.let(host.onNotice) } }
                }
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
 * Tapping the card opens the file in the system's app for it, or in the app a CSV or TSV as a table and Markdown or
 * text as words; the button saves a copy (a save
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

    val tabs = tableTabs(file.name, file.mimeType)
    val openText = host?.onOpenText?.takeIf { tabs == null && opensAsWords(file.name, file.mimeType) }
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
                        // The viewer reads the file itself, and says how that goes.
                        if (openText != null) openText(file) else withFile { path, name ->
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

/** What to say about how saving [asked] pictures at once ended; null when the person cancelled. */
internal suspend fun saveAllNotice(result: SaveAllResult, asked: Int): String? = when (result.outcome) {
    SaveOutcome.CANCELLED -> null
    SaveOutcome.PHOTOS_DENIED -> getString(Res.string.files_photos_denied)
    SaveOutcome.FAILED -> getString(Res.string.files_saved_none)
    SaveOutcome.SAVED, SaveOutcome.SAVED_TO_PHOTOS -> when {
        result.saved < asked -> getString(Res.string.files_saved_some, result.saved, asked)
        result.outcome == SaveOutcome.SAVED -> getPluralString(Res.plurals.files_saved_pictures, asked, asked)
        else -> getPluralString(Res.plurals.files_saved_pictures_photos, asked, asked)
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

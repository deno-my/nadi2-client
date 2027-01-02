package com.nadi2.client.ui.artifacts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.artifacts.TableText
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactVersion
import com.nadi2.client.data.artifacts.ArtifactsState
import com.nadi2.client.data.artifacts.ArtifactsStore
import com.nadi2.client.data.artifacts.FileWords
import com.nadi2.client.data.thread.FileSource
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SpaceFiles
import com.nadi2.client.ui.MarkdownContent
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.files.FileActions
import com.nadi2.client.ui.files.FileTableWithNote
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.ViewerImage
import com.nadi2.client.ui.files.ViewerRequest
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.rememberTableWidths
import com.nadi2.client.ui.files.rowsText
import com.nadi2.client.ui.files.safeFileName
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.files.tableTabs
import com.nadi2.client.ui.files.width
import com.nadi2.client.ui.formatSize
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.pageWebAvailable
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_copied
import com.nadi2.client.ui.resources.artifact_delete
import com.nadi2.client.ui.resources.artifact_delete_refused
import com.nadi2.client.ui.resources.artifact_version_row
import com.nadi2.client.ui.resources.artifact_delete_text
import com.nadi2.client.ui.resources.artifact_delete_title
import com.nadi2.client.ui.resources.artifact_download
import com.nadi2.client.ui.resources.artifact_empty
import com.nadi2.client.ui.resources.artifact_latest
import com.nadi2.client.ui.resources.artifact_load_failed
import com.nadi2.client.ui.resources.artifact_no_preview
import com.nadi2.client.ui.resources.artifact_not_text
import com.nadi2.client.ui.resources.artifact_open_in
import com.nadi2.client.ui.resources.artifact_save_to_files
import com.nadi2.client.ui.resources.artifact_versions
import com.nadi2.client.ui.resources.artifact_versions_text
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.files_open_failed
import com.nadi2.client.ui.resources.files_select_kept
import com.nadi2.client.ui.resources.table_cut_start
import com.nadi2.client.ui.resources.table_unreadable
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.video.LocalVideoHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** A version read to this device, or how reading it went. */
sealed interface FileLoad {
    data object Loading : FileLoad

    data object Failed : FileLoad

    /**
     * Read to [path]; [name] is what to open, save or share it under. [words] are those of a text or Markdown file
     * and [table] the rows of a CSV or TSV, where they can be shown. [html] is a page's.
     */
    class Ready(val path: String, val name: String, val words: FileWords? = null, val table: TableText? = null, val html: String? = null) : FileLoad
}

/** The newest version of a file, as its list row describes it. */
fun Artifact.newest(): ArtifactVersion = ArtifactVersion(openId, botId, groupId, name, description, mimeType, size, version, createdAt)

/** One open file: its versions, newest first, the one picked, and that one read to this device. */
@Stable
class ArtifactView(val artifact: Artifact, internal val source: FileSource) {
    var versions: List<ArtifactVersion> by mutableStateOf(listOf(artifact.newest()))
    var picked: ArtifactVersion by mutableStateOf(artifact.newest())
    var file: FileLoad by mutableStateOf(FileLoad.Loading)
    internal var attempt by mutableIntStateOf(0)

    val kind: ArtifactKind get() = artifactKind(picked.mimeType, picked.name)

    val isLatest: Boolean get() = picked.id == versions.first().id

    /** The name the file gets in Files, a save dialog or the share sheet. */
    val fileName: String get() = (file as? FileLoad.Ready)?.name ?: safeFileName(picked.name)

    val path: String? get() = (file as? FileLoad.Ready)?.path

    /** Shows another version. It is only a preview: the file stays as it is. */
    fun pick(version: ArtifactVersion) {
        picked = version
    }

    fun retry() {
        attempt++
    }
}

/** Pages larger than this are not shown; they open in another app. */
private const val HTML_MAX_BYTES = 2L * 1024 * 1024

/** The file [artifact], read as [store] lists it: its newest version first ([Artifact.openId]), its versions when there are more. */
@Composable
fun rememberArtifactView(artifact: Artifact, store: ArtifactsStore): ArtifactView = rememberArtifactView(artifact, SpaceFiles(store.api), store)

/** The same read from [source], such as the file's chat. Without a [store] it is the one version. */
@Composable
internal fun rememberArtifactView(artifact: Artifact, source: FileSource, store: ArtifactsStore? = null): ArtifactView {
    val view = remember(artifact.id, artifact.openId) { ArtifactView(artifact, source) }
    val files = LocalChatFiles.current
    LaunchedEffect(view) {
        if (store == null || artifact.versionCount <= 1) return@LaunchedEffect
        val versions = (store.versions(artifact.id) as? Nadi2Result.Success)?.value.orEmpty()
        if (versions.isNotEmpty()) {
            view.versions = versions
            view.picked = versions.firstOrNull { it.id == view.picked.id } ?: versions.first()
        }
    }
    LaunchedEffect(view, view.picked.id, view.attempt) {
        val version = view.picked
        view.file = FileLoad.Loading
        if (files == null) {
            view.file = FileLoad.Failed
            return@LaunchedEffect
        }
        view.file = when (val result = files.path(version.id, view.source)) {
            is Nadi2Result.Failure -> {
                println("Nadi Bot: a file could not be loaded: ${loadFailure(result.error)}")
                FileLoad.Failed
            }
            is Nadi2Result.Success -> {
                val path = result.value
                val name = files.openName(path, version.name, version.mimeType)
                when (artifactKind(version.mimeType, version.name)) {
                    ArtifactKind.MARKDOWN, ArtifactKind.TEXT -> FileLoad.Ready(path, name, words = files.words(path))
                    ArtifactKind.TABLE -> FileLoad.Ready(path, name, table = files.table(path, tableTabs(version.name, version.mimeType) == true))
                    ArtifactKind.HTML -> FileLoad.Ready(path, name, html = if (version.size <= HTML_MAX_BYTES) withContext(Dispatchers.Default) { files.cache.read(path)?.decodeToString() } else null)
                    else -> FileLoad.Ready(path, name)
                }
            }
        }
    }
    return view
}

/** Why a file did not load, for the log: the kind of error with the server's status and code, never its words, which may name the file. */
internal fun loadFailure(error: Nadi2Error): String = when (error) {
    is Nadi2Error.Http -> listOfNotNull("HTTP ${error.status}", error.code?.filter { it.isLetterOrDigit() || it == '_' }?.take(40)).joinToString(" ")
    is Nadi2Error.Unauthorized -> "HTTP 401"
    is Nadi2Error.Network -> "no answer from the server"
    is Nadi2Error.Unexpected -> "not read or not stored"
}

/** What can be done with the open version: share, save, open in another app and copy its words. */
@Stable
class ArtifactCommands internal constructor(
    private val view: ArtifactView,
    private val actions: FileActions,
    private val notice: (suspend () -> String?) -> Unit,
    private val copyText: (String) -> Unit,
) {
    val ready: Boolean get() = view.file is FileLoad.Ready
    val canShare: Boolean get() = actions.canShare
    val canCopy: Boolean get() = view.kind.copies && !words().isNullOrEmpty()

    fun share(anchor: Rect?) {
        val path = view.path ?: return
        actions.share(path, view.fileName, anchor)
    }

    fun save() {
        val path = view.path ?: return
        val name = view.picked.name
        actions.save(path, view.fileName, picture = view.kind == ArtifactKind.IMAGE) { result -> notice { saveNotice(result, name) } }
    }

    fun openElsewhere() {
        val path = view.path ?: return
        val name = view.picked.name
        actions.open(path, view.fileName) { notice { getString(Res.string.files_open_failed, name) } }
    }

    fun copy() {
        copyText(words() ?: return)
        notice { getString(Res.string.artifact_copied) }
    }

    /** All the words of the file, also when only its start shows, or the rows of a table as a spreadsheet takes them. */
    private fun words(): String? = (view.file as? FileLoad.Ready)?.let { it.table?.rowsText() ?: it.words?.whole }
}

@Suppress("DEPRECATION") // LocalClipboardManager needs no platform ClipEntry; the text clipboard works on every target.
@Composable
fun rememberArtifactCommands(view: ArtifactView, onNotice: (String) -> Unit): ArtifactCommands {
    val actions = rememberFileActions()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    return remember(view, actions) {
        ArtifactCommands(view, actions, { words -> scope.launch { words()?.let(onNotice) } }, { clipboard.setText(AnnotatedString(it)) })
    }
}

/**
 * The open version as the app shows it: markdown and text with the chat's renderer, a CSV or TSV as a table, HTML in the
 * locked web view, pictures and videos with the chat's viewers. A PDF opens in QuickLook on a
 * phone (once, as the viewer opens) and in the system's app on a computer; any other file says
 * there is no preview, with Open in… and Save.
 */
@Composable
fun ArtifactBody(view: ArtifactView, commands: ArtifactCommands, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (val file = view.file) {
            FileLoad.Loading -> Spinner()
            FileLoad.Failed -> RetryLine(stringResource(Res.string.artifact_load_failed), view::retry)
            is FileLoad.Ready -> when (view.kind) {
                ArtifactKind.MARKDOWN, ArtifactKind.TEXT -> if (file.words == null) NoPreview(view, commands, stringResource(Res.string.artifact_not_text)) else WordsBody(file.words, view.kind == ArtifactKind.MARKDOWN)
                ArtifactKind.TABLE -> if (file.table == null) NoPreview(view, commands, stringResource(Res.string.table_unreadable)) else TableBody(file.table)
                ArtifactKind.HTML -> if (file.html != null && pageWebAvailable) HtmlPreview(file.html) else NoPreview(view, commands)
                ArtifactKind.IMAGE -> PictureBody(view)
                ArtifactKind.VIDEO -> VideoBody(view)
                ArtifactKind.PDF -> {
                    if (!desktop) LaunchedEffect(file.path) { commands.openElsewhere() }
                    NoPreview(view, commands, why = null)
                }
                ArtifactKind.OTHER -> NoPreview(view, commands)
            }
        }
    }
}

@Composable
private fun WordsBody(words: FileWords, markdown: Boolean) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = if (desktop) 32.dp else 20.dp, vertical = if (desktop) 24.dp else 16.dp)
            .navigationBarsPadding(),
    ) {
        if (words.shown.isBlank() && !words.cut) Text(stringResource(Res.string.artifact_empty), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        else SelectionContainer {
            Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                if (markdown) MarkdownContent(words.shown) else Text(words.shown, color = colors.foreground, style = Nadi2Theme.type.mono)
            }
        }
        if (words.cut) Text(stringResource(Res.string.table_cut_start), Modifier.padding(top = Nadi2Spacing.md), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
}

@Composable
private fun TableBody(table: TableText) {
    val desktop = Nadi2Theme.isDesktop
    val widths = rememberTableWidths(table)
    Column(Modifier.widthIn(max = maxOf(widths.width(), 480.dp) + (if (desktop) 64.dp else 32.dp)).fillMaxSize().padding(horizontal = if (desktop) 32.dp else 16.dp, vertical = if (desktop) 24.dp else 16.dp).navigationBarsPadding()) {
        FileTableWithNote(table, widths)
    }
}

@Composable
private fun PictureBody(view: ArtifactView) {
    val files = LocalChatFiles.current
    val viewer = LocalImageViewerHost.current
    val id = view.picked.id
    val picture by produceState<ImageBitmap?>(files?.cachedImage(id), id) { if (value == null) value = files?.image(id, view.source) }
    val image = picture
    Box(Modifier.fillMaxSize().padding(Nadi2Spacing.xl), contentAlignment = Alignment.Center) {
        if (image == null) {
            Spinner()
        } else {
            Image(
                image, view.picked.name,
                Modifier.fillMaxSize().clickable(role = Role.Image) { viewer?.open(ViewerRequest(listOf(ViewerImage(id, view.picked.name)), 0, view.source)) },
                contentScale = ContentScale.Fit,
            )
        }
    }
}

@Composable
private fun VideoBody(view: ArtifactView) {
    val files = LocalChatFiles.current
    val videos = LocalVideoHost.current
    val version = view.picked
    val poster by produceState(files?.cachedPoster(version.id), version.id) { if (value == null) value = files?.poster(version.id, version.name, version.mimeType, view.source) }
    val play = { videos?.open(MessagePart.File(version.id, version.name, version.mimeType, version.size), view.source) }
    Box(Modifier.fillMaxSize().padding(Nadi2Spacing.xl), contentAlignment = Alignment.Center) {
        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black).clickable(role = Role.Button) { play() }, contentAlignment = Alignment.Center) {
            poster?.let { Image(it.image, null, Modifier.widthIn(max = 720.dp), contentScale = ContentScale.Fit) } ?: Spacer(Modifier.size(320.dp, 180.dp))
            Box(Modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Nadi2Icon(Nadi2Icons.Play, 26.dp, Color.White, contentDescription = version.name)
            }
        }
    }
}

/** A file the app does not show: its icon, name and size, [why] there is nothing to see, and Open in… with Save beside it. */
@Composable
internal fun NoPreview(view: ArtifactView, commands: ArtifactCommands, why: String? = stringResource(Res.string.artifact_no_preview)) {
    val desktop = Nadi2Theme.isDesktop
    NoPreview(
        view.kind.icon(), view.picked.name, view.picked.size, why, commands::openElsewhere, commands::save, commands.ready,
        Modifier.padding(horizontal = if (desktop) 40.dp else 30.dp).padding(top = if (desktop) 160.dp else 150.dp),
    )
}

/** The same for any file. */
@Composable
internal fun NoPreview(icon: ImageVector, name: String, size: Long, why: String?, onOpen: () -> Unit, onSave: () -> Unit, ready: Boolean, modifier: Modifier = Modifier, saveLabel: String = stringResource(if (Nadi2Theme.isDesktop) Res.string.artifact_download else Res.string.artifact_save_to_files)) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KindTile(icon, if (desktop) 56.dp else 64.dp)
        Text(name, color = colors.foreground, style = (if (desktop) Nadi2Theme.type.cardTitle else Nadi2Theme.type.headline).copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
        if (size > 0) Text(formatSize(size), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        if (why != null) Text(why, Modifier.widthIn(max = 300.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            val buttons = if (desktop) ButtonSize.SMALL else ButtonSize.DEFAULT
            Nadi2Button(stringResource(Res.string.artifact_open_in), onOpen, size = buttons, icon = Nadi2Icons.ArrowUpRight, enabled = ready)
            Nadi2Button(
                saveLabel, onSave,
                variant = ButtonVariant.SECONDARY, size = buttons, icon = Nadi2Icons.Download, enabled = ready,
            )
        }
    }
}

/** A file kind's icon on a soft tile. */
@Composable
internal fun KindTile(icon: ImageVector, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.25f)).background(Nadi2Theme.colors.muted), contentAlignment = Alignment.Center) {
        Nadi2Icon(icon, size * 0.48f, Nadi2Theme.colors.foreground)
    }
}

/** What the last change that did not work says: the server's words, or why a delete was refused. */
@Composable
internal fun ArtifactsState.noticeText(): String? =
    notice ?: when {
        removeRefused -> stringResource(Res.string.artifact_delete_refused)
        someKept -> stringResource(Res.string.files_select_kept)
        else -> null
    }

/** `Delete "Penang day plan"?`: every version goes, for good. */
@Composable
fun DeleteArtifactDialog(artifact: Artifact, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val count = artifact.versionCount.coerceAtLeast(1)
    ConfirmDialog(
        title = stringResource(Res.string.artifact_delete_title, artifact.name),
        message = pluralStringResource(Res.plurals.artifact_delete_text, count, count),
        confirmLabel = stringResource(Res.string.artifact_delete),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
    )
}

/** The phone's Versions sheet: each version, newest first and marked Latest; picking one previews it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionsSheet(view: ArtifactView, botName: String?, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    Nadi2BottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.artifact_versions), Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), onDismiss, iconSize = 17.dp)
            }
            if (botName != null) {
                Text(stringResource(Res.string.artifact_versions_text, botName), Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            }
            view.versions.forEachIndexed { index, version ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 20.dp), color = colors.border)
                VersionRow(version, latest = index == 0, picked = version.id == view.picked.id) {
                    view.pick(version)
                    onDismiss()
                }
            }
        }
    }
}

/**
 * One version: a single button for VoiceOver and TalkBack, read as "Version 2, 3 Dec, 10:00,
 * Latest", selected while it is the one shown. Its parts say nothing on their own.
 */
@Composable
private fun VersionRow(version: ArtifactVersion, latest: Boolean, picked: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val time = versionTimeText(version.createdAt)
    val label = stringResource(Res.string.artifact_version_row, version.version, time) +
        if (latest) ", " + stringResource(Res.string.artifact_latest) else ""
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                selected = picked
                onClick { onClick(); true }
            }
            .heightIn(min = 50.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("v${version.version}", Modifier.width(30.dp), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(time, color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (latest) SmallBadge(stringResource(Res.string.artifact_latest))
        }
        if (picked) Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.foreground)
    }
}

/** A small grey label: `v3`, `MD`, `Latest`. */
@Composable
internal fun SmallBadge(text: String, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    Text(
        text,
        modifier.clip(RoundedCornerShape(5.dp)).background(Nadi2Theme.colors.muted).padding(horizontal = if (desktop) 5.dp else 7.dp, vertical = 1.dp),
        color = Nadi2Theme.colors.mutedForeground,
        style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
    )
}

/** A short line near the bottom, such as "Copied" or where a file was saved, for a few seconds. */
@Composable
fun ArtifactNotice(text: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    var shown by remember { mutableStateOf(text) }
    if (text != null) shown = text
    LaunchedEffect(text) {
        if (text != null) {
            delay(3_500)
            onDismiss()
        }
    }
    val fade = if (LocalReduceMotion.current) 0 else 1
    AnimatedVisibility(text != null, modifier, enter = fadeIn(tween(160 * fade)), exit = fadeOut(tween(220 * fade))) {
        Text(
            shown.orEmpty(),
            // Clear of the screen's edges when a longer sentence takes two lines.
            Modifier.padding(horizontal = 24.dp).clip(CircleShape).background(colors.primary).padding(horizontal = 16.dp, vertical = 7.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = shown.orEmpty() },
            color = colors.primaryForeground,
            style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium),
            textAlign = TextAlign.Center,
        )
    }
}

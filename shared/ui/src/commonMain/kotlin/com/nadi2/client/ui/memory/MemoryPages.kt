package com.nadi2.client.ui.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.memory.MemoryDocument
import com.nadi2.client.ui.ProfileSectionLabel
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.files.rememberFileSaver
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.memory_archive
import com.nadi2.client.ui.resources.memory_delete
import com.nadi2.client.ui.resources.memory_delete_body
import com.nadi2.client.ui.resources.memory_delete_title
import com.nadi2.client.ui.resources.memory_download
import com.nadi2.client.ui.resources.memory_load_failed
import com.nadi2.client.ui.resources.memory_lost
import com.nadi2.client.ui.resources.memory_main
import com.nadi2.client.ui.resources.memory_save
import com.nadi2.client.ui.resources.memory_show_more
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** What a note is called: its own name, unless another of [all] would have the same. */
@Composable
internal fun memoryTitle(document: MemoryDocument, all: List<MemoryDocument>): String {
    val main = stringResource(Res.string.memory_main)
    val archive = stringResource(Res.string.memory_archive)
    val title = { note: MemoryDocument -> if (note.isMain) main else if (note.isArchive) archive else note.path.removeSuffix(".md") }
    return title(document).takeUnless { own -> all.any { it.id != document.id && title(it) == own } } ?: document.path
}

/** The notes of a bot in its profile, the first few with Show more; nothing while it remembers nothing. */
@Composable
internal fun BotMemorySection(viewModel: MemoryViewModel, label: String, onOpen: (MemoryDocument) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.load()
        onPauseOrDispose { }
    }
    var all by remember(viewModel) { mutableStateOf(false) }
    if (!state.shown && !state.loadFailed) return
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        ProfileSectionLabel(label)
        val documents = state.documents.orEmpty()
        if (documents.isNotEmpty()) {
            MemoryRows(
                if (all) documents else documents.take(FIRST_NOTES), documents, onOpen,
                footer = if (state.lostKilobytes > 0) stringResource(Res.string.memory_lost, state.lostKilobytes) else null,
                more = if (documents.size > FIRST_NOTES && !all) ({ all = true }) else null,
            )
        }
        if (state.loadFailed) ErrorLine(stringResource(Res.string.memory_load_failed))
    }
}

/** A card with a row for each of [shown]; [all] tells names apart. */
@Composable
internal fun MemoryRows(shown: List<MemoryDocument>, all: List<MemoryDocument>, onOpen: (MemoryDocument) -> Unit, footer: String? = null, more: (() -> Unit)? = null) {
    val titles = shown.map { memoryTitle(it, all) }
    val showMore = stringResource(Res.string.memory_show_more)
    SettingsSection(null, footer = footer) {
        shown.forEachIndexed { index, document -> row(titles[index], icon = Nadi2Icons.Brain, trailing = SettingsTrailing.Chevron, onClick = { onOpen(document) }) }
        if (more != null) row(showMore, onClick = more)
    }
}

/** The open note: its Markdown to read and, with [canEdit], change, download and delete. */
@Composable
internal fun MemoryEditor(viewModel: MemoryViewModel, canEdit: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val document = state.open ?: return
    val title = memoryTitle(document, state.documents.orEmpty())
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    val save = rememberFileSaver { notice = it }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        state.problem?.let { ErrorLine(stringResource(it)) }
        Nadi2TextField(
            viewModel.draft, "", enabled = canEdit && !state.busy, singleLine = false, minHeight = 220.dp, maxLines = Int.MAX_VALUE,
            textStyle = Nadi2Theme.type.secondary.copy(fontFamily = FontFamily.Monospace), label = title,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2Button(
                stringResource(Res.string.memory_download), { scope.launch { viewModel.latest(document)?.let { save(it.id, it.fileName, it.content.encodeToByteArray()) } } },
                variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Download, enabled = !state.busy,
            )
            Spacer(Modifier.weight(1f))
            if (canEdit && !document.isMain) Nadi2Button(stringResource(Res.string.memory_delete), viewModel::askToRemove, variant = ButtonVariant.SECONDARY, ink = Nadi2Theme.colors.destructive, enabled = !state.busy)
            if (canEdit) Nadi2Button(stringResource(Res.string.memory_save), viewModel::save, enabled = !state.conflict && viewModel.draft.text.toString() != document.content, busy = state.busy)
        }
        notice?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption) }
    }
    if (state.askingToRemove) ConfirmDialog(
        title = stringResource(Res.string.memory_delete_title, title),
        message = stringResource(Res.string.memory_delete_body),
        confirmLabel = stringResource(Res.string.memory_delete),
        onConfirm = viewModel::remove, onDismiss = viewModel::keep, destructive = true,
    )
}

private const val FIRST_NOTES = 5

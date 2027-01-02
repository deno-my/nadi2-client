package com.nadi2.client.ui.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.artifacts.TableText
import com.nadi2.client.ui.FileNoticeToast
import com.nadi2.client.ui.artifacts.NoPreview
import com.nadi2.client.ui.cards.formatCount
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_download
import com.nadi2.client.ui.resources.artifact_open_in
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.chat_table_close
import com.nadi2.client.ui.resources.chat_table_copy
import com.nadi2.client.ui.resources.files_open_failed
import com.nadi2.client.ui.resources.table_cut_both
import com.nadi2.client.ui.resources.table_cut_columns
import com.nadi2.client.ui.resources.table_cut_rows
import com.nadi2.client.ui.resources.table_cut_start
import com.nadi2.client.ui.resources.table_unreadable
import com.nadi2.client.ui.tableTsv
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * A CSV or TSV file of a chat, read to this device at [path], whole; [openName] is what to open or save it
 * under. [table] is what of it shows, or null when it cannot be shown as one.
 */
@Immutable
class TableFile(val name: String, val openName: String, val size: Long, val path: String, val table: TableText?)

/** The rows of a table as a spreadsheet takes them from the clipboard. */
internal fun TableText.rowsText(): String = tableTsv(listOf(header) + rows)

/** The rows of [file] over the chat: in a dialog as wide as they need on a computer, in a sheet on a phone. */
@Composable
internal fun TableFileViewer(file: TableFile, onClose: () -> Unit) {
    val widths = file.table?.let { rememberTableWidths(it) }
    val needed = if (widths == null) 0.dp else widths.width() + Nadi2Spacing.lg * 2
    FileLayer(needed.coerceIn(480.dp, 1_040.dp), onClose) { room ->
        val edges = if (Nadi2Theme.isDesktop) PaddingValues(Nadi2Spacing.lg) else PaddingValues(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = Nadi2Spacing.lg)
        Content(file, widths, onClose, room.padding(edges))
    }
}

/**
 * Where a file of a chat lies over it: a dialog [width] wide on a computer, a sheet on a phone. [content] gets the
 * height it may take, which on a phone it fills.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileLayer(width: Dp, onClose: () -> Unit, content: @Composable (Modifier) -> Unit) {
    if (Nadi2Theme.isDesktop) {
        val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.let { it.width.toDp() to it.height.toDp() } }
        Nadi2Dialog(onClose) {
            DialogSurface(width = width.coerceAtMost(window.first - 72.dp), padding = PaddingValues(0.dp)) {
                content(Modifier.heightIn(max = (window.second * 0.8f).coerceAtLeast(240.dp) + Nadi2Spacing.lg * 2))
            }
        }
    } else {
        Nadi2BottomSheet(onClose) { content(Modifier.fillMaxHeight(0.92f)) }
    }
}

@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun Content(file: TableFile, widths: TableWidths?, onClose: () -> Unit, modifier: Modifier) {
    val desktop = Nadi2Theme.isDesktop
    val tint = Nadi2Theme.colors.mutedForeground
    val table = file.table
    val clipboard = LocalClipboardManager.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    val copied = stringResource(Res.string.chat_copied)
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(3_500)
        notice = null
    }
    val open = { actions.open(file.path, file.openName) { scope.launch { notice = getString(Res.string.files_open_failed, file.name) } } }
    val save = { actions.save(file.path, file.openName, picture = false) { result -> scope.launch { notice = saveNotice(result, file.name) } } }
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        Column(if (desktop) Modifier else Modifier.fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(end = Nadi2Spacing.sm)) { if (table != null) FileTitle(file.name) }
                if (table != null) {
                    Nadi2IconButton(Nadi2Icons.Copy, stringResource(Res.string.chat_table_copy), {
                        clipboard.setText(AnnotatedString(table.rowsText()))
                        notice = copied
                    }, tint = tint, square = true)
                    Nadi2IconButton(Nadi2Icons.Download, stringResource(Res.string.artifact_download), save, tint = tint, square = true)
                    Nadi2IconButton(Nadi2Icons.ArrowUpRight, stringResource(Res.string.artifact_open_in), open, tint = tint, square = true)
                }
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.chat_table_close), onClose, tint = tint, square = true)
            }
            if (table != null && widths != null) FileTableWithNote(table, widths)
            else NoPreview(
                Nadi2Icons.FileText, file.name, file.size, stringResource(Res.string.table_unreadable), open, save, ready = true,
                Modifier.padding(top = if (desktop) 28.dp else 130.dp, bottom = if (desktop) 44.dp else 0.dp), saveLabel = stringResource(Res.string.artifact_download),
            )
        }
        notice?.let { FileNoticeToast(it, Modifier.padding(bottom = Nadi2Spacing.lg)) }
    }
}

/** A long name is cut before its ending, which says what kind of file it is. */
@Composable
internal fun FileTitle(name: String) {
    val color = Nadi2Theme.colors.foreground
    val ending = name.substringAfterLast('.', "").takeIf { it.length in 1..5 }?.let { ".$it" }.orEmpty()
    Row(Modifier.clearAndSetSemantics { contentDescription = name; heading() }) {
        Text(name.removeSuffix(ending), Modifier.weight(1f, fill = false), color = color, style = dialogTitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (ending.isNotEmpty()) Text(ending, color = color, style = dialogTitleStyle, maxLines = 1)
    }
}

/** [table] in the height that is left, and under it that this is not all of the file. */
@Composable
internal fun ColumnScope.FileTableWithNote(table: TableText, widths: TableWidths) {
    FileTable(table, widths, Modifier.weight(1f, fill = false).fillMaxWidth())
    val rows = formatCount(table.rows.size)
    val columns = formatCount(table.header.size)
    val note = when {
        !table.cut.any -> return
        table.cut.rows && table.rows.size < 2 -> stringResource(Res.string.table_cut_start)
        table.cut.rows && table.cut.columns -> stringResource(Res.string.table_cut_both, rows, columns)
        table.cut.rows -> stringResource(Res.string.table_cut_rows, rows)
        else -> stringResource(Res.string.table_cut_columns, columns)
    }
    Text(note, Modifier.padding(top = Nadi2Spacing.md), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

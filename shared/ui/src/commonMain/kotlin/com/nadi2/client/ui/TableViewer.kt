package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.BubbleTable
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.components.inlineMarkdown
import com.nadi2.client.ui.components.LocalOnCopied
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.chat_table
import com.nadi2.client.ui.resources.chat_table_close
import com.nadi2.client.ui.resources.chat_table_copy
import com.nadi2.client.ui.resources.chat_table_download
import com.nadi2.client.ui.resources.chat_table_expand
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Opens a table of a message large, over the whole chat; null where the message opens it itself. */
internal val LocalExpandTable = staticCompositionLocalOf<((MdBlock.Table) -> Unit)?> { null }

/** The room a computer's dialog gives each column. */
private val TABLE_COLUMN = 170.dp

private const val CSV_NAME = "table.csv"

/** So a spreadsheet reads the file as UTF-8. */
private const val BYTE_ORDER_MARK = "\uFEFF"

internal fun MdAlign.text(): TextAlign = when (this) {
    MdAlign.START -> TextAlign.Start
    MdAlign.CENTER -> TextAlign.Center
    MdAlign.END -> TextAlign.End
}

/** A table inside a message: [cells] are its texts as the message shows them, the header's first. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
internal fun MessageTable(table: MdBlock.Table, cells: List<AnnotatedString>) {
    val clipboard = LocalClipboardManager.current
    val onCopied = LocalOnCopied.current
    val expand = LocalExpandTable.current
    var expanded by remember { mutableStateOf(false) }
    val columns = table.header.size
    val tint = Nadi2Theme.colors.mutedForeground
    BubbleTable(
        cells.take(columns), cells.drop(columns).chunked(columns.coerceAtLeast(1)), table.alignments.map { it.text() },
        title = stringResource(Res.string.chat_table),
        tools = {
            Nadi2IconButton(Nadi2Icons.Copy, stringResource(Res.string.chat_table_copy), {
                clipboard.setText(AnnotatedString(tableTsv(table.plainRows())))
                onCopied()
            }, tint = tint, iconSize = 14.dp, size = Nadi2Layout.controlHeightSm, square = true)
            Nadi2IconButton(
                Nadi2Icons.Maximize, stringResource(Res.string.chat_table_expand), { if (expand != null) expand(table) else expanded = true },
                tint = tint, iconSize = 14.dp, size = Nadi2Layout.controlHeightSm, square = true,
            )
        },
    )
    if (expanded) TableViewer(table, onClose = { expanded = false })
}

/** A table large: a dialog on a computer, a sheet on a phone, with its rows to copy or download as CSV. */
@Composable
internal fun TableViewer(table: MdBlock.Table, onClose: () -> Unit) {
    // A page shows in the chat, which the table lies over.
    val openAndClose: ((String, String) -> Unit)? = LocalOpenPage.current?.let { open -> { id, title -> onClose(); open(id, title) } }
    CompositionLocalProvider(LocalOpenPage provides openAndClose) { TableLayer(table, onClose) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TableLayer(table: MdBlock.Table, onClose: () -> Unit) {
    if (Nadi2Theme.isDesktop) {
        val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.let { it.width.toDp() to it.height.toDp() } }
        val width = (TABLE_COLUMN * table.header.size).coerceIn(480.dp, 1_040.dp).coerceAtMost(window.first - 72.dp)
        Nadi2Dialog(onClose) {
            DialogSurface(width = width, padding = PaddingValues(Nadi2Spacing.lg)) {
                TableViewerContent(table, onClose, Modifier.heightIn(max = (window.second * 0.8f).coerceAtLeast(240.dp)))
            }
        }
    } else {
        Nadi2BottomSheet(onClose) {
            TableViewerContent(table, onClose, Modifier.fillMaxHeight(0.92f).padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = Nadi2Spacing.lg))
        }
    }
}

/** What [TableViewer] shows, for previews too. */
@Suppress("DEPRECATION")
@Composable
internal fun TableViewerContent(table: MdBlock.Table, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val clipboard = LocalClipboardManager.current
    val files = LocalChatFiles.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    val copied = stringResource(Res.string.chat_copied)
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3_500)
            notice = null
        }
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.chat_table), Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            Text(
                notice.orEmpty(),
                Modifier.weight(1f).padding(horizontal = Nadi2Spacing.md).semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), textAlign = TextAlign.End, maxLines = 1,
            )
            Nadi2IconButton(Nadi2Icons.Copy, stringResource(Res.string.chat_table_copy), {
                clipboard.setText(AnnotatedString(tableTsv(table.plainRows())))
                notice = copied
            }, tint = colors.mutedForeground, square = true)
            if (files != null) {
                Nadi2IconButton(Nadi2Icons.Download, stringResource(Res.string.chat_table_download), {
                    val csv = tableCsv(table.plainRows())
                    scope.launch {
                        val path = files.cache.store("table-${csv.hashCode().toUInt()}", (BYTE_ORDER_MARK + csv).encodeToByteArray())
                        actions.save(path, CSV_NAME, picture = false) { result -> scope.launch { notice = saveNotice(result, CSV_NAME) } }
                    }
                }, tint = colors.mutedForeground, square = true)
            }
            Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.chat_table_close), onClose, tint = colors.mutedForeground, square = true)
        }
        SelectionContainer(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            BubbleTable(
                table.header.map { inlineMarkdown(it) }, table.rows.map { row -> row.map { inlineMarkdown(it) } }, table.alignments.map { it.text() },
                Modifier.fillMaxWidth(),
                maxColumnWidth = if (Nadi2Theme.isDesktop) 420.dp else 280.dp,
            )
        }
    }
}

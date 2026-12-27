package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.artifacts.KindTile
import com.nadi2.client.ui.components.BubbleTable
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DialogScrim
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SheetSurface
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_download
import com.nadi2.client.ui.resources.artifact_open_in
import com.nadi2.client.ui.resources.artifact_save_to_files
import com.nadi2.client.ui.resources.chat_table_close
import com.nadi2.client.ui.resources.chat_table_copy
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/*
 * Mockups of a CSV or TSV file as a table, for pictures only: nothing in the app opens these, their
 * new words are not translated and the files are made up. It is the viewer of a chat's tables, with
 * the file's name, the rows' numbers and a way to open the file in another app.
 */

private const val CUT = "Showing the first 2,000 rows. Open the file in another app to see them all."
private const val UNREADABLE = "This file cannot be shown as a table. Open it in another app."

/** A made-up file; one with no [rows] cannot be read. */
enum class TableFile(val file: String, val size: Int, internal val header: List<String>, internal val rows: List<List<String>>, internal val cut: Boolean = false) {
    NORMAL("Ferry times.csv", 412, listOf("From", "To", "Leaves", "Arrives", "Fare (RM)"), FERRIES),
    WIDE(
        "Hotel comparison.tsv", 2_870,
        listOf("Hotel", "Area", "Price a night (RM)", "Rating", "Breakfast", "Walk to the jetty", "Pool", "Parking", "Check-in", "Check-out", "Free to cancel until", "Phone", "Notes"), HOTELS,
    ),
    LONG("Bookings 2026.csv", 1_640_000, listOf("Date", "Guest", "Room", "Nights", "Total (RM)"), BOOKINGS, cut = true),
    UNREADABLE("Old bookings.csv", 96_000, emptyList(), emptyList()),
}

private val FERRIES = listOf("06:30", "07:15", "08:00", "08:45", "09:30", "11:00", "12:30", "14:00", "16:15", "18:00").mapIndexed { i, leaves ->
    val (hour, minute) = leaves.split(":").map(String::toInt)
    val arrives = hour * 60 + minute + 20
    val out = i % 2 == 0
    listOf(if (out) "Butterworth" else "George Town", if (out) "George Town" else "Butterworth", leaves, "${(arrives / 60).toString().padStart(2, '0')}:${(arrives % 60).toString().padStart(2, '0')}", "2.00")
}

private val HOTELS = listOf(
    listOf("Armenian Street House", "George Town", "320", "8.9", "Included", "4 minutes", "No", "Street", "14:00", "11:00", "17 Dec", "04-000 0101", "Closest to the jetty"),
    listOf("The Shophouse Rooms", "George Town", "285", "8.4", "RM 18", "9 minutes", "No", "None", "15:00", "12:00", "18 Dec", "04-000 0102", "Lends bicycles for free"),
    listOf("Jetty View Hotel", "Weld Quay", "390", "9.1", "Included", "2 minutes", "Roof", "Free", "15:00", "12:00", "12 Dec", "04-000 0103", "Ask for a room on the sea side"),
    listOf("Lebuh Chulia Inn", "George Town", "210", "7.8", "None", "12 minutes", "No", "None", "14:00", "11:00", "19 Dec", "04-000 0104", "Noisy on Saturday nights"),
    listOf("Gurney Bay Suites", "Gurney Drive", "365", "8.7", "Included", "15 minutes by car", "Yes", "Free", "15:00", "12:00", "16 Dec", "04-000 0105", "Large family rooms"),
    listOf("Hillside Lodge", "Air Itam", "240", "8.2", "RM 15", "20 minutes by car", "No", "Free", "14:00", "12:00", "18 Dec", "04-000 0106", "Near the Penang Hill train"),
)

private val BOOKINGS = List(48) { i ->
    val names = listOf("Aina Rashid", "Farid Hamzah", "Tan Mei Ling", "Kavitha Nair", "Hafiz Osman", "Siti Zulaikha", "Jason Lim", "Priya Raj")
    val nights = 1 + i * 5 % 4
    listOf("${2 + i / 3} Jan 2026", names[i * 5 % 8], "${101 + i * 7 % 24}", "$nights", (nights * (210 + i * 35 % 180)).toString().let { if (it.length > 3) "${it.dropLast(3)},${it.takeLast(3)}" else it })
}

/** The open [file] over the chat: a dialog on a computer, a sheet on a phone. */
@Composable
fun TableFileMock(file: TableFile) {
    if (Nadi2Theme.isDesktop) {
        // As wide as the table needs, within what the viewer of a chat's tables allows.
        val width = when (file) {
            TableFile.NORMAL -> 507.dp
            TableFile.WIDE -> 1_040.dp
            TableFile.LONG -> 496.dp
            TableFile.UNREADABLE -> 480.dp
        }
        DialogScrim({}) {
            DialogSurface(width = width, padding = PaddingValues(Nadi2Spacing.lg)) { Column(Modifier.heightIn(max = 640.dp)) { Viewer(file) } }
        }
    } else {
        Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.overlay), contentAlignment = Alignment.BottomCenter) {
            SheetSurface(Modifier.fillMaxHeight(0.92f)) {
                Column(Modifier.fillMaxSize().navigationBarsPadding().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = Nadi2Spacing.lg)) { Viewer(file) }
            }
        }
    }
}

@Composable
private fun ColumnScope.Viewer(file: TableFile) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val readable = file.rows.isNotEmpty()
    val openIn = stringResource(Res.string.artifact_open_in)
    val save = stringResource(if (desktop) Res.string.artifact_download else Res.string.artifact_save_to_files)
    Row(Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).padding(end = Nadi2Spacing.sm)) {
            // A long name is cut before its ending, which says what kind of file it is.
            if (readable) {
                Text(file.file.substringBeforeLast('.'), Modifier.weight(1f, fill = false), color = colors.foreground, style = dialogTitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(".${file.file.substringAfterLast('.')}", color = colors.foreground, style = dialogTitleStyle, maxLines = 1)
            }
        }
        if (readable) {
            Nadi2IconButton(Nadi2Icons.Copy, stringResource(Res.string.chat_table_copy), {}, tint = colors.mutedForeground, square = true)
            Nadi2IconButton(Nadi2Icons.Download, save, {}, tint = colors.mutedForeground, square = true)
            Nadi2IconButton(Nadi2Icons.ArrowUpRight, openIn, {}, tint = colors.mutedForeground, square = true)
        }
        Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.chat_table_close), {}, tint = colors.mutedForeground, square = true)
    }
    if (!readable) return NoTable(file, openIn, save)
    fun number(text: String) = AnnotatedString(text, SpanStyle(color = colors.mutedForeground, fontWeight = FontWeight.Normal))
    val numbers = file.header.indices.map { at -> file.rows.all { it[at].replace(",", "").toDoubleOrNull() != null } }
    Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        BubbleTable(
            listOf(number("")) + file.header.map(::AnnotatedString),
            file.rows.mapIndexed { i, row -> listOf(number("${i + 1}")) + row.map(::AnnotatedString) },
            listOf(TextAlign.End) + numbers.map { if (it) TextAlign.End else TextAlign.Start },
            Modifier.fillMaxWidth(),
            maxColumnWidth = if (desktop) 420.dp else 280.dp,
        )
    }
    if (file.cut) Text(CUT, Modifier.padding(top = Nadi2Spacing.md), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

/** As a file the app has no preview for. */
@Composable
private fun NoTable(file: TableFile, openIn: String, save: String) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(
        Modifier.fillMaxWidth().padding(top = if (desktop) 28.dp else 130.dp, bottom = if (desktop) 44.dp else 0.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KindTile(Nadi2Icons.FileText, if (desktop) 56.dp else 64.dp)
        Text(file.file, color = colors.foreground, style = (if (desktop) Nadi2Theme.type.cardTitle else Nadi2Theme.type.headline).copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
        Text(formatSize(file.size.toLong()), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Text(UNREADABLE, Modifier.widthIn(max = 300.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            val size = if (desktop) ButtonSize.SMALL else ButtonSize.DEFAULT
            Nadi2Button(openIn, {}, size = size, icon = Nadi2Icons.ArrowUpRight)
            Nadi2Button(save, {}, variant = ButtonVariant.SECONDARY, size = size, icon = Nadi2Icons.Download)
        }
    }
}

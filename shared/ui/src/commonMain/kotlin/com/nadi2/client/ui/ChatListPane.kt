package com.nadi2.client.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.Nadi2Type
import com.nadi2.client.ui.theme.botColor
import com.nadi2.client.ui.theme.toTextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

/** Avatar size of a chat row. */
val ChatAvatarSize = 38.dp

/** The "Chats" pane: top bar, search, then the chats of each space under its name. */
@Composable
fun ChatListPane(store: ChatListStore, openMenu: () -> Unit, wide: Boolean) {
    val colors = Nadi2Theme.colors
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val search = rememberTextFieldState()
    val query = search.text.toString()
    val now by produceState(Clock.System.now()) {
        while (true) {
            delay(60_000)
            value = Clock.System.now()
        }
    }
    val zone = remember { TimeZone.currentSystemDefault() }

    Column(Modifier.fillMaxSize().background(if (wide) colors.sidebar else colors.background)) {
        TopBar("Chats", openMenu) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable { /* New chat comes with the chat screen. */ },
                contentAlignment = Alignment.Center,
            ) { ComposeGlyph(colors.foreground) }
        }
        SearchField(search)
        if (!state.live && !state.loading && state.error == null) {
            Text(
                "Reconnecting…",
                Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.xs),
                color = colors.faintForeground,
                style = Nadi2Type.footnote.toTextStyle(),
            )
        }

        val needle = query.trim()
        val sections = state.list.sections.map { section ->
            section to section.rows.filter {
                needle.isEmpty() || it.name.contains(needle, ignoreCase = true) || it.preview.contains(needle, ignoreCase = true)
            }
        }.filter { (_, rows) -> rows.isNotEmpty() }

        LazyColumn(Modifier.fillMaxSize()) {
            state.error?.let { error ->
                item { RetryLine(error.userText()) { scope.launch { store.refresh() } } }
            }
            if (state.loading && state.list.sections.isEmpty()) item { Spinner() }
            if (!state.loading && state.error == null && sections.isEmpty()) {
                item {
                    Text(
                        if (needle.isEmpty()) "No chats yet." else "No chats match \"$needle\".",
                        Modifier.fillMaxWidth().padding(Nadi2Spacing.xl),
                        color = colors.mutedForeground,
                        style = Nadi2Type.secondary.toTextStyle(),
                    )
                }
            }
            sections.forEach { (section, rows) ->
                item(key = "space-${section.spaceId}") { SpaceHeading(section.title) }
                items(rows, key = { "${section.spaceId}-${it.kind}-${it.id}" }) { row ->
                    ChatRowView(row, row.updatedAt?.let { formatChatTime(it, now, zone) }.orEmpty())
                }
            }
            item { Spacer(Modifier.height(Nadi2Spacing.xl)) }
        }
    }
}

@Composable
private fun SearchField(state: TextFieldState) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.xs)
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(colors.secondary)
            .heightIn(min = 36.dp)
            .padding(horizontal = Nadi2Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        SearchGlyph(colors.faintForeground)
        Box(Modifier.weight(1f)) {
            if (state.text.isEmpty()) Text("Search", color = colors.faintForeground, style = Nadi2Type.body.toTextStyle())
            BasicTextField(
                state = state,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = Nadi2Type.body.toTextStyle().copy(color = colors.foreground),
                cursorBrush = SolidColor(colors.foreground),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SpaceHeading(title: String) {
    Text(
        title,
        Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = Nadi2Spacing.lg, bottom = Nadi2Spacing.xs),
        color = Nadi2Theme.colors.faintForeground,
        style = Nadi2Type.footnote.toTextStyle().copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ChatRowView(row: ChatRow, time: String) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { /* Opening a chat comes with the chat screen. */ }
            .padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (row.kind) {
            ChatRow.Kind.BOT -> BotAvatar(row.color, row.id, ChatAvatarSize)
            ChatRow.Kind.GROUP -> GroupAvatar(row.memberColors, ChatAvatarSize)
        }
        Spacer(Modifier.width(Nadi2Spacing.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The name and pin take all the width the time leaves, so the time always ends at
                // the row's right edge and the name only truncates when it truly runs out of room.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        row.name,
                        Modifier.weight(1f, fill = false),
                        color = colors.foreground,
                        style = Nadi2Type.secondary.toTextStyle().copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (row.pinned) {
                        Spacer(Modifier.width(Nadi2Spacing.xs))
                        PinGlyph(colors.faintForeground)
                    }
                }
                if (time.isNotEmpty()) {
                    Spacer(Modifier.width(Nadi2Spacing.sm))
                    Text(time, color = colors.faintForeground, style = Nadi2Type.footnote.toTextStyle(), maxLines = 1, softWrap = false)
                }
            }
            Spacer(Modifier.height(Nadi2Spacing.xxs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.preview,
                    Modifier.weight(1f),
                    color = colors.mutedForeground,
                    style = Nadi2Type.caption.toTextStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.unread) {
                    Spacer(Modifier.width(Nadi2Spacing.sm))
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors.unread))
                }
            }
        }
    }
}

/** A bot: a round body in its colour with two eyes, like the bots in the other Nadi2 apps. */
@Composable
fun BotAvatar(color: String?, key: String, size: Dp) {
    val body = botColor(color, key)
    Canvas(Modifier.size(size)) {
        drawCircle(body)
        val eyeW = this.size.width * 0.11f
        val eyeH = this.size.height * 0.26f
        val gap = this.size.width * 0.12f
        val top = (this.size.height - eyeH) / 2
        listOf(this.size.width / 2 - gap - eyeW / 2, this.size.width / 2 + gap - eyeW / 2).forEach { x ->
            drawRoundRect(Nadi2Brand.botEye, Offset(x, top), Size(eyeW, eyeH), CornerRadius(eyeW / 2))
        }
    }
}

/** A group: a rounded square holding up to four members' colours. */
@Composable
fun GroupAvatar(memberColors: List<String>, size: Dp) {
    val colors = Nadi2Theme.colors
    val members = memberColors.take(4).mapIndexed { i, c -> botColor(c, i.toString()) }
    Canvas(Modifier.size(size).clip(RoundedCornerShape(Nadi2Radius.inset)).background(colors.card)) {
        val cell = this.size.width / 2
        val r = cell * 0.32f
        val centers = listOf(Offset(cell * 0.5f, cell * 0.5f), Offset(cell * 1.5f, cell * 0.5f), Offset(cell * 0.5f, cell * 1.5f), Offset(cell * 1.5f, cell * 1.5f))
        if (members.isEmpty()) {
            drawCircle(colors.faintForeground, r, Offset(this.size.width / 2, this.size.height / 2))
        } else {
            members.forEachIndexed { i, c -> drawCircle(c, r, centers[i]) }
        }
    }
}

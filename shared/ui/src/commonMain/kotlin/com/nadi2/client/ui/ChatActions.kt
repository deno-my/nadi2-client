package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.SnoozePreset
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.SwipeAction
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_archive_confirm
import com.nadi2.client.ui.resources.chat_delete
import com.nadi2.client.ui.resources.home_edit_profile
import com.nadi2.client.ui.resources.home_mark_read
import com.nadi2.client.ui.resources.home_mark_unread
import com.nadi2.client.ui.resources.home_pin
import com.nadi2.client.ui.resources.home_read
import com.nadi2.client.ui.resources.home_snooze
import com.nadi2.client.ui.resources.home_unpin
import com.nadi2.client.ui.resources.home_unread
import com.nadi2.client.ui.resources.home_unsnooze
import com.nadi2.client.ui.resources.snooze_next_week
import com.nadi2.client.ui.resources.snooze_one_hour
import com.nadi2.client.ui.resources.snooze_three_hours
import com.nadi2.client.ui.resources.snooze_tomorrow
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** What a chat row's menu and swipes do. */
class ChatActions(
    val toggleRead: (ChatRow) -> Unit,
    val togglePinned: (ChatRow) -> Unit,
    /** Until a time, or null to bring the chat back now. */
    val snooze: (ChatRow, Instant?) -> Unit,
    val archive: (ChatRow) -> Unit,
    val delete: (ChatRow) -> Unit,
    /** Only on a computer, where the menu has Edit profile. */
    val editProfile: ((ChatRow) -> Unit)? = null,
)

/** The words of a chat's menu and swipes, in the app's language. */
@Immutable
data class ChatActionLabels(
    val markRead: String,
    val markUnread: String,
    val read: String,
    val unread: String,
    val pin: String,
    val unpin: String,
    val snooze: String,
    val unsnooze: String,
    val editProfile: String,
    val archive: String,
    val delete: String,
    /** In the order of [SnoozePreset]. */
    val presets: List<String>,
) {
    fun readChange(row: ChatRow) = if (row.unread) markRead else markUnread

    fun pinChange(row: ChatRow) = if (row.pinned) unpin else pin
}

@Composable
fun chatActionLabels() = ChatActionLabels(
    markRead = stringResource(Res.string.home_mark_read),
    markUnread = stringResource(Res.string.home_mark_unread),
    read = stringResource(Res.string.home_read),
    unread = stringResource(Res.string.home_unread),
    pin = stringResource(Res.string.home_pin),
    unpin = stringResource(Res.string.home_unpin),
    snooze = stringResource(Res.string.home_snooze),
    unsnooze = stringResource(Res.string.home_unsnooze),
    editProfile = stringResource(Res.string.home_edit_profile),
    archive = stringResource(Res.string.bot_archive_confirm),
    delete = stringResource(Res.string.chat_delete),
    presets = listOf(
        stringResource(Res.string.snooze_one_hour),
        stringResource(Res.string.snooze_three_hours),
        stringResource(Res.string.snooze_tomorrow),
        stringResource(Res.string.snooze_next_week),
    ),
)

private val ChatRow.readIcon get() = if (unread) Nadi2Icons.MailOpen else Nadi2Icons.Mail

/** The choices for a bot's chat, the same on a computer and a phone, but for Edit profile. */
fun chatMenuItems(row: ChatRow, labels: ChatActionLabels, times: ChatTimeLabels, now: Instant, zone: TimeZone, actions: ChatActions): List<MenuItem> = buildList {
    add(MenuItem(labels.readChange(row), row.readIcon) { actions.toggleRead(row) })
    add(MenuItem(labels.pinChange(row), Nadi2Icons.Pin) { actions.togglePinned(row) })
    add(snoozeItem(row, labels, times, now, zone, actions))
    actions.editProfile?.let { edit -> add(MenuItem(labels.editProfile, Nadi2Icons.UserRound, startsGroup = true) { edit(row) }) }
    add(MenuItem(labels.archive, Nadi2Icons.Archive, startsGroup = true) { actions.archive(row) })
    add(MenuItem(labels.delete, Nadi2Icons.Trash2, destructive = true) { actions.delete(row) })
}

/** Snooze, with how long and when that is; or Unsnooze for a chat that is snoozed. */
fun snoozeItem(row: ChatRow, labels: ChatActionLabels, times: ChatTimeLabels, now: Instant, zone: TimeZone, actions: ChatActions): MenuItem =
    if (row.isSnoozed(now)) {
        MenuItem(labels.unsnooze, Nadi2Icons.AlarmClock) { actions.snooze(row, null) }
    } else {
        MenuItem(
            labels.snooze,
            Nadi2Icons.AlarmClock,
            children = SnoozePreset.entries.map { preset ->
                MenuItem(labels.presets[preset.ordinal], detail = formatWakeTime(preset.wakeTime(now, zone), now, zone, times)) {
                    // From the choice, so a menu left open still snoozes from now.
                    actions.snooze(row, preset.wakeTime(Clock.System.now(), zone))
                }
            },
        )
    }

private val PinColor = Color(0xFFF5A03C)
private val SnoozeColor = Color(0xFF6A6BF5)

/** Grey, as archiving deletes nothing. */
private val ArchiveColor = Color(0xFF7C818A)

/** A swipe to the right. */
fun readSwipe(row: ChatRow, labels: ChatActionLabels, color: Color, actions: ChatActions) =
    SwipeAction(if (row.unread) labels.read else labels.unread, row.readIcon, color) { actions.toggleRead(row) }

/** A swipe to the left, Archive at the edge. [chooseSnooze] asks for how long. */
fun chatSwipes(row: ChatRow, labels: ChatActionLabels, snoozed: Boolean, actions: ChatActions, chooseSnooze: () -> Unit): List<SwipeAction> = listOf(
    SwipeAction(labels.pinChange(row), Nadi2Icons.Pin, PinColor) { actions.togglePinned(row) },
    SwipeAction(if (snoozed) labels.unsnooze else labels.snooze, Nadi2Icons.AlarmClock, SnoozeColor) { if (snoozed) actions.snooze(row, null) else chooseSnooze() },
    SwipeAction(labels.archive, Nadi2Icons.Archive, ArchiveColor) { actions.archive(row) },
)

/** The menu's choices for screen readers and switch control, which do not right-click, press and hold or swipe. */
fun accessibilityActions(items: List<MenuItem>): List<CustomAccessibilityAction> = items.flatMap { item ->
    if (item.children.isEmpty()) {
        listOf(CustomAccessibilityAction(item.label) { item.onClick(); true })
    } else {
        item.children.map { child -> CustomAccessibilityAction("${item.label}, ${child.label}") { child.onClick(); true } }
    }
}

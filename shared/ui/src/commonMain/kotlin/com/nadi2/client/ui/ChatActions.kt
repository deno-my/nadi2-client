package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSection
import com.nadi2.client.data.chats.SnoozePreset
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.SwipeAction
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_archive_confirm
import com.nadi2.client.ui.resources.home_clear
import com.nadi2.client.ui.resources.home_delete
import com.nadi2.client.ui.resources.home_delete_section
import com.nadi2.client.ui.resources.home_duplicate
import com.nadi2.client.ui.resources.home_edit_profile
import com.nadi2.client.ui.resources.home_export
import com.nadi2.client.ui.resources.home_mark_read
import com.nadi2.client.ui.resources.home_mark_unread
import com.nadi2.client.ui.resources.home_move_to
import com.nadi2.client.ui.resources.home_new_section
import com.nadi2.client.ui.resources.home_pin
import com.nadi2.client.ui.resources.home_read
import com.nadi2.client.ui.resources.home_rename_section
import com.nadi2.client.ui.resources.home_snooze
import com.nadi2.client.ui.resources.home_unassigned
import com.nadi2.client.ui.resources.home_unpin
import com.nadi2.client.ui.resources.home_unread
import com.nadi2.client.ui.resources.home_unsnooze
import com.nadi2.client.ui.resources.snooze_next_week
import com.nadi2.client.ui.resources.snooze_one_hour
import com.nadi2.client.ui.resources.snooze_three_hours
import com.nadi2.client.ui.resources.snooze_tomorrow
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource

/** What a chat row's menu and swipes do. */
class ChatActions(
    val toggleRead: (ChatRow) -> Unit,
    /** Until a time, or null to bring the chat back now. */
    val snooze: (ChatRow, Instant?) -> Unit,
    // A group's chat has no profile to edit, and is not archived or copied; what is null is left out of the menu.
    val togglePinned: ((ChatRow) -> Unit)? = null,
    val archive: ((ChatRow) -> Unit)? = null,
    val editProfile: ((ChatRow) -> Unit)? = null,
    /** Puts a chat in a section of its space, or in none with null. */
    val moveTo: ((ChatRow, String?) -> Unit)? = null,
    // The server may not have the routes for these; what is null is left out of the menu.
    val newSection: ((ChatRow) -> Unit)? = null,
    val renameSection: ((ChatSection) -> Unit)? = null,
    val deleteSection: ((ChatSection) -> Unit)? = null,
    val duplicate: ((ChatRow) -> Unit)? = null,
    val export: ((ChatRow) -> Unit)? = null,
    val clear: ((ChatRow) -> Unit)? = null,
    val delete: ((ChatRow) -> Unit)? = null,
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
    val moveTo: String,
    val unassigned: String,
    val newSection: String,
    val renameSection: String,
    val deleteSection: String,
    val duplicate: String,
    val export: String,
    val clear: String,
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
    moveTo = stringResource(Res.string.home_move_to),
    unassigned = stringResource(Res.string.home_unassigned),
    newSection = stringResource(Res.string.home_new_section),
    renameSection = stringResource(Res.string.home_rename_section),
    deleteSection = stringResource(Res.string.home_delete_section),
    duplicate = stringResource(Res.string.home_duplicate),
    export = stringResource(Res.string.home_export),
    clear = stringResource(Res.string.home_clear),
    delete = stringResource(Res.string.home_delete),
    presets = listOf(
        stringResource(Res.string.snooze_one_hour),
        stringResource(Res.string.snooze_three_hours),
        stringResource(Res.string.snooze_tomorrow),
        stringResource(Res.string.snooze_next_week),
    ),
)

private val ChatRow.readIcon get() = if (unread) Nadi2Icons.MailOpen else Nadi2Icons.Mail

/**
 * The choices for a chat, the same on a computer and a phone. [sections] are those of its space. Only
 * who may delete a group may also clear it, as that takes its messages from everyone.
 */
fun chatMenuItems(
    row: ChatRow,
    sections: List<ChatSection>,
    labels: ChatActionLabels,
    times: ChatTimeLabels,
    now: Instant,
    zone: TimeZone,
    actions: ChatActions,
): List<MenuItem> {
    fun item(label: String, icon: ImageVector, act: ((ChatRow) -> Unit)?, destructive: Boolean = false): (Boolean) -> MenuItem? =
        { first -> act?.let { MenuItem(label, icon, startsGroup = first, destructive = destructive) { it(row) } } }
    val mayDelete = row.kind == ChatRow.Kind.BOT || row.canDelete
    val groups = listOf(
        listOf(
            item(labels.pinChange(row), Nadi2Icons.Pin, actions.togglePinned),
            { _ -> moveItem(row, sections, labels, actions) },
            item(labels.readChange(row), row.readIcon, actions.toggleRead),
            { _ -> snoozeItem(row, labels, times, now, zone, actions) },
        ),
        listOf(
            item(labels.editProfile, Nadi2Icons.Pencil, actions.editProfile),
            item(labels.duplicate, Nadi2Icons.Copy, actions.duplicate),
            item(labels.export, Nadi2Icons.Download, actions.export),
        ),
        listOf(
            item(labels.clear, Nadi2Icons.Eraser, actions.clear.takeIf { mayDelete }),
            item(labels.archive, Nadi2Icons.Archive, actions.archive),
            item(labels.delete, Nadi2Icons.Trash2, actions.delete.takeIf { mayDelete }, destructive = true),
        ),
    )
    return buildList {
        for (group in groups) {
            // A line parts the group's first choice from the group before.
            var first = isNotEmpty()
            for (make in group) make(first)?.let { add(it); first = false }
        }
    }
}

/** Move to: the space's sections with a check on the chat's own, then what can be done with sections. Null when there is nothing in it. */
private fun moveItem(row: ChatRow, sections: List<ChatSection>, labels: ChatActionLabels, actions: ChatActions): MenuItem? {
    val own = sections.firstOrNull { it.id == row.sectionId }
    val children = buildList {
        val move = actions.moveTo
        if (move != null && sections.isNotEmpty()) {
            for (section in sections) add(MenuItem(section.name, Nadi2Icons.Folder, checked = section == own) { if (section != own) move(row, section.id) })
            add(MenuItem(labels.unassigned, Nadi2Icons.Inbox, checked = own == null) { if (own != null) move(row, null) })
        }
        val moves = size
        actions.newSection?.let { add(MenuItem(labels.newSection, Nadi2Icons.FolderPlus, startsGroup = moves > 0) { it(row) }) }
        if (own != null) addAll(sectionMenuItems(own, labels, actions, startsGroup = size == moves))
    }
    return if (children.isEmpty()) null else MenuItem(labels.moveTo, Nadi2Icons.Folder, children = children)
}

/** What can be done with a section, from its heading or a chat in it. */
fun sectionMenuItems(section: ChatSection, labels: ChatActionLabels, actions: ChatActions, startsGroup: Boolean = false): List<MenuItem> = buildList {
    actions.renameSection?.let { add(MenuItem(labels.renameSection, Nadi2Icons.Pencil, startsGroup = startsGroup) { it(section) }) }
    actions.deleteSection?.let { add(MenuItem(labels.deleteSection, Nadi2Icons.Trash2, startsGroup = startsGroup && isEmpty(), destructive = true) { it(section) }) }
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

/** A swipe to the left, Archive at the edge where the chat has it. [chooseSnooze] asks for how long. */
fun chatSwipes(row: ChatRow, labels: ChatActionLabels, snoozed: Boolean, actions: ChatActions, chooseSnooze: () -> Unit): List<SwipeAction> = listOfNotNull(
    actions.togglePinned?.let { SwipeAction(labels.pinChange(row), Nadi2Icons.Pin, PinColor) { it(row) } },
    SwipeAction(if (snoozed) labels.unsnooze else labels.snooze, Nadi2Icons.AlarmClock, SnoozeColor) { if (snoozed) actions.snooze(row, null) else chooseSnooze() },
    actions.archive?.let { SwipeAction(labels.archive, Nadi2Icons.Archive, ArchiveColor) { it(row) } },
)

/** The menu's choices for screen readers and switch control, which do not right-click, press and hold or swipe. */
fun accessibilityActions(items: List<MenuItem>): List<CustomAccessibilityAction> = items.flatMap { item ->
    if (item.children.isEmpty()) {
        listOf(CustomAccessibilityAction(item.label) { item.onClick(); true })
    } else {
        item.children.map { child -> CustomAccessibilityAction("${item.label}, ${child.label}") { child.onClick(); true } }
    }
}

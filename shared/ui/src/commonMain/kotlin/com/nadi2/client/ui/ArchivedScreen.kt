package com.nadi2.client.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import kotlinx.datetime.TimeZone
import com.nadi2.client.data.bots.ArchivedBot
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.archived_banner
import com.nadi2.client.ui.resources.archived_empty
import com.nadi2.client.ui.resources.archived_empty_body
import com.nadi2.client.ui.resources.archived_load_failed
import com.nadi2.client.ui.resources.archived_restore
import com.nadi2.client.ui.resources.archived_restore_bot
import com.nadi2.client.ui.resources.archived_restored
import com.nadi2.client.ui.resources.archived_row
import com.nadi2.client.ui.resources.archived_title
import com.nadi2.client.ui.resources.bot_archive_body
import com.nadi2.client.ui.resources.bot_archive_confirm
import com.nadi2.client.ui.resources.bot_archive_title
import com.nadi2.client.ui.resources.chat_delete
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** How long the "restored" toast stays. */
private const val RESTORED_TOAST_MS = 2_500L

/** The last row of the chat list: Archived, how many, and a chevron, as the Snoozed shelf above it. */
@Composable
internal fun ArchivedRow(count: Int, onClick: () -> Unit) {
    SectionHeader(stringResource(Res.string.archived_row), collapsible = true, folded = true, count = count, onClick = onClick)
}

/** "Archive Writer?", before a bot is archived, wherever that is asked from. */
@Composable
internal fun ArchiveConfirm(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(Res.string.bot_archive_title, name),
        message = stringResource(Res.string.bot_archive_body, name),
        confirmLabel = stringResource(Res.string.bot_archive_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/**
 * The archived bots. On a computer this takes the chat list's place, with a back row on top, and
 * choosing a bot opens its chat to read ([onOpen]); on a phone it is a page, and each row has
 * Restore. [onRestored] runs after each restore, so the chat list picks the bot up again.
 */
@Composable
fun ArchivedPane(
    viewModel: ArchivedBotsViewModel,
    wide: Boolean,
    onBack: () -> Unit,
    onRestored: () -> Unit,
    selected: String? = null,
    /** Only the bots of this space; those of every space when null. */
    spaceId: String? = null,
    onOpen: (ArchivedBot) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    val state by viewModel.state.collectAsStateWithLifecycle()
    val bots = remember(state.bots, spaceId) { state.bots.inSpace(spaceId) }
    LaunchedEffect(state.restoredCount) {
        if (state.restoredCount > 0) onRestored()
    }
    LaunchedEffect(state.restored) {
        if (state.restored != null) {
            delay(RESTORED_TOAST_MS)
            viewModel.dismissRestored()
        }
    }
    val now by produceState(Clock.System.now()) {
        while (true) {
            delay(60_000)
            value = Clock.System.now()
        }
    }
    val zone = remember { TimeZone.currentSystemDefault() }
    val labels = chatTimeLabels()
    Box(modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            if (wide) {
                Row(
                    Modifier
                        .padding(start = Nadi2Spacing.sm, end = Nadi2Spacing.md, top = PanelTitleTop - 6.dp, bottom = Nadi2Spacing.md)
                        .clip(RoundedCornerShape(Nadi2Radius.control))
                        .clickable(role = Role.Button, onClick = onBack)
                        .padding(horizontal = Nadi2Spacing.xs, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
                ) {
                    val back = stringResource(Res.string.common_back)
                    Box(Modifier.semantics { contentDescription = back }) { Nadi2Icon(Nadi2Icons.ChevronLeft, 18.dp, colors.mutedForeground) }
                    Text(stringResource(Res.string.archived_title), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title)
                }
            } else {
                TopBar(
                    leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) },
                    center = { TopBarTitle(stringResource(Res.string.archived_title)) },
                )
            }
            state.notice?.let {
                Text(it.text(), Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.xs), color = colors.destructive, style = Nadi2Theme.type.caption)
            }
            when {
                state.loading && bots.isEmpty() -> Spinner()
                state.error != null && bots.isEmpty() -> RetryLine(state.error?.text() ?: stringResource(Res.string.archived_load_failed), viewModel::load)
                bots.isEmpty() -> Box(Modifier.fillMaxSize().padding(top = if (wide) 120.dp else 180.dp), contentAlignment = Alignment.TopCenter) {
                    EmptyState(
                        stringResource(Res.string.archived_empty),
                        stringResource(Res.string.archived_empty_body),
                        icon = Nadi2Icons.Archive,
                        compact = true,
                    )
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(bots, key = { it.id }) { bot ->
                        val time = bot.updatedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let { formatChatTime(it, now, zone, labels) }.orEmpty()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ChatRowItem(
                                name = bot.name,
                                preview = bot.preview,
                                time = time,
                                unread = false,
                                modifier = Modifier.weight(1f),
                                selected = wide && selected == bot.id,
                                onClick = { if (wide) onOpen(bot) },
                            ) { BotAvatar(bot.color, bot.id, Nadi2Theme.dimens.chatAvatar, logo = bot.logoAvatar) }
                            if (!wide) {
                                RestorePill(bot.name, busy = bot.id in state.restoring, onClick = { viewModel.restore(bot) }, Modifier.padding(end = Nadi2Spacing.lg))
                            }
                        }
                    }
                    item { Spacer(Modifier.height(Nadi2Spacing.xl)) }
                }
            }
        }
        RestoredToast(state.restored, Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp))
    }
}

/** "Restore" with the undo arrow, in a soft pill. */
@Composable
private fun RestorePill(name: String, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val label = stringResource(Res.string.archived_restore_bot, name)
    Row(
        modifier
            .clip(CircleShape)
            .background(colors.secondary)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .heightIn(min = 34.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val ink = if (busy) colors.mutedForeground else colors.foreground
        Nadi2Icon(Nadi2Icons.Undo2, 15.dp, ink)
        Text(stringResource(Res.string.archived_restore), color = ink, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
    }
}

/** "Travel planner restored" with a check, on a pill near the bottom. */
@Composable
internal fun RestoredToast(name: String?, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    // Keeps the last name while the toast fades out.
    var shown by remember { mutableStateOf(name) }
    if (name != null) shown = name
    val fade = if (LocalReduceMotion.current) 0 else 1
    AnimatedVisibility(name != null, modifier, enter = fadeIn(tween(160 * fade)), exit = fadeOut(tween(220 * fade))) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(colors.primary)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Nadi2Icon(Nadi2Icons.Check, 16.dp, colors.primaryForeground)
            Text(stringResource(Res.string.archived_restored, shown.orEmpty()), color = colors.primaryForeground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
        }
    }
}

/** Above an archived chat: it is archived, Restore brings it back, and Delete asks first. */
@Composable
internal fun ArchivedBanner(busy: Boolean, onRestore: () -> Unit, onDelete: () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.row)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.dialog)
            .border(Nadi2Layout.hairline, colors.cardOutline, shape)
            .padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = Nadi2Spacing.sm, bottom = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(Nadi2Icons.Archive, 17.dp, colors.mutedForeground)
        Text(stringResource(Res.string.archived_banner), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.secondary)
        Nadi2Button(
            stringResource(Res.string.archived_restore),
            onRestore,
            variant = ButtonVariant.PRIMARY,
            size = ButtonSize.SMALL,
            icon = Nadi2Icons.Undo2,
            enabled = !busy,
        )
        Nadi2Button(
            stringResource(Res.string.chat_delete),
            onDelete,
            variant = ButtonVariant.OUTLINE,
            size = ButtonSize.SMALL,
            enabled = !busy,
            ink = colors.destructive,
        )
    }
}

/** Those of one space, or all with null. A server may not say which space a bot is in. */
internal fun List<ArchivedBot>.inSpace(spaceId: String?): List<ArchivedBot> = if (spaceId == null) this else filter { it.spaceId == null || it.spaceId == spaceId }

package com.nadi2.client.ui.cards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SavedRule
import com.nadi2.client.data.thread.accepted
import com.nadi2.client.data.thread.settledApprovalTitle
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.overlapping
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_computer_app
import com.nadi2.client.ui.resources.card_computer_run
import com.nadi2.client.ui.resources.chat_steps_hide
import com.nadi2.client.ui.resources.chat_steps_show
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The test tag of an answered permission's line. */
const val SETTLED_APPROVAL_TAG = "settled-approval"

/** The test tag of what an answered permission covered, shown once its line is opened. */
const val SETTLED_DETAIL_TAG = "settled-approval-detail"

/**
 * An answered permission as one quiet line, in the steps line's style: a chevron, a tick (or a
 * cross for a no), what it was for without "Allow" and the question mark, and what became of it
 * in grey. Pressed, it opens to what it covered: a command in monospace, or the bot's own lines,
 * under a thin rule. A line with nothing to show has no chevron and does not open.
 */
@Composable
fun SettledApprovalRow(ask: MessagePart.Ask, key: String, modifier: Modifier = Modifier, savedRule: SavedRule? = null) {
    val computer = ask.computer
    val title = when {
        computer?.app != null -> stringResource(Res.string.card_computer_app, computer.toBot, computer.app!!, computer.computer)
        computer != null -> stringResource(Res.string.card_computer_run, computer.toBot, computer.computer)
        else -> settledApprovalTitle(ask.text)
    }
    SettledRow(
        title, approvalOutcome(ask, savedRule), ask.detail, if (ask.accepted) Nadi2Icons.Check else Nadi2Icons.X, key, modifier, code = ask.detailIsCode,
        // A phone has no room for these words beside the title.
        outcomeUnder = savedRule != null && !Nadi2Theme.isDesktop,
    )
}

/** Something settled as one quiet line: [icon], [title] and in grey its [outcome], or that [outcomeUnder] the title. Pressed, it opens to [detail]. */
@Composable
internal fun SettledRow(
    title: String,
    outcome: String,
    detail: String?,
    icon: ImageVector,
    key: String,
    modifier: Modifier = Modifier,
    code: Boolean = false,
    outcomeUnder: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val type = Nadi2Theme.type.secondary
    var open by rememberSaveable(key) { mutableStateOf(false) }
    val iconSize = if (desktop) 14.dp else 16.dp
    Column(modifier.widthIn(max = 576.dp).testTag(SETTLED_APPROVAL_TAG)) {
        val line = Modifier
            .let { if (detail != null) it.overlapping(if (desktop) 0.dp else 7.dp) else it }
            .clip(RoundedCornerShape(Nadi2Radius.control))
            .let {
                if (detail == null) {
                    it
                } else {
                    it.clickable(onClickLabel = stringResource(if (open) Res.string.chat_steps_hide else Res.string.chat_steps_show), role = Role.Button) { open = !open }
                }
            }
            .heightIn(min = if (desktop || detail == null) 24.dp else Nadi2Layout.touchTarget)
            .padding(end = Nadi2Spacing.xs)
        Row(
            line.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.clearAndSetSemantics {}) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (detail != null) Nadi2Icon(if (open) Nadi2Icons.ChevronDown else Nadi2Icons.ChevronRight, iconSize, colors.mutedForeground)
                    Nadi2Icon(icon, iconSize, colors.mutedForeground)
                }
            }
            // Folded, a long title ends in an ellipsis on its one line; opened, it wraps.
            Text(
                title,
                Modifier.weight(1f, fill = false),
                color = colors.mutedForeground,
                style = type.copy(fontWeight = FontWeight.Medium),
                maxLines = if (open || detail == null) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!outcomeUnder) Text(outcome, color = colors.faintForeground, style = type, maxLines = 1)
        }
        // Past the icons.
        if (outcomeUnder) Text(outcome, Modifier.padding(start = (iconSize + 6.dp) * if (detail != null) 2 else 1), color = colors.faintForeground, style = type)
        if (open && detail != null) {
            val rule = colors.border
            Text(
                detail,
                Modifier
                    .padding(start = iconSize + 6.dp, top = 4.dp)
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState())
                    .drawBehind { drawLine(rule, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 1.dp.toPx()) }
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
                    .testTag(SETTLED_DETAIL_TAG),
                color = colors.mutedForeground,
                style = if (code) Nadi2Theme.type.mono else type,
            )
        }
    }
}

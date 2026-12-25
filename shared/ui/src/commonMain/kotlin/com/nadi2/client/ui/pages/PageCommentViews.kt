package com.nadi2.client.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.pages.PageComment
import com.nadi2.client.data.pages.PageMessageReader
import com.nadi2.client.data.pages.RevisionStatus
import com.nadi2.client.data.pages.commentActions
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.rowTime
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SendButton
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_remove_quote
import com.nadi2.client.ui.resources.page_comments
import com.nadi2.client.ui.resources.page_comments_ask
import com.nadi2.client.ui.resources.page_comments_cancelled
import com.nadi2.client.ui.resources.page_comments_choose
import com.nadi2.client.ui.resources.page_comments_deleted
import com.nadi2.client.ui.resources.page_comments_done
import com.nadi2.client.ui.resources.page_comments_draft_failed
import com.nadi2.client.ui.resources.page_comments_earlier
import com.nadi2.client.ui.resources.page_comments_none
import com.nadi2.client.ui.resources.page_comments_older
import com.nadi2.client.ui.resources.page_comments_pending
import com.nadi2.client.ui.resources.page_comments_preview
import com.nadi2.client.ui.resources.page_comments_problem_ask
import com.nadi2.client.ui.resources.page_comments_problem_draft
import com.nadi2.client.ui.resources.page_comments_problem_read
import com.nadi2.client.ui.resources.page_comments_problem_resolve
import com.nadi2.client.ui.resources.page_comments_problem_send
import com.nadi2.client.ui.resources.page_comments_ready
import com.nadi2.client.ui.resources.page_comments_reopen
import com.nadi2.client.ui.resources.page_comments_resolve
import com.nadi2.client.ui.resources.page_comments_resolved
import com.nadi2.client.ui.resources.page_comments_section
import com.nadi2.client.ui.resources.page_comments_section_name
import com.nadi2.client.ui.resources.page_comments_send
import com.nadi2.client.ui.resources.page_comments_write
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

internal val COMMENTS_WIDTH = 352.dp

/** The bar beside quoted words, the colour they are marked with in the page. */
private val QuoteMark = Color(0xFFE8C04A)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageCommentsSheet(comments: PageCommentsModel, onDismiss: () -> Unit, onDraft: () -> Unit) {
    Nadi2BottomSheet(onDismiss) {
        Box(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 12.dp).imePadding().navigationBarsPadding()) { PageCommentsContent(comments, onDraft) }
    }
}

/** The comments and a line to write one. [onDraft] runs once a bot's draft is there to look at. */
@Composable
internal fun PageCommentsContent(comments: PageCommentsModel, onDraft: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    DisposableEffect(comments) {
        comments.opened()
        onDispose { comments.closed() }
    }
    LaunchedEffect(comments.draft) { if (comments.draft != null) onDraft() }
    val items = comments.items
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(Res.string.page_comments), Modifier.semantics { heading() }, color = colors.foreground,
            style = if (desktop) type.body.copy(fontWeight = FontWeight.SemiBold) else type.cardTitle.copy(fontWeight = FontWeight.SemiBold),
        )
        val scroll = rememberScrollState()
        LaunchedEffect(items?.firstOrNull()?.id) { scroll.scrollTo(0) }
        Column(Modifier.padding(top = 10.dp).heightIn(max = if (desktop) 380.dp else 420.dp).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(if (desktop) 14.dp else 16.dp)) {
            when {
                items == null && comments.problem == CommentProblem.READ -> RetryLine(stringResource(Res.string.page_comments_problem_read), comments::load)
                items == null -> Spinner()
                items.isEmpty() -> Text(stringResource(Res.string.page_comments_none), Modifier.padding(vertical = 6.dp), color = colors.mutedForeground, style = type.secondary)
                else -> {
                    for (comment in items) CommentRow(comment, comments)
                    if (comments.hasOlder) Nadi2Button(stringResource(Res.string.page_comments_older), comments::loadOlder, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
                }
            }
        }
        val problem = comments.problem.takeIf { it != CommentProblem.READ || items != null }
        problem?.let {
            Text(
                stringResource(
                    when (it) {
                        CommentProblem.READ -> Res.string.page_comments_problem_read
                        CommentProblem.SEND -> Res.string.page_comments_problem_send
                        CommentProblem.RESOLVE -> Res.string.page_comments_problem_resolve
                        CommentProblem.ASK -> Res.string.page_comments_problem_ask
                        CommentProblem.DRAFT -> Res.string.page_comments_problem_draft
                    },
                ),
                Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.destructive, style = type.caption,
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), thickness = Nadi2Layout.hairline, color = colors.border)
        WriteComment(comments)
    }
}

@Composable
private fun QuotedWords(text: String, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(2.dp).fillMaxHeight().background(QuoteMark))
        Text(text, color = Nadi2Theme.colors.mutedForeground, style = if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CommentRow(comment: PageComment, comments: PageCommentsModel) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val actions = commentActions(comment, comments.standing)
    val name = comment.author ?: stringResource(Res.string.page_comments_deleted)
    val (quoted, said) = comment.parts
    val busy = comments.busyWith != null
    Row(Modifier.fillMaxWidth().alpha(if (comment.resolved) 0.6f else 1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PersonAvatar(comment.author ?: "?", if (desktop) 26.dp else 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.weight(1f, fill = false), color = colors.foreground, style = (if (desktop) type.control else type.secondary).copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(rowTime(comment.createdAt), color = colors.mutedForeground, style = type.caption, maxLines = 1)
            }
            quoted?.let { QuotedWords(it) }
            Text(said, color = colors.foreground, style = if (desktop) type.control else type.body)
            Text(comment.section, color = colors.mutedForeground, style = type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val state = when {
                comment.resolved -> stringResource(Res.string.page_comments_resolved)
                comment.revision?.status == RevisionStatus.PUBLISHED -> stringResource(Res.string.page_comments_done, comment.revision?.resultVersion ?: comment.version + 1)
                comment.version != comments.standing.currentVersion -> stringResource(Res.string.page_comments_earlier)
                else -> when (comment.revision?.status) {
                    RevisionStatus.PENDING -> stringResource(Res.string.page_comments_pending)
                    RevisionStatus.READY -> stringResource(Res.string.page_comments_ready)
                    RevisionStatus.FAILED -> stringResource(Res.string.page_comments_draft_failed)
                    RevisionStatus.CANCELLED -> stringResource(Res.string.page_comments_cancelled)
                    else -> null
                }
            }
            @Composable
            fun resolve() = SmallButton(stringResource(if (comment.resolved) Res.string.page_comments_reopen else Res.string.page_comments_resolve), ButtonVariant.GHOST, !busy) { comments.resolve(comment) }
            if (state != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(state, Modifier.weight(1f, fill = false), color = colors.mutedForeground, style = if (desktop) type.control else type.secondary)
                if (actions.draft != null) SmallButton(stringResource(Res.string.page_comments_preview), ButtonVariant.SECONDARY, !busy) { comments.preview(comment) }
                if (actions.resolve && !actions.ask) resolve()
            }
            if (actions.ask || state == null && actions.resolve) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (actions.ask) SmallButton(stringResource(Res.string.page_comments_ask), ButtonVariant.SECONDARY, !busy) { comments.askRevision(comment) }
                if (actions.resolve) resolve()
            }
        }
    }
}

@Composable
private fun SmallButton(label: String, variant: ButtonVariant, enabled: Boolean, onClick: () -> Unit) =
    Nadi2Button(label, onClick, variant = variant, size = ButtonSize.SMALL, enabled = enabled, height = if (Nadi2Theme.isDesktop) null else 36.dp)

@Composable
private fun WriteComment(comments: PageCommentsModel) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val passage = comments.passage
    if (passage != null) {
        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            QuotedWords(passage.text, Modifier.weight(1f))
            Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.chat_remove_quote), comments::dropPassage, tint = colors.mutedForeground, iconSize = 13.dp, size = if (desktop) 24.dp else 40.dp, square = desktop, enabled = !comments.sending)
        }
    } else if (comments.sections.isNotEmpty()) {
        ChooseSection(comments)
    } else {
        Nadi2TextField(
            comments.sectionName, stringResource(Res.string.page_comments_section_name), Modifier.padding(bottom = 8.dp), enabled = !comments.sending,
            inputTransformation = InputTransformation.maxLength(PageMessageReader.MAX_SECTION),
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Nadi2TextField(comments.text, stringResource(Res.string.page_comments_write), Modifier.weight(1f), singleLine = false)
        SendButton(Nadi2Icons.ArrowUp, stringResource(Res.string.page_comments_send), comments::send, enabled = comments.canSend)
    }
}

/** What a comment is about, chosen from the page's sections. None is until the person does. */
@Composable
private fun ChooseSection(comments: PageCommentsModel) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val label = stringResource(Res.string.page_comments_section)
    val chosen = comments.chosen
    val shown = chosen?.label ?: stringResource(Res.string.page_comments_choose)
    var choosing by remember { mutableStateOf(false) }
    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.clearAndSetSemantics {}, color = colors.mutedForeground, style = type.caption)
        Box {
            Row(
                Modifier.clip(RoundedCornerShape(6.dp)).background(colors.secondary).clickable(enabled = !comments.sending, role = Role.DropdownList) { choosing = true }
                    .semantics {
                        contentDescription = label
                        stateDescription = shown
                    }
                    .padding(horizontal = 8.dp, vertical = if (desktop) 3.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(shown, Modifier.weight(1f, fill = false), color = if (chosen == null) colors.mutedForeground else colors.foreground, style = type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Nadi2Icon(Nadi2Icons.ChevronDown, 11.dp, colors.mutedForeground)
            }
            Nadi2Dropdown(choosing, { choosing = false }) {
                for (choice in comments.choices) DropdownChoice(choice.label, checked = choice == chosen, picks = true) {
                    choosing = false
                    comments.choose(choice.section)
                }
            }
        }
    }
}

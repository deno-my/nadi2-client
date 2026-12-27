package com.nadi2.client.ui.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.ComputerRequest
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.ServerCardStatus
import com.nadi2.client.ui.LocalChatPlace
import com.nadi2.client.ui.MarkdownContent
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.computers.LocalBotComputers
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.said
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The steps of a skill its card shows before "and 3 more". */
private const val STEPS_SHOWN = 5

@Composable
private fun ActionRow(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) { content() }

/** Why a card's last try did not work: the server's own sentence, or [fallback]. */
@Composable
private fun WorkFailed(work: CardWork?, fallback: String) {
    if (work == null || !work.failed || work.busy) return
    Text(work.reason?.let { said(it) } ?: fallback, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption)
}

/** A ready-made skill the bot offers, added for every bot with one press. One the server does not know shows nothing. */
@Composable
internal fun SkillInstallCard(part: MessagePart.SkillInstall, messageId: String, cards: ChatCards?, modifier: Modifier = Modifier) {
    LaunchedEffect(cards) { cards?.readCurated() }
    val known = cards?.curated
    val skill = known?.firstOrNull { it.name == part.name }
    if (known != null && skill == null) return
    val work = cards?.work(messageId)
    CardShell(
        Nadi2Icons.BookOpen, part.name, skill?.line.orEmpty(), modifier,
        tile = skill?.mark?.takeIf { it.isNotBlank() }?.let { mark ->
            { Text(mark, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold), maxLines = 1) }
        },
    ) {
        if (skill?.added == true) {
            CardStatus(stringResource(Res.string.skill_installed))
        } else if (cards != null) {
            ActionRow {
                CardButton(stringResource(if (work!!.busy) Res.string.skill_installing else Res.string.skill_install), ButtonVariant.PRIMARY, enabled = !work.busy && skill != null) {
                    cards.install(messageId, part.name)
                }
            }
            WorkFailed(work, stringResource(Res.string.skill_install_failed))
        }
    }
}

/** A skill the person taught a bot: what it does, to change, save, try once or put in a routine. */
@Composable
internal fun SkillDraftCard(draft: MessagePart.SkillDraft, messageId: String, botId: String?, cards: ChatCards?, modifier: Modifier = Modifier) {
    val form = remember(messageId, cards) { cards?.skill(messageId, draft) ?: SkillForm(draft) }
    LaunchedEffect(draft) { form.sync(draft) }
    val work = cards?.work(messageId)
    val busy = work?.busy == true
    val (typedName, playbook) = form.fields()
    // A blank name keeps the saved one, as the server does.
    val name = typedName.trim().ifEmpty { draft.name.ifEmpty { draft.goal.take(80) } }
    val goal = draft.goal.trim()
    CardShell(Nadi2Icons.BookOpen, name, goal.takeIf { it != name }.orEmpty(), modifier) {
        if (form.editing) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SkillField(stringResource(Res.string.skill_name), form.name, !busy, lines = 1)
                SkillField(stringResource(Res.string.skill_when), form.whenToUse, !busy)
                SkillField(stringResource(Res.string.skill_inputs), form.inputs, !busy)
                SkillField(stringResource(Res.string.skill_steps), form.steps, !busy, lines = 5)
                SkillField(stringResource(Res.string.skill_check), form.howToCheck, !busy)
                SkillField(stringResource(Res.string.skill_return), form.whatToReturn, !busy)
                SkillField(stringResource(Res.string.skill_approval), form.approvalBoundaries, !busy)
                SkillField(stringResource(Res.string.skill_failure), form.failureHandling, !busy)
            }
        } else {
            val steps = playbook.steps.filter { it.isNotBlank() }
            if (steps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
                    steps.take(STEPS_SHOWN).forEachIndexed { i, step ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CardText("${i + 1}.", muted = true)
                            Text(step, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
                        }
                    }
                    val more = steps.size - STEPS_SHOWN
                    if (more > 0) CardText(pluralStringResource(Res.plurals.skill_more_steps, more, more), muted = true)
                }
            }
            val whenToUse = playbook.whenToUse.trim()
            if (whenToUse.isNotEmpty() && whenToUse != name && whenToUse != goal) CardText(stringResource(Res.string.skill_use_when, whenToUse), muted = true)
        }
        if (cards == null) return@CardShell
        ActionRow {
            val save = when {
                form.saved == (typedName to playbook) -> Res.string.skill_saved
                busy -> Res.string.skill_saving
                else -> Res.string.skill_save
            }
            CardButton(stringResource(save), ButtonVariant.PRIMARY, enabled = !busy) { cards.saveSkill(messageId, form) }
            CardButton(stringResource(Res.string.skill_try), ButtonVariant.OUTLINE, enabled = !busy) { cards.trySkill(messageId, form) }
            CardButton(stringResource(if (form.editing) Res.string.skill_edit_done else Res.string.skill_edit), ButtonVariant.OUTLINE, enabled = true) { form.editing = !form.editing }
            val add = cards.onAddRoutine
            if (add != null && botId != null) CardButton(stringResource(Res.string.skill_add_routine), ButtonVariant.OUTLINE, enabled = !busy) { add(botId, form.routine(name)) }
        }
        WorkFailed(work, stringResource(Res.string.skill_save_failed))
    }
}

@Composable
private fun SkillField(label: String, state: TextFieldState, enabled: Boolean, lines: Int = 2) {
    Column(verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 6.dp else 8.dp)) {
        FieldLabel(label)
        Nadi2TextField(
            state, "", enabled = enabled, singleLine = lines == 1, label = label,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}

/** A tool server the bot wants to use: signed in to where it needs that, and allowed for this bot. */
@Composable
internal fun ServerApprovalCard(part: MessagePart.ServerApproval, message: ChatMessage, botId: String?, cards: ChatCards?, modifier: Modifier = Modifier) {
    CardShell(Nadi2Icons.Plug, stringResource(Res.string.server_title, part.name), part.address, modifier) {
        when (part.status) {
            ServerCardStatus.CONNECTED -> CardStatus(stringResource(Res.string.provider_connected))
            ServerCardStatus.DISMISSED -> CardText(stringResource(Res.string.server_dismissed), muted = true)
            ServerCardStatus.PENDING -> {
                CardText(stringResource(if (part.signIn) Res.string.server_authorize_line else Res.string.server_approve_line), muted = true)
                if (cards == null || botId == null) return@CardShell
                val work = cards.work(message.id)
                ActionRow {
                    val go = when {
                        work.busy -> Res.string.server_connecting
                        part.signIn -> Res.string.server_authorize
                        else -> Res.string.server_approve
                    }
                    CardButton(stringResource(go), ButtonVariant.PRIMARY, enabled = !work.busy) { cards.approve(message, botId, part) }
                    // A sign-in left open in the browser can be given up.
                    if (work.busy && part.signIn) CardButton(stringResource(Res.string.common_cancel), ButtonVariant.OUTLINE, enabled = true) { cards.cancelSignIn(message.id) }
                    else CardButton(stringResource(Res.string.server_not_now), ButtonVariant.OUTLINE, enabled = !work.busy) { cards.dismissServer(message, botId, part) }
                }
                WorkFailed(work, stringResource(Res.string.server_failed))
            }
        }
    }
}

/**
 * A bot that needs the person at its computer: what it asks, what the screen shows, and the
 * answers. The computer itself is controlled on the web. Once answered it is one quiet line.
 */
@Composable
internal fun ComputerCard(part: MessagePart.Computer, message: ChatMessage, botId: String?, access: CardAccess, cards: ChatCards?, key: String, modifier: Modifier = Modifier) {
    val title = stringResource(Res.string.computer_title)
    if (part.request != ComputerRequest.WAITING) {
        val state = when (part.request) {
            ComputerRequest.DONE -> stringResource(Res.string.computer_done)
            ComputerRequest.SKIPPED -> stringResource(Res.string.computer_skipped)
            else -> part.state
        }
        SettledRow(title, state, part.text.ifBlank { null }, if (part.request == ComputerRequest.SKIPPED) Nadi2Icons.X else Nadi2Icons.Monitor, key, modifier)
        return
    }
    val mine = access == CardAccess.OPEN
    CardShell(Nadi2Icons.Monitor, stringResource(if (mine) Res.string.computer_needs_you else Res.string.computer_waiting), title, modifier) {
        MarkdownContent(part.text)
        if (cards == null || botId == null) return@CardShell
        var screen by remember(message.id) { mutableStateOf<ImageBitmap?>(null) }
        val scope = rememberCoroutineScope()
        // Read again on coming back, as the person may have worked on it on the web meanwhile.
        LifecycleResumeEffect(message.id, mine) {
            val read = if (mine) scope.launch { screen = cards.screen(message, botId) } else null
            onPauseOrDispose { read?.cancel() }
        }
        screen?.let { picture ->
            val shape = RoundedCornerShape(Nadi2Radius.control)
            Image(
                picture, stringResource(Res.string.computer_screen),
                Modifier.fillMaxWidth().aspectRatio(picture.width.toFloat() / picture.height).clip(shape).hairline(Nadi2Theme.colors.border, shape),
                contentScale = ContentScale.Fit,
            )
        }
        if (!mine) return@CardShell CardWaiting(access)
        val work = cards.work(message.id)
        ActionRow {
            val computers = LocalBotComputers.current
            val bot = LocalChatPlace.current?.row?.takeIf { it.id == botId }
            val desktop = Nadi2Theme.isDesktop
            if (bot != null && computers != null && computers.available && computers.canControl && computers.live) {
                // The chat can stand beside the computer the person already controls.
                val controls = computers.open?.id == bot.id && computers.of(bot).state.collectAsState().value.controls
                if (!controls) CardButton(stringResource(Res.string.botpc_take), ButtonVariant.PRIMARY, enabled = !work.busy) { computers.show(bot, control = true, overWindow = desktop) }
            } else cards.onOpenWeb?.let { open -> CardButton(stringResource(Res.string.computer_control), ButtonVariant.PRIMARY, enabled = !work.busy) { open(botId) } }
            CardButton(stringResource(Res.string.computer_answer_done), ButtonVariant.OUTLINE, enabled = !work.busy) { cards.answerComputer(message, botId, skipped = false) }
            CardButton(stringResource(Res.string.computer_answer_skip), ButtonVariant.OUTLINE, enabled = !work.busy) { cards.answerComputer(message, botId, skipped = true) }
        }
        WorkFailed(work, stringResource(Res.string.computer_failed))
    }
}

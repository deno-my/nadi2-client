package com.nadi2.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.InstructionVersion
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_description
import com.nadi2.client.ui.resources.bot_description_placeholder
import com.nadi2.client.ui.resources.bot_history
import com.nadi2.client.ui.resources.bot_instructions
import com.nadi2.client.ui.resources.bot_instructions_none
import com.nadi2.client.ui.resources.bot_instructions_placeholder
import com.nadi2.client.ui.resources.bot_save
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What is typed on a bot's Instructions page: its instructions, and what other bots read about it. */
@Stable
class InstructionsForm(profile: BotProfile) {
    /** A text, and the saved one it was typed over. */
    private class Typed(saved: String) {
        var saved by mutableStateOf(saved)
        val field = TextFieldState(saved)
        val now get() = field.text.toString().trim()
        val changed get() = now != saved.trim()

        /** Takes in what is saved now, unless something else is typed. */
        fun catchUp(saved: String) = if (changed && now != saved.trim()) Unit else put(saved)

        fun put(text: String) {
            saved = text
            if (field.text.toString() != text) field.setTextAndPlaceCursorAtEnd(text)
        }
    }

    private val ownInstructions = Typed(profile.instructions)
    private val ownDescription = Typed(profile.description)

    val instructions: TextFieldState get() = ownInstructions.field
    val description: TextFieldState get() = ownDescription.field

    var busy by mutableStateOf(false)
        internal set
    var error: BotMessage? by mutableStateOf(null)
        internal set

    /** The instructions were changed elsewhere since these were opened; Reload brings them in. */
    var conflict by mutableStateOf(false)
        internal set

    /** Something is typed that is not saved. */
    val changed: Boolean get() = ownInstructions.changed || ownDescription.changed

    /** What to save. The instructions go with the ones they were typed over, so that nobody else's are written over. */
    internal val changes: BotChanges get() = BotChanges(
        instructions = ownInstructions.run { now.takeIf { changed } },
        expectedInstructions = ownInstructions.run { saved.takeIf { changed } },
        description = ownDescription.run { now.takeIf { changed } },
    )

    internal fun catchUp(profile: BotProfile) {
        ownInstructions.catchUp(profile.instructions)
        ownDescription.catchUp(profile.description)
    }

    /** Puts the bot's instructions in place of what was typed. A description that was typed stays. */
    internal fun take(profile: BotProfile) {
        ownInstructions.put(profile.instructions)
        ownDescription.catchUp(profile.description)
    }
}

/**
 * The Instructions pages with something typed that was not saved, by bot. A page that goes away without asking, as when
 * another chat opens, shows it again the next time. It is in memory only, and [ChatDrafts] keeps it for one account.
 */
class UnsavedInstructions {
    private val forms = HashMap<String, InstructionsForm>()

    internal fun of(botId: String, profile: BotProfile): InstructionsForm = forms.getOrPut(botId) { InstructionsForm(profile) }

    internal fun forget(botId: String) {
        forms.remove(botId)
    }

    internal fun clear() = forms.clear()
}

/** What the Instructions pages can do. */
@Immutable
internal class InstructionsActions(
    val onSave: () -> Unit = {},
    /** Brings in instructions that were changed elsewhere. */
    val onReload: () -> Unit = {},
    /** The bot's earlier instructions, and what puts one back; null where the person may not change the bot. */
    val history: List<InstructionVersion> = emptyList(),
    val onRestore: ((InstructionVersion) -> Unit)? = null,
)

/** The profile's card with the start of the instructions, which opens them. */
@Composable
internal fun InstructionsCard(instructions: String, onOpen: () -> Unit) {
    val colors = Nadi2Theme.colors
    SettingsSection(null) {
        custom {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
            ) {
                Text(
                    instructions.ifBlank { stringResource(Res.string.bot_instructions_none) }, Modifier.weight(1f),
                    color = if (instructions.isBlank()) colors.mutedForeground else colors.foreground, style = Nadi2Theme.type.control, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
            }
        }
    }
}

/** The page the card opens: the instructions with their history, and what other bots read about it. Someone who may not change the bot reads and copies them. */
@Composable
internal fun BotInstructionsContent(form: InstructionsForm, canEdit: Boolean, actions: InstructionsActions, onHistory: () -> Unit) {
    val description = stringResource(Res.string.bot_description)
    Column {
        Nadi2TextField(
            form.instructions, stringResource(if (canEdit) Res.string.bot_instructions_placeholder else Res.string.bot_instructions_none), enabled = !form.busy, readOnly = !canEdit,
            singleLine = false, minHeight = 220.dp, maxLines = Int.MAX_VALUE, label = stringResource(Res.string.bot_instructions),
        )
        if (actions.history.isNotEmpty()) LinkText(stringResource(Res.string.bot_history), onHistory, Modifier.padding(top = Nadi2Spacing.sm))
        // Without the right to fill it in, an empty one says nothing.
        if (canEdit || form.description.text.isNotBlank()) {
            FormLabel(description)
            Nadi2TextField(
                form.description, stringResource(Res.string.bot_description_placeholder), enabled = !form.busy, readOnly = !canEdit,
                singleLine = false, inputTransformation = InputTransformation.maxLength(MAX_DESCRIPTION), label = description,
            )
        }
        FormError(form.error, onReload = actions.onReload.takeIf { form.conflict }, busy = form.busy)
        if (canEdit) Nadi2Button(stringResource(Res.string.bot_save), actions.onSave, Modifier.align(Alignment.End).padding(top = Nadi2Spacing.lg), enabled = form.changed && !form.busy, busy = form.busy)
    }
}

private const val MAX_DESCRIPTION = 4_000

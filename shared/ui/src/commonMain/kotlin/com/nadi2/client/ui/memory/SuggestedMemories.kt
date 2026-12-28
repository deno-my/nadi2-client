package com.nadi2.client.ui.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.memory.MemorySuggestion
import com.nadi2.client.data.memory.MemorySuggestions
import com.nadi2.client.data.memory.MemorySuggestionsApi
import com.nadi2.client.ui.ProfileSectionLabel
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.suggestions_approve
import com.nadi2.client.ui.resources.suggestions_cancel
import com.nadi2.client.ui.resources.suggestions_decline
import com.nadi2.client.ui.resources.suggestions_edit
import com.nadi2.client.ui.resources.suggestions_failed
import com.nadi2.client.ui.resources.suggestions_mine
import com.nadi2.client.ui.resources.suggestions_review
import com.nadi2.client.ui.resources.suggestions_text
import com.nadi2.client.ui.resources.suggestions_title
import com.nadi2.client.ui.resources.suggestions_waiting
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

data class SuggestedMemoriesState(
    val waiting: MemorySuggestions = MemorySuggestions(),
    /** The one being decided now. */
    val busy: String? = null,
    /** The one whose last decision did not go through. */
    val failed: String? = null,
)

/** What the bot [botId] suggests to remember for its Space. [onKept] runs once one was approved. */
class SuggestedMemories(private val api: MemorySuggestionsApi, private val botId: String, private val scope: CoroutineScope, private val onKept: () -> Unit) {
    private val mutableState = MutableStateFlow(SuggestedMemoriesState())

    val state: StateFlow<SuggestedMemoriesState> = mutableState.asStateFlow()

    fun load() {
        scope.launch { read() }
    }

    private suspend fun read() {
        val read = api.list(botId)
        if (read is Nadi2Result.Success) mutableState.update { it.copy(waiting = read.value) }
    }

    /** Keeps [suggestion] in the words of [text]. */
    fun approve(suggestion: MemorySuggestion, text: String = suggestion.content) =
        decide(suggestion, onDone = onKept) { api.approve(botId, suggestion.id, text.trim().takeIf { it != suggestion.content.trim() }) }

    fun decline(suggestion: MemorySuggestion) = decide(suggestion, onDone = {}) { api.reject(botId, suggestion.id) }

    private fun decide(suggestion: MemorySuggestion, onDone: () -> Unit, send: suspend () -> Nadi2Result<Unit>) {
        if (state.value.busy != null) return
        mutableState.update { it.copy(busy = suggestion.id, failed = null) }
        scope.launch {
            val sent = send() is Nadi2Result.Success
            mutableState.update { s ->
                s.copy(
                    busy = null, failed = suggestion.id.takeUnless { sent },
                    waiting = if (sent) s.waiting.copy(suggestions = s.waiting.suggestions.filter { it.id != suggestion.id }) else s.waiting,
                )
            }
            if (sent) onDone()
            // Another person may have decided on it first.
            read()
        }
    }
}

/** The bot's suggestions, under what it remembers; nothing while there are none. */
@Composable
internal fun SuggestedMemoriesSection(model: SuggestedMemories) {
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(model) {
        model.load()
        onPauseOrDispose { }
    }
    val waiting = state.waiting
    if (waiting.suggestions.isEmpty()) return
    var editing by remember(model) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        ProfileSectionLabel(stringResource(Res.string.suggestions_title))
        SettingsSection(null, footer = stringResource(if (waiting.canReview) Res.string.suggestions_review else Res.string.suggestions_waiting)) {
            for (suggestion in waiting.suggestions) custom {
                Suggestion(
                    suggestion, waiting.canReview, busy = state.busy == suggestion.id, enabled = state.busy == null, failed = state.failed == suggestion.id,
                    editing = editing == suggestion.id, onEdit = { editing = if (it) suggestion.id else null }, onApprove = { model.approve(suggestion, it) }, onDecline = { model.decline(suggestion) },
                )
            }
        }
    }
}

@Composable
private fun Suggestion(
    suggestion: MemorySuggestion,
    canReview: Boolean,
    busy: Boolean,
    enabled: Boolean,
    failed: Boolean,
    editing: Boolean,
    onEdit: (Boolean) -> Unit,
    onApprove: (String) -> Unit,
    onDecline: () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val draft = remember(suggestion.id, editing) { TextFieldState(suggestion.content) }
    Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        if (editing) {
            Nadi2TextField(
                draft, "", enabled = enabled, singleLine = false, label = stringResource(Res.string.suggestions_text),
                inputTransformation = InputTransformation.maxLength(MemorySuggestion.MAX_LENGTH),
            )
        } else {
            Text(suggestion.content, color = colors.foreground, style = Nadi2Theme.type.control)
            if (suggestion.mine) Text(stringResource(Res.string.suggestions_mine), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
        if (canReview) Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2Button(
                stringResource(Res.string.suggestions_approve), { onApprove(if (editing) draft.text.toString() else suggestion.content) },
                variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = enabled && (!editing || draft.text.isNotBlank()), busy = busy,
            )
            if (editing) {
                Nadi2Button(stringResource(Res.string.suggestions_cancel), { onEdit(false) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = enabled)
            } else {
                Nadi2Button(stringResource(Res.string.suggestions_edit), { onEdit(true) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = enabled)
                Nadi2Button(stringResource(Res.string.suggestions_decline), onDecline, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = enabled)
            }
        }
        if (failed) ErrorLine(stringResource(Res.string.suggestions_failed))
    }
}

package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.onboarding.Checklist
import com.nadi2.client.data.onboarding.FirstStep
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.banner_dismiss
import com.nadi2.client.ui.resources.list_folded
import com.nadi2.client.ui.resources.list_open
import com.nadi2.client.ui.resources.start_all_set
import com.nadi2.client.ui.resources.start_app
import com.nadi2.client.ui.resources.start_done
import com.nadi2.client.ui.resources.start_message
import com.nadi2.client.ui.resources.start_routine
import com.nadi2.client.ui.resources.start_second_bot
import com.nadi2.client.ui.resources.start_title
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

data class GetStartedState(val steps: List<Pair<FirstStep, Boolean>> = emptyList(), val folded: Boolean = false) {
    val done: Int get() = steps.count { it.second }
}

/**
 * The first things to do in a new account. Folded or put away, it stays so on this device, for each
 * account by itself, as on the web.
 */
class GetStarted(private val preferences: LocalPreferences, private val account: String, private val load: suspend () -> Nadi2Result<Checklist>) {
    private val mutableState = MutableStateFlow(GetStartedState(folded = preferences.boolean(FOLDED + account) == true))

    /** Without steps there is nothing to show. */
    val state: StateFlow<GetStartedState> = mutableState.asStateFlow()

    private val dismissed: Boolean get() = preferences.boolean(DISMISSED + account) == true

    /** Reads what is done. A failed read leaves what shows. */
    suspend fun refresh() {
        if (dismissed) return
        val checklist = (load() as? Nadi2Result.Success)?.value ?: return
        mutableState.update { it.copy(steps = if (checklist.eligible && !dismissed) checklist.known else emptyList()) }
    }

    fun fold() {
        mutableState.update { it.copy(folded = !it.folded) }
        preferences.setBoolean(FOLDED + account, state.value.folded)
    }

    fun dismiss() {
        preferences.setBoolean(DISMISSED + account, true)
        mutableState.update { it.copy(steps = emptyList()) }
    }

    private companion object {
        const val FOLDED = "getStarted.folded."
        const val DISMISSED = "getStarted.dismissed."
    }
}

private val FirstStep.title: StringResource
    get() = when (this) {
        FirstStep.MESSAGE -> Res.string.start_message
        FirstStep.APP -> Res.string.start_app
        FirstStep.ROUTINE -> Res.string.start_routine
        FirstStep.SECOND_BOT -> Res.string.start_second_bot
    }

/** The card with the first things to do, at the end of the chat list. */
@Composable
internal fun GetStartedCard(state: GetStartedState, onFold: () -> Unit, onDismiss: () -> Unit, onStep: (FirstStep) -> Unit, modifier: Modifier = Modifier) {
    if (state.steps.isEmpty()) return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val said = stringResource(if (state.folded) Res.string.list_folded else Res.string.list_open)
    HomeCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onFold).semantics { stateDescription = said }.heightIn(min = if (desktop) 28.dp else 40.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(if (state.done == state.steps.size) Res.string.start_all_set else Res.string.start_title), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
                Text("${state.done}/${state.steps.size}", Modifier.weight(1f), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                Nadi2Icon(if (state.folded) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, if (desktop) 15.dp else 18.dp, colors.mutedForeground, Modifier.padding(end = 6.dp))
            }
            Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.banner_dismiss), onDismiss, tint = colors.mutedForeground, iconSize = if (desktop) 15.dp else 18.dp, size = if (desktop) 26.dp else 40.dp, square = desktop)
        }
        Box(Modifier.padding(top = 4.dp, bottom = 4.dp, end = if (desktop) 6.dp else 8.dp)) { ShareBar(state.done.toFloat() / state.steps.size, 4.dp, colors.secondary, colors.success) }
        if (!state.folded) for ((step, done) in state.steps) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = !done, role = Role.Button) { onStep(step) }.semantics(mergeDescendants = true) {}.heightIn(min = if (desktop) 28.dp else 40.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val circle = Modifier.size(if (desktop) 16.dp else 20.dp)
            if (done) Box(circle.clip(CircleShape).background(colors.success), contentAlignment = Alignment.Center) { Nadi2Icon(Nadi2Icons.Check, if (desktop) 10.dp else 13.dp, colors.background, contentDescription = stringResource(Res.string.start_done)) }
            else Box(circle.hairline(colors.mutedForeground, CircleShape, 1.5.dp))
            Text(
                stringResource(step.title), color = if (done) colors.mutedForeground else colors.foreground,
                style = Nadi2Theme.type.body.copy(textDecoration = if (done) TextDecoration.LineThrough else null),
            )
        }
    }
}

/** A card at the end of the chat list, floating over it on a phone. */
@Composable
internal fun HomeCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) 12.dp else 16.dp)
    Column(
        modifier.fillMaxWidth()
            .then(if (desktop) Modifier else Modifier.dropShadow(shape, Shadow(radius = 20.dp, color = Color.Black, offset = DpOffset(0.dp, 4.dp), alpha = 0.12f)))
            .clip(shape).background(colors.dialog).hairline(colors.border, shape).padding(start = if (desktop) 12.dp else 16.dp, end = if (desktop) 6.dp else 8.dp, top = if (desktop) 6.dp else 8.dp, bottom = if (desktop) 8.dp else 10.dp),
        content = content,
    )
}

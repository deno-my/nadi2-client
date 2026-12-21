package com.nadi2.client.ui.quotes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.ui.components.Composer
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.softBotColor

/** SPIKE: the sample passages, from the approved mockups' George Town day plan. */
val SpikePassages: List<Pair<String, Passage>> = listOf(
    "Morning." to Passage(
        "Start at the Clan Jetties at 8 AM, before the heat and the tour buses. Walk on to Armenian Street for the murals.",
        "m1", "Travel planner, 9:41 AM",
    ),
    "Lunch." to Passage("Nasi kandar at Line Clear on Penang Road. The queue moves fast after 1 PM.", "m1", "Travel planner, 9:41 AM"),
    "Afternoon." to Passage(
        "Cool off in the Pinang Peranakan Mansion, then take the funicular up Penang Hill for sunset.",
        "m1", "Travel planner, 9:41 AM",
    ),
)

/** Puts a chip for [passage] at [state]'s caret. False when the draft is full. */
fun citeInto(state: TextFieldState, draft: CiteDraft, passage: Passage): Boolean {
    val now = DraftText(state.text.toString(), state.selection.start, state.selection.end)
    val next = draft.insert(now, passage) ?: return false
    state.edit {
        replace(0, length, next.text)
        selection = TextRange(next.selectionStart, next.selectionEnd)
    }
    return true
}

/**
 * SPIKE, dev only: a bot reply whose passages can be cited, and the composer with inline chips.
 * Send shows what would go to the server instead of sending. Opened with NADI2_QUOTE_SPIKE=1, or on a
 * phone from Settings > Cite test.
 */
@Composable
fun CiteSpikeScreen(
    state: TextFieldState = remember { TextFieldState() },
    draft: CiteDraft = remember { CiteDraft() },
    /** Starts with the mockup's two chips and answers, for screenshots where nothing can type. */
    demo: Boolean = false,
    /** With [demo], starts with the first chip's popover open. */
    demoOpen: Boolean = false,
    /** Shows a Back button beside the label, for the phone's Settings > Cite test. */
    onBack: (() -> Unit)? = null,
) {
    remember(state, draft) { if (demo) seedDemo(state, draft) }
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val tint = remember { softBotColor(Color(0xFFA97EFE)) }
    val focus = remember { FocusRequester() }
    var sent by remember { mutableStateOf<CitedMessage?>(null) }
    // In the demo the field starts focused, so a phone shows its keyboard with the chips.
    androidx.compose.runtime.LaunchedEffect(demo) { if (demo) runCatching { focus.requestFocus() } }
    val answer by remember(draft) { derivedStateOf { draft.spanAt(state.text, state.selection.max) } }

    Column(
        Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
            .padding(horizontal = if (desktop) 32.dp else 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onBack != null) SpikeButton(stringResource(Res.string.common_back), tint, onBack)
            BasicText("Quote chips spike (dev)", style = type.caption.copy(color = colors.mutedForeground))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.widthIn(max = 640.dp).clip(RoundedCornerShape(20.dp)).background(colors.muted).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BasicText("Here is a simple day in George Town.", style = type.body.copy(color = colors.foreground))
                for ((label, passage) in SpikePassages) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText(
                            "$label ${passage.text}", Modifier.weight(1f),
                            style = type.body.copy(color = colors.foreground),
                        )
                        SpikeButton("Cite", tint) { citeInto(state, draft, passage); focus.requestFocus() }
                    }
                }
            }
            sent?.let { SentPreview(it) }
        }
        Composer(
            state = state,
            placeholder = "Message Travel planner",
            onSend = {
                sent = draft.serialise(state.text)
                state.edit { replace(0, length, "") }
            },
            focus = focus,
            onDictate = null,
            field = { modifier -> CiteTextField(state, draft, "Message Travel planner", modifier, tint, openFirst = demo && demoOpen) },
            beforeSend = {
                val span = answer
                if (span != null && span.answerLength >= ANSWER_COUNTER_FROM) {
                    BasicText(
                        "${span.answerLength}/$ANSWER_LIMIT",
                        Modifier.padding(end = 6.dp),
                        style = type.caption.copy(color = if (span.answerLength >= ANSWER_LIMIT) colors.destructive else colors.mutedForeground),
                    )
                }
            },
        )
    }
}

@Composable
private fun SpikeButton(label: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(tint.copy(alpha = 0.15f)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) { BasicText(label, style = Nadi2Theme.type.control.copy(color = Nadi2Theme.colors.foreground, fontWeight = FontWeight.Medium)) }
}

@Composable
private fun SentPreview(message: CitedMessage) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText("Would send:", style = type.caption.copy(color = colors.mutedForeground, fontWeight = FontWeight.SemiBold))
        BasicText("text: \"${message.text}\"", style = type.caption.copy(color = colors.foreground))
        message.quotes.forEachIndexed { i, q ->
            BasicText("replyQuotes[$i].quote: \"${q.passage.text}\"", style = type.caption.copy(color = colors.foreground))
            BasicText("replyQuotes[$i].comment: \"${q.answer}\"", style = type.caption.copy(color = colors.foreground))
        }
    }
}

/** The mockup's draft: two chips, each with its answer, the caret at the end. */
fun seedDemo(state: TextFieldState, draft: CiteDraft) {
    citeInto(state, draft, SpikePassages[0].second)
    state.edit { append("Can we make it 9? We land late the night before. ") }
    citeInto(state, draft, SpikePassages[1].second)
    state.edit { append("Is there somewhere quieter nearby?") }
}

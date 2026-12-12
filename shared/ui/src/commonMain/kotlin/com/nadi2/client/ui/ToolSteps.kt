package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ToolStep
import com.nadi2.client.data.thread.callCount
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_step_running
import com.nadi2.client.ui.resources.chat_step_some_failed
import com.nadi2.client.ui.resources.chat_step_stopped
import com.nadi2.client.ui.resources.chat_step_times
import com.nadi2.client.ui.resources.chat_steps_count
import com.nadi2.client.ui.resources.chat_steps_failed
import com.nadi2.client.ui.resources.chat_steps_hide
import com.nadi2.client.ui.resources.chat_steps_minutes
import com.nadi2.client.ui.resources.chat_steps_seconds
import com.nadi2.client.ui.resources.chat_steps_show
import com.nadi2.client.ui.resources.chat_tool_done
import com.nadi2.client.ui.resources.chat_tool_failed
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** How a step stands. [NONE] claims nothing: how it ended is not known. */
enum class StepState { RUNNING, NONE, DONE, SOME_FAILED, FAILED, STOPPED }

/**
 * How each step stands. A step of several calls runs until the last of them ends. While the reply
 * is [running], a step is Done only once every call is known to have gone well, so that it never
 * turns from Done to Failed.
 */
fun stepStates(steps: List<ToolStep>, running: Boolean): List<StepState> = steps.map { step ->
    when {
        running && step.running > 0 -> StepState.RUNNING
        step.failed >= step.count -> StepState.FAILED
        step.failed > 0 -> StepState.SOME_FAILED
        step.stopped > 0 -> StepState.STOPPED
        step.succeeded >= step.count || (!running && step.succeeded > 0) -> StepState.DONE
        else -> StepState.NONE
    }
}

/** What the folded line says: "5 steps, 1 failed, 12s", or while running "4 steps, 1 failed" and the [current] one, if any is going on. */
data class StepsSummary(val count: Int, val failed: Int, val seconds: Long?, val current: String?)

fun stepsSummary(steps: List<ToolStep>, durationMillis: Long?, running: Boolean): StepsSummary = StepsSummary(
    count = steps.callCount,
    failed = steps.sumOf { it.failed },
    seconds = durationMillis?.takeIf { !running && it >= 0 }?.let { ((it + 500) / 1_000).coerceAtLeast(1) },
    current = if (running) steps.lastOrNull { it.running > 0 }?.label else null,
)

/**
 * Which steps are open in a chat. Kept outside the list, so scrolling away does not fold them,
 * and steps opened while the reply is written stay open once it is a message.
 */
@Stable
class OpenSteps {
    private val messages = mutableStateMapOf<String, Boolean>()
    private val runs = mutableStateMapOf<String, Boolean>()

    fun isOpen(messageId: String?, runId: String?): Boolean = messageId?.let { messages[it] } ?: runId?.let { runs[it] } ?: false

    fun toggle(messageId: String?, runId: String?) {
        val open = !isOpen(messageId, runId)
        if (messageId != null) messages[messageId] = open else if (runId != null) runs[runId] = open
    }
}

/** The open chat's [OpenSteps]; null in previews, where each list keeps its own. */
val LocalOpenSteps = staticCompositionLocalOf<OpenSteps?> { null }

/**
 * The tools a reply used, over its bubble: one folded line that opens to a row for each tool.
 * [messageId] is null while the reply is still being written.
 */
@Composable
fun ToolSteps(steps: List<ToolStep>, durationMillis: Long?, running: Boolean, messageId: String?, runId: String?, modifier: Modifier = Modifier) {
    if (steps.isEmpty()) return
    val own = remember { OpenSteps() }
    val openSteps = LocalOpenSteps.current ?: own
    val open = openSteps.isOpen(messageId, runId)
    Column(modifier.fillMaxWidth()) {
        StepsLine(stepsSummary(steps, durationMillis, running), open) { openSteps.toggle(messageId, runId) }
        if (open) StepsList(steps, stepStates(steps, running))
    }
}

@Composable
private fun StepsLine(summary: StepsSummary, open: Boolean, onToggle: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val type = Nadi2Theme.type.secondary
    val count = pluralStringResource(Res.plurals.chat_steps_count, summary.count, summary.count)
    val failed = if (summary.failed > 0) stringResource(Res.string.chat_steps_failed, summary.failed) else null
    val time = summary.seconds?.let {
        if (it < 60) stringResource(Res.string.chat_steps_seconds, it) else stringResource(Res.string.chat_steps_minutes, it / 60, it % 60)
    }
    // Opened, the list itself shows which step is running.
    val current = summary.current?.takeIf { !open }
    val spoken = listOfNotNull(count, failed, time, current, current?.let { stringResource(Res.string.chat_step_running) }).joinToString(", ")
    Row(
        Modifier
            .overlapping(if (desktop) 4.dp else 10.dp)
            .clip(RoundedCornerShape(Nadi2Radius.control))
            .clickable(onClickLabel = stringResource(if (open) Res.string.chat_steps_hide else Res.string.chat_steps_show), role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = spoken }
            .height(if (desktop) 28.dp else Nadi2Layout.touchTarget)
            .padding(horizontal = Nadi2Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Nadi2Icon(if (open) Nadi2Icons.ChevronDown else Nadi2Icons.ChevronRight, stepIconSize(), colors.mutedForeground)
            Text(count, color = colors.mutedForeground, style = type.copy(fontWeight = FontWeight.Medium), maxLines = 1)
        }
        if (failed != null) Text(failed, color = colors.destructive, style = type, maxLines = 1)
        if (time != null) Text(time, color = colors.mutedForeground, style = type, maxLines = 1)
        if (current != null) {
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StepIcon(StepState.RUNNING)
                Text(current, color = colors.foreground, style = type, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StepsList(steps: List<ToolStep>, states: List<StepState>) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val type = Nadi2Theme.type.secondary
    val rail = colors.cardOutline
    Column(
        Modifier
            .padding(start = 11.dp, top = if (desktop) 4.dp else 6.dp, bottom = if (desktop) 0.dp else 2.dp)
            .then(if (desktop) Modifier.widthIn(max = 340.dp) else Modifier)
            .fillMaxWidth()
            .drawBehind { drawRect(rail, Offset.Zero, Size(Nadi2Layout.hairline.toPx(), size.height)) }
            .padding(start = 15.dp),
    ) {
        steps.forEachIndexed { index, step ->
            val state = states[index]
            Row(
                Modifier.fillMaxWidth().heightIn(min = if (desktop) 26.dp else 32.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
            ) {
                StepIcon(state)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    Text(step.label, Modifier.weight(1f, fill = false), color = colors.foreground, style = type, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (step.count > 1) Text(stringResource(Res.string.chat_step_times, step.count), color = colors.mutedForeground, style = type, maxLines = 1)
                }
                stepWord(state, step)?.let { word ->
                    val ink = when (state) {
                        StepState.RUNNING -> colors.statusWorking
                        StepState.FAILED, StepState.SOME_FAILED -> colors.destructive
                        else -> colors.mutedForeground
                    }
                    Text(word, color = ink, style = type, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun stepWord(state: StepState, step: ToolStep): String? = when (state) {
    StepState.RUNNING -> stringResource(Res.string.chat_step_running)
    StepState.NONE -> null
    StepState.DONE -> stringResource(Res.string.chat_tool_done)
    StepState.SOME_FAILED -> stringResource(Res.string.chat_step_some_failed, step.failed, step.count)
    StepState.FAILED -> stringResource(Res.string.chat_tool_failed)
    StepState.STOPPED -> stringResource(Res.string.chat_step_stopped)
}

/** Always beside a word or a name that says the same, so it has no description of its own. */
@Composable
private fun StepIcon(state: StepState) {
    val colors = Nadi2Theme.colors
    val size = stepIconSize()
    Box(Modifier.size(size).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        when (state) {
            StepState.RUNNING -> CircularProgressIndicator(Modifier.size(size - 2.dp), color = colors.statusWorking, strokeWidth = 1.5.dp)
            StepState.DONE -> Nadi2Icon(Nadi2Icons.Check, size, colors.success)
            StepState.FAILED, StepState.SOME_FAILED -> Nadi2Icon(Nadi2Icons.CircleAlert, size, colors.destructive)
            // A check would say it went well.
            StepState.NONE, StepState.STOPPED -> Box(Modifier.size(5.dp).clip(CircleShape).background(colors.faintForeground))
        }
    }
}

@Composable
private fun stepIconSize(): Dp = if (Nadi2Theme.isDesktop) 14.dp else 16.dp

/** Takes [by] less room above and below than it is tall, so a tall tap area does not push its neighbours away. */
internal fun Modifier.overlapping(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val inset = by.roundToPx()
    layout(placeable.width, (placeable.height - inset * 2).coerceAtLeast(0)) { placeable.place(0, -inset) }
}

package com.nadi2.client.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.data.thread.ModelWait
import com.nadi2.client.data.thread.StepKind
import com.nadi2.client.data.thread.WorkingLine
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_working_browser
import com.nadi2.client.ui.resources.chat_working_command
import com.nadi2.client.ui.resources.chat_working_files
import com.nadi2.client.ui.resources.chat_working_other
import com.nadi2.client.ui.resources.chat_working_quota
import com.nadi2.client.ui.resources.chat_working_retry
import com.nadi2.client.ui.resources.chat_working_routine
import com.nadi2.client.ui.resources.chat_working_thinking
import com.nadi2.client.ui.resources.chat_working_web_page
import com.nadi2.client.ui.resources.chat_working_web_search
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.tokenColor
import kotlin.math.ceil
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** A bot's avatar in its [WorkingRow]. */
@Composable
private fun workingAvatar(): Dp = if (Nadi2Theme.isDesktop) 26.dp else 30.dp

/** How high a [WorkingRow] is, to the pixel, which an open chat keeps free under its newest message. */
@Composable
internal fun workingRowHeight(): Dp = maxOf(workingAvatar(), with(LocalDensity.current) { ceil(Nadi2Theme.type.body.lineHeight.toPx()).toDp() })

/**
 * The [bots] at work in a chat, under what they have done so far: their moving avatars with the
 * green dot, and what they are doing ([words]). Several, such as a bot and its helper, share one
 * avatar and one row, as on the web. In a group each bot has a row of its own with its [name],
 * which screen readers say with the words. They are read out like any others, and not again each
 * time they change.
 */
@Composable
fun WorkingRow(bots: List<AvatarMember>, words: String, modifier: Modifier = Modifier, name: String? = null) {
    Row(if (name == null) modifier else modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (name == null) 10.dp else Nadi2Spacing.sm)) {
        if (name == null) {
            GroupAvatar(bots, workingAvatar(), working = true)
        } else {
            // It stands under the photos beside the messages, and its name under the names over them.
            Box(Modifier.width(SenderNameStart - Nadi2Spacing.sm)) { Box(Modifier.width(SenderPhoto), Alignment.Center) { GroupAvatar(bots, AuthorAvatar, working = true) } }
            BotName(name, Modifier.widthIn(max = 160.dp))
        }
        WorkingWord(words, Modifier.weight(1f, fill = false))
    }
}

/** How large the avatar of a bot at work is beside its [BotName]. */
private val AuthorAvatar = 24.dp

/** The photo beside a run of messages on the left of a group, where their bubbles begin, and where the words in them and the name over them do. */
internal val SenderPhoto = 32.dp
internal val SenderIndent = SenderPhoto + Nadi2Spacing.md
internal val SenderNameStart = SenderIndent + 14.dp

/** Whose words these are in a group: over a run of messages, and beside what a bot at work does. */
@Composable
internal fun BotName(name: String, modifier: Modifier = Modifier) = Text(
    name, modifier,
    color = Nadi2Theme.colors.mutedForeground,
    style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/** [line] in the app's language. */
@Composable
internal fun workingWords(line: WorkingLine): String = when (line) {
    is WorkingLine.Activity -> line.text
    is WorkingLine.Waiting -> when (val wait = line.wait) {
        ModelWait.Retry -> stringResource(Res.string.chat_working_retry)
        is ModelWait.Quota -> {
            val zone = TimeZone.currentSystemDefault()
            val at = wait.until.toLocalDateTime(zone)
            val today = Clock.System.now().toLocalDateTime(zone).date
            val labels = chatTimeLabels()
            val time = labels.time(at.time)
            stringResource(Res.string.chat_working_quota, if (at.date == today) time else "${labels.date(at.date, withYear = at.date.year != today.year)} $time")
        }
    }
    is WorkingLine.Routine -> stringResource(Res.string.chat_working_routine, line.name)
    is WorkingLine.Step -> stringResource(
        when (line.kind) {
            StepKind.WEB_SEARCH -> Res.string.chat_working_web_search
            StepKind.WEB_PAGE -> Res.string.chat_working_web_page
            StepKind.BROWSER -> Res.string.chat_working_browser
            StepKind.FILE_READ, StepKind.FILE_WRITE -> Res.string.chat_working_files
            StepKind.COMMAND -> Res.string.chat_working_command
            StepKind.OTHER -> Res.string.chat_working_other
        },
    )
    WorkingLine.Thinking -> stringResource(Res.string.chat_working_thinking)
}

/** How long the light takes over the words. */
private const val SWEEP_MS = 2_000L

/** [words] on one line with a light passing over them, to say the work goes on. They are plain grey with Reduce Motion on. */
@Composable
fun WorkingWord(words: String, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Text(
        words,
        if (LocalReduceMotion.current) modifier else modifier.shimmer(if (colors.isDark) Color.White else tokenColor("#C9CCD2")),
        color = colors.mutedForeground,
        style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Passes a band of [light] over what this draws, left to right, in the same frames as the bots at work ([workingFrames]). Only the drawing runs again for each frame. */
@Composable
internal fun Modifier.shimmer(light: Color): Modifier {
    val clock = LocalAvatarClock.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var time by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(clock, lifecycle) {
        whileSeen(lifecycle) { workingFrames(clock) { time = it } }
    }
    return graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        // The band starts and ends clear of the word.
        val half = size.width * 0.24f
        val middle = -half + time.mod(SWEEP_MS) / SWEEP_MS.toFloat() * (size.width + half * 2)
        val clear = light.copy(alpha = 0f)
        drawRect(
            Brush.linearGradient(listOf(clear, light, clear), start = Offset(middle - half, 0f), end = Offset(middle + half, half * 0.35f)),
            blendMode = BlendMode.SrcAtop,
        )
    }
}

/** The shimmer of a chat at work, for other words that say work is going on, such as a routine's "Running". */
@Composable
internal fun Modifier.workingShimmer(): Modifier = shimmer(if (Nadi2Theme.colors.isDark) Color.White else tokenColor("#C9CCD2"))

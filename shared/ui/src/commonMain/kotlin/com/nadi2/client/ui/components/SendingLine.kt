package com.nadi2.client.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_sending
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

internal const val SENDING_TAG = "sending-line"

/** A message on its way for less than this says nothing: sent messages feel instant. */
private const val SLOW_MILLIS = 3_000L

private const val SLIDE_MILLIS = 1_100L
private const val FADE_MILLIS = 250

/** The sliver's share of the line. */
private const val SLIVER = 0.35f

/**
 * Under a message of yours that has been [sending] for some seconds: a short line with a sliver
 * sliding along it, which fades out once the server has the message. With reduced motion the
 * sliver stands still.
 */
@Composable
internal fun ColumnScope.SendingLine(sending: Boolean) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(sending) {
        slow = false
        if (sending) {
            delay(SLOW_MILLIS)
            slow = true
        }
    }
    AnimatedVisibility(
        sending && slow,
        Modifier.align(Alignment.End),
        enter = EnterTransition.None,
        // The room it leaves closes after it is gone, so the chat does not move under a fading line.
        exit = fadeOut(tween(FADE_MILLIS)) + shrinkVertically(tween(FADE_MILLIS / 2, delayMillis = FADE_MILLIS)),
    ) {
        val label = stringResource(Res.string.chat_sending)
        val colors = Nadi2Theme.colors
        val still = LocalReduceMotion.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val start = remember { TimeSource.Monotonic.markNow() }
        var at by remember { mutableFloatStateOf(0.5f) }
        LaunchedEffect(still, lifecycle) {
            if (still) {
                at = 0.5f
            } else {
                whileSeen(lifecycle) {
                    workingFrames({ start.elapsedNow().inWholeMilliseconds }) { at = (it % SLIDE_MILLIS) / SLIDE_MILLIS.toFloat() }
                }
            }
        }
        Canvas(
            Modifier
                .padding(top = 6.dp, end = 4.dp)
                .size(width = 40.dp, height = 3.dp)
                .testTag(SENDING_TAG)
                .semantics { contentDescription = label },
        ) {
            val round = CornerRadius(size.height / 2)
            val sliver = size.width * SLIVER
            clipPath(Path().apply { addRoundRect(RoundRect(size.toRect(), round)) }) {
                drawRect(colors.border)
                // From just off the left end to just off the right.
                drawRoundRect(colors.mutedForeground, Offset(-sliver + (size.width + sliver) * at, 0f), Size(sliver, size.height), round)
            }
        }
    }
}

package com.nadi2.client.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_working
import com.nadi2.client.ui.theme.LocalReduceMotion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.tokenColor
import org.jetbrains.compose.resources.stringResource

/**
 * The [bots] at work in a chat, under what they have done so far: their moving avatars with the
 * green dot, and "Working". Several, such as a bot and its helper, share one avatar and one row,
 * as on the web. [names] says who they are to screen readers, where the chat itself does not.
 */
@Composable
fun WorkingRow(bots: List<AvatarMember>, modifier: Modifier = Modifier, names: String? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GroupAvatar(bots, if (Nadi2Theme.isDesktop) 26.dp else 30.dp, if (names == null) Modifier else Modifier.semantics { contentDescription = names }, working = true)
        WorkingWord()
    }
}

/** How long the light takes over the word. */
private const val SWEEP_MS = 2_000L

/** "Working" with a light passing over it, to say it goes on. It is plain grey with Reduce Motion on. */
@Composable
fun WorkingWord(modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Text(
        stringResource(Res.string.home_working),
        if (LocalReduceMotion.current) modifier else modifier.shimmer(if (colors.isDark) Color.White else tokenColor("#C9CCD2")),
        color = colors.mutedForeground,
        style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium),
        maxLines = 1,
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

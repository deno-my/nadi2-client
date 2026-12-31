package com.nadi2.client.ui.calls

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.glass
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.keepsTouches
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.call_again
import com.nadi2.client.ui.resources.call_hang_up
import com.nadi2.client.ui.resources.call_open
import com.nadi2.client.ui.resources.call_transcript
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** From this width on the bar is one line. */
private val OneLine = 560.dp

/** The bar of the call that goes on, or that ended in a way to tell of; null without one, and while the call is shown large. */
@Composable
internal fun callBar(): (@Composable () -> Unit)? {
    val calls = LocalCalls.current ?: return null
    val call = calls.call ?: return null
    if (calls.full || call.whether { it.leavesQuietly }) return null
    return { CallBar(calls, call) }
}

/** The call while the person does something else: on the message box, which still writes, or at the end of a page. */
@Composable
private fun CallBar(calls: CallHost, call: OpenCall) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val state by call.state.collectAsStateWithLifecycle()
    val look = state.look()
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val oneLine = maxWidth >= OneLine
    val ended = state.end != null
    val shape = RoundedCornerShape(22.dp)
    val gap = if (desktop) 8.dp else 9.dp
    val button = if (desktop) 32.dp else 38.dp
    val open = stringResource(Res.string.call_open)
    // Read as one thing: whose call it is and what it does. The clock would be read each second.
    val spoken = listOfNotNull(call.bot.name, look.word, look.help).joinToString(". ") { it.trimEnd('.') }
    val name = @Composable { Text(call.bot.name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    val about: @Composable RowScope.(Modifier) -> Unit = { modifier ->
        Row(
            Modifier.weight(1f).then(modifier).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = open) { calls.full = true }
                .clearAndSetSemantics {
                    contentDescription = spoken
                    liveRegion = LiveRegionMode.Polite
                    role = Role.Button
                    onClick(open) {
                        calls.full = true
                        true
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically,
        ) {
            BotAvatar(call.bot.color, call.bot.id, if (desktop) 28.dp else 34.dp, dot = false)
            if (!oneLine) Column(Modifier.weight(1f)) {
                name()
                CallStatus(state, look)
            } else {
                // What it asks for matters more than the end of a long name.
                Box(Modifier.widthIn(max = 200.dp)) { name() }
                CallStatus(state, look, Modifier.widthIn(max = 360.dp))
                look.help?.let { Text(it, Modifier.weight(1f).padding(start = if (ended) 0.dp else 4.dp), color = if (ended) colors.foreground else colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    ?: CallSoundBars(look.sounds, Modifier.padding(start = 4.dp).size(96.dp, 18.dp), bars = 18, width = 2.5.dp)
            }
        }
    }
    val again = @Composable { Nadi2Button(stringResource(Res.string.call_again), calls::again, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, pill = true, height = if (desktop) null else 36.dp) }
    val close = @Composable { Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), calls::close, tint = colors.mutedForeground, size = button, iconSize = if (desktop) 16.dp else 20.dp) }
    if (ended && !oneLine) {
        Column(Modifier.fillMaxWidth().glass(shape).padding(start = 12.dp, end = 9.dp, top = 9.dp, bottom = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                about(Modifier)
                close()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                // Heard with the state already.
                Text(look.help.orEmpty(), Modifier.weight(1f).clearAndSetSemantics {}, color = colors.foreground, style = Nadi2Theme.type.secondary)
                again()
            }
        }
        return@BoxWithConstraints
    }
    Row(
        Modifier.fillMaxWidth().glass(shape).height(if (desktop) 48.dp else 56.dp).padding(start = 12.dp, end = gap),
        horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically,
    ) {
        about(Modifier.fillMaxHeight())
        if (ended) {
            again()
            close()
        } else {
            // On one line the bar has room for the way to what was said.
            if (oneLine) CallButton(Nadi2Icons.Captions, stringResource(Res.string.call_transcript), button, colors.secondary, colors.foreground, onClick = { calls.full = true })
            MuteButton(state, look, button, call::mute)
            CallButton(Nadi2Icons.PhoneOff, stringResource(Res.string.call_hang_up), button, HangUpRed, Color.White, onClick = call::hangUp)
        }
    }
}

/**
 * A page of the app without a message box, with the call's bar at its end while [shown]. The page ends
 * over the bar and fades out toward it, so its last row can still be reached. [atEdge] is false where
 * something else is between the bar and the end of the screen, as the places are on a phone's home.
 */
@Composable
internal fun CallBarUnder(modifier: Modifier = Modifier.fillMaxSize(), shown: Boolean = true, side: Dp = 32.dp, end: Dp = 10.dp, atEdge: Boolean = true, page: @Composable (Modifier) -> Unit) {
    if (LocalCalls.current == null) return page(modifier)
    val color = Nadi2Theme.colors.background
    val bar = callBar().takeIf { shown }
    val system = WindowInsets.navigationBars
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth().then(if (bar == null) Modifier else Modifier.consumeWindowInsets(system))) {
            page(Modifier.fillMaxSize())
            if (bar != null) Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp).background(Brush.verticalGradient(listOf(color.copy(alpha = 0f), color))))
        }
        if (bar != null) {
            // A phone's home bar already leaves most of the space.
            val below = system.asPaddingValues().calculateBottomPadding().let { if (atEdge && it > 0.dp) it + 6.dp else end }
            Box(Modifier.keepsTouches().fillMaxWidth().background(color).padding(start = side, end = side, bottom = below), contentAlignment = Alignment.Center) { Box(Modifier.widthIn(max = 720.dp)) { bar() } }
        }
    }
}

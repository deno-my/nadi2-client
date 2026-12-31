package com.nadi2.client.ui.calls

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.CallEnd
import com.nadi2.client.data.calls.CallNote
import com.nadi2.client.data.calls.CallPhase
import com.nadi2.client.data.calls.CallState
import com.nadi2.client.data.calls.LineReason
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.LocalBotStates
import com.nadi2.client.ui.bots.stateOf
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.needsYou
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.call_approve
import com.nadi2.client.ui.resources.call_calling
import com.nadi2.client.ui.resources.call_ended
import com.nadi2.client.ui.resources.call_enter_code
import com.nadi2.client.ui.resources.call_listening
import com.nadi2.client.ui.resources.call_lost
import com.nadi2.client.ui.resources.call_mute
import com.nadi2.client.ui.resources.call_muted
import com.nadi2.client.ui.resources.call_not_allowed
import com.nadi2.client.ui.resources.call_not_listening
import com.nadi2.client.ui.resources.call_reconnecting
import com.nadi2.client.ui.resources.call_server_restarts
import com.nadi2.client.ui.resources.call_silence
import com.nadi2.client.ui.resources.call_sound_lost
import com.nadi2.client.ui.resources.call_speaking
import com.nadi2.client.ui.resources.call_thinking
import com.nadi2.client.ui.resources.call_time_limit
import com.nadi2.client.ui.resources.call_turns_no_credit
import com.nadi2.client.ui.resources.call_turns_no_line
import com.nadi2.client.ui.resources.call_turns_too_many
import com.nadi2.client.ui.resources.call_turns_two_calls
import com.nadi2.client.ui.resources.call_unmute
import com.nadi2.client.ui.resources.call_voice_changed
import com.nadi2.client.ui.resources.call_voice_ended
import com.nadi2.client.ui.resources.call_voice_no_credit
import com.nadi2.client.ui.resources.dictate_no_microphone
import com.nadi2.client.ui.resources.dictate_no_voice
import com.nadi2.client.ui.resources.dictate_nothing
import com.nadi2.client.ui.resources.meeting_in_use
import com.nadi2.client.ui.resources.needs_you
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import kotlin.math.PI
import kotlin.math.cos
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/*
 * How a call looks. The bar and the full call both take their word, icon and colour from CallState.look,
 * so that the same state is the same everywhere.
 */

internal enum class CallTone { QUIET, WARNING, NEEDS_YOU }

internal class CallLook(
    val word: String,
    val icon: ImageVector? = null,
    val tone: CallTone = CallTone.QUIET,
    /** Somebody can be heard: the bars move. */
    val sounds: Boolean = false,
    /** Whether the line is there. */
    val connected: Boolean = true,
    /** What the person is asked to do, or why the call ended. */
    val help: String? = null,
    /** Whether there is a microphone to mute. */
    val hears: Boolean = true,
)

/** The bot waits for something that is answered on the screen, so its card has the place of what was said. */
internal val CallState.asks: Boolean get() = end == null && (note == CallNote.ApproveOnScreen || note == CallNote.EnterCode)

/** The one place that says what a state is called and how it looks. */
@Composable
internal fun CallState.look(): CallLook {
    val note = note
    val listens = phase == CallPhase.LISTENING
    return when {
        end != null -> CallLook(stringResource(Res.string.call_ended), Nadi2Icons.PhoneOff, connected = false, help = end?.reason())
        phase == CallPhase.CONNECTING -> CallLook(stringResource(Res.string.call_calling), connected = false)
        phase == CallPhase.RECONNECTING -> CallLook(stringResource(Res.string.call_reconnecting), Nadi2Icons.WifiOff, CallTone.WARNING, connected = false, hears = note != CallNote.EnterCode)
        note == CallNote.EnterCode -> CallLook(stringResource(Res.string.call_not_listening), Nadi2Icons.KeyRound, CallTone.NEEDS_YOU, help = stringResource(Res.string.call_enter_code), hears = false)
        note == CallNote.ApproveOnScreen -> CallLook(stringResource(Res.string.needs_you), Nadi2Icons.Hand, CallTone.NEEDS_YOU, help = stringResource(Res.string.call_approve))
        phase == CallPhase.THINKING -> CallLook(stringResource(Res.string.call_thinking))
        phase == CallPhase.SPEAKING -> CallLook(stringResource(Res.string.call_speaking), sounds = true)
        listens && note == CallNote.CannotHear -> CallLook(stringResource(Res.string.call_not_listening), Nadi2Icons.MicOff, CallTone.WARNING, help = stringResource(Res.string.dictate_no_voice), hears = false)
        note is CallNote.Problem -> CallLook(note.error.callText(), Nadi2Icons.TriangleAlert, CallTone.WARNING)
        muted -> CallLook(stringResource(Res.string.call_muted), Nadi2Icons.MicOff)
        note == CallNote.DidNotCatch -> CallLook(stringResource(Res.string.dictate_nothing))
        note is CallNote.TurnByTurn -> CallLook(stringResource(Res.string.call_listening), sounds = true, help = stringResource(note.why.text))
        else -> CallLook(stringResource(Res.string.call_listening), sounds = true)
    }
}

/** What the bot does in the call, as its face and body show it. It rests where nobody hears it and it hears nobody. */
internal val CallState.botState: BotState
    get() = when {
        end != null || phase == CallPhase.CONNECTING || phase == CallPhase.RECONNECTING -> BotState.REST
        asks -> BotState.WAITING
        phase == CallPhase.THINKING -> BotState.THINKING
        phase == CallPhase.SPEAKING -> BotState.SPEAKING
        muted || note == CallNote.CannotHear -> BotState.REST
        else -> BotState.LISTENING
    }

/** Tells [BotStates][LocalBotStates] what the bot of [call] does there, so that it shows the same in the call, its chat and the list. */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
internal fun FollowBot(call: OpenCall) {
    val states = LocalBotStates.current ?: return
    val id = call.bot.id
    LaunchedEffect(states, call) {
        try {
            snapshotFlow { call.state }.flatMapLatest { it }.combine(call.chat.state) { now, chat ->
                val inCall = now.botState.takeIf { now.end == null }
                // The chat of a call need not be open, so its steps are read here.
                if (inCall == BotState.THINKING) stateOf(chat.runs) ?: inCall else inCall
            }.distinctUntilChanged().collect { states.inCall(id, it) }
        } finally {
            states.inCall(id, null)
        }
    }
}

private val CallNote.TurnByTurn.Why.text: StringResource
    get() = when (this) {
        CallNote.TurnByTurn.Why.TWO_CALLS -> Res.string.call_turns_two_calls
        CallNote.TurnByTurn.Why.NO_LINE -> Res.string.call_turns_no_line
        CallNote.TurnByTurn.Why.TOO_MANY_REQUESTS -> Res.string.call_turns_too_many
        CallNote.TurnByTurn.Why.OUT_OF_CREDIT -> Res.string.call_turns_no_credit
    }

/** The words of this error in a call, where the credit of the person's own voice is not the one in Billing. */
@Composable
private fun Nadi2Error.callText(): String = if ((this as? Nadi2Error.Http)?.code == "VOICE_OUT_OF_CREDIT") stringResource(Res.string.call_voice_no_credit) else userText()

@Composable
private fun CallEnd.reason(): String? = when (this) {
    CallEnd.HungUp, CallEnd.ByBot -> null
    is CallEnd.Silence -> pluralStringResource(Res.plurals.call_silence, minutes, minutes)
    CallEnd.ConnectionLost -> stringResource(Res.string.call_lost)
    CallEnd.MicrophoneTaken -> stringResource(Res.string.meeting_in_use)
    is CallEnd.SoundLost -> stringResource(
        when (why) {
            AudioEnd.MICROPHONE_REFUSED -> Res.string.call_not_allowed
            AudioEnd.NO_MICROPHONE -> Res.string.dictate_no_microphone
            AudioEnd.INTERRUPTED, AudioEnd.FAILED, AudioEnd.CLOSED -> Res.string.call_sound_lost
        },
    )
    is CallEnd.LineClosed -> stringResource(
        when (why) {
            LineReason.TIME_LIMIT -> Res.string.call_time_limit
            LineReason.VOICE_CHANGED -> Res.string.call_voice_changed
            LineReason.SERVER_RESTARTS -> Res.string.call_server_restarts
            LineReason.VOICE_ENDED -> Res.string.call_voice_ended
            LineReason.NOT_HELD -> Res.string.call_lost
            LineReason.OUT_OF_CREDIT -> Res.string.call_voice_no_credit
        },
    )
    is CallEnd.Failed -> error.callText()
}

private val CallTone.color: Color
    @Composable get() = when (this) {
        CallTone.QUIET -> Nadi2Theme.colors.mutedForeground
        CallTone.WARNING -> Nadi2Theme.colors.warning
        CallTone.NEEDS_YOU -> Nadi2Theme.colors.needsYou
    }

/** How long the call is by now, or was; null before it began. */
@Composable
private fun CallState.clock(): String? {
    val began = began ?: return null
    if (end != null) return callLength(seconds)
    val now by produceState(began.elapsedNow().inWholeSeconds.toInt(), began) {
        while (true) {
            delay(1_000 - began.elapsedNow().inWholeMilliseconds.mod(1_000L))
            value = began.elapsedNow().inWholeSeconds.toInt()
        }
    }
    return callLength(now)
}

/** The clock of a call and what it does now. A screen reader hears the word each time it changes, and the clock only when it is asked for. */
@Composable
internal fun CallStatus(state: CallState, look: CallLook, modifier: Modifier = Modifier, lines: Int = 1) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    val type = Nadi2Theme.type.secondary
    state.clock()?.let { Text(it, color = if (look.connected) Nadi2Theme.colors.success else Nadi2Theme.colors.mutedForeground, style = type.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), maxLines = 1) }
    Row(Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        look.icon?.let { Nadi2Icon(it, 14.dp, look.tone.color) }
        Text(look.word, color = look.tone.color, style = type.copy(fontWeight = if (look.tone == CallTone.QUIET) FontWeight.Normal else FontWeight.Medium), maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The sound of a call, or a row of dots of the same width while there is none. The bars do not measure
 * anything: they only say that somebody can be heard. With Reduce Motion they stand still.
 */
@Composable
internal fun CallSoundBars(sounds: Boolean, modifier: Modifier, bars: Int, width: Dp) {
    val color = if (sounds) Nadi2Theme.colors.success else Nadi2Theme.colors.faintForeground
    val turn: State<Float>? = if (sounds && !LocalReduceMotion.current) rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1_600, easing = LinearEasing))) else null
    Canvas(modifier) {
        val step = (size.width - width.toPx()) / (bars - 1)
        repeat(bars) { i ->
            val swing = turn?.let { 0.7f + 0.3f * cos(2 * PI.toFloat() * (it.value + i * 0.37f)) } ?: 1f
            val height = if (sounds) (size.height * Loudness[i * 5 % Loudness.size] * swing).coerceAtLeast(width.toPx()) else width.toPx()
            drawRoundRect(color, Offset(i * step, (size.height - height) / 2), Size(width.toPx(), height), CornerRadius(width.toPx()))
        }
    }
}

private val Loudness = floatArrayOf(0.25f, 0.45f, 0.8f, 0.55f, 1f, 0.7f, 0.4f, 0.9f, 0.6f, 0.3f, 0.5f, 0.75f)

/** The red of hanging up, the same in light and dark. */
internal val HangUpRed = Color(0xFFD92D20)

/**
 * A round button of a call, called [name]. With a [label] under it, it is [labelWidth] wide, so that a
 * long word moves none of the others.
 */
@Composable
internal fun CallButton(
    icon: ImageVector, name: String, size: Dp, fill: Color, ink: Color, onClick: () -> Unit,
    label: String? = null, labelWidth: Dp = size, enabled: Boolean = true,
) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    // Reached with the keyboard, and not by the press itself.
    var ringed by remember { mutableStateOf(false) }
    LaunchedEffect(focused) { ringed = focused && !pressed }
    Column(
        Modifier.then(if (label == null) Modifier else Modifier.width(labelWidth))
            .hoverable(interaction, enabled)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name }
            .alpha(if (!enabled) 0.4f else if (pressed) 0.7f else if (hovered) 0.88f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(size).then(if (ringed) Modifier.border(2.dp, colors.ring, CircleShape).padding(3.dp) else Modifier).clip(CircleShape).background(fill),
            contentAlignment = Alignment.Center,
        ) { Nadi2Icon(icon, size * 0.42f, ink) }
        // A longer word of another language goes past the button's room, and is not cut off.
        if (label != null) Text(label, Modifier.wrapContentWidth(unbounded = true).clearAndSetSemantics {}, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun MuteButton(state: CallState, look: CallLook, size: Dp, onMute: (Boolean) -> Unit, labelWidth: Dp? = null) {
    val colors = Nadi2Theme.colors
    val muted = state.muted && look.hears
    val name = stringResource(if (muted) Res.string.call_unmute else Res.string.call_mute)
    CallButton(
        if (muted || !look.hears) Nadi2Icons.MicOff else Nadi2Icons.Mic, name, size,
        fill = if (muted) colors.foreground else colors.secondary, ink = if (muted) colors.background else colors.foreground,
        onClick = { onMute(!state.muted) }, label = name.takeIf { labelWidth != null }, labelWidth = labelWidth ?: size, enabled = look.hears,
    )
}

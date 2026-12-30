package com.nadi2.client.ui.calls

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.calls.CallNote
import com.nadi2.client.data.calls.CallPhase
import com.nadi2.client.data.calls.CallState
import com.nadi2.client.data.calls.callCard
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.RunError
import com.nadi2.client.data.thread.RunErrorSummary
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.runErrorOf
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.SystemBack
import com.nadi2.client.ui.actions
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.cards.CardPlace
import com.nadi2.client.ui.cards.CardTools
import com.nadi2.client.ui.cards.LocalCardHost
import com.nadi2.client.ui.cards.LocalCardTools
import com.nadi2.client.ui.cards.MessageCards
import com.nadi2.client.ui.cards.chatCardHost
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.glass
import com.nadi2.client.ui.computers.LocalBotComputers
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.keepsTouches
import com.nadi2.client.ui.markdownPlainText
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.call_again
import com.nadi2.client.ui.resources.call_cannot_answer
import com.nadi2.client.ui.resources.call_card_hide
import com.nadi2.client.ui.resources.call_card_show
import com.nadi2.client.ui.resources.call_failed
import com.nadi2.client.ui.resources.call_hang_up
import com.nadi2.client.ui.resources.call_in_meeting
import com.nadi2.client.ui.resources.call_minimize
import com.nadi2.client.ui.resources.call_not_allowed
import com.nadi2.client.ui.resources.call_transcript
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.dictate_open_settings
import com.nadi2.client.ui.resources.meeting_in_use
import com.nadi2.client.ui.resources.pins_you
import com.nadi2.client.ui.resources.read_no_voice
import com.nadi2.client.ui.resources.run_error_credits_not_chosen
import com.nadi2.client.ui.resources.run_error_no_credit_text
import com.nadi2.client.ui.resources.run_error_plan_ended
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.sharing_not_now
import com.nadi2.client.ui.resources.speech_speed_button
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.speech.microphoneSettings
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.nadi2DialogProperties
import com.nadi2.client.ui.userText
import com.nadi2.client.ui.video.SPEEDS
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * The call shown large, over the whole home: a card at the top right of a wide window, which leaves the
 * chat in sight, and the whole screen of a phone. It also takes a call off the screen once somebody hung up.
 */
@Composable
internal fun BoxScope.CallLayer(calls: CallHost) {
    val home = calls.home ?: return
    MicrophoneQuestion(calls)
    val call = calls.call ?: return
    val state by call.state.collectAsStateWithLifecycle()
    LaunchedEffect(call, state.leavesQuietly) { if (state.leavesQuietly) calls.close() }
    if (!calls.full || state.leavesQuietly) return
    val minimize = { calls.full = false }
    if (home.wide) {
        // Escape makes it small. It does not hang up, which is easy to do by accident.
        SystemBack(enabled = true, minimize)
        // Only over a web view: what is covered also leaves the shortcuts to another chat out.
        if (LocalPageHost.current?.request != null || LocalBotComputers.current?.beside != null) CoversNativeViews()
        val keys = remember { FocusRequester() }
        BoxWithConstraints(Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 56.dp, end = 20.dp, bottom = 20.dp)) {
            // In here, where the card is already there to take it.
            LaunchedEffect(call) { keys.requestFocus() }
            Column(
                Modifier.width(360.dp).heightIn(max = maxHeight).glass(RoundedCornerShape(22.dp)).background(Nadi2Theme.colors.dialog).keepsTouches()
                    .onKeyEvent {
                        if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) return@onKeyEvent false
                        minimize()
                        true
                    }
                    .focusRequester(keys).focusable(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { FullCall(calls, call, home, floating = true) }
        }
    } else Dialog(minimize, nadi2DialogProperties(dismissOnClickOutside = false)) {
        CoversNativeViews()
        Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).keepsTouches().windowInsetsPadding(WindowInsets.safeDrawing)) { FullCall(calls, call, home, floating = false) }
    }
}

@Composable
private fun ColumnScope.FullCall(calls: CallHost, call: OpenCall, home: CallHome, floating: Boolean) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val state by call.state.collectAsStateWithLifecycle()
    val look = state.look()
    val thread by call.chat.state.collectAsState()
    val asked = if (state.asks) thread.callCard(state.note) else null
    val ended = state.end != null
    val refused = (state.note as? CallNote.NoAnswer)?.failure?.takeIf { !ended }
    val said = state.lines.isNotEmpty() || refused != null
    // What waits for the person comes before what was said, until they ask for that.
    var transcript by remember(call, asked?.id) { mutableStateOf(asked == null) }
    val leavingTo: (() -> Unit) -> () -> Unit = { go ->
        {
            calls.full = false
            go()
        }
    }

    Box(Modifier.fillMaxWidth().height(if (desktop) 44.dp else 52.dp).padding(horizontal = 8.dp)) {
        val tint = if (desktop) colors.mutedForeground else colors.foreground
        Nadi2IconButton(
            if (floating) Nadi2Icons.MinimizeCall else Nadi2Icons.ChevronDown, stringResource(Res.string.call_minimize), { calls.full = false }, Modifier.align(Alignment.CenterStart),
            tint = tint, iconSize = if (desktop) 16.dp else if (floating) 20.dp else 26.dp, square = desktop,
        )
        if (!ended) Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            SpeedMenu()
            home.onVoiceSettings?.let { Nadi2IconButton(Nadi2Icons.Settings, stringResource(Res.string.settings_title), leavingTo { it(call.bot.spaceId) }, tint = tint, iconSize = if (desktop) 16.dp else 22.dp, square = desktop) }
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(if (floating || state.asks) 4.dp else 28.dp))
        BotAvatar(call.bot.color, call.bot.id, if (state.asks) 72.dp else if (floating) 96.dp else 132.dp, working = !ended, logo = call.bot.logoAvatar, dot = false)
        Text(
            call.bot.name, Modifier.padding(top = 14.dp, start = 24.dp, end = 24.dp).semantics { heading() },
            color = colors.foreground, style = if (desktop) Nadi2Theme.type.headline else Nadi2Theme.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        CallStatus(state, look, Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp), lines = 3)
        val help = look.help
        if (help != null) Text(help, Modifier.padding(top = 8.dp, start = 24.dp, end = 24.dp), color = if (ended) colors.foreground else colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        else if (!state.asks) CallSoundBars(look.sounds, Modifier.padding(top = 16.dp).size(if (floating) 150.dp else 190.dp, if (floating) 22.dp else 30.dp), bars = 24, width = 3.dp)
    }
    val rest = Modifier.weight(1f, fill = !floating).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 18.dp)
    when {
        asked != null && !transcript -> Box(rest.verticalScroll(rememberScrollState())) { AskedCard(call, home, asked, leavingTo) }
        said && transcript -> Transcript(state, call, refused, home, leavingTo, rest)
        !floating -> Spacer(rest)
    }
    val size = if (desktop) 48.dp else if (floating) 56.dp else 64.dp
    val width = size + if (floating) 26.dp else 34.dp
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = if (floating) 18.dp else 14.dp), horizontalArrangement = Arrangement.Center) {
        if (ended) {
            val again = stringResource(Res.string.call_again)
            val close = stringResource(Res.string.common_close)
            CallButton(Nadi2Icons.Phone, again, size, colors.foreground, colors.background, calls::again, again, width)
            CallButton(Nadi2Icons.X, close, size, colors.secondary, colors.foreground, calls::close, close, width)
        } else {
            MuteButton(state, look, size, call::mute, width)
            val shown = said && transcript
            CallButton(
                Nadi2Icons.Captions, stringResource(if (shown) Res.string.call_card_hide else Res.string.call_card_show), size,
                if (shown) colors.foreground else colors.secondary, if (shown) colors.background else colors.foreground, { transcript = !transcript },
                stringResource(Res.string.call_transcript), width, enabled = said || state.phase == CallPhase.CONNECTING,
            )
            val hangUp = stringResource(Res.string.call_hang_up)
            CallButton(Nadi2Icons.PhoneOff, hangUp, size, HangUpRed, Color.White, call::hangUp, hangUp, width)
        }
    }
}

/** How fast the bot speaks: the one speed the app keeps for all that is read aloud. */
@Composable
private fun SpeedMenu() {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val speed = LocalSpeechSpeed.current
    val name = stringResource(Res.string.speech_speed_button, speed.label)
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.height(if (desktop) 26.dp else 34.dp).clip(CircleShape).background(colors.secondary).clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = name }.padding(horizontal = if (desktop) 10.dp else 13.dp),
            contentAlignment = Alignment.Center,
        ) { Text(speed.label, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium)) }
        Nadi2Dropdown(open, { open = false }, minWidth = if (desktop) 120.dp else 160.dp) {
            for ((value, label) in SPEEDS) DropdownChoice(label, checked = value == speed.value, picks = true) {
                speed.set(value)
                open = false
            }
        }
    }
}

/** The card the bot waits for, the same as in its chat. */
@Composable
private fun AskedCard(call: OpenCall, home: CallHome, asked: ChatMessage, leavingTo: (() -> Unit) -> () -> Unit) {
    val thread by call.chat.state.collectAsState()
    val host = chatCardHost(call.chat, thread, onConnectApp = { _, _ -> }, billingContacts = { home.contacts(call.bot) })
    val tools = remember(home) { CardTools(rules = null) { botId: String, place: CardPlace -> leavingTo { home.onOpenPlace(botId, place) }() } }
    CompositionLocalProvider(LocalCardHost provides host, LocalCardTools provides tools, LocalChatBot provides call.bot.id) { MessageCards(asked) }
}

/** What was said, the newest at the end and in sight. The rest is reached by scrolling back. */
@Composable
private fun Transcript(state: CallState, call: OpenCall, refused: RunFailure?, home: CallHome, leavingTo: (() -> Unit) -> () -> Unit, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val you = stringResource(Res.string.pins_you)
    SelectionContainer(modifier.clip(RoundedCornerShape(14.dp)).background(colors.muted)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState(), reverseScrolling = true).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
            for (line in state.lines) SaidLine(if (line.mine) you else call.bot.name, if (line.mine) line.text else markdownPlainText(line.text))
            if (refused != null) {
                val error = remember(refused.message) { runErrorOf(refused.message) }
                SaidLine(call.bot.name, listOfNotNull(stringResource(Res.string.call_cannot_answer), error.reasonAloud()).joinToString(" "))
                val fixes = error.actions(home.fixes, refused.botId)
                if (fixes.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    fixes.forEachIndexed { i, (label, fix) ->
                        Nadi2Button(label, leavingTo(fix), variant = if (i == 0) ButtonVariant.PRIMARY else ButtonVariant.OUTLINE, size = ButtonSize.SMALL, pill = !desktop, height = if (desktop) null else 40.dp)
                    }
                }
            }
        }
    }
}

/** Why the bot cannot answer, in the person's language. Words of the server's own are not repeated in a call. */
@Composable
private fun RunError.reasonAloud(): String? = when (summary) {
    RunErrorSummary.CREDITS_EXHAUSTED -> stringResource(Res.string.run_error_no_credit_text)
    RunErrorSummary.AS_SAID -> null
    else -> text()
}

/** Asks for the microphone where the person refused it, and leads to where the system keeps that. */
@Composable
private fun MicrophoneQuestion(calls: CallHost) {
    val settings = microphoneSettings ?: return
    if (calls.problem?.why != CallProblem.Why.NOT_ALLOWED) return
    val browser = LocalUriHandler.current
    val dismiss = { calls.problem = null }
    Nadi2Dialog(dismiss) {
        ConfirmContent(
            stringResource(Res.string.call_failed), stringResource(Res.string.call_not_allowed), stringResource(Res.string.dictate_open_settings),
            onConfirm = {
                dismiss()
                runCatching { browser.openUri(settings) }
            },
            onDismiss = dismiss, dismissLabel = stringResource(Res.string.sharing_not_now),
        )
    }
}

/**
 * What the call says aloud when the bot cannot answer: that, and why where the person can do something about it. The
 * rest is on the screen, as words of the server's own can hold what nobody should hear.
 */
@Composable
internal fun failuresAloud(): (RunFailure) -> String {
    val cannot = stringResource(Res.string.call_cannot_answer)
    val reasons = mapOf(
        RunErrorSummary.CREDITS_EXHAUSTED to stringResource(Res.string.run_error_no_credit_text),
        RunErrorSummary.CREDITS_NOT_CHOSEN to stringResource(Res.string.run_error_credits_not_chosen),
        RunErrorSummary.PLAN_ENDED to stringResource(Res.string.run_error_plan_ended),
    )
    return { failure -> listOfNotNull(cannot, reasons[runErrorOf(failure.message).summary]).joinToString(" ") }
}

/** How long the reason for a call that did not start stays over the message box. */
private const val REASON_MS = 8_000L

/** Why the button of the chat [chat] started no call, for the line over its message box; null when there is nothing to say. */
@Composable
internal fun callProblem(chat: Any): String? {
    val calls = LocalCalls.current ?: return null
    val problem = calls.problem?.takeIf { it.chat == chat } ?: return null
    val user by calls.microphoneUser.collectAsStateWithLifecycle()
    if (problem.error != null) LaunchedEffect(problem) {
        delay(REASON_MS)
        if (calls.problem === problem) calls.problem = null
    }
    return when (problem.why) {
        // It has done its work once the meeting has stopped.
        CallProblem.Why.IN_MEETING -> if (user == MicrophoneUser.MEETING) stringResource(Res.string.call_in_meeting) else null
        CallProblem.Why.IN_USE -> if (user != null && user != MicrophoneUser.CALL) stringResource(Res.string.meeting_in_use) else null
        CallProblem.Why.NO_VOICE -> stringResource(Res.string.read_no_voice)
        CallProblem.Why.REFUSED -> problem.error?.userText()
        CallProblem.Why.NOT_ALLOWED -> if (microphoneSettings == null) stringResource(Res.string.call_not_allowed) else null
    }
}

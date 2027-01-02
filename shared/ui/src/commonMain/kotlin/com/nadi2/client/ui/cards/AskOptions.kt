package com.nadi2.client.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.thread.AskPicks
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.ChoiceOption
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.LocalCoveredBelow
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.SendButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_sending
import com.nadi2.client.ui.resources.card_something_else
import com.nadi2.client.ui.resources.card_your_answer
import com.nadi2.client.ui.resources.draft_send
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What the person has picked and typed in a question so far, kept while its card is scrolled out of view and when a send fails. */
@Stable
class AskFormState {
    var picked by mutableStateOf(emptySet<String>())

    /** "Something else" is ticked or open, and [words] is its field. */
    var other by mutableStateOf(false)
        private set
    val words = TextFieldState()

    /** The person just opened or closed the field, so the keyboard goes with it. One that scrolls into view takes nothing. */
    internal var movesFocus = false

    /** The person's own words, or null while there are none. */
    val own: String? get() = words.text.toString().trim().takeIf { other && it.isNotEmpty() }

    fun showOther(open: Boolean) {
        movesFocus = true
        other = open
    }

    /** Closes the field and forgets its words. */
    fun dropOther(keepFocus: Boolean = true) {
        words.clearText()
        other = false
        movesFocus = keepFocus
    }

    /** What Send sends, in the order of [options]; null while there is nothing to send, or the field is open and empty. */
    fun picks(options: List<String>): AskPicks? {
        val ids = options.filter { it in picked }
        return if (other) own?.let { AskPicks(ids, it) } else AskPicks(ids).takeIf { ids.isNotEmpty() }
    }
}

/** The options an answered question is marked with. */
internal fun chosenIds(ask: MessagePart.Ask): Set<String> = ask.selectedIds?.toSet() ?: setOfNotNull(chosenOption(ask)?.id)

/** What the person wrote in place of an option, or beside the ones picked. A reply in the chat already shows its own words. */
internal fun ownAnswer(ask: MessagePart.Ask): String? = when {
    !ask.answered || ask.approval || ask.actions.isEmpty() || ask.dismissed || ask.expired -> null
    ask.selectedIds != null -> ask.otherAnswer
    ask.answeredByMessage || chosenOption(ask) != null -> null
    else -> ask.answer?.trim()?.takeIf { it.isNotEmpty() }
}

/** An answer on its way shows on the row or button that sent it, and not in a line of its own. */
internal fun showsSending(ask: MessagePart.Ask, sent: CardSend): Boolean =
    sent.busy && if (ask.multiple) sent.answer.isNotEmpty() else ask.actions.any { it.id == sent.answer }

/**
 * The options of a question and, last, "Something else" for the person's own words. One tap answers a question
 * with one answer; one that takes several has boxes to tick, and Send. [live] while it waits for this person.
 */
@Composable
internal fun AskOptions(ask: MessagePart.Ask, live: Boolean, enabled: Boolean, sent: CardSend?, form: AskFormState, onAnswer: (String) -> Unit, onPicks: (AskPicks) -> Unit) {
    val own = ownAnswer(ask)
    val last = optionLetter(ask.actions.size)
    if (!ask.multiple) {
        CardOptions(
            ask.actions.mapIndexed { index, action -> ChoiceOption(action.id, optionLetter(index), action.label) },
            chosen = if (ask.answered) chosenIds(ask).firstOrNull() else null,
            answered = ask.answered, enabled = enabled, sent = sent?.takeIf { it.busy }?.answer, onAnswer = onAnswer,
        ) {
            if (own != null) OptionRow(own, last, on = true, press = Modifier.clickable(enabled = false, role = Role.Button) {}.semantics { selected = true })
            else if (live) OtherAnswer(last, form, enabled, onAnswer)
        }
        return
    }
    val chosen = if (ask.answered) chosenIds(ask) else if (live) form.picked else emptySet()
    val send = { if (enabled) form.picks(ask.actions.map { it.id })?.let(onPicks) }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        for (action in ask.actions) {
            val on = action.id in chosen
            OptionRow(action.label, null, on, faded = ask.answered && !on, press = Modifier.toggleable(on, enabled = enabled, role = Role.Checkbox) { form.picked = if (it) form.picked + action.id else form.picked - action.id })
        }
        if (own != null) {
            OptionRow(own, null, on = true, press = Modifier.toggleable(true, enabled = false, role = Role.Checkbox) {})
        } else if (live) {
            val focus = remember { FocusRequester() }
            OptionRow(
                stringResource(Res.string.card_something_else), null, form.other, quiet = !form.other,
                press = Modifier.focusRequester(focus).toggleable(form.other, enabled = enabled, role = Role.Checkbox) { form.showOther(it) },
            )
            if (form.other) {
                val label = stringResource(Res.string.card_your_answer)
                Nadi2TextField(
                    form.words, label, Modifier.ownWords(form, under = SEND_ROOM) { focus.requestFocus() },
                    enabled = enabled, label = label, keyboardOptions = OWN_WORDS, onKeyboardAction = { send() },
                )
            }
        }
    }
    if (live) {
        val sending = sent != null && showsSending(ask, sent)
        Nadi2Button(
            stringResource(if (sending) Res.string.card_sending else Res.string.draft_send), { send() }, Modifier.fillMaxWidth(),
            enabled = sending || enabled && form.picks(ask.actions.map { it.id }) != null, busy = sending, height = if (Nadi2Theme.isDesktop) null else 44.dp,
        )
    }
}

/** "Something else" on a question with one answer: a row that opens as a field with a send button of its own. */
@Composable
private fun OtherAnswer(letter: String, form: AskFormState, enabled: Boolean, onAnswer: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val label = stringResource(Res.string.card_something_else)
    if (!form.other) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            if (form.movesFocus) runCatching { focus.requestFocus() }
            form.movesFocus = false
        }
        OptionRow(label, letter, on = false, quiet = true, press = Modifier.focusRequester(focus).clickable(enabled = enabled, role = Role.Button) { form.showOther(true) })
        return
    }
    val send = { if (enabled) form.own?.let(onAnswer) }
    var had by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Nadi2Radius.inset)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .hairline(colors.foreground, shape)
            .padding(start = if (desktop) 10.dp else 12.dp, top = if (desktop) 4.dp else 7.dp, end = if (desktop) 4.dp else 7.dp, bottom = if (desktop) 4.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LetterTile(letter)
        PlainTextField(
            form.words, label, askTextStyle(),
            Modifier.weight(1f).ownWords(form, under = 14.dp).onFocusChanged {
                // Left empty, it is a row again. Escape has closed it already, and sends the keyboard to that row.
                if (form.other && had && !it.hasFocus && form.words.text.isBlank()) form.dropOther(keepFocus = false)
                had = it.hasFocus
            },
            enabled = enabled, label = label, keyboardOptions = OWN_WORDS, onKeyboardAction = { send() },
        )
        SendButton(Nadi2Icons.ArrowUp, stringResource(Res.string.draft_send), { send() }, enabled = enabled && form.own != null, iconSize = 18.dp)
    }
}

private val OWN_WORDS = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send)

/** What is kept in view over the field, so that it is not cut off at the top of the chat. */
private val FIELD_MARGIN = 20.dp

/** What stands under the field of a question with several answers: Send, and the card's end. */
private val SEND_ROOM = 76.dp

/**
 * The field for the person's own words: it takes the keyboard as it opens, Escape closes it, and it stays in view over a
 * phone's keyboard with what is [under] it. [onClosed] is where the keyboard goes after Escape.
 */
@Composable
private fun Modifier.ownWords(form: AskFormState, under: Dp, onClosed: () -> Unit = {}): Modifier {
    val focus = remember { FocusRequester() }
    val view = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var height by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val covered = LocalCoveredBelow.current
    val keyboard = WindowInsets.ime.getBottom(density)
    LaunchedEffect(Unit) {
        if (form.movesFocus) runCatching { focus.requestFocus() }
        form.movesFocus = false
    }
    LaunchedEffect(focused, keyboard) {
        if (!focused) return@LaunchedEffect
        // The chat has made room for the keyboard by the next frame.
        withFrameNanos { }
        view.bringIntoView(with(density) { Rect(0f, -FIELD_MARGIN.toPx(), 1f, height + under.toPx() + covered()) })
    }
    return bringIntoViewRequester(view)
        .onSizeChanged { height = it.height }
        .focusRequester(focus)
        .onFocusChanged { focused = it.hasFocus }
        .onPreviewKeyEvent {
            if (it.key != Key.Escape) return@onPreviewKeyEvent false
            if (it.type == KeyEventType.KeyDown) {
                form.dropOther()
                onClosed()
            }
            true
        }
}

/** The lettered options of a question, and what comes [last]; once answered, the chosen one is checked and the others fade. */
@Composable
internal fun CardOptions(options: List<ChoiceOption>, chosen: String?, answered: Boolean, enabled: Boolean, sent: String?, onAnswer: (String) -> Unit, last: @Composable () -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        for (option in options) {
            val on = option.id == chosen
            OptionRow(
                option.label, option.letter, on, faded = answered && !on, sending = !answered && sent == option.id,
                press = Modifier.clickable(enabled = enabled, role = Role.Button) { onAnswer(option.id) }.semantics { if (answered) selected = on },
            )
        }
        last()
    }
}

/** One option: its [letter], or a box to tick where it has none, and its words. [press] is what makes it a button or a checkbox. */
@Composable
private fun OptionRow(label: String, letter: String?, on: Boolean, press: Modifier, faded: Boolean = false, quiet: Boolean = false, sending: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val style = askTextStyle()
    // The letter stays beside an option's first line, however many it takes.
    val line = with(LocalDensity.current) { style.lineHeight.toDp() }
    val tileTop = ((line - TILE) / 2).coerceAtLeast(0.dp)
    val textTop = ((TILE - line) / 2).coerceAtLeast(0.dp)
    val shape = RoundedCornerShape(Nadi2Radius.inset)
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (faded) 0.45f else 1f)
            .clip(shape)
            .hairline(if (on) colors.foreground else colors.cardOutline, shape)
            .then(press)
            .padding(horizontal = if (desktop) 10.dp else 12.dp, vertical = if (desktop) 8.dp else 11.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.padding(top = tileTop)) { if (letter == null) TickBox(on) else LetterTile(letter, on) }
        Text(label, Modifier.weight(1f).alignByBaseline().padding(top = textTop), color = if (quiet) colors.mutedForeground else colors.foreground, style = style)
        if (sending) Text(stringResource(Res.string.card_sending), Modifier.alignByBaseline(), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}

@Composable
private fun LetterTile(letter: String, on: Boolean = false) {
    val colors = Nadi2Theme.colors
    Box(
        Modifier.size(TILE).testTag(OPTION_LETTER_TAG).clip(RoundedCornerShape(Nadi2Radius.mark)).background(if (on) colors.primary else colors.muted),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Nadi2Icon(Nadi2Icons.Check, 14.dp, colors.primaryForeground)
        else Text(letter, color = colors.mutedForeground, style = Nadi2Theme.type.footnote.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
    }
}

/** A box as in a [com.nadi2.client.ui.components.CheckRow], as high as a letter's tile so that both kinds of row are. */
@Composable
private fun TickBox(on: Boolean) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) 4.dp else 6.dp)
    Box(Modifier.height(TILE), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(if (desktop) 16.dp else 22.dp).clip(shape).then(if (on) Modifier.background(colors.primary) else Modifier.hairline(colors.input, shape, 1.5.dp)),
            contentAlignment = Alignment.Center,
        ) { if (on) Nadi2Icon(Nadi2Icons.Check, if (desktop) 11.dp else 15.dp, colors.primaryForeground) }
    }
}

private val TILE = 24.dp

/** An option's letter or check, for tests. */
internal const val OPTION_LETTER_TAG = "option letter"

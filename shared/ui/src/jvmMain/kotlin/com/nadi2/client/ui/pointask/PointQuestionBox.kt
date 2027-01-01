package com.nadi2.client.ui.pointask

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.shownLabel
import com.nadi2.client.ui.BADGE_OUT
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.RemoveBadge
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.SendButton
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.phone.BotFacePicture
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_composer_placeholder
import com.nadi2.client.ui.resources.chat_dictate
import com.nadi2.client.ui.resources.chat_send
import com.nadi2.client.ui.resources.chat_sending
import com.nadi2.client.ui.resources.home_try_again
import com.nadi2.client.ui.resources.pointask_box_taking
import com.nadi2.client.ui.resources.pointask_not_sent
import com.nadi2.client.ui.resources.pointask_refused_chat
import com.nadi2.client.ui.resources.pointask_refused_other
import com.nadi2.client.ui.resources.pointask_refused_picture
import com.nadi2.client.ui.resources.pointask_refused_secret
import com.nadi2.client.ui.speech.DictationBar
import com.nadi2.client.ui.speech.VoiceTyping
import com.nadi2.client.ui.speech.addSaid
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import com.nadi2.client.ui.userText
import java.awt.event.KeyEvent
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.Image as SkiaImage

/** The question as the person writes it. What is typed while still pointing is in [text] already. */
@Stable
class PointWriting {
    val text = TextFieldState()

    /** The box is open, and pointing is over. */
    var open by mutableStateOf(false)
    var sending: PointSending by mutableStateOf(PointSending.Writing)

    /** It was sent while its picture is still being taken, and goes out with that. */
    var waits by mutableStateOf(false)

    /** The words may change. What the server may have already goes again as it was, or not at all. */
    internal val editable: Boolean get() = when (val now = sending) {
        PointSending.Writing -> !waits
        is PointSending.Failed -> !now.mayHaveIt
        else -> false
    }

    /** Writes down what the person says, where the bot's chat can; null where it cannot. */
    var voice by mutableStateOf<VoiceTyping?>(null)

    /** It listens, or writes what it heard. */
    internal val dictates: Boolean get() = voice?.dictation?.active == true

    /** The person is asked something about the microphone. */
    internal val asks: Boolean get() = voice?.asks == true

    /** What is said comes after what is written already. */
    internal fun dictate() {
        voice?.dictation?.start(text::addSaid)
    }

    /** Runs [send], and first writes what is being said, which belongs to the question. Where that fails nothing is sent. */
    internal fun sendSaid(send: () -> Unit) {
        voice?.dictation?.takeIf { it.active }?.finish(send) ?: send()
    }

    /** Throws away what is being said, also when it is on its way already. */
    internal fun hush() {
        voice?.dictation?.cancel()
    }

    /** What it is about, which says where the box is. It stays there when the picture of that is removed. */
    var about by mutableStateOf<ScreenBox?>(null)

    /** The server has nothing of it, so what goes with the words may change. */
    internal val canTakeBack: Boolean get() = editable || (sending as? PointSending.Failed)?.ofPicture == true

    /** When a key was last pressed in the box. */
    internal var lastKey: TimeMark? = null

    /** In the middle of a word, as far as that can be told. An input method that writes always is. */
    internal val typing: Boolean get() = text.composition != null || lastKey?.let { it.elapsedNow() < PAUSE } == true

    /** Hears of every key that is pressed while the box has the keyboard. */
    internal fun hear(event: KeyEvent) {
        if (event.id == KeyEvent.KEY_PRESSED) lastKey = TimeSource.Monotonic.markNow()
    }

    /** For the next question. */
    internal fun clear() {
        text.clearText()
        sending = PointSending.Writing
    }

    private companion object {
        /** Longer than between two letters. */
        val PAUSE = 1.seconds
    }
}

/** What the box needs besides the words. */
class PointBox(
    val writing: PointWriting,
    val faceOf: suspend (botId: String) -> BotFace?,
    /** The first letter, or the first of an input method, is there. */
    val onType: () -> Unit,
    /** Takes a thing out, with its picture. */
    val onRemove: (PointPick) -> Unit = {},
    val onSend: () -> Unit,
)

/**
 * The question box. Its field is there from the start of pointing, unseen and with the keyboard, so that the first
 * letters and an input method have a place to write. It becomes the box without losing either. A picture that is still
 * being taken, of [taking], has its place already, and [without] says why there is none.
 */
@Composable
internal fun QuestionBox(box: PointBox, bot: PointBot, picks: List<PointPick>, taking: PointPick?, without: PointRefusal?, need: PictureNeed?, place: Modifier) {
    val writing = box.writing
    val colors = Nadi2Theme.colors
    val focus = remember { FocusRequester() }
    val onType by rememberUpdatedState(box.onType)
    LaunchedEffect(writing.dictates) { focus.requestFocus() }
    LaunchedEffect(writing) {
        snapshotFlow { writing.text.text.isNotEmpty() }.first { it }
        onType()
    }
    val shape = RoundedCornerShape(24.dp)
    Column(if (writing.open) place.width(380.dp).menuShadow(shape).background(colors.popover, shape).border(Nadi2Layout.hairline, colors.glassStroke, shape) else Modifier.size(1.dp).alpha(0f)) {
        if (writing.open) {
            Pictures(picks.filter { it.source.picture != null }, taking, onRemove = box.onRemove.takeIf { writing.canTakeBack })
            without?.let { WithoutPicture(it, need) }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
            if (writing.open) Face(bot, box.faceOf)
            // The keyboard stays with the words.
            Asking(writing, box.onSend, buttons = writing.open, Modifier.focusProperties { canFocus = false }) {
                QuestionField(writing, stringResource(Res.string.chat_composer_placeholder, bot.name), Modifier.fillMaxWidth().padding(vertical = 5.dp).focusRequester(focus))
            }
        }
        BelowWords(writing)
    }
}

/** All of each picture that goes with the question. Several are smaller, side by side. [onRemove] is null while they cannot change. */
@Composable
private fun Pictures(picks: List<PointPick>, taking: PointPick?, onRemove: ((PointPick) -> Unit)?) {
    val count = picks.size + if (taking == null) 0 else 1
    if (count == 0) return
    val most = if (count == 1) DpSize(238.dp, 180.dp) else DpSize(100.dp, 76.dp)
    FlowRow(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 4.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(14.dp)) {
        for (pick in picks) key(pick) { PickedPicture(pick, most, onRemove) }
        taking?.let { ComingPicture(it, most) }
    }
}

/** As large as the picture of [box] is shown. */
private fun Modifier.pictureSize(box: ScreenBox, most: DpSize): Modifier {
    val scale = minOf(1f, most.width.value / box.width, most.height.value / box.height)
    return size(maxOf(LEAST_PICTURE, box.width.dp * scale), maxOf(LEAST_PICTURE, box.height.dp * scale))
}

@Composable
private fun ComingPicture(taking: PointPick, most: DpSize) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(10.dp)
    val coming = stringResource(Res.string.pointask_box_taking)
    Box(Modifier.pictureSize(taking.box, most).clip(shape).background(colors.secondary).border(Nadi2Layout.hairline, colors.border, shape).semantics { contentDescription = coming; liveRegion = LiveRegionMode.Polite }, Alignment.Center) {
        BusyIcon(18.dp, colors.mutedForeground)
    }
}

@Composable
private fun PickedPicture(pick: PointPick, most: DpSize, onRemove: ((PointPick) -> Unit)?) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(10.dp)
    val label = pick.source.shownLabel
    val png = pick.source.picture?.png
    val picture = remember(png) { png?.let { runCatching { SkiaImage.makeFromEncoded(it).toComposeImageBitmap() }.getOrNull() } }
    Box {
        Box(Modifier.pictureSize(pick.box, most).clip(shape).background(colors.secondary).border(Nadi2Layout.hairline, colors.border, shape), Alignment.Center) {
            picture?.let { Image(it, label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
        // The keyboard stays with the words.
        if (onRemove != null) RemoveBadge(label, { onRemove(pick) }, Modifier.align(Alignment.TopEnd).offset(BADGE_OUT, -BADGE_OUT).focusProperties { canFocus = false })
    }
}

private val LEAST_PICTURE = 36.dp

/**
 * The [field] with the microphone and Send beside it, as in the chat's message box. While it listens the field is there
 * unseen, with the keyboard and what is written, and what the message box shows then is in its place. [microphone] is
 * for the buttons about that.
 */
@Composable
internal fun RowScope.Asking(writing: PointWriting, onSend: () -> Unit, buttons: Boolean = true, microphone: Modifier = Modifier, field: @Composable () -> Unit) = Row(Modifier.weight(1f), Arrangement.spacedBy(BUTTON_GAP), Alignment.Bottom) {
    val listens = writing.voice?.dictation?.takeIf { it.active }
    Box(Modifier.weight(1f)) {
        Box(if (listens == null) Modifier.fillMaxWidth() else Modifier.size(1.dp).alpha(0f)) { field() }
        if (listens != null) Row(microphone.fillMaxWidth(), Arrangement.spacedBy(BUTTON_GAP), Alignment.CenterVertically) { DictationBar(listens) }
    }
    if (buttons) {
        if (listens == null && writing.voice != null && writing.editable) {
            Nadi2IconButton(Nadi2Icons.Mic, stringResource(Res.string.chat_dictate), writing::dictate, microphone, iconSize = 17.dp, size = Nadi2Layout.controlHeight, tint = Nadi2Theme.colors.mutedForeground)
        }
        Send(writing, onSend)
    }
}

/** Under the words: why they were not sent, and what there is to say about the microphone. What it asks is over the window. */
@Composable
internal fun BelowWords(writing: PointWriting) {
    (writing.sending as? PointSending.Failed)?.let { NotSent(it) }
    val voice = writing.voice ?: return
    var notice by remember(voice) { mutableStateOf<String?>(null) }
    if (writing.open) voice.Questions { notice = it }
    LaunchedEffect(notice, writing.dictates) {
        if (writing.dictates) notice = null
        if (notice != null) delay(NOTICE_MILLIS)
        notice = null
    }
    notice?.let { Trouble(it) }
}

private val BUTTON_GAP = 6.dp

/** As long as in the chat. */
private const val NOTICE_MILLIS = 3_500L

/** Where the words of a question are written. They cannot change while it is on its way. */
@Composable
internal fun QuestionField(writing: PointWriting, placeholder: String, modifier: Modifier, maxLines: Int = 8) {
    val input = remember(writing) { InputTransformation { if (!writing.editable || writing.dictates) revertAllChanges() }.maxLength(MOST_TEXT) }
    PlainTextField(writing.text, placeholder, Nadi2Theme.type.body, modifier, singleLine = false, inputTransformation = input, maxLines = maxLines)
}

@Composable
internal fun Face(bot: PointBot, faceOf: suspend (String) -> BotFace?, size: Dp = 32.dp) {
    var face by remember(bot) { mutableStateOf(BotFace(bot.id, bot.color)) }
    LaunchedEffect(bot) { faceOf(bot.id)?.let { face = it } }
    BotFacePicture(face, size)
}

@Composable
internal fun Send(writing: PointWriting, onSend: () -> Unit) {
    val hasWords by remember(writing) { derivedStateOf { writing.text.text.isNotBlank() || writing.dictates } }
    if (!writing.waits && (writing.sending == PointSending.Writing || writing.sending is PointSending.Failed)) {
        SendButton(Nadi2Icons.ArrowUp, stringResource(if (writing.sending is PointSending.Failed) Res.string.home_try_again else Res.string.chat_send), onSend, enabled = hasWords, iconSize = 17.dp)
    } else {
        val sending = stringResource(Res.string.chat_sending)
        Box(Modifier.size(Nadi2Layout.controlHeight).semantics { contentDescription = sending; liveRegion = LiveRegionMode.Polite }, Alignment.Center) { BusyIcon(18.dp, Nadi2Theme.colors.mutedForeground) }
    }
}

@Composable
internal fun NotSent(failed: PointSending.Failed) = Trouble(stringResource(Res.string.pointask_not_sent, failed.pointText()))

@Composable
private fun Trouble(text: String) = Row(
    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 14.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
) {
    Nadi2Icon(Nadi2Icons.CircleAlert, 15.dp, Nadi2Theme.colors.destructive, Modifier.padding(top = 1.dp))
    Text(text, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
}

@Composable
private fun PointSending.Failed.pointText(): String {
    val refused = error as? Nadi2Error.Http
    return when {
        refused?.message == NOT_OWN_CHAT -> stringResource(Res.string.pointask_refused_chat)
        refused?.message == NO_PICTURE || ofPicture && refused?.status in PICTURE_REFUSED -> stringResource(Res.string.pointask_refused_picture)
        refused?.status != 400 -> error.userText()
        refused.code == LOOKS_SECRET -> stringResource(Res.string.pointask_refused_secret)
        else -> stringResource(Res.string.pointask_refused_other)
    }
}

/** The server's code for a thing that looks like it holds a password or a key. */
private const val LOOKS_SECRET = "POINT_SOURCE_REFUSED"

/** Its words for a chat others read too, which have no code of their own. */
private const val NOT_OWN_CHAT = "Things picked on screen can only be sent to your own chat with a bot."

/** Its words for a picture it does not have any more. */
private const val NO_PICTURE = "The picked image is missing."

/** Not a picture it takes, or a larger one. */
private val PICTURE_REFUSED = setOf(400, 413, 415)

/** As much as the server takes. */
private const val MOST_TEXT = 100_000

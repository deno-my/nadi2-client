package com.nadi2.client.ui.pointask

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.live.LiveAsk
import com.nadi2.client.data.live.LiveDoing
import com.nadi2.client.data.live.LiveNote
import com.nadi2.client.data.live.LiveNow
import com.nadi2.client.data.live.LiveQuestion
import com.nadi2.client.data.live.LiveStep
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_allow_once
import com.nadi2.client.ui.resources.card_deny
import com.nadi2.client.ui.resources.chat_stop
import com.nadi2.client.ui.resources.live_assist
import com.nadi2.client.ui.resources.live_buys
import com.nadi2.client.ui.resources.live_cannot_leave
import com.nadi2.client.ui.resources.live_cannot_switch
import com.nadi2.client.ui.resources.live_card_details
import com.nadi2.client.ui.resources.live_changed
import com.nadi2.client.ui.resources.live_clicked
import com.nadi2.client.ui.resources.live_clicked_unnamed
import com.nadi2.client.ui.resources.live_ends_soon
import com.nadi2.client.ui.resources.live_filled
import com.nadi2.client.ui.resources.live_go_on
import com.nadi2.client.ui.resources.live_item
import com.nadi2.client.ui.resources.live_just_now
import com.nadi2.client.ui.resources.live_keyboard
import com.nadi2.client.ui.resources.live_listening
import com.nadi2.client.ui.resources.live_may_buy
import com.nadi2.client.ui.resources.live_microphone
import com.nadi2.client.ui.resources.live_moved
import com.nadi2.client.ui.resources.live_needs_you
import com.nadi2.client.ui.resources.live_not_found
import com.nadi2.client.ui.resources.live_password
import com.nadi2.client.ui.resources.live_paused
import com.nadi2.client.ui.resources.live_place
import com.nadi2.client.ui.resources.live_place_closed
import com.nadi2.client.ui.resources.live_pressed
import com.nadi2.client.ui.resources.live_read
import com.nadi2.client.ui.resources.live_read_card
import com.nadi2.client.ui.resources.live_scrolled
import com.nadi2.client.ui.resources.live_seller
import com.nadi2.client.ui.resources.live_step
import com.nadi2.client.ui.resources.live_step_click
import com.nadi2.client.ui.resources.live_step_click_unnamed
import com.nadi2.client.ui.resources.live_step_fill
import com.nadi2.client.ui.resources.live_step_press
import com.nadi2.client.ui.resources.live_step_type
import com.nadi2.client.ui.resources.live_still_there
import com.nadi2.client.ui.resources.live_switched
import com.nadi2.client.ui.resources.live_switching
import com.nadi2.client.ui.resources.live_total
import com.nadi2.client.ui.resources.live_typed
import com.nadi2.client.ui.resources.live_typed_yourself
import com.nadi2.client.ui.resources.live_working
import com.nadi2.client.ui.resources.mac_apps_continue
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import org.jetbrains.compose.resources.stringResource

/** Where the bot's own pointer is. All of it is in points of the screen. */
class LiveHand {
    /** Null while it is hidden. */
    var place: ScreenPlace? by mutableStateOf(null)

    /** The field it types in. */
    var field: ScreenBox? by mutableStateOf(null)

    /** Where a click was made, for as long as its ring shows. */
    var ring: ScreenPlace? by mutableStateOf(null)

    /** From 0 to 1. */
    var ringGrowth by mutableFloatStateOf(0f)
}

/** One session as its bar and question show it, and what the person can press there. Nothing in it changes what was allowed at the start. */
class LiveBarView(
    val bot: PointBot,
    val faceOf: suspend (botId: String) -> BotFace?,
    now: LiveNow,
    private val isPerson: () -> Boolean,
    private val onStop: () -> Unit,
    private val onResume: () -> Unit,
    private val onAllow: (LiveQuestion) -> Unit,
    private val onDeny: () -> Unit,
    /** Null until there is a line to talk over. */
    val onType: (() -> Unit)? = null,
    val onMicrophone: (() -> Unit)? = null,
) {
    var now by mutableStateOf(now)

    /** What is told under the bar now. */
    var note: LiveNote? by mutableStateOf(null)

    /** The question has been there long enough to be read. */
    var settled by mutableStateOf(false)

    /** With the room for Continue, also a while after it went, so that Stop does not move away from the mouse. */
    var wide by mutableStateOf(false)
    val hand = LiveHand()

    val canResume: Boolean get() = now.doing == LiveDoing.Paused || now.doing == LiveDoing.NeedsYou && now.question == null

    /** Anything may stop it or say no, as nothing comes of that. */
    fun stop() = onStop()

    fun deny() = onDeny()

    fun resume() {
        if (canResume && isPerson()) onResume()
    }

    fun allow() {
        now.question?.takeIf { settled && isPerson() }?.let(onAllow)
    }
}

/** The bar, and under it the question or what just happened. It needs [room] at most. */
@Composable
fun LiveBar(view: LiveBarView, room: DpOffset, iconOf: suspend (processId: Long) -> ImageBitmap?) {
    // Wider with larger text.
    fun width(of: Dp, scale: Float) = (of * scale.coerceAtLeast(1f)).coerceAtMost(room.x)
    val scale = LocalDensity.current.fontScale
    Column(Modifier.heightIn(max = room.y), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Bar(view, Modifier.width(width(if (view.wide || view.canResume) WIDE else NARROW, scale)), iconOf)
        val question = view.now.question
        val note = view.note
        if (question != null) Question(view, question, Modifier.width(width(NARROW, scale))) else if (note != null || view.now.endsSoon) Told(view.bot, note, view.now.endsSoon, Modifier.widthIn(max = width(NARROW, scale)))
    }
}

@Composable
private fun Bar(view: LiveBarView, modifier: Modifier, iconOf: suspend (Long) -> ImageBitmap?) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier.menuShadow(shape).background(colors.popover, shape).border(1.dp, colors.cardOutline, shape).heightIn(min = 56.dp).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box {
            Face(view.bot, view.faceOf, 32.dp)
            if (view.now.doing == LiveDoing.Working) Box(Modifier.align(Alignment.BottomEnd).size(11.dp).background(colors.popover, CircleShape).padding(2.dp).background(colors.workingDot, CircleShape))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.live_assist), Modifier.weight(1f, fill = false), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Doing(view.now.doing)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val place = view.now.place
                AppIcon(place?.processId, iconOf, 14.dp)
                Text(
                    when {
                        place == null -> stringResource(Res.string.live_place_closed)
                        place.title.isBlank() -> place.app
                        else -> stringResource(Res.string.live_place, place.app, place.title)
                    },
                    color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (view.canResume) BarButton(stringResource(Res.string.mac_apps_continue), colors.primary, colors.primaryForeground, view::resume)
        RoundButton(Nadi2Icons.Keyboard, stringResource(Res.string.live_keyboard), view.onType)
        RoundButton(Nadi2Icons.Mic, stringResource(Res.string.live_microphone), view.onMicrophone)
        BarButton(stringResource(Res.string.chat_stop), colors.destructiveFill, colors.destructiveForeground, view::stop, square = true)
    }
}

@Composable
private fun Doing(doing: LiveDoing) {
    val colors = Nadi2Theme.colors
    val (text, icon) = when (doing) {
        LiveDoing.Working -> Res.string.live_working to null
        LiveDoing.Listening -> Res.string.live_listening to null
        LiveDoing.NeedsYou -> Res.string.live_needs_you to Nadi2Icons.Hand
        LiveDoing.Paused -> Res.string.live_paused to Nadi2Icons.Pause
    }
    val isAsking = doing == LiveDoing.NeedsYou
    val ink = if (isAsking) colors.destructive else colors.mutedForeground
    Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (icon != null) Nadi2Icon(icon, 14.dp, ink)
        Text(stringResource(text), color = ink, style = Nadi2Theme.type.body.copy(fontWeight = if (isAsking) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
    }
}

@Composable
private fun BarButton(text: String, fill: Color, ink: Color, onClick: () -> Unit, square: Boolean = false) = Row(
    Modifier.heightIn(min = 32.dp).clip(CircleShape).background(fill).clickable(role = Role.Button, onClick = onClick).padding(horizontal = if (square) 12.dp else 14.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    if (square) Box(Modifier.size(9.dp).background(ink, RoundedCornerShape(2.dp)))
    Text(text, color = ink, style = Nadi2Theme.type.control.copy(fontWeight = if (square) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
}

@Composable
private fun RoundButton(icon: ImageVector, name: String, onClick: (() -> Unit)?) =
    Nadi2IconButton(icon, name, { onClick?.invoke() }, Modifier.background(Nadi2Theme.colors.secondary, CircleShape), iconSize = 16.dp, size = 32.dp, enabled = onClick != null)

/** How to go on after a pause, which stays for as long as it waits for that. */
internal val LiveNote.saysHowToGoOn: Boolean get() = this is LiveNote.TookOver || this == LiveNote.Password

/** What the bot did or cannot do, or how to go on. That it [endsSoon] comes in place of the first two and after the last. */
@Composable
private fun Told(bot: PointBot, note: LiveNote?, endsSoon: Boolean, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(17.dp)
    val ending = if (endsSoon) stringResource(Res.string.live_ends_soon) else null
    val shown = note?.takeIf { ending == null || it.saysHowToGoOn }
    val (who, what) = when (shown) {
        null -> stringResource(Res.string.live_still_there) to ending.orEmpty()
        is LiveNote.CannotSwitch, LiveNote.Password -> bot.name to words(shown)
        is LiveNote.TookOver -> stringResource(if (shown.byMouse) Res.string.live_moved else Res.string.live_typed_yourself) to words(shown)
        else -> stringResource(Res.string.live_just_now) to words(shown)
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = colors.mutedForeground)) { append(who) }
            append("  ")
            append(what)
            if (ending != null && shown != null) append(" $ending")
        },
        modifier.menuShadow(shape).background(colors.popover, shape).border(1.dp, colors.cardOutline, shape).padding(horizontal = 14.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = colors.foreground, style = Nadi2Theme.type.control,
    )
}

@Composable
private fun words(note: LiveNote): String = when (note) {
    is LiveNote.Clicked -> note.name?.let { stringResource(Res.string.live_clicked, it, note.app) } ?: stringResource(Res.string.live_clicked_unnamed, note.app)
    is LiveNote.Changed -> stringResource(Res.string.live_changed, note.name, note.from, note.to)
    is LiveNote.Filled -> note.name?.let { stringResource(Res.string.live_filled, it, note.app) } ?: stringResource(Res.string.live_typed, note.app)
    is LiveNote.Pressed -> stringResource(Res.string.live_pressed, note.key, note.app)
    is LiveNote.Scrolled -> stringResource(Res.string.live_scrolled, note.app)
    is LiveNote.Switched -> stringResource(Res.string.live_switched, note.app)
    is LiveNote.CannotSwitch -> stringResource(Res.string.live_switching).let { box -> note.app?.let { stringResource(Res.string.live_cannot_switch, it, box) } ?: stringResource(Res.string.live_cannot_leave, box) }
    LiveNote.Password -> stringResource(Res.string.live_password)
    is LiveNote.TookOver -> stringResource(Res.string.live_go_on)
}

/** Asks before anything is bought. The buttons stay in sight, however little room there is. */
@Composable
private fun Question(view: LiveBarView, question: LiveQuestion, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(14.dp)
    val scroll = rememberScrollState()
    Column(modifier.menuShadow(shape).background(colors.dialog, shape).border(1.dp, colors.cardOutline, shape).padding(16.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val isUnsure = question.ask == LiveAsk.MayBuy
                Box(Modifier.size(30.dp).background(colors.secondary, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                    Nadi2Icon(if (isUnsure) Nadi2Icons.TriangleAlert else Nadi2Icons.CreditCard, 17.dp, if (isUnsure) colors.warning else colors.mutedForeground)
                }
                val title = when (question.ask) {
                    LiveAsk.Buys -> Res.string.live_buys
                    LiveAsk.MayBuy -> Res.string.live_may_buy
                    LiveAsk.CardDetails -> Res.string.live_card_details
                }
                Text(stringResource(title), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold))
            }
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().border(1.dp, colors.cardOutline, RoundedCornerShape(10.dp))) {
                FactRow(stringResource(Res.string.live_item), question.item)
                HorizontalDivider(thickness = 1.dp, color = colors.cardOutline)
                FactRow(stringResource(Res.string.live_total), question.total, isLarge = true)
                HorizontalDivider(thickness = 1.dp, color = colors.cardOutline)
                FactRow(stringResource(Res.string.live_seller), question.seller)
                HorizontalDivider(thickness = 1.dp, color = colors.cardOutline)
                FactRow(stringResource(Res.string.live_step), words(question))
            }
            Text(stringResource(if (question.ask == LiveAsk.CardDetails) Res.string.live_read_card else Res.string.live_read), Modifier.padding(top = 10.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
        // There is more to read above it.
        if (scroll.canScrollForward) HorizontalDivider(thickness = 1.dp, color = colors.cardOutline)
        Row(Modifier.padding(top = 16.dp).align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Nadi2Button(stringResource(Res.string.card_deny), view::deny, variant = ButtonVariant.SECONDARY, wrap = true)
            Nadi2Button(stringResource(Res.string.card_allow_once), view::allow, enabled = view.settled, wrap = true)
        }
    }
}

@Composable
private fun FactRow(name: String, value: String?, isLarge: Boolean = false) = Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val colors = Nadi2Theme.colors
    Text(name, Modifier.width(92.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)), color = colors.mutedForeground, style = Nadi2Theme.type.control)
    if (value == null) {
        Text(stringResource(Res.string.live_not_found), color = colors.mutedForeground, style = Nadi2Theme.type.control)
    } else {
        Text(value, color = colors.foreground, style = if (isLarge) Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold) else Nadi2Theme.type.control)
    }
}

@Composable
private fun words(question: LiveQuestion): String = when (val step = question.step) {
    is LiveStep.Click -> step.name?.let { stringResource(Res.string.live_step_click, it, question.app) } ?: stringResource(Res.string.live_step_click_unnamed, question.app)
    is LiveStep.Fill -> step.name?.let { stringResource(Res.string.live_step_fill, it, question.app) } ?: stringResource(Res.string.live_step_type, question.app)
    is LiveStep.Press -> stringResource(Res.string.live_step_press, step.key, question.app)
}

/** The bot's pointer on [screen], with what it uses outlined, and the ring of a click. It is only a drawing. */
@Composable
fun LiveHandLayer(view: LiveBarView, screen: ScreenBox) {
    val hand = view.hand
    val color = botLook(view.bot.color, view.bot.id, view.bot.logo).color
    fun ScreenPlace.here() = takeIf { it in screen }?.let { DpOffset((it.x - screen.x).dp, (it.y - screen.y).dp) }
    Box(Modifier.fillMaxSize()) {
        val asked = view.now.question?.box
        if (asked != null) {
            Outline(ScreenBox(asked.x - ASKED_GAP, asked.y - ASKED_GAP, asked.width + 2 * ASKED_GAP, asked.height + 2 * ASKED_GAP), screen, color, corner = 10.dp)
        } else {
            hand.field?.let { Outline(it, screen, color) }
        }
        Canvas(Modifier.fillMaxSize()) {
            val at = hand.ring?.here() ?: return@Canvas
            val growth = hand.ringGrowth
            val radius = (6 + 14 * growth).dp.toPx()
            val middle = Offset(at.x.toPx(), at.y.toPx())
            val fading = 1f - growth * growth
            // White around it, to be seen on any colour.
            drawCircle(Color.White.copy(alpha = 0.9f * fading), radius, middle, style = Stroke(5.dp.toPx()))
            drawCircle(color.copy(alpha = fading), radius, middle, style = Stroke(2.5.dp.toPx()))
        }
        if (hand.place != null) BotPointer(view.bot.name, color) { hand.place?.here() }
    }
}

private const val ASKED_GAP = 5
private val NARROW = 530.dp
private val WIDE = 610.dp

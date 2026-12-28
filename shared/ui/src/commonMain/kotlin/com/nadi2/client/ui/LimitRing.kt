package com.nadi2.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.billing.PlanWindow
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.GLASS_PRESSED_ALPHA
import com.nadi2.client.ui.components.HoverCard
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.glass
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.limit_left
import com.nadi2.client.ui.resources.limit_left_resets
import com.nadi2.client.ui.resources.limit_open_usage
import com.nadi2.client.ui.resources.usage_plans
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource

/** A ring is amber when less than this percentage is left. */
internal const val AMBER_BELOW = 30

/** A ring is red when less than this percentage is left. */
internal const val RED_BELOW = 10

/** The colour of a ring and its bar, by the number that is written beside it and never by the provider. */
internal fun PlanWindow.ink(colors: Nadi2Colors): Color = when {
    leftPercent < RED_BELOW -> colors.ringRed
    leftPercent < AMBER_BELOW -> colors.ringAmber
    else -> colors.ringGreen
}

/** How much of the allowance is left, from 0 to 100: with the rounded number that says how much is used, it makes 100. */
internal val PlanWindow.leftPercent: Int get() = (100 - usedPercent.roundToInt()).coerceIn(0, 100)

private val RingSize = 32.dp
private val RingStroke = 2.5.dp
private val RingGap = 1.5.dp
private val RingLogo = 13.dp

/** What stays open between the round ends of a ring that is not full, in degrees. */
private const val OPEN_GAP = 8f

/**
 * A linked subscription's logo with a ring for each of its two shortest allowances, the longer one
 * outside; one alone is outside too. A ring shows what is left: it is full while nothing is used,
 * and gets shorter towards 12 o'clock, where it starts. One with nothing left is only its faint
 * track, and a red badge then says so.
 */
@Composable
fun LimitRing(plan: PlanLimits, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val rings = plan.inOrder().take(2).reversed()
    Box(modifier.size(RingSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(RingSize)) {
            rings.forEachIndexed { index, window ->
                ring(window.leftPercent, window.ink(colors), colors.ringTrack, (RingStroke + RingGap).toPx() * index)
            }
        }
        // The server sends no provider id here, only the subscription's name.
        AccountMark(plan.name, plan.name, RingLogo)
        if (rings.any { it.leftPercent == 0 }) UsedUpBadge(Modifier.align(Alignment.BottomEnd))
    }
}

/** An exclamation mark on red. */
@Composable
private fun UsedUpBadge(modifier: Modifier) {
    val colors = Nadi2Theme.colors
    Canvas(modifier.size(12.dp)) {
        drawCircle(colors.ringRed)
        val across = 1.6.dp.toPx()
        drawLine(Color.White, Offset(center.x, 3.2.dp.toPx()), Offset(center.x, 6.4.dp.toPx()), across, StrokeCap.Round)
        drawCircle(Color.White, across / 2, Offset(center.x, 9.dp.toPx()))
    }
}

private fun DrawScope.ring(left: Int, ink: Color, track: Color, inset: Float) {
    val stroke = Stroke(RingStroke.toPx(), cap = StrokeCap.Round)
    val start = inset + stroke.width / 2
    val across = size.width - 2 * start
    fun arc(color: Color, sweep: Float) = drawArc(color, -90f, sweep, useCenter = false, topLeft = Offset(start, start), size = Size(across, across), style = stroke)
    arc(track, 360f)
    if (left == 0) return
    // The round ends reach past the arc, and would close a ring that is not full.
    val ends = (stroke.width / (across / 2) * 180 / PI).toFloat()
    arc(ink, if (left == 100) 360f else (3.6f * left).coerceAtMost(360f - ends - OPEN_GAP))
}

/** The connection's own name, such as the email it signed in with, unless it only repeats the subscription's. */
private val PlanLimits.accountName: String? get() = label.takeIf { it.isNotBlank() && it != name }

/** The rings in words: "Claude, aina@example.com, Session, 58% left, resets 14:00". */
@Composable
private fun PlanLimits.spoken(): String = (listOfNotNull(name, accountName) + inOrder().flatMap { listOf(it.title(), it.leftText()) }).joinToString()

/** A subscription's rings in the icon bar. Resting on it opens [LimitCard], and a press the Usage page. */
@Composable
internal fun LimitRingButton(plan: PlanLimits, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val label = plan.spoken()
    HoverCard({ LimitCard(plan) }) {
        Box(
            Modifier
                .size(RailButtonSize)
                .clip(RoundedCornerShape(Nadi2Radius.inset))
                .background(if (hovered) colors.accent else Color.Transparent)
                .hoverable(interaction)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { LimitRing(plan) }
    }
}

/** What the rings stand for, beside the pointer. */
@Composable
internal fun LimitCard(plan: PlanLimits) = Box(Modifier.width(272.dp).menuSurface().padding(8.dp)) { LimitDetails(plan) }

/** The subscription, its account, and how much is left of every allowance. */
@Composable
private fun LimitDetails(plan: PlanLimits) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(horizontalArrangement = Arrangement.spacedBy(if (desktop) 8.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
        AccountMark(plan.name, plan.name, if (desktop) 18.dp else 24.dp)
        Column {
            Text(plan.name, color = colors.foreground, style = (if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.body).copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            plan.accountName?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = if (desktop) 1 else 2, overflow = TextOverflow.Ellipsis) }
        }
    }
    for (window in plan.inOrder()) Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) { LeftRow(window) }
}

/** "58% left, resets 14:00": the time today, the day within a week, or the date. */
@Composable
internal fun PlanWindow.leftText(): String {
    val at = resetsAt ?: return stringResource(Res.string.limit_left, leftPercent)
    return stringResource(Res.string.limit_left_resets, leftPercent, resetText(at, Clock.System.now(), chatTimeLabels()))
}

/** The colour of the words that say how much is left, [usual] unless that is nothing. */
@Composable
internal fun PlanWindow.leftInk(usual: Color = Nadi2Theme.colors.mutedForeground): Color = if (leftPercent == 0) Nadi2Theme.colors.destructive else usual

/** How much is left of an allowance, as long and in the same colour as its ring. */
@Composable
internal fun LeftBar(window: PlanWindow, height: Dp) = ShareBar(window.leftPercent / 100f, height, Nadi2Theme.colors.ringTrack, window.ink(Nadi2Theme.colors))

/** From here on the numbers leave no room for the name beside them on a small phone. */
private const val LARGE_TEXT = 1.3f

/** An allowance's name, how much is left and when it starts again, over a bar that is as full as its ring. */
@Composable
private fun LeftRow(window: PlanWindow) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val name: @Composable (Modifier) -> Unit = { Text(window.title(), it, color = colors.foreground, style = if (desktop) Nadi2Theme.type.secondary else Nadi2Theme.type.body) }
    val value: @Composable () -> Unit = { Text(window.leftText(), color = window.leftInk(), style = if (desktop) Nadi2Theme.type.secondary else Nadi2Theme.type.caption) }
    if (LocalDensity.current.fontScale > LARGE_TEXT) Column {
        name(Modifier)
        value()
    } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        name(Modifier.weight(1f))
        value()
    }
    LeftBar(window, if (desktop) 4.dp else 6.dp)
}

/** The one closest to an end, or the first of those that are as close. */
internal fun List<PlanLimits>.closestToLimit(): PlanLimits? = maxByOrNull { plan -> plan.windows.maxOfOrNull { it.usedPercent } ?: -1.0 }

/** Up to this many subscriptions have their rings side by side on a phone. */
private const val PHONE_RINGS = 2

/** The count beside the ring grows with the person's text only as far as the button has room. */
private const val COUNT_SCALE = 1.5f

/**
 * The rings in the phone's top bar, as one button: every subscription's, or from three on that of
 * the one closest to its limit and how many more there are. It opens a sheet with all of them.
 * Nothing where no subscription has numbers.
 */
@Composable
internal fun PhoneLimitRings(limits: List<PlanLimits>, onRead: () -> Unit, onUsage: () -> Unit) {
    val plans = limits.filter { it.windows.isNotEmpty() }
    val closest = plans.closestToLimit() ?: return
    var open by remember { mutableStateOf(false) }
    val shown = if (plans.size > PHONE_RINGS) listOf(closest) else plans
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val label = plans.map { it.spoken() }.joinToString("; ")
    Row(
        Modifier
            .height(Nadi2Layout.touchTarget)
            .glass(CircleShape)
            .clickable(interaction, indication = null, role = Role.Button) {
                onRead()
                open = true
            }
            .semantics { contentDescription = label }
            .alpha(if (pressed) GLASS_PRESSED_ALPHA else 1f)
            .padding(horizontal = (Nadi2Layout.touchTarget - RingSize) / 2),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (plan in shown) LimitRing(plan)
        if (plans.size > shown.size) {
            val size = with(LocalDensity.current) { (13.dp * fontScale.coerceAtMost(COUNT_SCALE)).toSp() }
            Text("+${plans.size - shown.size}", Modifier.padding(end = 4.dp).clearAndSetSemantics {}, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.caption.copy(fontSize = size, lineHeight = size, fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false)
        }
    }
    if (open) LimitSheet(plans, onDismiss = { open = false }) {
        open = false
        onUsage()
    }
}

/** Every linked subscription's allowances on a phone, and the way to the Usage page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LimitSheet(plans: List<PlanLimits>, onDismiss: () -> Unit, onUsage: () -> Unit) = Nadi2BottomSheet(onDismiss) {
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        Text(stringResource(Res.string.usage_plans), Modifier.semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline)
        for (plan in plans) LimitDetails(plan)
        Nadi2Button(stringResource(Res.string.limit_open_usage), onUsage, Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY)
    }
}

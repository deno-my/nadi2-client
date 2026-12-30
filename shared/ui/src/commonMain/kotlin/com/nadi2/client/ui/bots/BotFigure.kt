package com.nadi2.client.ui.bots

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.ui.components.GAZE_MIN_SIZE
import com.nadi2.client.ui.components.LOGO_BOX
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.components.LocalHoverPointer
import com.nadi2.client.ui.components.logoEyeInk
import com.nadi2.client.ui.components.logoEyes
import com.nadi2.client.ui.components.logoNeedsOutline
import com.nadi2.client.ui.components.logoTile
import com.nadi2.client.ui.components.untilAvatarFrame
import com.nadi2.client.ui.components.whileSeen
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** A bot's place on screen, and whether any of it can be seen there. */
private class Seat {
    var at: LayoutCoordinates? = null
    var inView by mutableStateOf(true)
}

/**
 * The drawn bot [id] in [state]. It moves while the state does and it can be seen: not in a hidden
 * window, not scrolled away, and not with Reduce Motion on, which shows each state's still pose. At
 * rest it holds still and asks for no frames, but on a computer it turns toward the pointer over its row.
 * Without [news] it was in [state] before the app looked, and does not hop or cheer as it comes to it.
 */
@Composable
internal fun BotFigure(drawing: BotDrawing, id: String, size: Dp, state: BotState, modifier: Modifier = Modifier, news: Boolean = true) {
    val seat = remember { Seat() }
    val bot = rememberLiveBot(drawing, id, state, news, seat)
    val turning = rememberTurningBot(drawing, size, state, seat)
    val still = LocalReduceMotion.current
    val small = size.value < SMALL_BOT
    Canvas(modifier.seenAt(seat, state).size(size).graphicsLayer()) {
        if (!still) {
            if (with(bot) { draw(small) }) return@Canvas
            if (turning != null && with(turning) { draw(small) }) return@Canvas
        }
        val picture = StillBots.of(drawing, state, this.size.width, small)
        drawImage(picture.image, Offset(-picture.margin.toFloat(), -picture.margin.toFloat()))
    }
}

/** Moves what this draws, a photo, as the body of the bot [id] would move in [state]. A photo has no face, so with Reduce Motion on it does nothing. */
@Composable
internal fun Modifier.movedAs(id: String, state: BotState, news: Boolean = true): Modifier {
    val seat = remember { Seat() }
    val bot = rememberLiveBot(remember(id) { flat(id) }, id, state, news, seat)
    val still = LocalReduceMotion.current
    return seenAt(seat, state).graphicsLayer().drawWithContent {
        moved(bot.pose().takeIf { !still }) { this@drawWithContent.drawContent() }
    }
}

/** The Nadi2 tile with eyes in [color]. It moves as a photo does, and its eyes look where it turns. */
@Composable
internal fun LogoBot(color: Color, id: String, size: Dp, state: BotState, news: Boolean = true) {
    val seat = remember { Seat() }
    val drawing = remember(id) { flat(id) }
    val bot = rememberLiveBot(drawing, id, state, news, seat)
    val turning = rememberTurningBot(drawing, size, state, seat)
    val still = LocalReduceMotion.current
    val outline = Nadi2Theme.colors.border.takeIf { logoNeedsOutline(color) }
    Canvas(Modifier.seenAt(seat, state).size(size).graphicsLayer()) {
        val pose = if (still) null else bot.pose() ?: turning?.pose()
        val unit = this.size.width / LOGO_BOX
        moved(pose) {
            withTransform({ scale(unit, unit, Offset.Zero) }) {
                drawPath(logoTile, color)
                if (outline != null) clipPath(logoTile) { drawPath(logoTile, outline, style = Stroke(2.dp.toPx() / unit)) }
                withTransform({
                    if (pose != null) {
                        translate(sin(pose[Channel.YAW]).toFloat() * EYES_GO, -sin(pose[Channel.PITCH]).toFloat() * EYES_GO)
                        scale(1f, pose[Channel.OPEN].toFloat().coerceIn(0.1f, 1.2f), Offset(LOGO_BOX / 2, LOGO_BOX / 2))
                    }
                }) { for (eye in logoEyes) drawPath(eye, logoEyeInk(color)) }
            }
        }
    }
}

/** How far the tile's eyes go when it looks all the way to one side. */
private const val EYES_GO = 22f

/** What stands in for a body where there is none to draw. It is round, so it never rolls. */
private fun flat(id: String) = BotDrawing(botTraits(id), BotShape.CIRCLE, Color.Gray)

/** Draws [content] as a body in [pose]: shifted, leant, and stretched from the point it stands on. */
private inline fun DrawScope.moved(pose: BotPose?, content: DrawScope.() -> Unit) {
    if (pose == null) return content()
    val unit = size.width / BOT_CANVAS
    withTransform({
        translate(pose[Channel.X].toFloat() * unit, (pose[Channel.Y] + pose[Channel.FLOAT]).toFloat() * unit)
        rotate(pose[Channel.TILT].toFloat(), center)
        scale(BotFrame.widthOf(pose).toFloat(), BotFrame.heightOf(pose).toFloat(), Offset(center.x, size.height))
    }) { content() }
}

private fun Modifier.seenAt(seat: Seat, state: BotState): Modifier = onPlaced { seat.at = it }.then(
    // Only what moves has to know whether it is scrolled away.
    if (state == BotState.REST) Modifier else Modifier.onGloballyPositioned { seat.inView = !it.boundsInWindow().isEmpty },
)

@Composable
private fun rememberLiveBot(drawing: BotDrawing, id: String, state: BotState, news: Boolean, seat: Seat): LiveBot {
    val still = LocalReduceMotion.current
    val clock = LocalAvatarClock.current
    val bot = remember(clock, id, drawing) { LiveBots.Copy(clock, id, drawing) }.bot
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(bot, state, still, lifecycle) {
        if (still) {
            bot.hold(state)
            return@LaunchedEffect
        }
        bot.be(state, seen = news && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        if (!bot.isAwake) return@LaunchedEffect
        whileSeen(lifecycle) {
            snapshotFlow { seat.inView }.collectLatest { inView ->
                if (inView) framesWhile(clock) { bot.advanceTo(it) }
            }
        }
    }
    return bot
}

/** Asks for frames for as long as [advance] says there is more to come. On a computer each one draws the whole window. */
private suspend fun framesWhile(clock: () -> Long, everyRefresh: Boolean = false, advance: (Long) -> Boolean) {
    while (true) {
        var more = false
        withInfiniteAnimationFrameMillis { more = advance(clock()) }
        if (!more) return
        if (!everyRefresh) delay(untilAvatarFrame(clock()))
    }
}

/** A resting bot that turns to the pointer over its row. Only this copy does, so it is not the shared one. Null where nothing hovers. */
@Composable
private fun rememberTurningBot(drawing: BotDrawing, size: Dp, state: BotState, seat: Seat): LiveBot? {
    val pointer = LocalHoverPointer.current ?: return null
    val still = LocalReduceMotion.current
    val clock = LocalAvatarClock.current
    val density = LocalDensity.current.density
    val bot = remember(drawing) { LiveBot(drawing) }
    LaunchedEffect(bot, pointer, state, still, size, density) {
        bot.hold(BotState.REST)
        if (still || state != BotState.REST || size.value < GAZE_MIN_SIZE) return@LaunchedEffect
        coroutineScope {
            var frames: Job? = null
            snapshotFlow { pointer.from(seat.at)?.let { Attention.toward(size.value.toDouble(), it.x / density.toDouble(), it.y / density.toDouble()) } }.collect { to ->
                bot.look(to)
                if (bot.isAwake && frames?.isActive != true) frames = launch { framesWhile(clock, everyRefresh = true) { bot.advanceTo(it) } }
            }
        }
    }
    return bot
}

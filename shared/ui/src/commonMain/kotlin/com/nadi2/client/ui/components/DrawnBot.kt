package com.nadi2.client.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawTransform
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.toOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * The clock every working avatar reads, in milliseconds. It is the wall clock, so each copy of a
 * bot is at the same point of its motion. The screenshots stop it at a fixed moment.
 */
val LocalAvatarClock = staticCompositionLocalOf<() -> Long> { { Clock.System.now().toEpochMilliseconds() } }

/**
 * The mouse or pen over a row, for the avatars inside it. Set by [followedByAvatars] on the row
 * and handed to its avatars by [HoverFollow].
 */
@Stable
class HoverPointer {
    internal var row: LayoutCoordinates? = null

    /** Where the pointer is in [row], or null when it is not over it. */
    internal var position: Offset? by mutableStateOf(null)

    /** How far the pointer is from the middle of [avatar], in pixels. */
    internal fun from(avatar: LayoutCoordinates?): Offset? {
        val at = position ?: return null
        val row = row?.takeIf { it.isAttached } ?: return null
        if (avatar == null || !avatar.isAttached) return null
        return avatar.localPositionOf(row, at) - avatar.size.center.toOffset()
    }
}

internal val LocalHoverPointer = compositionLocalOf<HoverPointer?> { null }

/** Tells [pointer] where the mouse or pen is while it is over this element. Touch has no hover. */
fun Modifier.followedByAvatars(pointer: HoverPointer): Modifier =
    onPlaced { pointer.row = it }.pointerInput(pointer) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.first()
                    pointer.position = change.position.takeIf { event.type != PointerEventType.Exit && change.type != PointerType.Touch }
                }
            }
        } finally {
            pointer.position = null
        }
    }

/** Resting bots in [content] turn toward [pointer] on a computer. */
@Composable
fun HoverFollow(pointer: HoverPointer, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHoverPointer provides pointer.takeIf { Nadi2Theme.isDesktop }, content = content)
}

/** The motion of the bot [id], which runs while it is [working] and can be seen. */
@Composable
private fun rememberBotMotion(id: String, working: Boolean, kind: BotBody = BotBody.Organic): BotMotion {
    val still = LocalReduceMotion.current
    val clock = LocalAvatarClock.current
    val bot = remember(id, clock, kind) { BotMotion(avatarSeed(id), clock, working && !still, kind) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(bot, working, still, lifecycle) {
        if (still) bot.rest() else bot.work(working, lifecycle)
    }
    return bot
}

/**
 * Moves a bot's photo as the drawn body of the same bot moves while it is [working]. As there, a
 * frame only draws this avatar again.
 */
@Composable
internal fun Modifier.movedAtWork(id: String, working: Boolean): Modifier {
    val bot = rememberBotMotion(id, working)
    return graphicsLayer().drawWithContent {
        val body = if (bot.effort > 0f) PartPose.Rest.toward(workingBody(bot.family, bot.time), bot.effort) else PartPose.Rest
        val unit = size.width / AVATAR_VIEWBOX_SIZE
        val middle = Offset(-AVATAR_VIEWBOX_MIN, -AVATAR_VIEWBOX_MIN)
        withTransform({ move(body.copy(x = body.x * unit, y = body.y * unit), (bot.bodyPivot + middle) * unit) }) {
            this@drawWithContent.drawContent()
        }
    }
}

/**
 * The drawn body and eyes, and their motion. The motion is read only while drawing, so a frame
 * draws this one avatar again and composes nothing. A resting avatar asks for no frames.
 */
@Composable
internal fun DrawnBot(look: BotLook, id: String, size: Dp, working: Boolean) {
    val colors = Nadi2Theme.colors
    val logo = look.body == BotBody.Logo
    val eyeColor = remember(look, colors) { if (logo) logoEyeInk(look.color) else botEyeInk(look.color).on(colors) }
    val outlined = logo && remember(look) { logoNeedsOutline(look.color) }
    val still = LocalReduceMotion.current
    val bot = rememberBotMotion(id, working, look.body)

    val pointer = LocalHoverPointer.current
    val density = LocalDensity.current.density
    LaunchedEffect(bot, pointer, working, still, size, density) {
        bot.faceFront()
        if (pointer == null || working || still || size.value < GAZE_MIN_SIZE) return@LaunchedEffect
        bot.follow {
            pointer.from(bot.place)?.let { avatarGaze(it.x / density, it.y / density, size.value) } ?: AvatarGaze.Front
        }
    }

    Canvas(Modifier.onPlaced { bot.place = it }.size(size).graphicsLayer()) {
        val time = if (bot.effort > 0f) bot.time else 0L
        val body = PartPose.Rest.toward(workingBody(bot.family, time), bot.effort)
        val eyes = PartPose.Rest.toward(workingEyes(bot.eyePattern, time), bot.effort)
        val unit = this.size.width / AVATAR_VIEWBOX_SIZE
        withTransform({
            scale(unit, unit, pivot = Offset.Zero)
            translate(-AVATAR_VIEWBOX_MIN, -AVATAR_VIEWBOX_MIN)
        }) {
            withTransform({
                if (!logo) {
                    move(bot.head.value, bot.headPivot)
                    move(body, bot.bodyPivot)
                }
            }) {
                val outline = when (val kind = look.body) {
                    BotBody.Organic -> bot.outline.at(bot.outline.shiftAt(time) * bot.effort)
                    is BotBody.Shape -> shapePath(kind.index)
                    BotBody.Logo -> logoTile
                }
                drawPath(outline, look.color)
                if (outlined) clipPath(outline) { drawPath(outline, colors.border, style = Stroke(2.dp.toPx() / unit)) }
            }
            withTransform({
                // The logo's tile fills its box, so its eyes carry the whole turn.
                if (logo) move(bot.head.value, Offset.Zero)
                translate(bot.face.x, bot.face.y)
                move(bot.eyes.value, Offset.Zero)
                rotate(bot.eyeTilt, pivot = Offset.Zero)
                move(eyes, Offset.Zero)
            }) {
                if (logo) {
                    for (eye in logoEyes) drawPath(eye, eyeColor)
                } else for (cx in EYE_CENTERS) {
                    drawRoundRect(
                        eyeColor,
                        topLeft = Offset(cx - EYE_WIDTH / 2, -EYE_HEIGHT / 2),
                        size = Size(EYE_WIDTH, EYE_HEIGHT),
                        cornerRadius = CornerRadius(EYE_WIDTH / 2),
                    )
                }
            }
        }
    }
}

private val EYE_CENTERS = floatArrayOf(-EYE_CENTER_X, EYE_CENTER_X)

private fun DrawTransform.move(pose: PartPose, pivot: Offset) {
    if (pose == PartPose.Rest) return
    translate(pivot.x, pivot.y)
    rotate(pose.rotation, pivot = Offset.Zero)
    translate(pose.x, pose.y)
    scale(pose.scaleX, pose.scaleY, pivot = Offset.Zero)
    translate(-pivot.x, -pivot.y)
}

/**
 * Calls [onFrame] with the time for each frame of what moves while a bot works, at
 * [AVATAR_FRAMES_PER_SECOND]. On a computer Compose draws the whole window for any frame that is
 * asked for, even one that changes nothing, so this waits between frames and does not skip some.
 */
internal suspend fun workingFrames(clock: () -> Long, onFrame: (Long) -> Unit): Nothing {
    while (true) {
        withInfiniteAnimationFrameMillis { onFrame(clock()) }
        delay(untilAvatarFrame(clock()))
    }
}

/** Runs [block] each time the window comes into view, and stops it when the window is hidden. */
internal suspend fun whileSeen(lifecycle: Lifecycle, block: suspend CoroutineScope.() -> Unit) {
    lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }.distinctUntilChanged().collectLatest { seen ->
        if (seen) coroutineScope(block)
    }
}

/** One avatar's motion: its shape's loops, and where it is in them. */
@Stable
internal class BotMotion(seed: Long, private val clock: () -> Long, working: Boolean, kind: BotBody) {
    val family = avatarFamily(seed)
    val eyePattern = avatarEyePattern(seed)
    val eyeTilt = if (kind == BotBody.Organic) avatarEyeTilt(seed) else 0f
    val outline = AvatarOutline(seed)
    val bodyPivot = if (kind is BotBody.Shape) shapePivot(family) else bodyPivot(family)

    /** The point between the eyes. */
    val face = if (kind is BotBody.Shape) SHAPE_FACE else Offset.Zero

    // The web turns every resting head about the same point, the bell's too.
    val headPivot = if (kind is BotBody.Shape) shapePivot(0) else bodyPivot(0)
    private val phaseMs = avatarPhaseMs(seed)

    /** Where the loops are. It moves only while the bot works. */
    var time by mutableLongStateOf(clock() + phaseMs)
        private set

    /** 0 at rest, 1 at work, between the two while one look gives way to the other. */
    var effort by mutableFloatStateOf(if (working) 1f else 0f)
        private set

    /** The turn toward the pointer. */
    val head = Animatable(PartPose.Rest, GazeVector)
    val eyes = Animatable(PartPose.Rest, GazeVector)

    /** Where the avatar is on screen. */
    var place: LayoutCoordinates? = null

    fun rest() {
        effort = 0f
    }

    /**
     * Runs the loops while the bot is [working] and the window can be seen, at
     * [AVATAR_FRAMES_PER_SECOND], and lets them fade out when it stops.
     */
    suspend fun work(working: Boolean, lifecycle: Lifecycle) {
        if (!working && effort == 0f) return
        whileSeen(lifecycle) {
            val loops = launch { workingFrames(clock) { time = it + phaseMs } }
            val target = if (working) 1f else 0f
            if (effort != target) {
                animate(effort, target, animationSpec = tween(WORKING_FADE_MS, easing = WorkingFadeEasing)) { value, _ -> effort = value }
            }
            if (!working) loops.cancel()
        }
    }

    /**
     * Eases toward [target] each time it changes. A turn under way goes on from where it is, so a
     * pointer that keeps moving is followed. No frame is asked for while the target holds.
     */
    suspend fun follow(target: () -> AvatarGaze) = coroutineScope {
        snapshotFlow(target).collect { to ->
            if (to.head != head.targetValue) launch { head.animateTo(to.head, GazeTurn) }
            if (to.eyes != eyes.targetValue) launch { eyes.animateTo(to.eyes, GazeTurn) }
        }
    }

    suspend fun faceFront() {
        head.snapTo(PartPose.Rest)
        eyes.snapTo(PartPose.Rest)
    }
}

private val GazeTurn = tween<PartPose>(GAZE_MS, easing = GazeEasing)

/** A pose of a turn toward the pointer, which never rotates. */
private val GazeVector = TwoWayConverter<PartPose, AnimationVector4D>(
    { AnimationVector4D(it.x, it.y, it.scaleX, it.scaleY) },
    { PartPose(it.v1, it.v2, it.v3, it.v4) },
)

package com.nadi2.client.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_menu_close
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Elevation
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Width of the phone's menu, which is also how far the chat screen moves aside for it. */
val MenuWidth = 300.dp

/** A swipe that starts this close to the screen's edge opens the menu, whatever is under it. */
val MenuEdge = 32.dp

/** A flick faster than this, in points a second, opens or closes the menu whatever the distance. */
private val FLING = 400.dp

/** The screen that moves aside, for tests. */
const val PHONE_SCREEN_TAG = "phone.screen"

/** Whether the menu is open once the finger lifts: a flick decides by its direction, a slow drag by being past half way. */
internal fun opensOnRelease(shown: Float, velocity: Dp): Boolean = when {
    velocity > FLING -> true
    velocity < -FLING -> false
    else -> shown > 0.5f
}

/** The phone's menu: open or closed, and how much of it shows while the screen over it moves. */
@Stable
class PhoneMenuState internal constructor(private val scope: CoroutineScope, private val still: () -> Boolean) {
    /** From 0, where the screen covers the menu, to 1, where all of the menu shows. */
    var shown by mutableFloatStateOf(0f)
        private set
    var isOpen by mutableStateOf(false)
        private set
    internal var dragging by mutableStateOf(false)
        private set
    internal var menuAlpha by mutableFloatStateOf(1f)
        private set
    internal val isVisible by derivedStateOf { shown > 0f }
    private var moving: Job? = null

    fun open() = settle(true)

    fun close() = settle(false)

    internal fun dragStarted() {
        moving?.cancel()
        menuAlpha = 1f
        dragging = true
    }

    internal fun dragBy(part: Float) {
        shown = (shown + part).coerceIn(0f, 1f)
    }

    /** [velocity] is in menu widths a second. With Reduce Motion the screen jumps to its place and the menu fades in. */
    internal fun settle(open: Boolean, velocity: Float = 0f) {
        moving?.cancel()
        menuAlpha = 1f
        dragging = false
        isOpen = open
        val to = if (open) 1f else 0f
        if (shown == to) return
        if (still()) {
            val fadesIn = shown == 0f
            shown = to
            if (fadesIn) {
                menuAlpha = 0f
                moving = scope.launch { animate(0f, 1f, animationSpec = tween(Nadi2Motion.PANEL_MS)) { value, _ -> menuAlpha = value } }
            }
        } else {
            moving = scope.launch {
                animate(shown, to, velocity, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, visibilityThreshold = 0.001f)) { value, _ ->
                    shown = value.coerceIn(0f, 1f)
                }
            }
        }
    }
}

@Composable
fun rememberPhoneMenuState(): PhoneMenuState {
    val scope = rememberCoroutineScope()
    val still by rememberUpdatedState(LocalReduceMotion.current)
    return remember(scope) { PhoneMenuState(scope) { still } }
}

/**
 * A phone's [screen] with the [menu] behind it. The screen slides aside at full height, with
 * rounded corners and a soft shadow, and the menu stays where it is. While it is open a tap on the
 * screen, or a swipe back anywhere, closes it, and nothing on the screen can be pressed. [swipes]
 * lets the finger open it from the screen's edge.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PhoneMenuSlide(
    state: PhoneMenuState,
    swipes: Boolean,
    menu: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    screen: @Composable () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val focus = LocalFocusManager.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val covered = state.isOpen || state.dragging
    // The keyboard goes as the search field moves aside.
    LaunchedEffect(state.isVisible) { if (state.isVisible) focus.clearFocus() }
    BackHandler(enabled = state.isOpen, onBack = state::close)
    Box(
        modifier
            .fillMaxSize()
            .background(if (state.isVisible) colors.rail else colors.background)
            .then(if (swipes) Modifier.slidesMenu(state, direction) else Modifier),
    ) {
        if (state.isVisible) {
            Box(Modifier.width(MenuWidth).fillMaxHeight().graphicsLayer { alpha = state.menuAlpha }) { menu() }
        }
        val aside = Modifier.fillMaxSize().graphicsLayer { translationX = state.shown * MenuWidth.toPx() * direction }
        Box(
            aside
                .testTag(PHONE_SCREEN_TAG)
                .then(if (state.isVisible) Modifier.movedScreen() else Modifier)
                .background(colors.background),
        ) {
            Box(if (covered) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) { screen() }
        }
        if (covered) {
            val label = stringResource(Res.string.home_menu_close)
            Box(aside.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = state::close).semantics { contentDescription = label })
        }
    }
}

/** The moved screen's corners, its shadow on the menu, and in dark mode the faint line around it. */
@Composable
private fun Modifier.movedScreen(): Modifier {
    val dark = Nadi2Theme.colors.isDark
    val shape = remember { RoundedCornerShape(topStart = Nadi2Radius.screen, bottomStart = Nadi2Radius.screen) }
    val shadowed = remember(dark) { Nadi2Elevation.movedScreen(dark).fold(Modifier as Modifier) { all, shadow -> all.dropShadow(shape, shadow) } }
    val edged = if (!dark) Modifier else Modifier.drawBehind {
        // One point larger than the screen all round, so only the line at its side is in view.
        val line = Nadi2Layout.hairline.toPx()
        drawRoundRect(
            Nadi2Elevation.movedScreenEdge,
            topLeft = Offset(-line, -line),
            size = Size(size.width + line * 2, size.height + line * 2),
            cornerRadius = CornerRadius(Nadi2Radius.screen.toPx() + line),
        )
    }
    return then(shadowed).then(edged).clip(shape)
}

/**
 * Moves the screen with the finger. It looks at each touch before the chat rows and the Space tabs
 * do, and takes it only once it is a sideways drag: from the screen's edge while the menu is
 * closed, from anywhere while it is open. Every other touch is left to them.
 */
private fun Modifier.slidesMenu(state: PhoneMenuState, direction: Int): Modifier = pointerInput(state, direction) {
    val width = MenuWidth.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val start = if (direction > 0) down.position.x else size.width - down.position.x
        val wasOpen = state.isOpen
        if (!wasOpen && start > MenuEdge.toPx()) return@awaitEachGesture
        val velocity = VelocityTracker()
        velocity.addPointerInputChange(down)
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (!change.pressed) return@awaitEachGesture
            velocity.addPointerInputChange(change)
            val moved = change.position - down.position
            val sideways = abs(moved.x) > abs(moved.y)
            if (sideways && abs(moved.x) > viewConfiguration.touchSlop) {
                // A swipe toward the edge is not for a closed menu.
                if (!wasOpen && moved.x * direction < 0) return@awaitEachGesture
                change.consume()
                break
            }
            if (abs(moved.y) > viewConfiguration.touchSlop) {
                // Over the moved screen an upward or downward drag is not a tap either.
                if (wasOpen && start > width) change.consume()
                return@awaitEachGesture
            }
            // Held still, the touch is a press and hold on what is under it.
            if (!wasOpen && change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
        }
        state.dragStarted()
        var open = wasOpen
        var speed = 0f
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                velocity.addPointerInputChange(change)
                state.dragBy(change.positionChange().x * direction / width)
                change.consume()
                if (!change.pressed) {
                    speed = velocity.calculateVelocity().x * direction
                    open = opensOnRelease(state.shown, speed.toDp())
                    break
                }
            }
        } finally {
            state.settle(open, speed / width)
        }
    }
}

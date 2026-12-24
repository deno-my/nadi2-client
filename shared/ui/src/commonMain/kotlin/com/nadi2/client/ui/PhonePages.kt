package com.nadi2.client.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Elevation
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.abs

/** A swipe that starts this close to the left edge goes back, whatever is under it. */
internal val BackEdge = 32.dp

/** A flick faster than this, in points a second, decides by its direction whatever the distance. */
private val FLING = 400.dp

/** How far the page underneath sits to the side while it is covered. */
private val UnderShift = 70.dp

private const val UNDER_DIM = 0.1f

/** The page on top, for tests. Absent while only the first page is there. */
const val PHONE_PAGE_TAG = "phone.page"

/** Whether the page is left once the finger lifts, [moved] being the part of the screen it was dragged over. */
internal fun goesBackOnRelease(moved: Float, velocity: Dp): Boolean = when {
    velocity > FLING -> true
    velocity < -FLING -> false
    else -> moved > 0.5f
}

/** One page of a [PhonePages] stack. [id] tells pages apart; [content] fills the page. */
class PhonePage(val id: Any, val content: @Composable () -> Unit)

/** What the stack draws, and how much of the top page is in. */
@Stable
private class PagesState {
    /** From 0, where the top page is off to the side, to 1, where it covers the one before. */
    var cover by mutableFloatStateOf(1f)

    /** Goes up each time the top page has to move to its place. */
    var moves by mutableIntStateOf(0)
    var velocity = 0f

    /** The page that was left and is still on its way out. */
    var leaving: PhonePage? by mutableStateOf(null)
    private var pages: List<PhonePage> = emptyList()

    /** Takes the new stack before it is drawn, so no frame shows the old place. */
    fun update(next: List<PhonePage>) {
        val before = pages
        pages = next
        if (before.isEmpty()) return
        when {
            before.last().id == next.last().id -> Unit
            next.any { it.id == before.last().id } -> {
                leaving = null
                cover = 0f
                moves++
            }
            before.dropLast(1).any { it.id == next.last().id } -> {
                leaving = before.last()
                moves++
            }
            else -> {
                leaving = null
                cover = 1f
            }
        }
    }
}

/**
 * A phone's pages, the shown one last. A page slides in from the right over the one before. The
 * back button of a page, or a swipe from the left edge that the page follows, leads back:
 * [onBack] takes the last page away. The pages under it stay, so a list keeps its place. With
 * Reduce Motion a page appears and goes at once, and still follows the finger. [inSheet] is true where
 * the pages are in a sheet, see [SheetBackSwipe]. Without [swipes] the edge is left to pages inside the top one.
 */
@Composable
fun PhonePages(pages: List<PhonePage>, onBack: () -> Unit, modifier: Modifier = Modifier, inSheet: Boolean = false, swipes: Boolean = true) {
    val state = remember { PagesState() }
    remember(pages.map { it.id }) { state.update(pages) }
    val still by rememberUpdatedState(LocalReduceMotion.current)
    val back by rememberUpdatedState(onBack)
    val focus = LocalFocusManager.current
    // The keyboard goes with the page it was for. Before the pages below, whose own fields may then ask for it.
    LaunchedEffect(pages.last().id) { focus.clearFocus() }
    LaunchedEffect(state.moves) {
        val to = if (state.leaving != null) 0f else 1f
        if (still) {
            state.cover = to
        } else if (state.cover != to) {
            animate(state.cover, to, state.velocity, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, visibilityThreshold = 0.001f)) { value, _ ->
                state.cover = value.coerceIn(0f, 1f)
            }
        }
        state.velocity = 0f
        state.leaving = null
        state.cover = 1f
    }
    SystemBack(enabled = pages.size > 1, onBack = onBack)
    if (inSheet) {
        SheetBackSwipe(
            enabled = pages.size > 1,
            onMove = { state.cover = (1f - it).coerceIn(0f, 1f) },
            onEnd = { leaves ->
                state.moves++
                if (leaves) back()
            },
        )
    }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val drawn = pages + listOfNotNull(state.leaving)
    Box(
        modifier.fillMaxSize().clipToBounds().then(if (pages.size > 1 && swipes) Modifier.swipesBack(state, direction, pages.last().id) { back() } else Modifier),
    ) {
        drawn.forEachIndexed { index, page ->
            key(page.id) { PageLayer(page, state, direction, depth = drawn.lastIndex - index, first = index == 0, shown = index == pages.lastIndex) }
        }
    }
}

/** [depth] is how many pages lie over this one. Only the [shown] page can be pressed or read. */
@Composable
private fun PageLayer(page: PhonePage, state: PagesState, direction: Int, depth: Int, first: Boolean, shown: Boolean) {
    val colors = Nadi2Theme.colors
    val top = depth == 0 && !first
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = direction * when {
                    top -> (1f - state.cover) * size.width
                    depth == 1 -> -UnderShift.toPx() * state.cover
                    else -> 0f
                }
            }
            .then(if (top) Modifier.testTag(PHONE_PAGE_TAG).dropShadow(RectangleShape, Nadi2Elevation.movedPage) else Modifier)
            .drawWithContent {
                // A page that is fully covered is kept but not drawn.
                if (depth > 1 || depth == 1 && state.cover >= 1f) return@drawWithContent
                drawContent()
                if (depth == 1) drawRect(Color.Black, alpha = UNDER_DIM * state.cover)
            }
            .background(colors.background)
            // Touches end here, so none reach a page underneath.
            .pointerInput(Unit) {}
            .then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
    ) { page.content() }
}

/**
 * Moves the top page with the finger. It looks at each touch before what is on the page does, and
 * takes it only once it is a sideways drag from the edge. Every other touch is left alone.
 */
private fun Modifier.swipesBack(state: PagesState, direction: Int, top: Any, onBack: () -> Unit): Modifier = pointerInput(state, direction, top) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val start = if (direction > 0) down.position.x else size.width - down.position.x
        if (start > BackEdge.toPx() || state.cover < 1f) return@awaitEachGesture
        val velocity = VelocityTracker()
        velocity.addPointerInputChange(down)
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (!change.pressed) return@awaitEachGesture
            velocity.addPointerInputChange(change)
            val moved = change.position - down.position
            if (abs(moved.x) > abs(moved.y) && abs(moved.x) > viewConfiguration.touchSlop) {
                if (moved.x * direction < 0) return@awaitEachGesture
                change.consume()
                break
            }
            if (abs(moved.y) > viewConfiguration.touchSlop) return@awaitEachGesture
            // Held still, the touch is a press and hold on what is under it.
            if (change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
        }
        var leaves = false
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                velocity.addPointerInputChange(change)
                state.cover = (state.cover - change.positionChange().x * direction / size.width).coerceIn(0f, 1f)
                change.consume()
                if (!change.pressed) {
                    val speed = velocity.calculateVelocity().x * direction
                    state.velocity = -speed / size.width
                    leaves = goesBackOnRelease(1f - state.cover, speed.toDp())
                    break
                }
            }
        } finally {
            // Back to its place, unless the page is now taken away.
            state.moves++
            if (leaves) onBack()
        }
    }
}

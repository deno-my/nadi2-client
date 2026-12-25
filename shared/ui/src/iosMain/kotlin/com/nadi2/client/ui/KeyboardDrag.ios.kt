@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.uikit.LocalUIView
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSSelectorFromString
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerDelegateProtocol
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateChanged
import platform.UIKit.UIPanGestureRecognizer
import platform.UIKit.UIScrollView
import platform.UIKit.UIScrollViewKeyboardDismissMode
import platform.UIKit.UIView
import platform.UIKit.keyboardLayoutGuide
import kotlin.math.roundToInt

/** Frames the keyboard may take to start moving after the finger lifts. */
private const val SETTLE_FRAMES = 6

@Composable
actual fun Modifier.keyboardFollowsDrag(barHeight: () -> Int): Modifier {
    val view = LocalUIView.current
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val bar by rememberUpdatedState(barHeight)
    val ime = WindowInsets.ime
    val home = WindowInsets.navigationBars
    val gap = with(density) { BoxGap.roundToPx() }
    // How far the keyboard is under the place Compose has for it, which hears only of where it comes to rest.
    var sunk by remember { mutableIntStateOf(0) }
    var drags by remember { mutableIntStateOf(0) }
    val drag = remember(view) { KeyboardDrag(view) { drags++ } }
    DisposableEffect(drag) {
        drag.attach()
        onDispose(drag::detach)
    }
    LaunchedEffect(drag, density) { snapshotFlow { bar() }.collect { drag.setBar(it / density.density.toDouble()) } }
    LaunchedEffect(drag, drags) {
        if (drags == 0 || ime.getBottom(density) == 0) return@LaunchedEffect
        try {
            var lifted = 0
            while (lifted < SETTLE_FRAMES) {
                withFrameNanos {}
                val place = ime.getBottom(density)
                val shown = (drag.keyboardHeight() * density.density).roundToInt()
                // The chat's last place, once the keyboard is gone, has the box right on the home indicator.
                sunk = (place - maxOf(shown, home.getBottom(density) - gap)).coerceAtLeast(0)
                if (place == 0) {
                    // Gone: the field is left, so the next tap on it brings the keyboard back.
                    focus.clearFocus()
                    break
                }
                lifted = if (drag.dragging || sunk > 0) 0 else lifted + 1
            }
        } finally {
            sunk = 0
        }
    }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = constraints.minHeight + sunk, maxHeight = constraints.maxHeight + sunk))
        layout(placeable.width, placeable.height - sunk) { placeable.place(0, 0) }
    }
}

/**
 * The system's own way to drag a keyboard away belongs to its scroll views. This one is empty and
 * out of sight, and its drag is listened for over all of [view], beside what Compose hears.
 */
private class KeyboardDrag(private val view: UIView, private val onBegan: () -> Unit) {
    private val scroll = DragScrollView()
    private val pan: UIPanGestureRecognizer = scroll.panGestureRecognizer
    private val listener = PanListener(onBegan)

    /** A line on the keyboard's top edge, which moves with it. */
    private val edge = UIView(CGRectZero.readValue()).apply {
        userInteractionEnabled = false
        translatesAutoresizingMaskIntoConstraints = false
    }

    val dragging: Boolean get() = pan.state == UIGestureRecognizerStateBegan || pan.state == UIGestureRecognizerStateChanged

    fun attach() {
        view.addSubview(scroll)
        view.addSubview(edge)
        NSLayoutConstraint.activateConstraints(
            listOf(
                edge.bottomAnchor.constraintEqualToAnchor(view.keyboardLayoutGuide.topAnchor),
                edge.leadingAnchor.constraintEqualToAnchor(view.leadingAnchor),
                edge.widthAnchor.constraintEqualToConstant(1.0),
                edge.heightAnchor.constraintEqualToConstant(1.0),
            ),
        )
        view.addGestureRecognizer(pan)
        pan.addTarget(listener, NSSelectorFromString("moved:"))
    }

    fun detach() {
        pan.removeTarget(listener, NSSelectorFromString("moved:"))
        view.removeGestureRecognizer(pan)
        edge.removeFromSuperview()
        scroll.removeFromSuperview()
    }

    /** How much stands on the keyboard: the finger takes hold of it at the top of that. */
    fun setBar(height: Double) {
        view.keyboardLayoutGuide.keyboardDismissPadding = height
    }

    /** How much of [view] the keyboard covers on the screen now, also while it moves. */
    fun keyboardHeight(): Double {
        val top = (edge.layer.presentationLayer() ?: edge.layer).frame.useContents { origin.y + size.height }
        return view.bounds.useContents { size.height } - top
    }
}

private class DragScrollView : UIScrollView(CGRectZero.readValue()), UIGestureRecognizerDelegateProtocol {
    init {
        userInteractionEnabled = false
        alwaysBounceVertical = true
        keyboardDismissMode = UIScrollViewKeyboardDismissMode.UIScrollViewKeyboardDismissModeInteractive
        panGestureRecognizer.cancelsTouchesInView = false
        panGestureRecognizer.delaysTouchesEnded = false
    }

    override fun gestureRecognizerShouldBegin(gestureRecognizer: UIGestureRecognizer): Boolean = super<UIScrollView>.gestureRecognizerShouldBegin(gestureRecognizer)

    override fun gestureRecognizer(gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWithGestureRecognizer: UIGestureRecognizer): Boolean = true
}

private class PanListener(private val onBegan: () -> Unit) : platform.darwin.NSObject() {
    @ObjCAction
    fun moved(pan: UIPanGestureRecognizer) {
        if (pan.state == UIGestureRecognizerStateBegan) onBegan()
    }
}

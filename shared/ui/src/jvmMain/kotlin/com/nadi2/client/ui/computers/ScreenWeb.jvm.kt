package com.nadi2.client.ui.computers

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.nadi2.client.data.computers.ScreenPageState
import com.nadi2.client.ui.LocalWindowZoom
import com.nadi2.client.ui.pages.LayersOverNativeViews
import com.nadi2.client.ui.pages.MacWebView

actual val screenWebAvailable: Boolean get() = MacWebView.available

actual val screenWebMagnifies: Boolean = false

/** WebKit's view laid over the window where this box is. The Mac's own keyboard types in it. */
@Composable
actual fun ScreenWeb(frame: ScreenFrame, modifier: Modifier) {
    val latest by rememberUpdatedState(frame)
    val web = remember(frame.load) {
        MacWebView(screen = MacWebView.Screen(frame.address::holds, screenBootScript(ownKeys = false), controlled = { latest.control }, onMessage = { latest.heard(it) }, onFailed = { latest.onSay(ScreenPageState.FAILED) }))
    }
    val density = LocalDensity.current.density / LocalWindowZoom.current
    val covered = LayersOverNativeViews.count > 0
    SideEffect { web.setHidden(covered) }
    LaunchedEffect(web) { web.open(frame.address.open()) }
    DisposableEffect(web) { onDispose { web.close() } }
    Box(
        modifier.onGloballyPositioned {
            val b = it.boundsInWindow()
            web.place(Rect(b.left / density, b.top / density, b.right / density, b.bottom / density))
        },
    )
}

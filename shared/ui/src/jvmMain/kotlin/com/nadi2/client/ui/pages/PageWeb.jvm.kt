package com.nadi2.client.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.nadi2.client.ui.LocalWindowZoom

actual val pageWebAvailable: Boolean get() = MacWebView.available

/** WebKit's view laid over the window where this box is. */
@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean, onPaper: (PagePaper?) -> Unit) {
    val web = remember { MacWebView(locked = locked) }
    val zoom = LocalWindowZoom.current
    val density = LocalDensity.current.density / zoom
    val covered = LayersOverNativeViews.count > 0
    SideEffect { web.setHidden(covered) }
    LaunchedEffect(zoom) { web.zoom(zoom.toDouble()) }
    LaunchedEffect(html) { web.load(html) }
    DisposableEffect(web) {
        onPaper(MacPaper(web))
        onDispose {
            onPaper(null)
            web.close()
        }
    }
    Box(
        modifier.onGloballyPositioned {
            val b = it.boundsInWindow()
            web.place(Rect(b.left / density, b.top / density, b.right / density, b.bottom / density))
        },
    )
}

private class MacPaper(private val web: MacWebView) : PagePaper {
    override val makesPdf: Boolean = true

    override suspend fun pdf(): ByteArray? = web.pdf()

    override fun print(name: String) = web.print(name)
}

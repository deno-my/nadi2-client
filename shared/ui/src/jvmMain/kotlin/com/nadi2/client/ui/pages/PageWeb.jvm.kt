package com.nadi2.client.ui.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.nadi2.client.ui.LocalWindowZoom
import kotlinx.coroutines.withTimeoutOrNull

actual val pageWebAvailable: Boolean get() = MacWebView.available

/** WebKit's view laid over the window where this box is. */
@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean, bridge: PageBridge?, onPaper: (PagePaper?) -> Unit) {
    val web = remember { MacWebView(locked = locked || bridge != null, talks = bridge != null) }
    val zoom = LocalWindowZoom.current
    val density = LocalDensity.current.density / zoom
    val covered = LayersOverNativeViews.count > 0
    // Under a panel of the app the page stays in sight, as a picture: the view itself would lie over it.
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    var width by remember { mutableStateOf(0.0) }
    LaunchedEffect(covered) {
        if (covered) {
            picture = withTimeoutOrNull(PICTURE_MS) { web.picture(width) }
            web.setHidden(true)
        } else {
            web.setHidden(false)
            picture = null
        }
    }
    LaunchedEffect(zoom) { web.zoom(zoom.toDouble()) }
    LaunchedEffect(html) { web.load(html) }
    DisposableEffect(web) {
        onPaper(MacPaper(web))
        val showing = bridge?.showing { web.run(it.script) }
        web.onHeard = { showing?.hear(it) }
        web.onLoaded = { showing?.loaded() }
        onDispose {
            showing?.gone()
            onPaper(null)
            web.close()
        }
    }
    Box(
        modifier.onGloballyPositioned {
            val b = it.boundsInWindow()
            width = b.width.toDouble() / density
            web.place(Rect(b.left / density, b.top / density, b.right / density, b.bottom / density))
        },
    ) { picture?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) } }
}

/** Longer than this, and the panel would seem slow to open. */
private const val PICTURE_MS = 200L

private class MacPaper(private val web: MacWebView) : PagePaper {
    override val makesPdf: Boolean = true

    override suspend fun pdf(): ByteArray? = web.pdf()

    override fun print(name: String) = web.print(name)
}

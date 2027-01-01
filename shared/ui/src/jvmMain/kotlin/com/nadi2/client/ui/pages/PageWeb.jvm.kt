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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toSize
import com.nadi2.client.ui.LocalWindowZoom
import com.nadi2.client.ui.components.LocalShownArea
import kotlinx.coroutines.withTimeoutOrNull

actual val pageWebAvailable: Boolean get() = MacWebView.available

/** WebKit's view laid over the window where this box is. */
@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean, bridge: WebTalk?, inChat: Boolean, onPaper: (PagePaper?) -> Unit) {
    val web = remember { MacWebView(locked = locked || bridge != null, talks = bridge != null, inList = inChat) }
    val zoom = LocalWindowZoom.current
    val density = LocalDensity.current.density / zoom
    val covered = LayersOverNativeViews.count > 0
    // Under a panel of the app the page stays in sight, as a picture: the view itself would lie over it.
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    var width by remember { mutableStateOf(0.0) }
    // White until its document is there. One in a chat stays away until then, as the chat may be dark.
    var there by remember { mutableStateOf(!inChat) }
    LaunchedEffect(covered, there) {
        if (!there) {
            web.setHidden(true)
        } else if (covered) {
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
        web.onHeard = {
            there = true
            showing?.hear(it)
        }
        web.onLoaded = {
            there = true
            showing?.loaded()
        }
        web.onEnded = { showing?.ended() }
        onDispose {
            showing?.gone()
            onPaper(null)
            web.close()
        }
    }
    val area = LocalShownArea.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val lay = {
        place[0]?.takeIf { it.isAttached }?.let {
            val seen = it.boundsInWindow()
            val whole = if (inChat) Rect(it.positionInWindow(), it.size.toSize()) else seen
            width = whole.width.toDouble() / density
            web.place(whole.inPoints(density), (area?.invoke()?.let(seen::intersect) ?: seen).inPoints(density))
        }
    }
    val latestLay by rememberUpdatedState(lay)
    // What stands on the bottom of the list, such as the message box, can grow over the view while it lies still.
    if (inChat && area != null) LaunchedEffect(area) { snapshotFlow { area() }.collect { latestLay() } }
    Box(
        modifier.onGloballyPositioned {
            place[0] = it
            lay()
        },
    ) { picture?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) } }
}

private fun Rect.inPoints(density: Float) = Rect(left / density, top / density, right / density, bottom / density)

/** Longer than this, and the panel would seem slow to open. */
private const val PICTURE_MS = 200L

private class MacPaper(private val web: MacWebView) : PagePaper {
    override val makesPdf: Boolean = true

    override suspend fun pdf(): ByteArray? = web.pdf()

    override fun print(name: String) = web.print(name)
}

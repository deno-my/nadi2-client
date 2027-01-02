package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/** A web view out of sight, only for its title and its picture. Sizes are in the page's own points. */
interface PreviewWeb {
    /** The title of the document it shows, which is how a page's script answers. */
    suspend fun title(): String?

    fun resize(width: Float, height: Float)

    /** A picture of all it shows, [scale] times its size, at the screen's density; null when there is none. */
    suspend fun picture(scale: Float): ImageBitmap?
}

/**
 * Web views out of sight, for what only a web view can draw: a saved page's preview, a diagram, a
 * formula. They have nothing of the app's (no session, no storage that outlives them) and go nowhere.
 */
interface HiddenWebs {
    /** Opens [html] in a view [width] by [height] for as long as [work] runs, and carries what it and the app say with [talk]. Call it on the main thread. */
    suspend fun <T> open(html: String, width: Float, height: Float, density: Float, talk: WebTalk? = null, work: suspend (PreviewWeb) -> T): T?
}

/** Hidden web views to use in place of the platform's, for screenshots drawn without a window. */
val LocalHiddenWebs = staticCompositionLocalOf<HiddenWebs?> { null }

@Composable
internal fun rememberHiddenWebs(): HiddenWebs? = LocalHiddenWebs.current ?: rememberPlatformHiddenWebs()

/** The platform's hidden web views; null where there are none. */
@Composable
internal expect fun rememberPlatformHiddenWebs(): HiddenWebs?

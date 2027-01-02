package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import java.awt.GraphicsEnvironment
import kotlinx.coroutines.delay

@Composable
internal actual fun rememberPlatformHiddenWebs(): HiddenWebs? = remember {
    if (MacWebView.available && !GraphicsEnvironment.isHeadless()) MacHiddenWebs else null
}

private object MacHiddenWebs : HiddenWebs {
    override suspend fun <T> open(html: String, width: Float, height: Float, density: Float, talk: WebTalk?, work: suspend (PreviewWeb) -> T): T? {
        val web = MacPreviewWeb(talk)
        try {
            web.open(html, width, height)
            return work(web)
        } finally {
            web.close()
        }
    }
}

/** A web view in the app's window but left of what it shows, as one outside a window does not draw. */
private class MacPreviewWeb(talk: WebTalk?) : PreviewWeb {
    private val web = MacWebView(preview = true, talks = talk != null)
    private val showing = talk?.showing { web.run(it.script) }
    private var width = 0f

    init {
        web.onHeard = { showing?.hear(it) }
    }

    suspend fun open(html: String, width: Float, height: Float) {
        // WebKit draws nothing for a window that is covered or hidden.
        while (!web.windowShows()) delay(HIDDEN_POLL_MS)
        resize(width, height)
        web.load(html)
    }

    override suspend fun title(): String? = web.title()

    override fun resize(width: Float, height: Float) {
        this.width = width
        web.place(Rect(-width - APART, 0f, -APART, height))
    }

    override suspend fun picture(scale: Float): ImageBitmap? = web.picture((width * scale).toDouble())

    fun close() {
        showing?.gone()
        web.close()
    }

    private companion object {
        const val APART = 100f
        const val HIDDEN_POLL_MS = 500L
    }
}

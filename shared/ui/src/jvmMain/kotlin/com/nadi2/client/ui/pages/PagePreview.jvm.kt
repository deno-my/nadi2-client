package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import java.awt.GraphicsEnvironment
import kotlinx.coroutines.delay

@Composable
actual fun rememberPagePreviewRenderer(): PagePreviewRenderer? = remember {
    if (!MacWebView.available || GraphicsEnvironment.isHeadless()) return@remember null
    PagePreviewRenderer { html, size ->
        val web = MacPreviewWeb(size)
        try {
            web.open(html)
            takePreview(web, size)
        } finally {
            web.close()
        }
    }
}

/** A web view in the app's window but left of what it shows, as one outside a window does not draw. */
private class MacPreviewWeb(private val size: PagePreviewSize) : PreviewWeb {
    private val web = MacWebView(preview = true)

    suspend fun open(html: String) {
        // WebKit draws nothing for a window that is covered or hidden.
        while (!web.windowShows()) delay(HIDDEN_POLL_MS)
        resize(size.visible / size.scale)
        web.load(measured(html))
    }

    override suspend fun title(): String? = web.title()

    override fun resize(height: Float) = web.place(Rect(-size.pageWidth - APART, 0f, -APART, height))

    override suspend fun picture(): ImageBitmap? = web.picture(size.width.toDouble())

    fun close() = web.close()

    private companion object {
        const val APART = 100f
        const val HIDDEN_POLL_MS = 500L
    }
}

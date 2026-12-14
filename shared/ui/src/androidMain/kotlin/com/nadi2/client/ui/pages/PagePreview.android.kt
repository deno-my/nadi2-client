package com.nadi2.client.ui.pages

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt

@Composable
actual fun rememberPagePreviewRenderer(): PagePreviewRenderer? {
    val view = LocalView.current
    return remember(view) {
        PagePreviewRenderer { html, size ->
            val root = view.rootView as? ViewGroup ?: return@PagePreviewRenderer null
            val web = AndroidPreviewWeb(root, html, size)
            try {
                takePreview(web, size)
            } finally {
                web.close()
            }
        }
    }
}

/** A web view behind the app's own views, as one outside a window does not draw. */
@SuppressLint("SetJavaScriptEnabled")
private class AndroidPreviewWeb(private val root: ViewGroup, html: String, private val size: PagePreviewSize) : PreviewWeb {
    private val web = WebView(root.context).apply {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        isVerticalScrollBarEnabled = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        // Nobody presses a link here, so nothing leaves the page.
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.isForMainFrame
        }
    }

    init {
        root.addView(web, 0, ViewGroup.LayoutParams(pixels(size.pageWidth), pixels(size.visible / size.scale)))
        web.loadDataWithBaseURL(null, measured(html), "text/html", "utf-8", null)
    }

    private fun pixels(points: Float) = (points * size.density).roundToInt()

    override suspend fun title(): String? = web.title

    override fun resize(height: Float) {
        web.layoutParams = web.layoutParams.also { it.height = pixels(height) }
    }

    override suspend fun picture(): ImageBitmap? {
        if (web.width == 0 || web.height == 0) return null
        val bitmap = Bitmap.createBitmap(pixels(size.width.toFloat()), (web.height * size.scale).roundToInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.scale(size.scale, size.scale)
        web.draw(canvas)
        return bitmap.asImageBitmap()
    }

    fun close() {
        root.removeView(web)
        web.destroy()
    }
}

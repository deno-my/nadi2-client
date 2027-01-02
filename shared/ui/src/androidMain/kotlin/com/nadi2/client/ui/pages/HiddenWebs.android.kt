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
internal actual fun rememberPlatformHiddenWebs(): HiddenWebs? {
    val view = LocalView.current
    return remember(view) { AndroidHiddenWebs(view) }
}

private class AndroidHiddenWebs(private val view: View) : HiddenWebs {
    override suspend fun <T> open(html: String, width: Float, height: Float, density: Float, talk: WebTalk?, work: suspend (PreviewWeb) -> T): T? {
        val root = view.rootView as? ViewGroup ?: return null
        val web = AndroidPreviewWeb(root, html, width, height, density, talk)
        try {
            return work(web)
        } finally {
            web.close()
        }
    }
}

/** A web view behind the app's own views, as one outside a window does not draw. */
@SuppressLint("SetJavaScriptEnabled")
private class AndroidPreviewWeb(private val root: ViewGroup, html: String, width: Float, height: Float, private val density: Float, talk: WebTalk?) : PreviewWeb {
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

    private val showing = talk?.showing { saying -> web.evaluateJavascript(saying.script, null) }

    init {
        // Every frame can call it. Only the app's own frame has the word that makes it heard.
        showing?.let { web.addJavascriptInterface(PageEars(web, it), WebTalk.NAME) }
        root.addView(web, 0, ViewGroup.LayoutParams(pixels(width), pixels(height)))
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    private fun pixels(points: Float) = (points * density).roundToInt()

    override suspend fun title(): String? = web.title

    override fun resize(width: Float, height: Float) {
        web.layoutParams = web.layoutParams.also {
            it.width = pixels(width)
            it.height = pixels(height)
        }
    }

    override suspend fun picture(scale: Float): ImageBitmap? {
        if (web.width == 0 || web.height == 0) return null
        val bitmap = Bitmap.createBitmap((web.width * scale).roundToInt(), (web.height * scale).roundToInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)
        web.draw(canvas)
        return bitmap.asImageBitmap()
    }

    fun close() {
        showing?.gone()
        root.removeView(web)
        web.destroy()
    }
}

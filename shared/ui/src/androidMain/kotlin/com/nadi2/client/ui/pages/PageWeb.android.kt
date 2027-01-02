package com.nadi2.client.ui.pages

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.nadi2.client.ui.artifacts.htmlPreviewAllows

actual val pageWebAvailable: Boolean = true

/** A page's own scripts run, as its charts and buttons need them; it reaches nothing of the app. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean, bridge: WebTalk?, inChat: Boolean, onPaper: (PagePaper?) -> Unit) {
    val shown = remember { arrayOfNulls<WebTalk.Showing>(1) }
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                if (inChat) setBackgroundColor(Color.TRANSPARENT)
                val showing = bridge?.showing { saying -> evaluateJavascript(saying.script, null) }
                // Every frame can call it. Only the app's own frame has the word that makes it heard.
                if (showing != null) addJavascriptInterface(PageEars(this, showing), WebTalk.NAME)
                shown[0] = showing
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        showing?.loaded()
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        if (!inChat) return super.onRenderProcessGone(view, detail)
                        // Else the whole app would end with it.
                        showing?.ended()
                        return true
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (bridge != null) return !pageShellAllows(request.url.toString(), request.isForMainFrame)
                        if (locked) return !htmlPreviewAllows(request.url.toString(), request.isForMainFrame)
                        if (!request.isForMainFrame) return false
                        if (request.hasGesture() && request.url.scheme in setOf("http", "https", "mailto", "tel")) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                        return true
                    }
                }
                onPaper(AndroidPaper(this))
            }
        },
        modifier = modifier,
        update = { web ->
            if (web.tag != html) {
                web.tag = html
                web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
        },
        onRelease = {
            onPaper(null)
            shown[0]?.gone()
            it.destroy()
        },
    )
}

/** Hears what the page's document says. Android calls it on a thread of its own. */
internal class PageEars(private val web: WebView, private val showing: WebTalk.Showing) {
    @JavascriptInterface
    fun postMessage(message: String) {
        web.post { showing.hear(message) }
    }
}

/** Android's print screen, which can also save a PDF. */
private class AndroidPaper(private val web: WebView) : PagePaper {
    override val makesPdf: Boolean = false

    override suspend fun pdf(): ByteArray? = null

    override fun print(name: String) {
        val printing = web.context.getSystemService(PrintManager::class.java) ?: return
        printing.print(name, web.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
    }
}

package com.nadi2.client.ui.pages

import android.annotation.SuppressLint
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.nadi2.client.ui.artifacts.htmlPreviewAllows

actual val pageWebAvailable: Boolean = true

/** A page's own scripts run, as its charts and buttons need them; it reaches nothing of the app. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean, onPaper: (PagePaper?) -> Unit) {
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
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
            it.destroy()
        },
    )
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

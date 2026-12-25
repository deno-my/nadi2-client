package com.nadi2.client.ui.computers

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.nadi2.client.data.computers.ScreenPageState

actual val screenWebAvailable: Boolean = true

actual val screenWebMagnifies: Boolean = false

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun ScreenWeb(frame: ScreenFrame, modifier: Modifier) {
    val latest by rememberUpdatedState(frame)
    // A new load is a new page.
    key(frame.load) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    // The page calls from a thread of its own.
                    addJavascriptInterface(ScreenBridge { message -> post { latest.heard(message) } }, "ReactNativeWebView")
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            if (latest.keys != null) view.evaluateJavascript(OWN_KEYS_SCRIPT, null)
                        }

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                            request.isForMainFrame && !latest.address.holds(request.url.toString())

                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                            if (request.isForMainFrame) latest.onSay(ScreenPageState.FAILED)
                        }

                        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: android.webkit.WebResourceResponse) {
                            if (request.isForMainFrame) latest.onSay(ScreenPageState.FAILED)
                        }
                    }
                    frame.keys?.attach { script -> evaluateJavascript(script, null) }
                    loadUrl(frame.address.open())
                }
            },
            modifier = modifier,
            onRelease = {
                latest.keys?.attach(null)
                // The address is not to stay in what the web view keeps.
                it.clearHistory()
                it.clearCache(true)
                it.destroy()
            },
        )
    }
}

private class ScreenBridge(private val onMessage: (String) -> Unit) {
    @JavascriptInterface
    fun postMessage(message: String) = onMessage(message)
}
